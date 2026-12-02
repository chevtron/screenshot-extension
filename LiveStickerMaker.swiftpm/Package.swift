// swift-tools-version: 5.9

// This file describes the app to Swift Playgrounds / Xcode.
// Swift Playgrounds may rewrite it when you change app settings there.

import PackageDescription
import AppleProductTypes

let package = Package(
    name: "Live Sticker Maker",
    platforms: [
        .iOS("17.0")
    ],
    products: [
        .iOSApplication(
            name: "Live Sticker Maker",
            targets: ["AppModule"],
            bundleIdentifier: "com.example.livestickermaker",
            displayVersion: "1.0",
            bundleVersion: "1",
            appIcon: .placeholder(icon: .sparkle),
            accentColor: .presetColor(.purple),
            supportedDeviceFamilies: [
                .pad,
                .phone
            ],
            supportedInterfaceOrientations: [
                .portrait,
                .landscapeRight,
                .landscapeLeft,
                .portraitUpsideDown(.when(deviceFamilies: [.pad]))
            ],
            capabilities: [
                .photoLibraryAdd(purposeString: "Live Sticker Maker saves the Live Photos you make to your photo library so you can turn them into stickers.")
            ]
        )
    ],
    targets: [
        .executableTarget(
            name: "AppModule",
            path: "."
        )
    ]
)
