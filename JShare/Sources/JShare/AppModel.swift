import AppKit
import Foundation
import SwiftUI
import UniformTypeIdentifiers

enum FocusedPane {
    case mac
    case phone
}

@MainActor
final class AppModel: ObservableObject {
    @Published var macURL: URL = FileManager.default.homeDirectoryForCurrentUser
    @Published var macItems: [FileItem] = []
    @Published var macSelection: Set<String> = []
    @Published var macSortColumn: SortColumn = .name
    @Published var macSortDirection: SortDirection = .ascending

    @Published var phoneItems: [FileItem] = []
    @Published var phoneSelection: Set<String> = []
    @Published var phoneSortColumn: SortColumn = .name
    @Published var phoneSortDirection: SortDirection = .ascending
    @Published var phoneFolderStack: [(id: UInt32, name: String)] = []
    @Published var storages: [MTPStorage] = []
    @Published var selectedStorageID: UInt32?

    @Published var rawDevices: [MTPRawDevice] = []
    @Published var selectedDeviceID: String?
    @Published var connectionState: DeviceConnectionState = .noDevice
    @Published var deviceName: String = ""

    @Published var showHidden = false
    @Published var statusMessage = "No device connected"
    @Published var errorMessage: String?
    @Published var isBusy = false

    @Published var transfer: TransferProgress?
    @Published var isTransferring = false

    @Published var prompt: NamePrompt?
    @Published var confirmDelete: DeletePrompt?

    var focusedPane: FocusedPane = .mac

    private let session = MTPSession()
    private let cancelFlag = TransferCancelFlag()
    private var pollTimer: Timer?
    private var lastUSBFingerprint = ""

    var canCopyToPhone: Bool {
        !macSelection.isEmpty && selectedStorageID != nil && connectionState.isConnected && !isTransferring
    }

    var canCopyToMac: Bool {
        !phoneSelection.isEmpty && connectionState.isConnected && !isTransferring
    }

    var selectedStorage: MTPStorage? {
        storages.first { $0.id == selectedStorageID }
    }

    var macCrumbs: [PathCrumb] { FileListing.breadcrumbs(forMac: macURL) }

    var phoneCrumbs: [PathCrumb] {
        FileListing.breadcrumbs(storageName: selectedStorage?.displayName ?? "Phone", folders: phoneFolderStack)
    }

    var phoneParentID: UInt32 {
        phoneFolderStack.last?.id ?? mtpRootParentID
    }

    init() {
        refreshMac()
        startMonitoring()
        refreshDevice()
    }

    func startMonitoring() {
        pollTimer?.invalidate()
        pollTimer = Timer.scheduledTimer(withTimeInterval: 1.5, repeats: true) { [weak self] _ in
            Task { @MainActor in
                self?.pollDevices()
            }
        }
    }

    func refreshAll() {
        refreshMac()
        refreshDevice()
    }

    func refreshMac() {
        do {
            let items = try LocalFileStore.list(directory: macURL, showHidden: showHidden)
            macItems = FileListing.prepared(items, showHidden: showHidden, column: macSortColumn, direction: macSortDirection)
            macSelection = macSelection.intersection(Set(macItems.map(\.id)))
        } catch {
            errorMessage = error.localizedDescription
        }
    }

    func pollDevices() {
        session.async { [weak self] in
            guard let self else { return }
            let usb = (try? self.session.client.scanUSB()) ?? []
            let fingerprint = usb.map { "\($0.bus):\($0.deviceNumber):\($0.vendorID):\($0.productID):\($0.hasMTPInterface)" }.joined(separator: "|")
            DispatchQueue.main.async {
                if fingerprint != self.lastUSBFingerprint {
                    self.lastUSBFingerprint = fingerprint
                    self.refreshDevice()
                }
            }
        }
    }

