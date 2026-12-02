# Live Sticker Maker — iPhone & iPad

Turns a **video** or an **animated GIF** into a **Live Photo**, which you can then make into a moving sticker in the Photos app.

## What it does

1. You pick a video or GIF from Photos or Files.
2. You choose which 1–5 seconds to use. A preview loops just that part.
3. You tap **Make Live Photo**. Every 2nd time, a full-screen ad plays while the app works, so you aren't left staring at a spinner.
4. You tap **Save to Photos**.
5. In Photos, touch and hold the subject, tap **Add Sticker**, then set the effect to **Live**.

It needs iOS / iPadOS 17 or newer, because that's when Apple added Live Photo stickers.

## Free vs. Unlimited

| | Free | Unlimited ($2.99, one time) |
|---|---|---|
| Videos | 5 a day | No limit |
| GIFs | Locked | Yes |
| Ads | Banner at the bottom + full-screen ad | Same (ads stay) |

When someone hits the daily limit, a popup offers **Get it**, **Watch Ad** (one short video unlocks the rest of the day), or **Later**. Tapping a GIF without Unlimited offers **Get it** or **Later**.

The count resets at midnight, phone time.

## How to run it on your iPhone (needs a Mac)

1. Install **Xcode** from the Mac App Store (free).
2. Double-click `ios/LiveStickerMaker.xcodeproj`. The first time, Xcode downloads Google's ad code by itself. This takes a minute.
3. Click **LiveStickerMaker** in the left sidebar, then **Signing & Capabilities**, and choose your Apple ID under **Team**.
4. Plug in your iPhone and pick it at the top of the window. Press ▶︎.
5. The first time, your iPhone may ask you to trust the developer: **Settings → General → VPN & Device Management**.

**To test the $2.99 purchase without paying:** in Xcode, choose **Product → Scheme → Edit Scheme… → Run → Options**, and set **StoreKit Configuration** to `Products.storekit`. After that, purchases inside the app are pretend ones.

The ads you'll see now are Google's **test ads**. That's normal. You swap in your real ones before publishing (see `LAUNCH-CHECKLIST.md` in the main folder).

## Where things live (only if you're curious)

| File | What it is |
|---|---|
| `LiveStickerMaker/LivePhotoMaker.swift` | Builds the Live Photo (a picture + a short video linked together) |
| `LiveStickerMaker/GIFConverter.swift` | Turns a GIF into a video first |
| `LiveStickerMaker/Ads/AdConfig.swift` | **Your ad IDs go here**, and how often the full-screen ad shows |
| `LiveStickerMaker/Ads/AdsManager.swift` | Shows the ads and asks for privacy permission |
| `LiveStickerMaker/Store/PurchaseManager.swift` | The $2.99 purchase (and "Restore Purchases") |
| `LiveStickerMaker/Store/UsageLimit.swift` | The 5-a-day counter |
| `Config/Info.plist` | **Your AdMob app ID goes here** |
| `Config/Products.storekit` | Pretend shop, for testing purchases |
