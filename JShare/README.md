# JShare

JShare is a native macOS app for browsing and transferring files between a Mac and an Android phone over USB using MTP. It is a dual-pane file manager: Mac files on the left, phone storage on the right.

![JShare dual-pane window](docs/screenshot.png)

- App name: **JShare**
- Bundle identifier: `com.jyotirmoy.jshare`
- Version: 0.1.1
- Minimum system: macOS 13, Apple Silicon
- MTP backend: libmtp 1.1.23 + libusb 1.0.30, statically linked into the app

## Install

Download `JShare.dmg` from the [JShare 0.1.1 release](https://github.com/jtrmoy/jtrmoy-admin/releases/tag/jshare-v0.1.1), open the disk image, and drag **JShare** to Applications.

This build is ad-hoc signed and is not notarized. If macOS Gatekeeper blocks the first launch:

1. Right-click `JShare.app`
2. Choose **Open**
3. Confirm **Open** in the dialog

Homebrew is not required to run the app.

## Why libmtp

JShare uses libmtp rather than a from-scratch MTP stack. libmtp already handles device quirks, UTF-16 filenames, folder listings, and files larger than 4 GB. The library is not thread-safe, so every MTP and USB call runs on one serial background queue.

The backend is wrapped in a small C API (`Sources/CLibMTP`) and a Swift client. Unit tests talk to a mocked MTP layer, so listing, sorting, breadcrumbs, copy, rename, delete, and device-status messages can be verified without a phone.

## Requirements

To build from source:

- macOS 13 or later on Apple Silicon
- Xcode or the Xcode Command Line Tools (`clang`, `swiftc`, `xcrun`)
- `pkg-config` and `make`

## Build

From the repository root:

```bash
./build.sh
```

That single command:

1. Builds static libusb and libmtp into `.build/vendor`
2. Runs the unit tests
3. Compiles `JShare.app`
4. Ad-hoc signs the app
5. Writes `dist/JShare.app` and `dist/JShare.dmg`

Run the built app with:

```bash
open dist/JShare.app
```

## Connect a phone

1. Quit OpenMTP, MacDroid, Android File Transfer, and any other MTP app. Only one program can claim the phone's MTP interface.
2. Connect the phone with a USB data cable.
3. Unlock the phone.
4. When Android asks how to use USB, choose **File transfer** (MTP). Charging-only mode will not expose files.
5. JShare should show the phone on the right pane. Use the storage picker for Internal storage or SD card.

A OnePlus 7 Pro appears as USB vendor `0x2a70`, product `0x2771`, product string `SM8150_Plus-MTP` when it is in File transfer mode.

## Using JShare

- Double-click a folder to open it. Use the breadcrumbs to jump back.
- Click column headers to sort by name, size, or date. Folders stay above files.
- Toggle **Hidden files** to show names that start with `.`.
- Select items and use **To Phone** / **To Mac**, or drag files between the panes. Finder drops onto the phone pane also upload.
- **New Folder**, **Rename**, and **Delete** apply to the pane you last clicked. Delete asks for confirmation.
- Transfers show a progress bar and a **Cancel** button. Files larger than 4 GB are supported.

## Troubleshooting

**No device connected**  
Check the cable, try another USB port, and confirm the phone is unlocked and in File transfer mode.

**Phone is connected for charging only**  
Unlock the phone, tap the USB notification, and choose **File transfer**. Then click Refresh.

**Another app is holding the device**  
Quit OpenMTP, MacDroid, Android File Transfer, Image Capture, and similar tools. Only one MTP client can own the interface.

**Phone opened but no storage is available**  
Unlock the phone. Some devices hide storage until the lock screen is dismissed and File transfer is selected.

**Gatekeeper says the app cannot be opened**  
Right-click the app and choose **Open**. This build is ad-hoc signed and is not notarized.

**macOS asks to allow access to Documents, Desktop, or Downloads**  
Click **Allow**. JShare needs that permission to browse those folders on the Mac.

**This file isn't downloaded to your Mac**  
The item is a cloud or File Provider placeholder, so the phone never receives the real bytes. Download the file in Finder, then copy it again.

**The phone reports that it is full, or a name is rejected**  
JShare checks free space before sending, shortens names Android storage rejects, and renames a file when that name is already in the folder.

**Build fails looking for pkg-config**  
Install the Xcode Command Line Tools. If `pkg-config` is still missing: `brew install pkg-config`.

Failed transfers are logged to `~/Library/Logs/JShare/jshare.log`. Use **Device > Copy debug log** to copy that file.

## Tests

```bash
swift test
```

The tests cover path and listing logic, hidden-file filtering, sorting, breadcrumbs, mocked MTP browse/copy/rename/delete, large-file sizes, transfer cancel, and the no-device / charging-only / busy / locked status messages.

Hardware was not available in the environment that produced the first build, so real USB/MTP transfers with a phone were not exercised there.

## License

JShare application code is available under the MIT License. See [LICENSE](LICENSE).

The app bundles libmtp and libusb, which remain under the GNU Lesser General Public License, version 2.1. See [THIRD_PARTY_NOTICES](THIRD_PARTY_NOTICES) and the license texts in `Vendor/`.