    func refreshDevice() {
        guard !isTransferring else { return }
        isBusy = true
        session.async { [weak self] in
            guard let self else { return }
            let usb = (try? self.session.client.scanUSB()) ?? []
            var detectError: MTPClientError?
            var devices: [MTPRawDevice] = []
            do {
                devices = try self.session.client.detectDevices()
            } catch let error as MTPClientError {
                detectError = error
            } catch {
                detectError = .failed(error.localizedDescription)
            }

            var openError: MTPClientError?
            var openedName: String?
            var storages: [MTPStorage] = []
            var listing: [FileItem] = []
            var selectedStorage: UInt32?

            if let first = devices.first {
                do {
                    if !self.session.client.isOpen {
                        try self.session.client.open(device: first)
                    }
                    openedName = self.session.client.deviceDisplayName()
                    storages = try self.session.client.storages()
                    selectedStorage = storages.first?.id
                    if let selectedStorage {
                        listing = try self.session.client.list(storageID: selectedStorage, parentID: mtpRootParentID)
                    }
                } catch let error as MTPClientError {
                    openError = error
                    self.session.client.close()
                } catch {
                    openError = .failed(error.localizedDescription)
                    self.session.client.close()
                }
            } else {
                self.session.client.close()
            }

            let state = DeviceStatusResolver.resolve(
                usbDevices: usb,
                mtpDevices: devices,
                detectError: detectError,
                openError: openError,
                openedName: openedName,
                storageCount: storages.count
            )

            DispatchQueue.main.async {
                self.isBusy = false
                self.rawDevices = devices
                self.selectedDeviceID = devices.first?.id
                self.connectionState = state
                self.deviceName = openedName ?? ""
                self.storages = storages
                self.selectedStorageID = selectedStorage
                self.phoneFolderStack = []
                self.phoneSelection = []
                self.phoneItems = FileListing.prepared(listing, showHidden: self.showHidden, column: self.phoneSortColumn, direction: self.phoneSortDirection)
                self.statusMessage = DeviceStatusResolver.bannerText(for: state)
            }
        }
    }

    func selectDevice(_ id: String) {
        guard let device = rawDevices.first(where: { $0.id == id }) else { return }
        selectedDeviceID = id
        isBusy = true
        session.async { [weak self] in
            guard let self else { return }
            do {
                try self.session.client.open(device: device)
                let name = self.session.client.deviceDisplayName()
                let storages = try self.session.client.storages()
                let storageID = storages.first?.id
                let listing: [FileItem]
                if let storageID {
                    listing = try self.session.client.list(storageID: storageID, parentID: mtpRootParentID)
                } else {
                    listing = []
                }
                DispatchQueue.main.async {
                    self.isBusy = false
                    self.deviceName = name
                    self.storages = storages
                    self.selectedStorageID = storageID
                    self.phoneFolderStack = []
                    self.phoneItems = FileListing.prepared(listing, showHidden: self.showHidden, column: self.phoneSortColumn, direction: self.phoneSortDirection)
                    self.connectionState = storages.isEmpty ? .phoneLockedOrNoStorage(name) : .connected(name: name)
                    self.statusMessage = DeviceStatusResolver.bannerText(for: self.connectionState)
                }
            } catch {
                DispatchQueue.main.async {
                    self.isBusy = false
                    self.errorMessage = error.localizedDescription
                    self.refreshDevice()
                }
            }
        }
    }

    func selectStorage(_ id: UInt32) {
        selectedStorageID = id
        phoneFolderStack = []
        refreshPhone()
    }

    func refreshPhone() {
        guard let storageID = selectedStorageID, connectionState.isConnected || connectionState.isLocked else {
            phoneItems = []
            return
        }
        let parent = phoneParentID
        isBusy = true
        session.async { [weak self] in
            guard let self else { return }
            do {
                let listing = try self.session.client.list(storageID: storageID, parentID: parent)
                DispatchQueue.main.async {
                    self.isBusy = false
                    self.phoneItems = FileListing.prepared(listing, showHidden: self.showHidden, column: self.phoneSortColumn, direction: self.phoneSortDirection)
                    self.phoneSelection = self.phoneSelection.intersection(Set(self.phoneItems.map(\.id)))
                }
            } catch {
                DispatchQueue.main.async {
                    self.isBusy = false
                    self.errorMessage = error.localizedDescription
                }
            }
        }
    }

