import SwiftUI
import UIKit
import GoogleMobileAds
import UserMessagingPlatform
import AppTrackingTransparency

/// Handles everything about ads: asking for consent, starting Google's ad
/// service, and showing the full-screen ad.
@MainActor
final class AdsManager: NSObject, ObservableObject {
    static let shared = AdsManager()

    /// True once ads are allowed and Google's ad service has started.
    @Published private(set) var canShowAds = false
    /// True for people (e.g. in Europe) who must be able to change their ad choices later.
    @Published private(set) var isPrivacyOptionsRequired = false

    private var fullScreenAd: InterstitialAd?
    private var isLoadingFullScreenAd = false
    private var livePhotosMade = 0
    private var rewardedAd: RewardedAd?
    private var isLoadingRewardedAd = false
    private var lastRewardedAdAt: Date?
    private var adClosed: CheckedContinuation<Void, Never>?
    private var hasStarted = false

    // MARK: Start-up

    /// Call once when the app opens.
    func start() async {
        guard !hasStarted else { return }
        hasStarted = true

        // 1. Ask for consent where the law requires it (Europe, UK, Switzerland).
        //    Google decides who needs to see the message; most people won't.
        do {
            try await ConsentInformation.shared.requestConsentInfoUpdate(with: RequestParameters())
            try await ConsentForm.loadAndPresentIfRequired(from: nil)
        } catch {
            print("Consent step didn't finish: \(error.localizedDescription)")
        }
        isPrivacyOptionsRequired = ConsentInformation.shared.privacyOptionsRequirementStatus == .required

        // 2. Apple's "Allow app to track?" question.
        await askAboutTrackingIfNeeded()

        // 3. Start Google's ad service, if we're allowed to show ads.
        guard ConsentInformation.shared.canRequestAds else { return }
        startGoogleAds()
        canShowAds = true
        loadFullScreenAd()
        loadRewardedAd()
    }

    private func startGoogleAds() {
        MobileAds.shared.start()
    }

    private func askAboutTrackingIfNeeded() async {
        guard ATTrackingManager.trackingAuthorizationStatus == .notDetermined else { return }
        // Apple only shows the question while the app is on screen and active.
        while UIApplication.shared.applicationState != .active {
            try? await Task.sleep(nanoseconds: 200_000_000)
        }
        _ = await ATTrackingManager.requestTrackingAuthorization()
    }

    /// Lets people change their ad choices (shown in the help screen when required).
    func showPrivacyOptions() async {
        do {
            try await ConsentForm.presentPrivacyOptionsForm(from: nil)
        } catch {
            print("Privacy options couldn't open: \(error.localizedDescription)")
        }
    }

    // MARK: Full-screen ad

    private func loadFullScreenAd() {
        guard canShowAds, fullScreenAd == nil, !isLoadingFullScreenAd else { return }
        isLoadingFullScreenAd = true
        Task {
            defer { isLoadingFullScreenAd = false }
            do {
                let ad = try await InterstitialAd.load(with: AdConfig.fullScreenAdUnitID, request: Request())
                ad.fullScreenContentDelegate = self
                fullScreenAd = ad
            } catch {
                print("Full-screen ad didn't load: \(error.localizedDescription)")
            }
        }
    }

    /// Called each time someone taps "Make Live Photo". If it's time for an ad
    /// and one is ready, shows it and waits until it's closed. Otherwise returns
    /// right away.
    func showFullScreenAdIfDue() async {
        livePhotosMade += 1
        guard canShowAds else { return }
        // Don't follow a "Watch Ad" video straight away with another ad.
        if let lastRewardedAdAt, Date().timeIntervalSince(lastRewardedAdAt) < 120 { return }
        guard livePhotosMade % max(1, AdConfig.showFullScreenAdEvery) == 0 else {
            loadFullScreenAd()
            return
        }
        guard let ad = fullScreenAd else {
            loadFullScreenAd()
            return
        }
        fullScreenAd = nil
        await withCheckedContinuation { continuation in
            adClosed = continuation
            ad.present(from: nil)
        }
        loadFullScreenAd() // get the next one ready
    }

    // MARK: "Watch Ad" (rewarded) video

    private func loadRewardedAd() {
        guard canShowAds, rewardedAd == nil, !isLoadingRewardedAd else { return }
        isLoadingRewardedAd = true
        Task {
            defer { isLoadingRewardedAd = false }
            do {
                let ad = try await RewardedAd.load(with: AdConfig.rewardedAdUnitID, request: Request())
                ad.fullScreenContentDelegate = self
                rewardedAd = ad
            } catch {
                print("Rewarded ad didn't load: \(error.localizedDescription)")
            }
        }
    }

    /// Shows the "Watch Ad" video. Returns true if the person watched long enough
    /// to earn the reward, false if they closed it early or no ad was available.
    func showRewardedAd() async -> Bool {
        guard canShowAds, let ad = rewardedAd else {
            loadRewardedAd()
            return false
        }
        rewardedAd = nil
        let earned = RewardFlag()
        await withCheckedContinuation { continuation in
            adClosed = continuation
            ad.present(from: nil) {
                earned.value = true
            }
        }
        lastRewardedAdAt = Date()
        loadRewardedAd()
        return earned.value
    }

    fileprivate func fullScreenAdFinished() {
        adClosed?.resume()
        adClosed = nil
    }
}

/// Remembers whether the reward was earned while the video plays.
private final class RewardFlag: @unchecked Sendable {
    var value = false
}

extension AdsManager: FullScreenContentDelegate {
    nonisolated func adDidDismissFullScreenContent(_ ad: FullScreenPresentingAd) {
        Task { @MainActor in AdsManager.shared.fullScreenAdFinished() }
    }

    nonisolated func ad(_ ad: FullScreenPresentingAd, didFailToPresentFullScreenContentWithError error: Error) {
        print("Full-screen ad couldn't show: \(error.localizedDescription)")
        Task { @MainActor in AdsManager.shared.fullScreenAdFinished() }
    }
}
