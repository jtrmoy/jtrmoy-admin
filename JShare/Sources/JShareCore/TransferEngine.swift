import Foundation

public final class TransferCancelFlag: @unchecked Sendable {
    private let lock = NSLock()
    private var value = false

    public init() {}

    public var isCancelled: Bool {
        lock.lock()
        defer { lock.unlock() }
        return value
    }

    public func cancel() {
        lock.lock()
        value = true
        lock.unlock()
    }

    public func reset() {
        lock.lock()
        value = false
        lock.unlock()
    }
}

public enum TransferEngine {
    public static func uploadItems(
        urls: [URL],
        toParent parentID: UInt32,
        storageID: UInt32,
        client: MTPClient,
        cancel: TransferCancelFlag,
        progress: @escaping (TransferProgress) -> Void
    ) throws {
        var jobs = try flattenLocal(urls)
        try preflightLocalFiles(&jobs, progress: progress)
        try checkFreeSpace(jobs: jobs, storageID: storageID, client: client)
        let total = jobs.reduce(UInt64(0)) { $0 + $1.size }
        var completed: UInt64 = 0
        var folderIDs: [String: UInt32] = ["": parentID]
        var namesByParent: [UInt32: Set<String>] = [:]

        for (index, job) in jobs.enumerated() {
            if cancel.isCancelled { throw MTPClientError.cancelled }
            let parentKey = (job.relativePath as NSString).deletingLastPathComponent
            let parent = folderIDs[parentKey == "." ? "" : parentKey] ?? parentID
            var existing = try existingNames(parent: parent, storageID: storageID, client: client, cache: &namesByParent)
            let destinationName = FileListing.uniqueName(job.name, existing: existing)
            existing.insert(destinationName)
            namesByParent[parent] = existing
            if job.isDirectory {
                progress(TransferProgress(fileName: destinationName, completedBytes: completed, totalBytes: max(total, 1), fileIndex: index + 1, fileCount: jobs.count, isUpload: true))
                let newID = try client.createFolder(name: destinationName, parentID: parent, storageID: storageID)
                folderIDs[job.relativePath] = newID
            } else {
                do {
                    try client.upload(from: job.url, name: destinationName, parentID: parent, storageID: storageID) { sent, fileTotal in
                        let current = completed + sent
                        progress(TransferProgress(fileName: destinationName, completedBytes: current, totalBytes: max(total, fileTotal), fileIndex: index + 1, fileCount: jobs.count, isUpload: true))
                        return !cancel.isCancelled
                    }
                } catch {
                    JShareLog.append("upload failed name=\(destinationName) parent=\(parent) storage=\(storageID) size=\(job.size) error=\(error.localizedDescription)")
                    throw error
                }
                completed += job.size
            }
        }
    }

    private static func preflightLocalFiles(
        _ jobs: inout [LocalJob],
        progress: @escaping (TransferProgress) -> Void
    ) throws {
        for index in jobs.indices where !jobs[index].isDirectory {
            progress(TransferProgress(fileName: jobs[index].name, completedBytes: 0, totalBytes: 1, fileIndex: index + 1, fileCount: jobs.count, isUpload: true))
            do {
                jobs[index].size = try LocalUploadSource.prepareForUpload(jobs[index].url)
            } catch {
                JShareLog.append("preflight failed name=\(jobs[index].name) path=\(jobs[index].url.path) error=\(error.localizedDescription)")
                throw error
            }
        }
    }

    private static func checkFreeSpace(jobs: [LocalJob], storageID: UInt32, client: MTPClient) throws {
        let needed = jobs.reduce(UInt64(0)) { $0 + $1.size }
        guard needed > 0 else { return }
        let storages = try client.storages()
        guard let storage = storages.first(where: { $0.id == storageID }) else { return }
        if storage.maxCapacity == 0 && storage.freeBytes == 0 {
            return
        }
        if needed > storage.freeBytes {
            let message = "The phone does not have enough free space for this copy. \(ByteFormat.string(for: needed)) needed, \(ByteFormat.string(for: storage.freeBytes)) free."
            JShareLog.append("storage full storage=\(storageID) needed=\(needed) free=\(storage.freeBytes)")
            throw MTPClientError.failed(message)
        }
    }

