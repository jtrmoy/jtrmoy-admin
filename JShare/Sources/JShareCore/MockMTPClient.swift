import Foundation

public final class MockMTPClient: MTPClient {
    public struct Node {
        public var item: FileItem
        public var children: [UInt32]
        public var data: Data

        public init(item: FileItem, children: [UInt32] = [], data: Data = Data()) {
            self.item = item
            self.children = children
            self.data = data
        }
    }

    public var usbDevices: [USBDeviceSnapshot] = []
    public var rawDevices: [MTPRawDevice] = []
    public var detectError: MTPClientError?
    public var openError: MTPClientError?
    public var storageList: [MTPStorage] = []
    public var nodes: [UInt32: Node] = [:]
    public var nextID: UInt32 = 100
    public var openedDevice: MTPRawDevice?
    public var cancelled = false
    public var displayName = "Mock Phone"

    public init() {}

    public static func samplePhone() -> MockMTPClient {
        let client = MockMTPClient()
        client.usbDevices = [
            USBDeviceSnapshot(
                vendorID: 0x2a70,
                productID: 0x2771,
                bus: 1,
                deviceNumber: 4,
                manufacturer: "OnePlus",
                product: "SM8150_Plus-MTP",
                hasMTPInterface: true,
                looksLikeAndroid: true
            )
        ]
        client.rawDevices = [
            MTPRawDevice(
                bus: 1,
                deviceNumber: 4,
                vendorID: 0x2a70,
                productID: 0x2771,
                vendor: "OnePlus",
                product: "SM8150_Plus-MTP"
            )
        ]
        client.storageList = [
            MTPStorage(id: 0x00010001, description: "Internal storage", volumeIdentifier: "internal", maxCapacity: 128_000_000_000, freeBytes: 64_000_000_000),
            MTPStorage(id: 0x00020001, description: "SD card", volumeIdentifier: "sdcard", maxCapacity: 64_000_000_000, freeBytes: 20_000_000_000)
        ]

        let dcim = FileItem(id: "mtp-10", name: "DCIM", isDirectory: true, size: 0, modified: Date(timeIntervalSince1970: 1_700_000_000), isHidden: false, objectID: 10, parentID: mtpRootParentID, storageID: 0x00010001)
        let download = FileItem(id: "mtp-11", name: "Download", isDirectory: true, size: 0, modified: Date(timeIntervalSince1970: 1_700_000_100), isHidden: false, objectID: 11, parentID: mtpRootParentID, storageID: 0x00010001)
        let hidden = FileItem(id: "mtp-12", name: ".thumbnails", isDirectory: true, size: 0, modified: Date(timeIntervalSince1970: 1_700_000_200), isHidden: true, objectID: 12, parentID: mtpRootParentID, storageID: 0x00010001)
        let readme = FileItem(id: "mtp-13", name: "readme.txt", isDirectory: false, size: 12, modified: Date(timeIntervalSince1970: 1_700_000_300), isHidden: false, objectID: 13, parentID: mtpRootParentID, storageID: 0x00010001)
        let photo = FileItem(id: "mtp-20", name: "IMG_0001.jpg", isDirectory: false, size: 2_400_000, modified: Date(timeIntervalSince1970: 1_700_100_000), isHidden: false, objectID: 20, parentID: 10, storageID: 0x00010001)
        let huge = FileItem(id: "mtp-21", name: "movie.mkv", isDirectory: false, size: 5_000_000_000, modified: Date(timeIntervalSince1970: 1_700_200_000), isHidden: false, objectID: 21, parentID: 11, storageID: 0x00010001)
        let sdFile = FileItem(id: "mtp-30", name: "notes.txt", isDirectory: false, size: 40, modified: Date(timeIntervalSince1970: 1_700_300_000), isHidden: false, objectID: 30, parentID: mtpRootParentID, storageID: 0x00020001)

        client.nodes = [
            10: Node(item: dcim, children: [20]),
            11: Node(item: download, children: [21]),
            12: Node(item: hidden),
            13: Node(item: readme, data: Data("hello world\n".utf8)),
            20: Node(item: photo, data: Data(repeating: 1, count: 16)),
            21: Node(item: huge, data: Data()),
            30: Node(item: sdFile, data: Data("sd card notes".utf8))
        ]
        client.nextID = 40
        return client
    }

