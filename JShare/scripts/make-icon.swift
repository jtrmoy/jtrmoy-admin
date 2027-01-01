import AppKit
import Foundation

let args = CommandLine.arguments
guard args.count >= 3 else {
    fputs("usage: make-icon.swift <source-image> <output-icns>\n", stderr)
    exit(1)
}

let sourceURL = URL(fileURLWithPath: args[1])
let outputURL = URL(fileURLWithPath: args[2])
guard let source = NSImage(contentsOf: sourceURL) else {
    fputs("Could not read \(sourceURL.path)\n", stderr)
    exit(1)
}

func rasterize(_ image: NSImage, size: Int) -> NSBitmapImageRep {
    let rep = NSBitmapImageRep(
        bitmapDataPlanes: nil,
        pixelsWide: size,
        pixelsHigh: size,
        bitsPerSample: 8,
        samplesPerPixel: 4,
        hasAlpha: true,
        isPlanar: false,
        colorSpaceName: .deviceRGB,
        bytesPerRow: size * 4,
        bitsPerPixel: 32
    )!
    NSGraphicsContext.saveGraphicsState()
    NSGraphicsContext.current = NSGraphicsContext(bitmapImageRep: rep)
    NSColor.clear.setFill()
    NSRect(x: 0, y: 0, width: size, height: size).fill()
    image.draw(in: NSRect(x: 0, y: 0, width: size, height: size), from: .zero, operation: .copy, fraction: 1)
    NSGraphicsContext.restoreGraphicsState()
    return knockOutNearWhiteBackground(rep)
}

func knockOutNearWhiteBackground(_ rep: NSBitmapImageRep) -> NSBitmapImageRep {
    let width = rep.pixelsWide
    let height = rep.pixelsHigh
    guard let data = rep.bitmapData else { return rep }
    let stride = rep.bytesPerRow
    func offset(_ x: Int, _ y: Int) -> Int { y * stride + x * 4 }
    func isBackground(_ x: Int, _ y: Int) -> Bool {
        let i = offset(x, y)
        let r = data[i], g = data[i + 1], b = data[i + 2]
        return r > 245 && g > 245 && b > 245
    }

    var visited = Array(repeating: false, count: width * height)
    var queue: [(Int, Int)] = [(0, 0), (width - 1, 0), (0, height - 1), (width - 1, height - 1)]
    while let (x, y) = queue.popLast() {
        if x < 0 || y < 0 || x >= width || y >= height { continue }
        let idx = y * width + x
        if visited[idx] { continue }
        visited[idx] = true
        if !isBackground(x, y) { continue }
        let i = offset(x, y)
        data[i + 3] = 0
        queue.append((x + 1, y))
        queue.append((x - 1, y))
        queue.append((x, y + 1))
        queue.append((x, y - 1))
    }
    return rep
}

let iconset = outputURL.deletingLastPathComponent().appendingPathComponent("AppIcon.iconset")
try? FileManager.default.removeItem(at: iconset)
try FileManager.default.createDirectory(at: iconset, withIntermediateDirectories: true)

let sizes: [(String, Int)] = [
    ("icon_16x16.png", 16),
    ("icon_16x16@2x.png", 32),
    ("icon_32x32.png", 32),
    ("icon_32x32@2x.png", 64),
    ("icon_128x128.png", 128),
    ("icon_128x128@2x.png", 256),
    ("icon_256x256.png", 256),
    ("icon_256x256@2x.png", 512),
    ("icon_512x512.png", 512),
    ("icon_512x512@2x.png", 1024)
]

for (name, size) in sizes {
    let rep = rasterize(source, size: size)
    guard let png = rep.representation(using: .png, properties: [:]) else {
        fputs("Failed to encode \(name)\n", stderr)
        exit(1)
    }
    try png.write(to: iconset.appendingPathComponent(name))
}

let process = Process()
process.executableURL = URL(fileURLWithPath: "/usr/bin/iconutil")
process.arguments = ["-c", "icns", iconset.path, "-o", outputURL.path]
try process.run()
process.waitUntilExit()
if process.terminationStatus != 0 {
    fputs("iconutil failed\n", stderr)
    exit(1)
}
try? FileManager.default.removeItem(at: iconset)
print("Wrote \(outputURL.path)")