    private static func existingNames(
        parent: UInt32,
        storageID: UInt32,
        client: MTPClient,
        cache: inout [UInt32: Set<String>]
    ) throws -> Set<String> {
        if let cached = cache[parent] { return cached }
        let listingParent = parent == 0 ? mtpRootParentID : parent
        let items = try client.list(storageID: storageID, parentID: listingParent)
        let names = Set(items.map(\.name))
        cache[parent] = names
        return names
    }

    public static func downloadItems(
        items: [FileItem],
        to directory: URL,
        client: MTPClient,
        cancel: TransferCancelFlag,
        progress: @escaping (TransferProgress) -> Void
    ) throws {
        var jobs: [DownloadJob] = []
        for item in items {
            try collectDownloads(item: item, relative: item.name, client: client, into: &jobs)
        }
        let total = jobs.reduce(UInt64(0)) { $0 + ($1.item.isDirectory ? 0 : $1.item.size) }
        var completed: UInt64 = 0

        for (index, job) in jobs.enumerated() {
            if cancel.isCancelled { throw MTPClientError.cancelled }
            let dest = directory.appendingPathComponent(job.relativePath)
            if job.item.isDirectory {
                try FileManager.default.createDirectory(at: dest, withIntermediateDirectories: true)
                progress(TransferProgress(fileName: job.item.name, completedBytes: completed, totalBytes: max(total, 1), fileIndex: index + 1, fileCount: jobs.count, isUpload: false))
            } else {
                try FileManager.default.createDirectory(at: dest.deletingLastPathComponent(), withIntermediateDirectories: true)
                try client.download(objectID: job.item.objectID ?? 0, to: dest) { received, fileTotal in
                    progress(TransferProgress(fileName: job.item.name, completedBytes: completed + received, totalBytes: max(total, fileTotal), fileIndex: index + 1, fileCount: jobs.count, isUpload: false))
                    return !cancel.isCancelled
                }
                completed += job.item.size
            }
        }
    }

    private struct LocalJob {
        var url: URL
        var name: String
        var relativePath: String
        var isDirectory: Bool
        var size: UInt64
    }

    private struct DownloadJob {
        var item: FileItem
        var relativePath: String
    }

    private static func flattenLocal(_ urls: [URL]) throws -> [LocalJob] {
        var jobs: [LocalJob] = []
        for url in urls {
            try appendLocal(url: url, relative: url.lastPathComponent, into: &jobs)
        }
        return jobs
    }

    private static func appendLocal(url: URL, relative: String, into jobs: inout [LocalJob]) throws {
        var isDir: ObjCBool = false
        FileManager.default.fileExists(atPath: url.path, isDirectory: &isDir)
        if isDir.boolValue {
            let folderName = MTPTransfer.sanitizeAndroidFileName(url.lastPathComponent)
            jobs.append(LocalJob(url: url, name: folderName, relativePath: relative, isDirectory: true, size: 0))
            let children = try FileManager.default.contentsOfDirectory(at: url, includingPropertiesForKeys: [.isDirectoryKey, .fileSizeKey], options: [])
            for child in children.sorted(by: { $0.lastPathComponent.localizedStandardCompare($1.lastPathComponent) == .orderedAscending }) {
                try appendLocal(url: child, relative: relative + "/" + child.lastPathComponent, into: &jobs)
            }
        } else {
            let snapshot = try? LocalUploadSource.inspect(url)
            let size = snapshot?.logicalSize ?? 0
            let fileName = MTPTransfer.sanitizeAndroidFileName(url.lastPathComponent)
            jobs.append(LocalJob(url: url, name: fileName, relativePath: relative, isDirectory: false, size: size))
        }
    }

    private static func collectDownloads(
        item: FileItem,
        relative: String,
        client: MTPClient,
        into jobs: inout [DownloadJob]
    ) throws {
        jobs.append(DownloadJob(item: item, relativePath: relative))
        guard item.isDirectory, let objectID = item.objectID, let storageID = item.storageID else { return }
        let children = try client.list(storageID: storageID, parentID: objectID)
        for child in children {
            try collectDownloads(item: child, relative: relative + "/" + child.name, client: client, into: &jobs)
        }
    }
}
