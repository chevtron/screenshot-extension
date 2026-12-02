import SwiftUI
import PhotosUI
import Photos
import AVFoundation
import UniformTypeIdentifiers

/// Keeps track of where the user is in the app and runs each step.
@MainActor
final class StickerViewModel: ObservableObject {
    enum Stage: Equatable {
        case pickMedia
        case working(String)
        case editing
        case finished(LivePhotoResult)
    }

    /// The popups that offer the Unlimited purchase.
    enum Paywall: Equatable {
        case dailyLimit
        case gifLocked
    }

    @Published var stage: Stage = .pickMedia
    @Published var errorMessage: String?
    @Published var alertTitle = "Something went wrong"
    @Published var paywall: Paywall?

    // Editing
    @Published var player: AVPlayer?
    @Published var sourceDuration: Double = 0
    @Published var videoAspectRatio: CGFloat = 1
    @Published var clipStart: Double = 0
    @Published var clipLength: Double = 3

    // Result
    @Published var previewLivePhoto: PHLivePhoto?
    @Published var didSave = false

    let minimumClipLength: Double = 1
    private let longestClipAllowed: Double = 5

    private var sourceVideoURL: URL?
    private var loopObserver: Any?
    /// What to carry on with once Unlimited is bought (or an ad is watched).
    private var afterUnlock: (() -> Void)?

    var isBusy: Bool {
        if case .working = stage { return true }
        return false
    }

    var maximumClipLength: Double {
        max(minimumClipLength, min(longestClipAllowed, sourceDuration))
    }

    var latestStart: Double {
        max(0, sourceDuration - clipLength)
    }

    // MARK: Loading

    func load(pickerItem: PhotosPickerItem) async {
        stage = .working("Getting your video ready…")
        do {
            guard let media = try await pickerItem.loadTransferable(type: ImportedMedia.self) else {
                throw AppError.unsupportedFile
            }
            await prepare(fileURL: media.url)
        } catch {
            fail(AppError.unsupportedFile)
        }
    }

    func load(fileURL: URL) async {
        stage = .working("Getting your video ready…")
        do {
            let accessing = fileURL.startAccessingSecurityScopedResource()
            defer { if accessing { fileURL.stopAccessingSecurityScopedResource() } }
            let copy = try TempFiles.copyToTemp(fileURL)
            await prepare(fileURL: copy)
        } catch {
            fail(error)
        }
    }

    private func prepare(fileURL: URL) async {
        do {
            var videoURL = fileURL
            if TempFiles.isGIF(fileURL) && !PurchaseManager.shared.hasUnlimited {
                // GIFs are part of Unlimited.
                stage = .pickMedia
                afterUnlock = { [weak self] in
                    Task { await self?.prepare(fileURL: fileURL) }
                }
                paywall = .gifLocked
                return
            }
            if TempFiles.isGIF(fileURL) {
                stage = .working("Turning your GIF into a video…")
                videoURL = try await GIFConverter.makeVideo(fromGIF: fileURL)
            }

            let asset = AVURLAsset(url: videoURL)
            let duration = try await asset.load(.duration).seconds
            guard let track = try await asset.loadTracks(withMediaType: .video).first,
                  duration.isFinite, duration > 0 else {
                throw AppError.unsupportedFile
            }
            let (naturalSize, transform) = try await track.load(.naturalSize, .preferredTransform)
            let shown = naturalSize.applying(transform)

            sourceVideoURL = videoURL
            sourceDuration = duration
            videoAspectRatio = abs(shown.width) / max(abs(shown.height), 1)
            clipLength = min(3, duration)
            clipStart = 0

            let player = AVPlayer(url: videoURL)
            player.isMuted = true
            self.player = player
            stage = .editing
            clipSettingsChanged()
            player.play()
        } catch {
            fail(error)
        }
    }

    /// Makes the preview loop over just the chosen part of the video.
    func clipSettingsChanged() {
        if clipStart > latestStart { clipStart = latestStart }
        guard let player else { return }
        if let loopObserver { player.removeTimeObserver(loopObserver) }

        let start = CMTime(seconds: clipStart, preferredTimescale: 600)
        let end = CMTime(seconds: clipStart + clipLength, preferredTimescale: 600)
        player.seek(to: start, toleranceBefore: .zero, toleranceAfter: .zero)
        loopObserver = player.addBoundaryTimeObserver(forTimes: [NSValue(time: end)], queue: .main) { [weak player] in
            player?.seek(to: start, toleranceBefore: .zero, toleranceAfter: .zero)
            player?.play()
        }
    }

    // MARK: Making the Live Photo

    /// The "Make Live Photo" button. Checks the daily limit first.
    func makeLivePhotoTapped() async {
        if UsageLimit.shared.canConvert(hasUnlimited: PurchaseManager.shared.hasUnlimited) {
            await makeLivePhoto()
        } else {
            afterUnlock = { [weak self] in
                Task { await self?.makeLivePhoto() }
            }
            paywall = .dailyLimit
        }
    }

    private func makeLivePhoto() async {
        guard let sourceVideoURL else { return }
        player?.pause()
        stage = .working("Making your Live Photo…")
        let range = CMTimeRange(start: CMTime(seconds: clipStart, preferredTimescale: 600),
                                duration: CMTime(seconds: min(clipLength, sourceDuration), preferredTimescale: 600))
        do {
            // Start making the Live Photo, and show the full-screen ad (if it's
            // time for one) at the same time, so the ad fills the wait.
            async let making = LivePhotoMaker.makeLivePhoto(from: sourceVideoURL, timeRange: range)
            await AdsManager.shared.showFullScreenAdIfDue()
            let result = try await making
            UsageLimit.shared.recordConversion()
            previewLivePhoto = nil
            didSave = false
            stage = .finished(result)
            loadPreview(result)
        } catch {
            fail(error)
            stage = .editing
        }
    }

