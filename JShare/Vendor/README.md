# Vendored MTP libraries

JShare ships the official source tarballs so the app can be built without Homebrew:

- `libusb-1.0.30.tar.bz2` — libusb, LGPL-2.1
- `libmtp-1.1.23.tar.gz` — libmtp, LGPL-2.1

`./build.sh` compiles both as static libraries for Apple Silicon and links them into `JShare.app`. The finished app does not need Homebrew, libmtp, or libusb installed on the Mac.

See `THIRD_PARTY_NOTICES` for license and relinking details. The LGPL-2.1 texts are `COPYING.libmtp` and `COPYING.libusb`.
