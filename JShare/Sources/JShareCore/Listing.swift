import Foundation

public enum FileListing {
    public static func isHiddenName(_ name: String) -> Bool {
        name.hasPrefix(".") && name != "." && name != ".."
    }

    public static func visible(_ items: [FileItem], showHidden: Bool) -> [FileItem] {
        if showHidden { return items }
        return items.filter { !$0.isHidden }
    }

    public static func sorted(
        _ items: [FileItem],
        column: SortColumn,
        direction: SortDirection
    ) -> [FileItem] {
        items.sorted { lhs, rhs in
            if lhs.isDirectory != rhs.isDirectory {
                return lhs.isDirectory && !rhs.isDirectory
            }
            let ascending: Bool
            switch column {
            case .name:
                let order = lhs.name.localizedStandardCompare(rhs.name)
                if order == .orderedSame {
                    ascending = lhs.id < rhs.id
                } else {
                    ascending = order == .orderedAscending
                }
            case .size:
                if lhs.size == rhs.size {
                    ascending = lhs.name.localizedStandardCompare(rhs.name) == .orderedAscending
                } else {
                    ascending = lhs.size < rhs.size
                }
            case .date:
                let left = lhs.modified ?? .distantPast
                let right = rhs.modified ?? .distantPast
                if left == right {
                    ascending = lhs.name.localizedStandardCompare(rhs.name) == .orderedAscending
                } else {
                    ascending = left < right
                }
            }
            return direction == .ascending ? ascending : !ascending
        }
    }

    public static func prepared(
        _ items: [FileItem],
        showHidden: Bool,
        column: SortColumn,
        direction: SortDirection
    ) -> [FileItem] {
        sorted(visible(items, showHidden: showHidden), column: column, direction: direction)
    }

    public static func breadcrumbs(forMac url: URL) -> [PathCrumb] {
        let standardized = url.standardizedFileURL
        let root = URL(fileURLWithPath: "/", isDirectory: true)
        var crumbs = [PathCrumb(id: "/", title: "Macintosh", localURL: root)]
        let homePath = FileManager.default.homeDirectoryForCurrentUser.standardizedFileURL.path
        var current = root
        for component in standardized.pathComponents where component != "/" {
            current.appendPathComponent(component)
            let title = current.standardizedFileURL.path == homePath ? "Home" : component
            crumbs.append(PathCrumb(id: current.path, title: title, localURL: current))
        }
        return crumbs
    }

    public static func breadcrumbs(
        storageName: String,
        folders: [(id: UInt32, name: String)]
    ) -> [PathCrumb] {
        var crumbs = [PathCrumb(id: "root", title: storageName, objectID: mtpRootParentID)]
        for folder in folders {
            crumbs.append(PathCrumb(id: "mtp-\(folder.id)", title: folder.name, objectID: folder.id))
        }
        return crumbs
    }

    public static func sanitizeFileName(_ name: String) -> String {
        MTPTransfer.sanitizeAndroidFileName(name)
    }

    public static func uniqueName(_ desired: String, existing: Set<String>) -> String {
        if !existing.contains(desired) { return desired }
        let ns = desired as NSString
        let ext = ns.pathExtension
        let base = ext.isEmpty ? desired : ns.deletingPathExtension
        var index = 2
        while true {
            let candidate: String
            if ext.isEmpty {
                candidate = "\(base) \(index)"
            } else {
                candidate = "\(base) \(index).\(ext)"
            }
            if !existing.contains(candidate) { return candidate }
            index += 1
        }
    }
}

public enum ByteFormat {
    public static func string(for bytes: UInt64) -> String {
        let formatter = ByteCountFormatter()
        formatter.allowedUnits = [.useBytes, .useKB, .useMB, .useGB, .useTB]
        formatter.countStyle = .file
        formatter.includesUnit = true
        formatter.isAdaptive = true
        return formatter.string(fromByteCount: Int64(clamping: bytes))
    }

    public static func dateString(_ date: Date?) -> String {
        guard let date else { return "—" }
        let formatter = DateFormatter()
        formatter.dateStyle = .medium
        formatter.timeStyle = .short
        return formatter.string(from: date)
    }
}

public enum LocalFileStore {
    public static func list(directory: URL, showHidden: Bool) throws -> [FileItem] {
        let keys: [URLResourceKey] = [
            .isDirectoryKey,
            .isHiddenKey,
            .fileSizeKey,
            .contentModificationDateKey,
            .nameKey,
            .isSymbolicLinkKey
        ]
        let urls = try FileManager.default.contentsOfDirectory(
            at: directory,
            includingPropertiesForKeys: keys,
            options: showHidden ? [] : [.skipsHiddenFiles]
        )
        return try urls.map { url in
            let values = try url.resourceValues(forKeys: Set(keys))
            let name = values.name ?? url.lastPathComponent
            let isDir = values.isDirectory ?? false
            let hidden = (values.isHidden ?? false) || FileListing.isHiddenName(name)
            return FileItem(
                id: url.path,
                name: name,
                isDirectory: isDir,
                size: UInt64(values.fileSize ?? 0),
                modified: values.contentModificationDate,
                isHidden: hidden,
                localURL: url
            )
        }
    }

    public static func createFolder(in directory: URL, name: String) throws -> URL {
        let sanitized = FileListing.sanitizeFileName(name)
        let dest = directory.appendingPathComponent(sanitized, isDirectory: true)
        try FileManager.default.createDirectory(at: dest, withIntermediateDirectories: false)
        return dest
    }

    public static func rename(item: URL, to newName: String) throws -> URL {
        let sanitized = FileListing.sanitizeFileName(newName)
        let dest = item.deletingLastPathComponent().appendingPathComponent(sanitized)
        try FileManager.default.moveItem(at: item, to: dest)
        return dest
    }

    public static func delete(item: URL) throws {
        try FileManager.default.removeItem(at: item)
    }

    public static func copyLocal(from source: URL, toDirectory directory: URL) throws -> URL {
        let existing = Set((try? FileManager.default.contentsOfDirectory(atPath: directory.path)) ?? [])
        let name = FileListing.uniqueName(source.lastPathComponent, existing: existing)
        let dest = directory.appendingPathComponent(name)
        try FileManager.default.copyItem(at: source, to: dest)
        return dest
    }
}