    func toggleHidden() {
        showHidden.toggle()
        refreshMac()
        refreshPhone()
    }

    func sortMac(_ column: SortColumn) {
        if macSortColumn == column {
            macSortDirection.toggle()
        } else {
            macSortColumn = column
            macSortDirection = .ascending
        }
        macItems = FileListing.prepared(macItems, showHidden: true, column: macSortColumn, direction: macSortDirection)
    }

    func sortPhone(_ column: SortColumn) {
        if phoneSortColumn == column {
            phoneSortDirection.toggle()
        } else {
            phoneSortColumn = column
            phoneSortDirection = .ascending
        }
        phoneItems = FileListing.prepared(phoneItems, showHidden: true, column: phoneSortColumn, direction: phoneSortDirection)
    }

    func openMac(_ item: FileItem) {
        guard item.isDirectory, let url = item.localURL else { return }
        macURL = url
        macSelection = []
        refreshMac()
    }

    func openPhone(_ item: FileItem) {
        guard item.isDirectory, let objectID = item.objectID else { return }
        phoneFolderStack.append((objectID, item.name))
        phoneSelection = []
        refreshPhone()
    }

    func goMac(_ crumb: PathCrumb) {
        guard let url = crumb.localURL else { return }
        macURL = url
        macSelection = []
        refreshMac()
    }

    func goPhone(_ crumb: PathCrumb) {
        if crumb.objectID == mtpRootParentID {
            phoneFolderStack = []
        } else if let objectID = crumb.objectID, let index = phoneFolderStack.firstIndex(where: { $0.id == objectID }) {
            phoneFolderStack = Array(phoneFolderStack.prefix(index + 1))
        }
        phoneSelection = []
        refreshPhone()
    }

    func goMacHome() {
        macURL = FileManager.default.homeDirectoryForCurrentUser
        macSelection = []
        refreshMac()
    }

    func openSelectedFolder() {
        switch focusedPane {
        case .mac:
            if let item = macItems.first(where: { macSelection.contains($0.id) }) {
                openMac(item)
            }
        case .phone:
            if let item = phoneItems.first(where: { phoneSelection.contains($0.id) }) {
                openPhone(item)
            }
        }
    }

    func goUpFocusedPane() {
        switch focusedPane {
        case .mac:
            let parent = macURL.deletingLastPathComponent()
            if parent.path != macURL.path {
                macURL = parent
                refreshMac()
            }
        case .phone:
            if !phoneFolderStack.isEmpty {
                phoneFolderStack.removeLast()
                refreshPhone()
            }
        }
    }

    func chooseMacFolder() {
        let panel = NSOpenPanel()
        panel.canChooseFiles = false
        panel.canChooseDirectories = true
        panel.allowsMultipleSelection = false
        panel.directoryURL = macURL
        if panel.runModal() == .OK, let url = panel.url {
            macURL = url
            refreshMac()
        }
    }

    func requestNewFolder() {
        prompt = NamePrompt(title: "New Folder", placeholder: "Folder name", value: "untitled folder", kind: focusedPane == .phone ? .newPhoneFolder : .newMacFolder)
    }

    func requestRename() {
        switch focusedPane {
        case .mac:
            guard let item = macItems.first(where: { macSelection.contains($0.id) }) else { return }
            prompt = NamePrompt(title: "Rename", placeholder: "Name", value: item.name, kind: .renameMac(item))
        case .phone:
            guard let item = phoneItems.first(where: { phoneSelection.contains($0.id) }) else { return }
            prompt = NamePrompt(title: "Rename", placeholder: "Name", value: item.name, kind: .renamePhone(item))
        }
    }

    func requestDelete() {
        switch focusedPane {
        case .mac:
            let items = macItems.filter { macSelection.contains($0.id) }
            guard !items.isEmpty else { return }
            confirmDelete = DeletePrompt(pane: .mac, names: items.map(\.name), macItems: items, phoneItems: [])
        case .phone:
            let items = phoneItems.filter { phoneSelection.contains($0.id) }
            guard !items.isEmpty else { return }
            confirmDelete = DeletePrompt(pane: .phone, names: items.map(\.name), macItems: [], phoneItems: items)
        }
    }

