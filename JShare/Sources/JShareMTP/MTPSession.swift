import Foundation

/// Serializes every libmtp / libusb call. libmtp is not thread-safe.
final class MTPSession {
    let queue = DispatchQueue(label: "com.jyotirmoy.jshare.mtp")
    let client: MTPClient

    init(client: MTPClient = LibMTPClient()) {
        self.client = client
    }

    func sync<T>(_ work: () throws -> T) rethrows -> T {
        try queue.sync(execute: work)
    }

    func async(_ work: @escaping () -> Void) {
        queue.async(execute: work)
    }
}
