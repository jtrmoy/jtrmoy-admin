import Foundation

final class LibMTPClient: MTPClient {
    private var handle: UnsafeMutableRawPointer?
    private var opened: MTPRawDevice?

    init() {
        jshare_mtp_init()
    }

    deinit {
        close()
    }

    var isOpen: Bool { handle != nil }

    func scanUSB() throws -> [USBDeviceSnapshot] {
        var ptr: UnsafeMutablePointer<jshare_usb_device>?
        var count: Int32 = 0
        let rc = jshare_usb_scan(&ptr, &count)
        defer { if let ptr { jshare_mtp_free(ptr) } }
        if rc != Int32(JSHARE_OK) {
            throw MTPClientError.failed(lastError())
        }
        guard let ptr, count > 0 else { return [] }
        return (0..<Int(count)).map { index in
            let d = ptr[index]
            return USBDeviceSnapshot(
                vendorID: d.vendor_id,
                productID: d.product_id,
                bus: d.bus,
                deviceNumber: d.dev,
                manufacturer: cString(d.manufacturer),
                product: cString(d.product),
                hasMTPInterface: d.has_mtp_interface != 0,
                looksLikeAndroid: d.looks_like_android != 0
            )
        }
    }

    func detectDevices() throws -> [MTPRawDevice] {
        var ptr: UnsafeMutablePointer<jshare_raw_device>?
        var count: Int32 = 0
        let rc = jshare_mtp_detect(&ptr, &count)
        defer { if let ptr { jshare_mtp_free(ptr) } }
        if rc == Int32(JSHARE_ERR_NONE_ATTACHED) {
            return []
        }
        if rc == Int32(JSHARE_ERR_CONNECTING) {
            throw MTPClientError.connecting
        }
        if rc != Int32(JSHARE_OK) {
            throw MTPClientError.failed(lastError())
        }
        guard let ptr, count > 0 else { return [] }
        return (0..<Int(count)).map { index in
            let d = ptr[index]
            return MTPRawDevice(
                bus: d.bus,
                deviceNumber: d.dev,
                vendorID: d.vendor_id,
                productID: d.product_id,
                vendor: cString(d.vendor),
                product: cString(d.product)
            )
        }
    }

    func open(device: MTPRawDevice) throws {
        close()
        var error: Int32 = 0
        guard let openedHandle = jshare_mtp_open(device.bus, device.deviceNumber, &error) else {
            throw mapError(error)
        }
        handle = openedHandle
        opened = device
    }

    func close() {
        if let handle {
            jshare_mtp_close(handle)
        }
        handle = nil
        opened = nil
    }

    func deviceDisplayName() -> String {
        guard let handle else { return opened?.displayName ?? "Android device" }
        var buffer = [CChar](repeating: 0, count: 256)
        _ = jshare_mtp_friendly_name(handle, &buffer, buffer.count)
        let friendly = String(cString: buffer).trimmingCharacters(in: .whitespaces)
        if !friendly.isEmpty { return friendly }
        _ = jshare_mtp_manufacturer(handle, &buffer, buffer.count)
        let manufacturer = String(cString: buffer).trimmingCharacters(in: .whitespaces)
        _ = jshare_mtp_model(handle, &buffer, buffer.count)
        let model = String(cString: buffer).trimmingCharacters(in: .whitespaces)
        let combined = [manufacturer, model].filter { !$0.isEmpty }.joined(separator: " ")
        if !combined.isEmpty { return combined }
        return opened?.displayName ?? "Android device"
    }

    func storages() throws -> [MTPStorage] {
        guard let handle else { throw MTPClientError.notOpen }
        _ = jshare_mtp_refresh_storage(handle)
        var ptr: UnsafeMutablePointer<jshare_storage>?
        var count: Int32 = 0
        let rc = jshare_mtp_storages(handle, &ptr, &count)
        defer { if let ptr { jshare_mtp_free(ptr) } }
        if rc != Int32(JSHARE_OK) {
            throw MTPClientError.failed(lastError())
        }
        guard let ptr, count > 0 else { return [] }
        return (0..<Int(count)).map { index in
            let s = ptr[index]
            return MTPStorage(
                id: s.id,
                description: cString(s.description),
                volumeIdentifier: cString(s.volume),
                maxCapacity: s.max_capacity,
                freeBytes: s.free_bytes
            )
        }
    }

    func list(storageID: UInt32, parentID: UInt32) throws -> [FileItem] {
        guard let handle else { throw MTPClientError.notOpen }
        var ptr: UnsafeMutablePointer<jshare_object>?
        var count: Int32 = 0
        let rc = jshare_mtp_list(handle, storageID, parentID, &ptr, &count)
        defer { if let ptr { jshare_mtp_free(ptr) } }
        if rc != Int32(JSHARE_OK) {
            throw MTPClientError.failed(lastError())
        }
        guard let ptr, count > 0 else { return [] }
        return (0..<Int(count)).map { index in
            let o = ptr[index]
            let name = cString(o.name)
            let date = o.mtime > 0 ? Date(timeIntervalSince1970: TimeInterval(o.mtime)) : nil
            return FileItem(
                id: "mtp-\(o.item_id)",
                name: name,
                isDirectory: o.is_folder != 0,
                size: o.size,
                modified: date,
                isHidden: FileListing.isHiddenName(name),
                objectID: o.item_id,
                parentID: o.parent_id,
                storageID: o.storage_id == 0 ? storageID : o.storage_id
            )
        }
    }

