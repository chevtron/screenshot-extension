import Foundation

/// All the ad settings in one place.
///
/// These are Google's TEST ad codes: they show sample ads and pay nothing.
/// Before publishing, replace them with your own codes from the AdMob website
/// (Apps → your app → Ad units). Also replace the app ID in Config/Info.plist.
enum AdConfig {
    /// The banner at the bottom of the screen.
    static let bannerAdUnitID = "ca-app-pub-3940256099942544/2435281174"

    /// The full-screen ad shown while a Live Photo is being made.
    static let fullScreenAdUnitID = "ca-app-pub-3940256099942544/4411468910"

    /// The "Watch Ad" video that unlocks unlimited Live Photos for the rest of the day.
    static let rewardedAdUnitID = "ca-app-pub-3940256099942544/1712485313"

    /// Show the full-screen ad every Nth time someone makes a Live Photo.
    /// 1 = every time, 2 = every other time (the 2nd, 4th, 6th…), and so on.
    static let showFullScreenAdEvery = 2
}
