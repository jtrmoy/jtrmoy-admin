import XCTest
@testable import JShareCore

final class ListingTests: XCTestCase {
    func testHiddenNames() {
        XCTAssertTrue(FileListing.isHiddenName(".thumbnails"))
        XCTAssertTrue(FileListing.isHiddenName(".nomedia"))
        XCTAssertFalse(FileListing.isHiddenName("DCIM"))
        XCTAssertFalse(FileListing.isHiddenName("."))
        XCTAssertFalse(FileListing.isHiddenName(".."))
    }

    func testVisibleFilterHidesDotFiles() {
        let items = [
            FileItem(id: "1", name: "DCIM", isDirectory: true, size: 0, modified: nil, isHidden: false),
            FileItem(id: "2", name: ".thumbnails", isDirectory: true, size: 0, modified: nil, isHidden: true),
            FileItem(id: "3", name: "photo.jpg", isDirectory: false, size: 10, modified: nil, isHidden: false)
        ]
        XCTAssertEqual(FileListing.visible(items, showHidden: false).map(\.name), ["DCIM", "photo.jpg"])
        XCTAssertEqual(FileListing.visible(items, showHidden: true).count, 3)
    }

    func testSortKeepsFoldersFirstThenName() {
        let items = [
            FileItem(id: "a", name: "zeta.txt", isDirectory: false, size: 1, modified: Date(timeIntervalSince1970: 10), isHidden: false),
            FileItem(id: "b", name: "Alpha", isDirectory: true, size: 0, modified: Date(timeIntervalSince1970: 30), isHidden: false),
            FileItem(id: "c", name: "beta.txt", isDirectory: false, size: 50, modified: Date(timeIntervalSince1970: 20), isHidden: false)
        ]
        let sorted = FileListing.sorted(items, column: .name, direction: .ascending)
        XCTAssertEqual(sorted.map(\.name), ["Alpha", "beta.txt", "zeta.txt"])
    }

    func testSortBySizeDescending() {
        let items = [
            FileItem(id: "a", name: "small.txt", isDirectory: false, size: 10, modified: nil, isHidden: false),
            FileItem(id: "b", name: "huge.mkv", isDirectory: false, size: 5_000_000_000, modified: nil, isHidden: false),
            FileItem(id: "c", name: "Folder", isDirectory: true, size: 0, modified: nil, isHidden: false)
        ]
        let sorted = FileListing.sorted(items, column: .size, direction: .descending)
        XCTAssertEqual(sorted.map(\.name), ["Folder", "huge.mkv", "small.txt"])
    }

    func testMacBreadcrumbsIncludeHome() {
        let home = FileManager.default.homeDirectoryForCurrentUser
        let crumbs = FileListing.breadcrumbs(forMac: home)
        XCTAssertEqual(crumbs.first?.title, "Macintosh")
        XCTAssertEqual(crumbs.last?.localURL?.standardizedFileURL, home.standardizedFileURL)
        XCTAssertTrue(crumbs.contains(where: { $0.title == "Home" }))
    }

    func testPhoneBreadcrumbs() {
        let crumbs = FileListing.breadcrumbs(storageName: "Internal storage", folders: [(10, "DCIM"), (20, "Camera")])
        XCTAssertEqual(crumbs.map(\.title), ["Internal storage", "DCIM", "Camera"])
        XCTAssertEqual(crumbs.first?.objectID, mtpRootParentID)
        XCTAssertEqual(crumbs.last?.objectID, 20)
    }

    func testSanitizeAndUniqueNames() {
        XCTAssertEqual(FileListing.sanitizeFileName("  a/b:c  "), "a-b-c")
        XCTAssertEqual(FileListing.uniqueName("photo.jpg", existing: ["photo.jpg"]), "photo 2.jpg")
        XCTAssertEqual(FileListing.uniqueName("DCIM", existing: ["DCIM", "DCIM 2"]), "DCIM 3")
    }
}
