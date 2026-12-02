import SwiftUI
import GoogleMobileAds

/// A banner ad that fills the width of the screen. Shows nothing until ads are allowed.
struct BannerAdView: View {
    @ObservedObject private var ads = AdsManager.shared
    @State private var availableWidth: CGFloat = 0

    var body: some View {
        // A VStack always takes up the full width (even when empty), so the
        // screen width can be measured before the first ad arrives.
        VStack(spacing: 0) {
            if ads.canShowAds && availableWidth > 0 {
                let adSize = largeAnchoredAdaptiveBanner(width: availableWidth)
                BannerViewContainer(adSize: adSize)
                    .frame(width: adSize.size.width, height: adSize.size.height)
            }
        }
        .frame(maxWidth: .infinity)
        .onGeometryChange(for: CGFloat.self) { proxy in
            proxy.size.width
        } action: { newWidth in
            availableWidth = newWidth
        }
    }
}

private struct BannerViewContainer: UIViewRepresentable {
    let adSize: AdSize

    func makeUIView(context: Context) -> BannerView {
        let banner = BannerView(adSize: adSize)
        banner.adUnitID = AdConfig.bannerAdUnitID
        banner.load(Request())
        return banner
    }

    func updateUIView(_ banner: BannerView, context: Context) {
        // Load a new ad if the size changed (for example, the iPad was rotated).
        if banner.adSize.size != adSize.size {
            banner.adSize = adSize
            banner.load(Request())
        }
    }
}
