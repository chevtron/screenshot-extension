# Live Sticker Maker — Android (WhatsApp stickers)

Android phones don't have Live Photos, so the Android version turns a **video** or **GIF** into a **moving WhatsApp sticker** instead.

## What it does

1. Make a sticker pack and give it a name.
2. Add a video or GIF. Pick which part to use (up to 5 seconds).
3. Optionally switch on **Remove background**. The phone cuts out the person or object, so the sticker has see-through edges.
4. Pick an emoji for the sticker and tap **Make sticker**. Every 2nd time, a full-screen ad plays while it works.
5. Once a pack has **3 or more** stickers (WhatsApp's rule), tap **Add pack to WhatsApp**.

Same rules as the iPhone app: 5 free stickers a day, **Watch Ad** unlocks the rest of the day, and a one-time **$2.99 Unlimited** purchase removes the limit and unlocks GIFs. Ads stay for everyone.

## How to run it on your phone

1. Install **Android Studio** (free) from developer.android.com/studio.
2. Choose **Open** and pick the `android` folder.
3. On your phone, turn on developer mode: **Settings → About phone**, then tap **Build number** 7 times. Then turn on **USB debugging** in **Settings → System → Developer options**.
4. Plug in the phone and press the green ▶︎ in Android Studio.

The ads are Google's **test ads** for now. The $2.99 purchase only works once the app is uploaded to Google Play (even as a private test), because Google runs the checkout.

## Where things live (only if you're curious)

Everything is under `app/src/main/java/com/example/livestickermaker/`:

| File | What it is |
|---|---|
| `sticker/StickerMaker.kt` | Turns the clip into a 512×512 animated sticker under 500 KB |
| `sticker/WebPMuxer.kt` | Stitches the frames into one animated file (checked by tests) |
| `sticker/BackgroundRemover.kt` | Cuts out the subject (Google's on-phone tool) |
| `whatsapp/` | Saves packs and hands them to WhatsApp |
| `ads/AdConfig.kt` | **Your ad IDs go here** |
| `store/Purchases.kt` | The $2.99 purchase |
| `store/UsageLimit.kt` | The 5-a-day counter |
| `app/src/main/AndroidManifest.xml` | **Your AdMob app ID goes here** |
