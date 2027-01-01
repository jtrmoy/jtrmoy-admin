import XCTest
@testable import JShareCore

final class UploadSupportTests: XCTestCase {
    func testSanitizeAndroidFileNames() {
        XCTAssertEqual(FileListing.sanitizeFileName("  a/b:c  "), "a-b-c")
        XCTAssertEqual(MTPTransfer.sanitizeAndroidFileName("photo:1?.jpg"), "photo-1-.jpg")
        XCTAssertEqual(MTPTransfer.sanitizeAndroidFileName("a*b\"c<d>e|f"), "a-b-c-d-e-f")
        XCTAssertEqual(MTPTransfer.sanitizeAndroidFileName("notes. "), "notes")
        XCTAssertEqual(MTPTransfer.sanitizeAndroidFileName("..."), "untitled")
        XCTAssertEqual(MTPTransfer.sanitizeAndroidFileName("   "), "untitled")

        let longBase = String(repeating: "a", count: 300)
        let truncated = MTPTransfer.sanitizeAndroidFileName(longBase + ".iso")
        XCTAssertLessThanOrEqual(truncated.utf8.count, 255)
        XCTAssertTrue(truncated.hasSuffix(".iso"))
    }

    func testParentIDForSendUsesRootZero() {
        XCTAssertEqual(MTPTransfer.parentIDForSend(0xffff_ffff), 0)
        XCTAssertEqual(MTPTransfer.parentIDForSend(0), 0)
        XCTAssertEqual(MTPTransfer.parentIDForSend(42), 42)
        XCTAssertEqual(mtpRootParentID, 0xffff_ffff)
    }

    func testObjectCompressedSizeUses32BitSentinelAbove4GB() {
        XCTAssertEqual(MTPTransfer.objectCompressedSize(for: 0), 0)
        XCTAssertEqual(MTPTransfer.objectCompressedSize(for: 4_294_967_295), 4_294_967_295)
        XCTAssertEqual(MTPTransfer.objectCompressedSize(for: 4_294_967_296), 0xffff_ffff)
        let isoSize: UInt64 = 7_939_870_720 // about 7.39 GB
        XCTAssertEqual(MTPTransfer.objectCompressedSize(for: isoSize), 0xffff_ffff)
        XCTAssertGreaterThan(isoSize, 0xffff_ffff)
    }

    func testPlaceholderDetection() {
        let dataless = LocalFileSnapshot(logicalSize: 7_939_870_720, allocatedSize: 0, flags: LocalUploadSource.datalessFlag, isUbiquitous: false, isDownloaded: true)
        XCTAssertTrue(LocalUploadSource.isPlaceholder(dataless))

        let cloud = LocalFileSnapshot(logicalSize: 7_939_870_720, allocatedSize: 0, flags: 0, isUbiquitous: true, isDownloaded: false)
        XCTAssertTrue(LocalUploadSource.isPlaceholder(cloud))

        let local = LocalFileSnapshot(logicalSize: 128, allocatedSize: 4096, flags: 0, isUbiquitous: false, isDownloaded: true)
        XCTAssertFalse(LocalUploadSource.isPlaceholder(local))

        let empty = LocalFileSnapshot(logicalSize: 0, allocatedSize: 0, flags: 0, isUbiquitous: false, isDownloaded: true)
        XCTAssertFalse(LocalUploadSource.isPlaceholder(empty))
    }

    func testPrepareLocalFileReadsFromStart() throws {
        let url = FileManager.default.temporaryDirectory.appendingPathComponent("jshare-preflight-\(UUID().uuidString).txt")
        try Data("abcdef".utf8).write(to: url)
        defer { try? FileManager.default.removeItem(at: url) }

        let snapshot = try LocalUploadSource.inspect(url)
        XCTAssertFalse(LocalUploadSource.isPlaceholder(snapshot))
        XCTAssertEqual(try LocalUploadSource.prepareForUpload(url), 6)
    }

    func testUploadAutoRenamesDuplicateAndRejectsFullStorage() throws {
        let client = MockMTPClient.samplePhone()
        try client.open(device: client.rawDevices[0])
        let file = FileManager.default.temporaryDirectory.appendingPathComponent("jshare-dup-\(UUID().uuidString).txt")
        try Data("copy".utf8).write(to: file)
        defer { try? FileManager.default.removeItem(at: file) }

        let cancel = TransferCancelFlag()
        try TransferEngine.uploadItems(urls: [file], toParent: mtpRootParentID, storageID: 0x00010001, client: client, cancel: cancel) { _ in }
        try TransferEngine.uploadItems(urls: [file], toParent: mtpRootParentID, storageID: 0x00010001, client: client, cancel: cancel) { _ in }

        let names = try client.list(storageID: 0x00010001, parentID: mtpRootParentID).map(\.name)
        XCTAssertTrue(names.contains(file.lastPathComponent))
        XCTAssertTrue(names.contains(where: { $0.hasPrefix(file.deletingPathExtension().lastPathComponent) && $0 != file.lastPathComponent }))

        client.storageList[0].freeBytes = 1
        XCTAssertThrowsError(
            try TransferEngine.uploadItems(urls: [file], toParent: mtpRootParentID, storageID: 0x00010001, client: client, cancel: cancel) { _ in }
        ) { error in
            XCTAssertTrue(error.localizedDescription.contains("free space"))
        }
    }
}