    func applyPrompt(_ prompt: NamePrompt) {
        let name = FileListing.sanitizeFileName(prompt.value)
        switch prompt.kind {
        case .newMacFolder:
            do {
                _ = try LocalFileStore.createFolder(in: macURL, name: name)
                refreshMac()
            } catch {
                errorMessage = error.localizedDescription
            }
        case .renameMac(let item):
            guard let url = item.localURL else { return }
            do {
                _ = try LocalFileStore.rename(item: url, to: name)
                refreshMac()
            } catch {
                errorMessage = error.localizedDescription
            }
        case .newPhoneFolder:
            guard let storageID = selectedStorageID else { return }
            let parent = phoneParentID
            session.async { [weak self] in
                guard let self else { return }
                do {
                    _ = try self.session.client.createFolder(name: name, parentID: parent, storageID: storageID)
                    DispatchQueue.main.async { self.refreshPhone() }
                } catch {
                    DispatchQueue.main.async { self.errorMessage = error.localizedDescription }
                }
            }
        case .renamePhone(let item):
            guard let objectID = item.objectID else { return }
            session.async { [weak self] in
                guard let self else { return }
                do {
                    try self.session.client.rename(objectID: objectID, to: name)
                    DispatchQueue.main.async { self.refreshPhone() }
                } catch {
                    DispatchQueue.main.async { self.errorMessage = error.localizedDescription }
                }
            }
        }
        self.prompt = nil
    }

    func performDelete(_ prompt: DeletePrompt) {
        confirmDelete = nil
        switch prompt.pane {
        case .mac:
            do {
                for item in prompt.macItems {
                    if let url = item.localURL {
                        try LocalFileStore.delete(item: url)
                    }
                }
                macSelection = []
                refreshMac()
            } catch {
                errorMessage = error.localizedDescription
            }
        case .phone:
            let ids = prompt.phoneItems.compactMap(\.objectID)
            session.async { [weak self] in
                guard let self else { return }
                do {
                    for id in ids {
                        try self.session.client.delete(objectID: id)
                    }
                    DispatchQueue.main.async {
                        self.phoneSelection = []
                        self.refreshPhone()
                    }
                } catch {
                    DispatchQueue.main.async { self.errorMessage = error.localizedDescription }
                }
            }
        }
    }

    func copyMacSelectionToPhone() {
        let urls = macItems.filter { macSelection.contains($0.id) }.compactMap(\.localURL)
        upload(urls: urls)
    }

    func copyPhoneSelectionToMac() {
        let items = phoneItems.filter { phoneSelection.contains($0.id) }
        download(items: items)
    }

    func upload(urls: [URL]) {
        guard let storageID = selectedStorageID, connectionState.isConnected, !urls.isEmpty else { return }
        let parent = phoneParentID
        beginTransfer()
        session.async { [weak self] in
            guard let self else { return }
            do {
                try TransferEngine.uploadItems(
                    urls: urls,
                    toParent: parent,
                    storageID: storageID,
                    client: self.session.client,
                    cancel: self.cancelFlag
                ) { progress in
                    DispatchQueue.main.async { self.transfer = progress }
                }
                DispatchQueue.main.async {
                    self.finishTransfer(message: "Copied to phone")
                    self.refreshPhone()
                }
            } catch {
                DispatchQueue.main.async { self.failTransfer(error) }
            }
        }
    }

    func download(items: [FileItem]) {
        guard connectionState.isConnected, !items.isEmpty else { return }
        let directory = macURL
        beginTransfer()
        session.async { [weak self] in
            guard let self else { return }
            do {
                try TransferEngine.downloadItems(
                    items: items,
                    to: directory,
                    client: self.session.client,
                    cancel: self.cancelFlag
                ) { progress in
                    DispatchQueue.main.async { self.transfer = progress }
                }
                DispatchQueue.main.async {
                    self.finishTransfer(message: "Copied to Mac")
                    self.refreshMac()
                }
            } catch {
                DispatchQueue.main.async { self.failTransfer(error) }
            }
        }
    }

