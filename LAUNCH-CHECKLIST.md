# Launch checklist — getting Live Sticker Maker into the stores

Work through this from top to bottom. Nothing here needs coding skill. It's mostly signing up for things and copying a few codes into a few files.

The app works today with **pretend** ads and a **pretend** shop. Before launch you swap them for real ones.

---

## 1. Accounts you'll need

| Account | Cost | Where |
|---|---|---|
| Apple Developer Program | $99 / year | developer.apple.com/programs |
| Google Play Console | $25 once | play.google.com/console |
| Google AdMob (pays you for ads) | Free | admob.google.com |

Apple and Google check your identity. That can take a few days, so start early.

> **Heads-up for Google Play:** new personal accounts must run a **closed test with at least 12 people for 14 days** before the app can go public. Line up friends or family who have Android phones.

## 2. Pick your app's unique name (ID)

Right now the app is called `com.example.livestickermaker` inside. Stores won't accept `com.example`. Pick something like `com.yourname.livestickermaker` (lowercase, no spaces) and use it everywhere below.

- **iPhone:** in Xcode, click the project → **Signing & Capabilities** → **Bundle Identifier**.
- **Android:** in `android/app/build.gradle.kts`, change the line `applicationId = "com.example.livestickermaker"`. Leave the `namespace` line as it is.

Once an app is published, this ID can never change.

## 3. Set up real ads (AdMob)

1. In AdMob, click **Apps → Add app** twice: once for iOS, once for Android.
2. For **each** app, create three **ad units**:
   - **Banner**: the strip at the bottom.
   - **Interstitial**: the full-screen ad during converting.
   - **Rewarded**: the "Watch Ad" one that unlocks the day.
3. Copy the codes into the app. Codes with a **~** are app IDs. Codes with a **/** are ad unit IDs.

| Code | iPhone file | Android file |
|---|---|---|
| App ID (has `~`) | `ios/Config/Info.plist` → `GADApplicationIdentifier` | `android/app/src/main/AndroidManifest.xml` → the `APPLICATION_ID` line |
| Banner, Interstitial, Rewarded (have `/`) | `ios/LiveStickerMaker/Ads/AdConfig.swift` | `android/app/src/main/java/com/example/livestickermaker/ads/AdConfig.kt` |

4. In AdMob, go to **Privacy & messaging** and create a **GDPR message** (for Europe) and an **IDFA message** (for iPhone). The app already shows these automatically. It just needs them switched on in AdMob.
5. After your app is live, link it to the store listing in AdMob (**App settings → Add store**).

⚠️ **Never tap your own real ads.** Google can ban the account for it. Keep testing with the test codes until you're ready to submit.

## 4. Set up the $2.99 Unlimited purchase

**Apple (App Store Connect → your app → In-App Purchases):**
- Type: **Non-Consumable**
- Product ID: `com.yourname.livestickermaker.unlimited`. It must match the line `unlimitedProductID` in `ios/LiveStickerMaker/Store/PurchaseManager.swift` (and in `ios/Config/Products.storekit`, for testing).
- Price: $2.99. Add a display name ("Unlimited") and a screenshot of the popup.
- Sign the **Paid Applications agreement** and fill in bank + tax details under **Business**. Purchases won't work until this is done.

**Google (Play Console → your app → Monetize → Products → In-app products):**
- Product ID: `unlimited` (exactly this, which is what the app looks for)
- Price: $2.99
- Set up a **payments profile** (bank details) when Play Console asks.

## 5. Privacy paperwork

Both stores need a **privacy policy web page**. A free generator (search "app privacy policy generator") is fine. Say that:
- the app shows **ads from Google AdMob**, which may use the device's advertising ID
- the app offers an **in-app purchase**
- videos and GIFs are processed **on the phone** and never uploaded

Then fill in the stores' privacy questionnaires:
- **Apple "App Privacy":** Data used to track you → *Device ID* and *Advertising Data* (for third-party ads). Also *Product Interaction* and *Purchases*.
- **Google "Data safety":** *Device or other IDs* (advertising), collected and shared, for advertising. Data is encrypted in transit. Users can't request deletion of on-phone data, because it's never stored on a server.
- **Google "Ads" question:** Yes, the app contains ads.
- **Content rating:** answer the quiz. It should come out as **Everyone / 4+**.

## 6. Store listing

- **App icon:** iPhone already has one built in. For Google Play, upload `design/play-store-icon-512.png`.
- **Screenshots:** take them on your phone while using the app. Apple wants iPhone 6.9" screenshots; Google wants at least 2 phone screenshots.
- **Google feature graphic:** a 1024×500 banner image (Canva works).
- **Name ideas:** "Live Sticker Maker", "GIF to Live Photo & Sticker". Don't use the words "WhatsApp" or "Apple" in the app's *name*; stores reject that. Saying "make stickers for WhatsApp" in the description is fine.

## 7. Build and upload

**iPhone (on a Mac):**
1. In Xcode, choose **Any iOS Device** at the top, then **Product → Archive**.
2. When it finishes, click **Distribute App → App Store Connect → Upload**.
3. In App Store Connect, add the build to a new version, attach the $2.99 purchase to it, and click **Submit for Review**. Apple usually answers within 1–3 days.

**Android:**
1. In Android Studio: **Build → Generate Signed App Bundle / APK → Android App Bundle**.
2. It asks for a **key store**. Click **Create new**, choose a password, and **back that file up somewhere safe** (cloud drive + USB stick). You need it for every future update.
3. Upload the `.aab` file in Play Console → **Testing → Closed testing**. After the 14 days with 12 testers, promote it to **Production**.

## 8. Before each update

Raise the version number:
- **iPhone:** Xcode → project → **General** → *Version* (e.g. 1.1) and *Build* (2, 3, 4…).
- **Android:** `android/app/build.gradle.kts` → `versionCode` (2, 3, 4…) and `versionName` ("1.1").

---

### Easy knobs you can change later

| Setting | iPhone file | Android file |
|---|---|---|
| Free stickers per day (now 5) | `Store/UsageLimit.swift` → `freePerDay` | `store/UsageLimit.kt` → `FREE_PER_DAY` |
| Full-screen ad every N conversions (now 2) | `Ads/AdConfig.swift` → `showFullScreenAdEvery` | `ads/AdConfig.kt` → `SHOW_FULL_SCREEN_AD_EVERY` |
| Price | Set in App Store Connect | Set in Play Console |
