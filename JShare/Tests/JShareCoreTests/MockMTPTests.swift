import XCTest
@testable import JShareCore

final class MockMTPTests: XCTestCase {
    func testListsRootAndHidesDotFolders() throws {
        let client = MockMTPClient.samplePhone()
        try client.open(device: client.rawDevices[0])
        let items = try client.list(storageID: 0x00010001, parentID: mtpRootParentID)
        let visible = FileListing.prepared(items, showHidden: false, column: .name, direction: .ascending)
        XCTAssertEqual(visible.map(\.name), ["DCIM", "Download", "readme.txt"])
        XCTAssertTrue(items.contains(where: { $0.name == ".thumbnails" }))
    }

    func testStoragePickerSeparatesInternalAndSD() throws {
        let client = MockMTPClient.samplePhone()
        try client.open(device: client.rawDevices[0])
        let storages = try client.storages()
        XCTAssertEqual(storages.map(\.displayName), ["Internal storage", "SD card"])
        let sd = try client.list(storageID: 0x00020001, parentID: mtpRootParentID)
        XCTAssertEqual(sd.map(\.name), ["notes.txt"])
    }

    func testBrowseFolderRenameDeleteAndLargeFileSize() throws {
        let client = MockMTPClient.samplePhone()
        try client.open(device: client.rawDevices[0])
        let dcim = try client.list(storageID: 0x00010001, parentID: 10)
        XCTAssertEqual(dcim.map(\.name), ["IMG_0001.jpg"])

        try client.rename(objectID: 13, to: "notes.txt")
        let renamed = try client.list(storageID: 0x00010001, parentID: mtpRootParentID)
        XCTAssertTrue(renamed.contains(where: { $0.name == "notes.txt" }))

        let download = try client.list(storageID: 0x00010001, parentID: 11)
        XCTAssertEqual(download.first?.size, 5_000_000_000)

        try client.delete(objectID: 10)
        let after = try client.list(storageID: 0x00010001, parentID: mtpRootParentID)
        XCTAssertFalse(after.contains(where: { $0.name == "DCIM" }))
        XCTAssertTrue(try client.list(storageID: 0x00010001, parentID: 10).isEmpty)
        XCTAssertNil(client.nodes[20])
    }

    func testCreateFolderAndUploadDownloadRoundTrip() throws {
        let client = MockMTPClient.samplePhone()
        try client.open(device: client.rawDevices[0])
        let folderID = try client.createFolder(name: "JShare", parentID: mtpRootParentID, storageID: 0x00010001)

        let temp = FileManager.default.temporaryDirectory.appendingPathComponent("jshare-upload-\(UUID().uuidString).txt")
        try Data("from mac".utf8).write(to: temp)
        defer { try? FileManager.default.removeItem(at: temp) }

        try client.upload(from: temp, name: "hello.txt", parentID: folderID, storageID: 0x00010001) { _, _ in true }
        let listed = try client.list(storageID: 0x00010001, parentID: folderID)
        XCTAssertEqual(listed.map(\.name), ["hello.txt"])

        let dest = FileManager.default.temporaryDirectory.appendingPathComponent("jshare-download-\(UUID().uuidString).txt")
        defer { try? FileManager.default.removeItem(at: dest) }
        try client.download(objectID: listed[0].objectID!, to: dest) { _, _ in true }
        XCTAssertEqual(try String(contentsOf: dest), "from mac")
    }

    func testCancelStopsTransfer() throws {
        let client = MockMTPClient.samplePhone()
        try client.open(device: client.rawDevices[0])
        client.cancelled = true
        let dest = FileManager.default.temporaryDirectory.appendingPathComponent("jshare-cancel-\(UUID().uuidString)")
        XCTAssertThrowsError(try client.download(objectID: 13, to: dest) { _, _ in true }) { error in
            XCTAssertEqual(error as? MTPClientError, .cancelled)
        }
    }
}