    func download(objectIDs: [UInt32]) {
        let items = phoneItems.filter { item in
            guard let id = item.objectID else { return false }
            return objectIDs.contains(id)
        }
        download(items: items)
    }

    func cancelTransfer() {
        cancelFlag.cancel()
    }

    func copyDebugLog() {
        let text = JShareLog.contents()
        let pasteboard = NSPasteboard.general
        pasteboard.clearContents()
        pasteboard.setString(text.isEmpty ? "JShare log is empty. Failed transfers are written to \(JShareLog.fileURL.path)" : text, forType: .string)
        statusMessage = "Copied debug log"
    }

    func handleMacDrop(providers: [NSItemProvider]) -> Bool {
        if providers.contains(where: { $0.hasItemConformingToTypeIdentifier(UTType.jshareMTPItems.identifier) }) {
            for provider in providers where provider.hasItemConformingToTypeIdentifier(UTType.jshareMTPItems.identifier) {
                provider.loadDataRepresentation(forTypeIdentifier: UTType.jshareMTPItems.identifier) { data, _ in
                    guard let data, let ids = try? JSONDecoder().decode([UInt32].self, from: data) else { return }
                    DispatchQueue.main.async { self.download(objectIDs: ids) }
                }
            }
            return true
        }
        return loadFileURLs(from: providers) { urls in
            do {
                for url in urls {
                    _ = try LocalFileStore.copyLocal(from: url, toDirectory: self.macURL)
                }
                self.refreshMac()
            } catch {
                self.errorMessage = error.localizedDescription
            }
        }
    }

    func handlePhoneDrop(providers: [NSItemProvider]) -> Bool {
        loadFileURLs(from: providers) { urls in
            self.upload(urls: urls)
        }
    }

    private func loadFileURLs(from providers: [NSItemProvider], completion: @escaping ([URL]) -> Void) -> Bool {
        let matching = providers.filter { $0.hasItemConformingToTypeIdentifier(UTType.fileURL.identifier) }
        guard !matching.isEmpty else { return false }
        var urls: [URL] = []
        let group = DispatchGroup()
        for provider in matching {
            group.enter()
            provider.loadItem(forTypeIdentifier: UTType.fileURL.identifier, options: nil) { item, _ in
                defer { group.leave() }
                if let url = item as? URL {
                    urls.append(url)
                } else if let data = item as? Data, let url = URL(dataRepresentation: data, relativeTo: nil) {
                    urls.append(url)
                }
            }
        }
        group.notify(queue: .main) {
            completion(urls)
        }
        return true
    }

    private func beginTransfer() {
        cancelFlag.reset()
        isTransferring = true
        transfer = TransferProgress(fileName: "Preparing…", completedBytes: 0, totalBytes: 1, fileIndex: 0, fileCount: 0, isUpload: true)
    }

    private func finishTransfer(message: String) {
        isTransferring = false
        transfer = nil
        statusMessage = message
    }

    private func failTransfer(_ error: Error) {
        isTransferring = false
        transfer = nil
        if let mtp = error as? MTPClientError, mtp == .cancelled {
            statusMessage = "Transfer cancelled"
        } else {
            errorMessage = error.localizedDescription
        }
        refreshMac()
        refreshPhone()
    }
}

extension DeviceConnectionState {
    var isConnected: Bool {
        if case .connected = self { return true }
        return false
    }

    var isLocked: Bool {
        if case .phoneLockedOrNoStorage = self { return true }
        return false
    }
}

struct NamePrompt: Identifiable {
    enum Kind {
        case newMacFolder
        case newPhoneFolder
        case renameMac(FileItem)
        case renamePhone(FileItem)
    }

    let id = UUID()
    var title: String
    var placeholder: String
    var value: String
    var kind: Kind
}

struct DeletePrompt: Identifiable {
    let id = UUID()
    var pane: FocusedPane
    var names: [String]
    var macItems: [FileItem]
    var phoneItems: [FileItem]
}

extension UTType {
    static let jshareMTPItems = UTType(exportedAs: "com.jyotirmoy.jshare.mtp-items")
}