    private func loadPreview(_ result: LivePhotoResult) {
        PHLivePhoto.request(withResourceFileURLs: [result.photoURL, result.videoURL],
                            placeholderImage: nil,
                            targetSize: .zero,
                            contentMode: .aspectFit) { [weak self] livePhoto, info in
            Task { @MainActor in
                if let livePhoto {
                    self?.previewLivePhoto = livePhoto
                } else if let error = info[PHLivePhotoInfoErrorKey] as? Error {
                    self?.show("Something went wrong", "The preview couldn't be shown: \(error.localizedDescription)")
                }
            }
        }
    }

    // MARK: The "Get it / Watch Ad / Later" popup

    func getUnlimited() async {
        switch await PurchaseManager.shared.buy() {
        case .purchased:
            paywall = nil
            runAfterUnlock()
        case .cancelled:
            break
        case .pending:
            show("Almost there", "Your purchase is waiting for approval. Unlimited will turn on as soon as it's approved.")
        case .failed(let message):
            show("Purchase didn't go through", message)
        }
    }

    func watchAd() async {
        paywall = nil
        // Give the popup a moment to close before the video appears.
        try? await Task.sleep(nanoseconds: 500_000_000)
        if await AdsManager.shared.showRewardedAd() {
            UsageLimit.shared.unlockForRestOfToday()
            runAfterUnlock()
        } else {
            afterUnlock = nil
            show("No ad available", "No ad finished, so nothing was unlocked. Please try again in a moment.")
        }
    }

    func dismissPaywall() {
        paywall = nil
        afterUnlock = nil
    }

    private func runAfterUnlock() {
        let next = afterUnlock
        afterUnlock = nil
        next?()
    }

    // MARK: Saving

    func save(_ result: LivePhotoResult) async {
        do {
            try await PhotoSaver.saveLivePhoto(result)
            didSave = true
        } catch {
            fail(error)
        }
    }

    // MARK: Helpers

    func reset() {
        player?.pause()
        if let loopObserver, let player { player.removeTimeObserver(loopObserver) }
        loopObserver = nil
        player = nil
        sourceVideoURL = nil
        sourceDuration = 0
        previewLivePhoto = nil
        didSave = false
        stage = .pickMedia
        TempFiles.cleanUp()
    }

    private func show(_ title: String, _ message: String) {
        alertTitle = title
        errorMessage = message
    }

    private func fail(_ error: Error) {
        alertTitle = "Something went wrong"
        errorMessage = (error as? LocalizedError)?.errorDescription ?? error.localizedDescription
        if case .working = stage { stage = .pickMedia }
    }
}

/// A video or GIF that came from the photo picker, copied somewhere the app can use it.
struct ImportedMedia: Transferable {
    let url: URL

    static var transferRepresentation: some TransferRepresentation {
        FileRepresentation(importedContentType: .gif) { received in
            ImportedMedia(url: try TempFiles.copyToTemp(received.file))
        }
        FileRepresentation(importedContentType: .movie) { received in
            ImportedMedia(url: try TempFiles.copyToTemp(received.file))
        }
    }
}

enum AppError: LocalizedError {
    case unsupportedFile
    case gifUnreadable
    case conversionFailed(String)
    case notAllowedToSave

    var errorDescription: String? {
        switch self {
        case .unsupportedFile:
            return "Please choose a video or an animated GIF. Still photos can't be turned into moving stickers."
        case .gifUnreadable:
            return "That GIF couldn't be read. Try saving it again or choosing a different one."
        case .conversionFailed(let detail):
            return "The Live Photo couldn't be made. (\(detail))"
        case .notAllowedToSave:
            return "The app isn't allowed to add to your photos. Go to Settings → Privacy & Security → Photos → Live Sticker Maker and allow access."
        }
    }
}

enum TempFiles {
    static let folder: URL = {
        let url = FileManager.default.temporaryDirectory.appendingPathComponent("LiveStickerMaker", isDirectory: true)
        try? FileManager.default.createDirectory(at: url, withIntermediateDirectories: true)
        return url
    }()

    static func newURL(extension ext: String) -> URL {
        try? FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        return folder.appendingPathComponent(UUID().uuidString).appendingPathExtension(ext)
    }

    static func copyToTemp(_ url: URL) throws -> URL {
        let ext = url.pathExtension.isEmpty ? "mov" : url.pathExtension
        let destination = newURL(extension: ext)
        try FileManager.default.copyItem(at: url, to: destination)
        return destination
    }

    static func isGIF(_ url: URL) -> Bool {
        if let type = UTType(filenameExtension: url.pathExtension), type.conforms(to: .gif) {
            return true
        }
        // Check the first bytes ("GIF8") in case the file has no extension.
        guard let handle = try? FileHandle(forReadingFrom: url) else { return false }
        defer { try? handle.close() }
        let header = (try? handle.read(upToCount: 4)) ?? Data()
        return header == Data("GIF8".utf8)
    }

    static func cleanUp() {
        try? FileManager.default.removeItem(at: folder)
    }
}
