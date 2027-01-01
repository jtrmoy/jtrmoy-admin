import XCTest
@testable import JShareCore

final class DeviceStatusTests: XCTestCase {
    func testNoDevice() {
        let state = DeviceStatusResolver.resolve(
            usbDevices: [],
            mtpDevices: [],
            detectError: nil,
            openError: nil,
            openedName: nil,
            storageCount: 0
        )
        XCTAssertEqual(state, .noDevice)
        XCTAssertEqual(DeviceStatusResolver.bannerText(for: state), "No device connected")
    }

    func testChargingOnlyAsksForFileTransfer() {
        let usb = USBDeviceSnapshot(
            vendorID: 0x2a70,
            productID: 0x2771,
            bus: 1,
            deviceNumber: 2,
            manufacturer: "OnePlus",
            product: "SM8150_Plus",
            hasMTPInterface: false,
            looksLikeAndroid: true
        )
        let state = DeviceStatusResolver.resolve(
            usbDevices: [usb],
            mtpDevices: [],
            detectError: nil,
            openError: nil,
            openedName: nil,
            storageCount: 0
        )
        guard case .androidNeedsFileTransfer = state else {
            return XCTFail("Expected charging-only guidance, got \(state)")
        }
        XCTAssertTrue(DeviceStatusResolver.bannerText(for: state).contains("File transfer"))
    }

    func testBusyWhenAnotherAppHoldsDevice() {
        let state = DeviceStatusResolver.resolve(
            usbDevices: [],
            mtpDevices: [],
            detectError: nil,
            openError: .busy,
            openedName: nil,
            storageCount: 0
        )
        guard case .deviceBusy(let message) = state else {
            return XCTFail("Expected busy state")
        }
        XCTAssertTrue(message.contains("OpenMTP") || message.contains("MacDroid") || message.contains("Android File Transfer"))
    }

    func testLockedPhoneWhenStorageMissing() {
        let state = DeviceStatusResolver.resolve(
            usbDevices: [],
            mtpDevices: [],
            detectError: nil,
            openError: nil,
            openedName: "OnePlus 7 Pro",
            storageCount: 0
        )
        XCTAssertEqual(state, .phoneLockedOrNoStorage("OnePlus 7 Pro"))
        XCTAssertTrue(DeviceStatusResolver.bannerText(for: state).contains("Unlock"))
    }

    func testConnectedWhenStoragePresent() {
        let state = DeviceStatusResolver.resolve(
            usbDevices: [],
            mtpDevices: [],
            detectError: nil,
            openError: nil,
            openedName: "OnePlus 7 Pro",
            storageCount: 2
        )
        XCTAssertEqual(state, .connected(name: "OnePlus 7 Pro"))
    }
}
