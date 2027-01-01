import Darwin
import Foundation

public enum MTPTransfer {
    public static let rootParentID: UInt32 = 0xffff_ffff
    public static let maxFileNameBytes = 255
    public static let notDownloadedMessage = "This file isn't downloaded to your Mac"
    public static let unlockMessage = "Unlock your phone and try again"

    /// Android rejects 0xFFFFFFFF as a SendObject parent. libmtp uses 0 for the storage root.
    public static func parentIDForSend(_ parentID: UInt32) -> UInt32 {
        if parentID == 0 || parentID == rootParentID {
            return 0
        }
        return parentID
    }

    /// MTP ObjectInfo stores size in 32 bits. libmtp writes 0xFFFFFFFF when the real size is larger than 4 GB.
    public static func objectCompressedSize(for fileSize: UInt64) -> UInt32 {
        if fileSize > 0xffff_ffff {
            return 0xffff_ffff
        }
        return UInt32(fileSize)
    }

    public static func sanitizeAndroidFileName(_ name: String) -> String {
        let invalid = CharacterSet(charactersIn: "/\\:*?\"<>|").union(.controlCharacters)
        var cleaned = name.trimmingCharacters(in: .whitespacesAndNewlines)
        cleaned = cleaned.components(separatedBy: invalid).joined(separator: "-")
        while cleaned.hasSuffix(".") || cleaned.hasSuffix(" ") {
            cleaned.removeLast()
        }
        cleaned = cleaned.trimmingCharacters(in: .whitespacesAndNewlines)
        if cleaned.isEmpty || cleaned == "." || cleaned == ".." {
            return "untitled"
        }
        return truncateFileName(cleaned, maxBytes: maxFileNameBytes)
    }

    public static func truncateFileName(_ name: String, maxBytes: Int) -> String {
        if name.utf8.count <= maxBytes { return name }
        let ns = name as NSString
        let ext = ns.pathExtension
        let base = ext.isEmpty ? name : ns.deletingPathExtension
        let suffix = ext.isEmpty ? "" : ".\(ext)"
        let budget = max(1, maxBytes - suffix.utf8.count)
        var truncated = ""
        for character in base {
            let next = truncated + String(character)
            if next.utf8.count > budget { break }
            truncated = next
        }
        if truncated.isEmpty {
            truncated = "untitled"
        }
        let result = truncated + suffix
        if result.utf8.count <= maxBytes { return result }
        return String(result.prefix(maxBytes))
    }
}

public struct LocalFileSnapshot: Equatable, Sendable {
    public var logicalSize: UInt64
    public var allocatedSize: UInt64
    public var flags: UInt32
    public var isUbiquitous: Bool
    public var isDownloaded: Bool

    public init(
        logicalSize: UInt64,
        allocatedSize: UInt64,
        flags: UInt32,
        isUbiquitous: Bool,
        isDownloaded: Bool
    ) {
        self.logicalSize = logicalSize
        self.allocatedSize = allocatedSize
        self.flags = flags
        self.isUbiquitous = isUbiquitous
        self.isDownloaded = isDownloaded
    }
}

public enum LocalUploadSource {
    /// Darwin `SF_DATALESS`.
    public static let datalessFlag: UInt32 = 0x4000_0000

    public static func isPlaceholder(_ snapshot: LocalFileSnapshot) -> Bool {
        if snapshot.flags & datalessFlag != 0 {
            return true
        }
        if snapshot.logicalSize > 0 && snapshot.allocatedSize == 0 {
            return true
        }
        if snapshot.isUbiquitous && !snapshot.isDownloaded && snapshot.logicalSize > 0 {
            return true
        }
        return false
    }

    public static func inspect(_ url: URL) throws -> LocalFileSnapshot {
        var st = stat()
        let path = url.path
        guard stat(path, &st) == 0 else {
            throw MTPClientError.failed("Could not read the source file on this Mac.")
        }
        let values = try? url.resourceValues(forKeys: [
            .fileSizeKey,
            .fileAllocatedSizeKey,
            .isUbiquitousItemKey,
            .ubiquitousItemDownloadingStatusKey
        ])
        let logical = UInt64(st.st_size)
        let reported = values?.fileSize.map(UInt64.init) ?? logical
        let allocatedFromStat = UInt64(st.st_blocks) * 512
        let allocated = values?.fileAllocatedSize.map(UInt64.init) ?? allocatedFromStat
        let ubiquitous = values?.isUbiquitousItem ?? FileManager.default.isUbiquitousItem(at: url)
        let downloaded: Bool
        if let status = values?.ubiquitousItemDownloadingStatus {
            downloaded = status == .current || status == .downloaded
        } else {
            downloaded = !ubiquitous
        }
        return LocalFileSnapshot(
            logicalSize: max(logical, reported),
            allocatedSize: allocated,
            flags: UInt32(st.st_flags),
            isUbiquitous: ubiquitous,
            isDownloaded: downloaded
        )
    }

