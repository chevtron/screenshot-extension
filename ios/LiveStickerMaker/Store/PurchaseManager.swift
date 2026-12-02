import Foundation
import StoreKit

/// The one-time "Unlimited" purchase through the App Store: unlocks GIFs and
/// removes the daily limit. (Ads stay on.)
@MainActor
final class PurchaseManager: ObservableObject {
    static let shared = PurchaseManager()

    /// The product ID you create in App Store Connect
    /// (your app → Monetization → In-App Purchases, type "Non-Consumable").
    /// It must match exactly.
    static let unlimitedProductID = "com.example.livestickermaker.unlimited"
    /// Shown until the App Store tells us the real price in the person's currency.
    static let fallbackPrice = "$2.99"

    enum Outcome {
        case purchased, cancelled, pending
        case failed(String)
    }

    @Published private(set) var hasUnlimited: Bool
    @Published private(set) var product: Product?

    var priceText: String { product?.displayPrice ?? Self.fallbackPrice }

    private var updatesTask: Task<Void, Never>?
    private let savedKey = "hasUnlimited"

    private init() {
        // Remembered on the phone so it works offline too.
        hasUnlimited = UserDefaults.standard.bool(forKey: savedKey)
        // Purchases can also finish outside the app (e.g. a parent approves "Ask to Buy").
        updatesTask = Task { [weak self] in
            for await update in Transaction.updates {
                await self?.handle(update)
            }
        }
    }

    /// Call once when the app opens.
    func start() async {
        await loadProduct()
        await refreshOwnership()
    }

    func loadProduct() async {
        do {
            product = try await Product.products(for: [Self.unlimitedProductID]).first
        } catch {
            print("Couldn't load the product: \(error.localizedDescription)")
        }
    }

    func buy() async -> Outcome {
        if product == nil { await loadProduct() }
        guard let product else {
            return .failed("The App Store isn't available right now. Check your internet connection and try again.")
        }
        do {
            switch try await product.purchase() {
            case .success(let verification):
                guard case .verified(let transaction) = verification else {
                    return .failed("The purchase couldn't be checked. Please try again.")
                }
                await transaction.finish()
                setUnlimited(true)
                return .purchased
            case .userCancelled:
                return .cancelled
            case .pending:
                return .pending
            @unknown default:
                return .cancelled
            }
        } catch {
            return .failed(error.localizedDescription)
        }
    }

    /// The "Restore Purchases" button (Apple requires one). Returns true if Unlimited is owned.
    func restore() async -> Bool {
        try? await AppStore.sync()
        await refreshOwnership()
        return hasUnlimited
    }

    private func refreshOwnership() async {
        var owned = false
        for await result in Transaction.currentEntitlements {
            if case .verified(let transaction) = result,
               transaction.productID == Self.unlimitedProductID,
               transaction.revocationDate == nil {
                owned = true
            }
        }
        setUnlimited(owned)
    }

    private func handle(_ result: VerificationResult<Transaction>) async {
        guard case .verified(let transaction) = result,
              transaction.productID == Self.unlimitedProductID else { return }
        setUnlimited(transaction.revocationDate == nil) // a refund takes it away again
        await transaction.finish()
    }

    private func setUnlimited(_ value: Bool) {
        hasUnlimited = value
        UserDefaults.standard.set(value, forKey: savedKey)
    }
}