    public var isOpen: Bool { openedDevice != nil }

    public func scanUSB() throws -> [USBDeviceSnapshot] { usbDevices }

    public func detectDevices() throws -> [MTPRawDevice] {
        if let detectError { throw detectError }
        return rawDevices
    }

    public func open(device: MTPRawDevice) throws {
        if let openError { throw openError }
        openedDevice = device
    }

    public func close() {
        openedDevice = nil
    }

    public func deviceDisplayName() -> String { displayName }

    public func storages() throws -> [MTPStorage] {
        guard isOpen else { throw MTPClientError.notOpen }
        return storageList
    }

    public func list(storageID: UInt32, parentID: UInt32) throws -> [FileItem] {
        guard isOpen else { throw MTPClientError.notOpen }
        return nodes.values
            .map(\.item)
            .filter { $0.storageID == storageID && $0.parentID == parentID }
    }

    public func download(
        objectID: UInt32,
        to destination: URL,
        progress: @escaping (UInt64, UInt64) -> Bool
    ) throws {
        guard isOpen else { throw MTPClientError.notOpen }
        guard let node = nodes[objectID], !node.item.isDirectory else {
            throw MTPClientError.failed("Not a file.")
        }
        if cancelled || !progress(0, node.item.size) {
            throw MTPClientError.cancelled
        }
        try node.data.write(to: destination)
        if cancelled || !progress(node.item.size, node.item.size) {
            throw MTPClientError.cancelled
        }
    }

    public func upload(
        from source: URL,
        name: String,
        parentID: UInt32,
        storageID: UInt32,
        progress: @escaping (UInt64, UInt64) -> Bool
    ) throws {
        guard isOpen else { throw MTPClientError.notOpen }
        let data = try Data(contentsOf: source)
        let size = UInt64(data.count)
        if cancelled || !progress(0, size) {
            throw MTPClientError.cancelled
        }
        let id = nextID
        nextID += 1
        let item = FileItem(
            id: "mtp-\(id)",
            name: name,
            isDirectory: false,
            size: size,
            modified: Date(),
            isHidden: FileListing.isHiddenName(name),
            objectID: id,
            parentID: parentID,
            storageID: storageID
        )
        nodes[id] = Node(item: item, data: data)
        attach(child: id, to: parentID)
        if cancelled || !progress(size, size) {
            throw MTPClientError.cancelled
        }
    }

    public func createFolder(name: String, parentID: UInt32, storageID: UInt32) throws -> UInt32 {
        guard isOpen else { throw MTPClientError.notOpen }
        let id = nextID
        nextID += 1
        let item = FileItem(
            id: "mtp-\(id)",
            name: name,
            isDirectory: true,
            size: 0,
            modified: Date(),
            isHidden: FileListing.isHiddenName(name),
            objectID: id,
            parentID: parentID,
            storageID: storageID
        )
        nodes[id] = Node(item: item)
        attach(child: id, to: parentID)
        return id
    }

    public func delete(objectID: UInt32) throws {
        guard isOpen else { throw MTPClientError.notOpen }
        guard let node = nodes[objectID] else {
            throw MTPClientError.failed("Missing object.")
        }
        for child in node.children {
            try delete(objectID: child)
        }
        if let parent = node.item.parentID, var parentNode = nodes[parent] {
            parentNode.children.removeAll { $0 == objectID }
            nodes[parent] = parentNode
        }
        nodes[objectID] = nil
    }

    public func rename(objectID: UInt32, to newName: String) throws {
        guard isOpen else { throw MTPClientError.notOpen }
        guard var node = nodes[objectID] else {
            throw MTPClientError.failed("Missing object.")
        }
        node.item.name = newName
        node.item.isHidden = FileListing.isHiddenName(newName)
        nodes[objectID] = node
    }

    private func attach(child: UInt32, to parentID: UInt32) {
        guard parentID != mtpRootParentID, var parent = nodes[parentID] else { return }
        parent.children.append(child)
        nodes[parentID] = parent
    }
}
