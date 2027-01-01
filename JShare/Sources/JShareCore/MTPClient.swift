import Foundation

public protocol MTPClient: AnyObject {
    func scanUSB() throws -> [USBDeviceSnapshot]
    func detectDevices() throws -> [MTPRawDevice]
    func open(device: MTPRawDevice) throws
    func close()
    var isOpen: Bool { get }
    func deviceDisplayName() -> String
    func storages() throws -> [MTPStorage]
    func list(storageID: UInt32, parentID: UInt32) throws -> [FileItem]
    func download(
        objectID: UInt32,
        to destination: URL,
        progress: @escaping (UInt64, UInt64) -> Bool
    ) throws
    func upload(
        from source: URL,
        name: String,
        parentID: UInt32,
        storageID: UInt32,
        progress: @escaping (UInt64, UInt64) -> Bool
    ) throws
    func createFolder(name: String, parentID: UInt32, storageID: UInt32) throws -> UInt32
    func delete(objectID: UInt32) throws
    func rename(objectID: UInt32, to newName: String) throws
}

public enum DeviceStatusResolver {
    public static func resolve(
        usbDevices: [USBDeviceSnapshot],
        mtpDevices: [MTPRawDevice],
        detectError: MTPClientError?,
        openError: MTPClientError?,
        openedName: String?,
        storageCount: Int
    ) -> DeviceConnectionState {
        if let openedName {
            if storageCount == 0 {
                return .phoneLockedOrNoStorage(openedName)
            }
            return .connected(name: openedName)
        }
        if let openError {
            switch openError {
            case .busy:
                return .deviceBusy(openError.localizedDescription)
            case .connecting:
                return .error("Unlock the phone and choose File transfer, then reconnect.")
            default:
                return .error(openError.localizedDescription)
            }
        }
        if let detectError {
            switch detectError {
            case .busy, .connecting:
                return .deviceBusy("Another app may be holding the phone. Quit OpenMTP, MacDroid, or Android File Transfer.")
            case .noDevice:
                break
            default:
                return .error(detectError.localizedDescription)
            }
        }
        if !mtpDevices.isEmpty {
            return .error("An MTP device was found but JShare could not open it.")
        }
        if let waiting = usbDevices.first(where: { $0.looksLikeAndroid && !$0.hasMTPInterface }) {
            return .androidNeedsFileTransfer(waiting)
        }
        if usbDevices.contains(where: { $0.hasMTPInterface }) {
            return .deviceBusy("An MTP device is connected, but JShare could not claim it. Quit OpenMTP, MacDroid, or Android File Transfer.")
        }
        return .noDevice
    }

    public static func bannerText(for state: DeviceConnectionState) -> String {
        switch state {
        case .noDevice:
            return "No device connected"
        case .androidNeedsFileTransfer(let device):
            return "\(device.displayName) is connected for charging only. Unlock the phone and choose File transfer."
        case .deviceBusy(let message):
            return message
        case .phoneLockedOrNoStorage(let name):
            return "\(name) opened, but no storage is available. Unlock the phone and choose File transfer."
        case .connected(let name):
            return name
        case .error(let message):
            return message
        }
    }
}