    /// Materialize a cloud placeholder when possible, then confirm the bytes can be read.
    @discardableResult
    public static func prepareForUpload(_ url: URL) throws -> UInt64 {
        var snapshot = try inspect(url)
        if isPlaceholder(snapshot) {
            try materialize(url)
            snapshot = try inspect(url)
            if isPlaceholder(snapshot) {
                JShareLog.append("placeholder still dataless path=\(url.path) size=\(snapshot.logicalSize) allocated=\(snapshot.allocatedSize) flags=\(snapshot.flags)")
                throw MTPClientError.failed(MTPTransfer.notDownloadedMessage)
            }
        }
        try preflightRead(url, expectedSize: snapshot.logicalSize)
        let after = try inspect(url)
        if isPlaceholder(after) {
            throw MTPClientError.failed(MTPTransfer.notDownloadedMessage)
        }
        return after.logicalSize
    }

    public static func materialize(_ url: URL) throws {
        if FileManager.default.isUbiquitousItem(at: url) {
            try? FileManager.default.startDownloadingUbiquitousItem(at: url)
        }
        let coordinator = NSFileCoordinator()
        var coordinatorError: NSError?
        var readError: Error?
        coordinator.coordinate(readingItemAt: url, options: [], error: &coordinatorError) { readable in
            do {
                let handle = try FileHandle(forReadingFrom: readable)
                defer { try? handle.close() }
                _ = try handle.read(upToCount: 1)
            } catch {
                readError = error
            }
        }
        if coordinatorError != nil || readError != nil {
            throw MTPClientError.failed(MTPTransfer.notDownloadedMessage)
        }
    }

    public static func preflightRead(_ url: URL, expectedSize: UInt64) throws {
        let fd = open(url.path, O_RDONLY)
        if fd < 0 {
            throw MTPClientError.failed("Could not open the source file on this Mac.")
        }
        defer { close(fd) }

        let flags = fcntl(fd, F_GETFL)
        if flags < 0 || (flags & O_ACCMODE) == O_WRONLY {
            throw MTPClientError.failed("The source file was opened without read access.")
        }
        if lseek(fd, 0, SEEK_SET) != 0 {
            throw MTPClientError.failed("Could not read the source file from the beginning.")
        }

        var st = stat()
        if fstat(fd, &st) != 0 {
            throw MTPClientError.failed("Could not read the source file on this Mac.")
        }
        if (UInt32(st.st_flags) & datalessFlag) != 0 {
            throw MTPClientError.failed(MTPTransfer.notDownloadedMessage)
        }

        let size = UInt64(st.st_size)
        if size == 0 {
            if expectedSize > 0 {
                throw MTPClientError.failed(MTPTransfer.notDownloadedMessage)
            }
            return
        }

        var byte: UInt8 = 0
        let first = read(fd, &byte, 1)
        if first <= 0 {
            throw MTPClientError.failed(MTPTransfer.notDownloadedMessage)
        }
        if size > 1 {
            if lseek(fd, off_t(size - 1), SEEK_SET) < 0 {
                throw MTPClientError.failed(MTPTransfer.notDownloadedMessage)
            }
            let last = read(fd, &byte, 1)
            if last <= 0 {
                throw MTPClientError.failed(MTPTransfer.notDownloadedMessage)
            }
        }
        if lseek(fd, 0, SEEK_SET) != 0 {
            throw MTPClientError.failed("Could not read the source file from the beginning.")
        }
    }
}

public enum JShareLog {
    public static var directoryURL: URL {
        FileManager.default.homeDirectoryForCurrentUser
            .appendingPathComponent("Library/Logs/JShare", isDirectory: true)
    }

    public static var fileURL: URL {
        directoryURL.appendingPathComponent("jshare.log")
    }

    public static func append(_ message: String) {
        let fm = FileManager.default
        try? fm.createDirectory(at: directoryURL, withIntermediateDirectories: true)
        let stamp = ISO8601DateFormatter().string(from: Date())
        let line = "\(stamp) \(message)\n"
        guard let data = line.data(using: .utf8) else { return }
        if !fm.fileExists(atPath: fileURL.path) {
            fm.createFile(atPath: fileURL.path, contents: data)
            return
        }
        guard let handle = try? FileHandle(forWritingTo: fileURL) else { return }
        defer { try? handle.close() }
        _ = try? handle.seekToEnd()
        try? handle.write(contentsOf: data)
    }

    public static func contents() -> String {
        (try? String(contentsOf: fileURL, encoding: .utf8)) ?? ""
    }
}
