import Foundation

public let mtpRootParentID: UInt32 = 0xffff_ffff

public struct USBDeviceSnapshot: Equatable, Sendable {
    public var vendorID: UInt16
    public var productID: UInt16
    public var bus: UInt32
    public var deviceNumber: UInt32
    public var manufacturer: String
    public var product: String
    public var hasMTPInterface: Bool
    public var looksLikeAndroid: Bool

    public init(
        vendorID: UInt16,
        productID: UInt16,
        bus: UInt32,
        deviceNumber: UInt32,
        manufacturer: String,
        product: String,
        hasMTPInterface: Bool,
        looksLikeAndroid: Bool
    ) {
        self.vendorID = vendorID
        self.productID = productID
        self.bus = bus
        self.deviceNumber = deviceNumber
        self.manufacturer = manufacturer
        self.product = product
        self.hasMTPInterface = hasMTPInterface
        self.looksLikeAndroid = looksLikeAndroid
    }

    public var displayName: String {
        let parts = [manufacturer, product].map { $0.trimmingCharacters(in: .whitespaces) }.filter { !$0.isEmpty }
        if parts.isEmpty {
            return String(format: "USB %04x:%04x", vendorID, productID)
        }
        return parts.joined(separator: " ")
    }
}

public struct MTPRawDevice: Equatable, Hashable, Sendable, Identifiable {
    public var bus: UInt32
    public var deviceNumber: UInt32
    public var vendorID: UInt16
    public var productID: UInt16
    public var vendor: String
    public var product: String

    public var id: String { "\(bus):\(deviceNumber):\(vendorID):\(productID)" }

    public init(
        bus: UInt32,
        deviceNumber: UInt32,
        vendorID: UInt16,
        productID: UInt16,
        vendor: String,
        product: String
    ) {
        self.bus = bus
        self.deviceNumber = deviceNumber
        self.vendorID = vendorID
        self.productID = productID
        self.vendor = vendor
        self.product = product
    }

    public var displayName: String {
        let parts = [vendor, product].map { $0.trimmingCharacters(in: .whitespaces) }.filter { !$0.isEmpty }
        if parts.isEmpty {
            return String(format: "%04x:%04x", vendorID, productID)
        }
        return parts.joined(separator: " ")
    }
}

public struct MTPStorage: Equatable, Hashable, Sendable, Identifiable {
    public var id: UInt32
    public var description: String
    public var volumeIdentifier: String
    public var maxCapacity: UInt64
    public var freeBytes: UInt64

    public init(
        id: UInt32,
        description: String,
        volumeIdentifier: String,
        maxCapacity: UInt64,
        freeBytes: UInt64
    ) {
        self.id = id
        self.description = description
        self.volumeIdentifier = volumeIdentifier
        self.maxCapacity = maxCapacity
        self.freeBytes = freeBytes
    }

    public var displayName: String {
        let desc = description.trimmingCharacters(in: .whitespaces)
        let volume = volumeIdentifier.trimmingCharacters(in: .whitespaces)
        if !desc.isEmpty { return desc }
        if !volume.isEmpty { return volume }
        return String(format: "Storage %08x", id)
    }
}

public struct FileItem: Equatable, Hashable, Sendable, Identifiable {
    public var id: String
    public var name: String
    public var isDirectory: Bool
    public var size: UInt64
    public var modified: Date?
    public var isHidden: Bool
    public var localURL: URL?
    public var objectID: UInt32?
    public var parentID: UInt32?
    public var storageID: UInt32?

    public init(
        id: String,
        name: String,
        isDirectory: Bool,
        size: UInt64,
        modified: Date?,
        isHidden: Bool,
        localURL: URL? = nil,
        objectID: UInt32? = nil,
        parentID: UInt32? = nil,
        storageID: UInt32? = nil
    ) {
        self.id = id
        self.name = name
        self.isDirectory = isDirectory
        self.size = size
        self.modified = modified
        self.isHidden = isHidden
        self.localURL = localURL
        self.objectID = objectID
        self.parentID = parentID
        self.storageID = storageID
    }
}

public struct PathCrumb: Equatable, Hashable, Sendable, Identifiable {
    public var id: String
    public var title: String
    public var localURL: URL?
    public var objectID: UInt32?

    public init(id: String, title: String, localURL: URL? = nil, objectID: UInt32? = nil) {
        self.id = id
        self.title = title
        self.localURL = localURL
        self.objectID = objectID
    }
}

public enum SortColumn: String, CaseIterable, Sendable {
    case name
    case size
    case date
}

public enum SortDirection: String, Sendable {
    case ascending
    case descending

    public mutating func toggle() {
        self = self == .ascending ? .descending : .ascending
    }
}

public enum DeviceConnectionState: Equatable, Sendable {
    case noDevice
    case androidNeedsFileTransfer(USBDeviceSnapshot)
    case deviceBusy(String)
    case phoneLockedOrNoStorage(String)
    case connected(name: String)
    case error(String)
}

public enum MTPClientError: Error, Equatable, LocalizedError {
    case noDevice
    case connecting
    case busy
    case cancelled
    case storageFull
    case notOpen
    case notDownloaded
    case phoneLocked
    case failed(String)

    public var errorDescription: String? {
        switch self {
        case .noDevice:
            return "No MTP device is connected."
        case .connecting:
            return "Could not connect to the phone. Unlock it and choose File transfer."
        case .busy:
            return "Another app is using the phone. Quit OpenMTP, MacDroid, or Android File Transfer and try again."
        case .cancelled:
            return "The transfer was cancelled."
        case .storageFull:
            return "The phone storage is full."
        case .notOpen:
            return "The phone session is not open."
        case .notDownloaded:
            return MTPTransfer.notDownloadedMessage
        case .phoneLocked:
            return MTPTransfer.unlockMessage
        case .failed(let message):
            return message
        }
    }
}

public struct TransferProgress: Equatable, Sendable {
    public var fileName: String
    public var completedBytes: UInt64
    public var totalBytes: UInt64
    public var fileIndex: Int
    public var fileCount: Int
    public var isUpload: Bool

    public init(
        fileName: String,
        completedBytes: UInt64,
        totalBytes: UInt64,
        fileIndex: Int,
        fileCount: Int,
        isUpload: Bool
    ) {
        self.fileName = fileName
        self.completedBytes = completedBytes
        self.totalBytes = totalBytes
        self.fileIndex = fileIndex
        self.fileCount = fileCount
        self.isUpload = isUpload
    }

    public var fraction: Double {
        guard totalBytes > 0 else { return 0 }
        return min(1, Double(completedBytes) / Double(totalBytes))
    }
}
