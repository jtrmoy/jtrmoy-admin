import XCTest
@testable import JShareCore

final class TransferEngineTests: XCTestCase {
    func testUploadAndDownloadFolderTree() throws {
        let client = MockMTPClient.samplePhone()
        try client.open(device: client.rawDevices[0])

        let root = FileManager.default.temporaryDirectory.appendingPathComponent("jshare-tree-\(UUID().uuidString)", isDirectory: true)
        let nested = root.appendingPathComponent("Album", isDirectory: true)
        try FileManager.default.createDirectory(at: nested, withIntermediateDirectories: true)
        try Data("nested".utf8).write(to: nested.appendingPathComponent("shot.txt"))
        defer { try? FileManager.default.removeItem(at: root) }

        let cancel = TransferCancelFlag()
        try TransferEngine.uploadItems(
            urls: [root],
            toParent: mtpRootParentID,
            storageID: 0x00010001,
            client: client,
            cancel: cancel
        ) { _ in }

        let rootItems = try client.list(storageID: 0x00010001, parentID: mtpRootParentID)
        guard let album = rootItems.first(where: { $0.name == root.lastPathComponent }) else {
            return XCTFail("Uploaded folder missing")
        }
        let children = try client.list(storageID: 0x00010001, parentID: album.objectID!)
        XCTAssertEqual(children.map(\.name), ["Album"])

        let dest = FileManager.default.temporaryDirectory.appendingPathComponent("jshare-dl-\(UUID().uuidString)", isDirectory: true)
        try FileManager.default.createDirectory(at: dest, withIntermediateDirectories: true)
        defer { try? FileManager.default.removeItem(at: dest) }

        try TransferEngine.downloadItems(items: [album], to: dest, client: client, cancel: cancel) { _ in }
        let copied = dest.appendingPathComponent(root.lastPathComponent).appendingPathComponent("Album").appendingPathComponent("shot.txt")
        XCTAssertEqual(try String(contentsOf: copied), "nested")
    }

    func testCancelFlagStopsUpload() throws {
        let client = MockMTPClient.samplePhone()
        try client.open(device: client.rawDevices[0])
        let file = FileManager.default.temporaryDirectory.appendingPathComponent("jshare-cancel-up-\(UUID().uuidString).txt")
        try Data("x".utf8).write(to: file)
        defer { try? FileManager.default.removeItem(at: file) }

        let cancel = TransferCancelFlag()
        cancel.cancel()
        XCTAssertThrowsError(
            try TransferEngine.uploadItems(
                urls: [file],
                toParent: mtpRootParentID,
                storageID: 0x00010001,
                client: client,
                cancel: cancel
            ) { _ in }
        ) { error in
            XCTAssertEqual(error as? MTPClientError, .cancelled)
        }
    }
}
