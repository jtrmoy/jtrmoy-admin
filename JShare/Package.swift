// swift-tools-version: 5.9
import PackageDescription

let package = Package(
    name: "JShareCore",
    platforms: [
        .macOS(.v13)
    ],
    products: [
        .library(name: "JShareCore", targets: ["JShareCore"])
    ],
    targets: [
        .target(
            name: "JShareCore",
            path: "Sources/JShareCore"
        ),
        .testTarget(
            name: "JShareCoreTests",
            dependencies: ["JShareCore"],
            path: "Tests/JShareCoreTests"
        )
    ]
)
