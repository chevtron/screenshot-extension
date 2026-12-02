# Live Sticker Maker

An iPhone and iPad app that turns a **video** or an **animated GIF** into a **Live Photo**. Then you can make it into a moving sticker in the Photos app.

## What it does

1. You pick a video or GIF from Photos or Files.
2. You choose which 1–5 seconds to use. A preview loops just that part.
3. The app makes a Live Photo and shows you a preview.
4. You tap **Save to Photos**.
5. In the Photos app, you touch and hold the subject, tap **Add Sticker**, and set the effect to **Live**.

It needs iOS / iPadOS 17 or newer, because that's when Apple added Live Photo stickers.

## How to get it onto your device

You need Apple's free **Swift Playgrounds** app (on an iPad or a Mac) or **Xcode** (Mac only).

### Option A: iPad, with Swift Playgrounds (easiest)

1. Install **Swift Playgrounds** from the App Store.
2. Download the `LiveStickerMaker.swiftpm` folder (or the zip of it) onto your iPad, into the Files app. Unzip it if needed.
3. Tap the `LiveStickerMaker.swiftpm` folder. It opens in Swift Playgrounds.
4. Tap the ▶︎ (Run) button. The app starts right on your iPad.

### Option B: iPhone, using a Mac

Swift Playgrounds doesn't run on iPhone, so you need a Mac:

1. Install **Xcode** from the Mac App Store (free).
2. Double-click `LiveStickerMaker.swiftpm`. It opens in Xcode.
3. Plug in your iPhone. Choose it at the top of the Xcode window.
4. Go to the "Signing & Capabilities" settings and sign in with your Apple ID (free).
5. Press ▶︎. The first time, your iPhone may ask you to trust the developer. Go to **Settings → General → VPN & Device Management** and allow it.

With a free Apple ID, the app keeps working for 7 days. After that, press ▶︎ again to put it back on your phone. A paid Apple Developer account ($99/year) removes that limit and lets you publish to the App Store.

## Why there's no Android version

Android phones don't have Live Photos. They also don't have a built-in way to turn a moving photo into a sticker. So an Android version would have nothing to save into.

## Files (for the curious)

| File | What it's for |
|---|---|
| `Package.swift` | The app's name, icon and permissions |
| `ContentView.swift` | The screens and buttons |
| `StickerViewModel.swift` | Moves you through the steps |
| `GIFConverter.swift` | Turns a GIF into a short video |
| `LivePhotoMaker.swift` | Turns the video into a Live Photo (photo + video sharing a hidden ID) |
| `PhotoSaver.swift` | Saves the Live Photo to your library |
| `LivePhotoPreview.swift` | Shows the finished Live Photo |