    func download(
        objectID: UInt32,
        to destination: URL,
        progress: @escaping (UInt64, UInt64) -> Bool
    ) throws {
        guard let handle else { throw MTPClientError.notOpen }
        let box = ProgressBox(progress)
        let destPath = destination.path(percentEncoded: false)
        let rc = destPath.withCString { path -> Int32 in
            jshare_mtp_download(handle, objectID, path, progressTrampoline, Unmanaged.passUnretained(box).toOpaque())
        }
        try throwIfNeeded(rc)
    }

    func upload(
        from source: URL,
        name: String,
        parentID: UInt32,
        storageID: UInt32,
        progress: @escaping (UInt64, UInt64) -> Bool
    ) throws {
        guard let handle else { throw MTPClientError.notOpen }
        let sendParent = MTPTransfer.parentIDForSend(parentID)
        let safeName = MTPTransfer.sanitizeAndroidFileName(name)
        do {
            try sendUpload(from: source, name: safeName, parentID: sendParent, storageID: storageID, progress: progress)
        } catch let error as MTPClientError where error == .cancelled || error == .storageFull || error == .notDownloaded {
            throw error
        } catch {
            let message = error.localizedDescription
            if message.contains("source file") || message.contains("read access") || message.contains("different phone storage") || message.contains("No phone storage") {
                throw error
            }
            JShareLog.append("upload retry after \(message)")
            jshare_mtp_clear_errors(handle)
            try reopenSavedDevice()
            do {
                try sendUpload(from: source, name: safeName, parentID: sendParent, storageID: storageID, progress: progress)
            } catch let retryError as MTPClientError where retryError == .cancelled || retryError == .storageFull || retryError == .notDownloaded {
                throw retryError
            } catch {
                throw MTPClientError.phoneLocked
            }
        }
    }

    func createFolder(name: String, parentID: UInt32, storageID: UInt32) throws -> UInt32 {
        guard let handle else { throw MTPClientError.notOpen }
        let sendParent = MTPTransfer.parentIDForSend(parentID)
        let safeName = MTPTransfer.sanitizeAndroidFileName(name)
        let newID = safeName.withCString { jshare_mtp_mkdir(handle, $0, sendParent, storageID) }
        if newID == 0 {
            throw MTPClientError.failed(lastError())
        }
        return newID
    }

    private func sendUpload(
        from source: URL,
        name: String,
        parentID: UInt32,
        storageID: UInt32,
        progress: @escaping (UInt64, UInt64) -> Bool
    ) throws {
        guard let handle else { throw MTPClientError.notOpen }
        let box = ProgressBox(progress)
        let srcPath = source.path(percentEncoded: false)
        let rc = srcPath.withCString { src -> Int32 in
            name.withCString { fileName -> Int32 in
                jshare_mtp_upload(handle, src, fileName, parentID, storageID, progressTrampoline, Unmanaged.passUnretained(box).toOpaque())
            }
        }
        try throwIfNeeded(rc)
    }

    private func reopenSavedDevice() throws {
        guard let device = opened else { throw MTPClientError.notOpen }
        close()
        try open(device: device)
    }

    func delete(objectID: UInt32) throws {
        guard let handle else { throw MTPClientError.notOpen }
        try throwIfNeeded(jshare_mtp_delete(handle, objectID))
    }

    func rename(objectID: UInt32, to newName: String) throws {
        guard let handle else { throw MTPClientError.notOpen }
        let rc = newName.withCString { jshare_mtp_rename(handle, objectID, $0) }
        try throwIfNeeded(rc)
    }

    private func throwIfNeeded(_ rc: Int32) throws {
        if rc == Int32(JSHARE_OK) { return }
        throw mapError(rc)
    }

    private func mapError(_ rc: Int32) -> MTPClientError {
        switch rc {
        case Int32(JSHARE_ERR_NONE_ATTACHED): return .noDevice
        case Int32(JSHARE_ERR_CONNECTING): return .connecting
        case Int32(JSHARE_ERR_BUSY): return .busy
        case Int32(JSHARE_ERR_CANCELLED): return .cancelled
        case Int32(JSHARE_ERR_STORAGE_FULL): return .storageFull
        case Int32(JSHARE_ERR_NOT_OPEN): return .notOpen
        case Int32(JSHARE_ERR_NOT_DOWNLOADED): return .notDownloaded
        case Int32(JSHARE_ERR_PHONE_LOCKED): return .phoneLocked
        default: return .failed(lastError())
        }
    }

    private func lastError() -> String {
        if let c = jshare_mtp_last_error() {
            let text = String(cString: c)
            if !text.isEmpty { return text }
        }
        return "MTP operation failed."
    }
}

private final class ProgressBox {
    let progress: (UInt64, UInt64) -> Bool
    init(_ progress: @escaping (UInt64, UInt64) -> Bool) {
        self.progress = progress
    }
}

private func progressTrampoline(sent: UInt64, total: UInt64, ctx: UnsafeRawPointer?) -> Int32 {
    guard let ctx else { return 0 }
    let box = Unmanaged<ProgressBox>.fromOpaque(ctx).takeUnretainedValue()
    return box.progress(sent, total) ? 0 : 1
}

private func cString<T>(_ tuple: T) -> String {
    withUnsafeBytes(of: tuple) { raw in
        guard let base = raw.baseAddress else { return "" }
        return String(cString: base.assumingMemoryBound(to: CChar.self))
    }
}
