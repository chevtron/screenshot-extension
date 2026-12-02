import AVFoundation
import ImageIO
import CoreGraphics
import UniformTypeIdentifiers

/// A finished Live Photo: a still picture plus a short video that share one ID.
struct LivePhotoResult: Equatable {
    let photoURL: URL
    let videoURL: URL
}

/// Builds a Live Photo from part of a video.
///
/// A Live Photo is really two files: a photo and a video. iOS treats them as
/// one Live Photo only if both carry the same hidden ID, and the video also
/// says which moment the photo was taken from. This adds both of those.
enum LivePhotoMaker {
    static let largestLongSide: CGFloat = 1920

    static func makeLivePhoto(from sourceURL: URL, timeRange: CMTimeRange) async throws -> LivePhotoResult {
        let identifier = UUID().uuidString
        let videoURL = TempFiles.newURL(extension: "mov")
        let photoURL = TempFiles.newURL(extension: "jpg")

        // The cover photo is taken from the middle of the clip, like the Camera app does.
        let stillTime = CMTime(seconds: timeRange.duration.seconds / 2, preferredTimescale: 600)

        try await writePairedVideo(from: sourceURL, timeRange: timeRange, identifier: identifier,
                                   stillTime: stillTime, to: videoURL)
        try await writePairedPhoto(fromVideo: videoURL, at: stillTime, identifier: identifier, to: photoURL)
        return LivePhotoResult(photoURL: photoURL, videoURL: videoURL)
    }

    // MARK: The video half

    private static func writePairedVideo(from sourceURL: URL, timeRange: CMTimeRange, identifier: String,
                                         stillTime: CMTime, to outputURL: URL) async throws {
        let asset = AVURLAsset(url: sourceURL)
        guard let track = try await asset.loadTracks(withMediaType: .video).first else {
            throw AppError.unsupportedFile
        }
        let (naturalSize, transform) = try await track.load(.naturalSize, .preferredTransform)

        // Reader: pulls frames out of the original video.
        let reader = try AVAssetReader(asset: asset)
        reader.timeRange = timeRange
        let readerOutput = AVAssetReaderTrackOutput(track: track, outputSettings: [
            kCVPixelBufferPixelFormatTypeKey as String: kCVPixelFormatType_32BGRA
        ])
        readerOutput.alwaysCopiesSampleData = false
        guard reader.canAdd(readerOutput) else { throw AppError.conversionFailed("video reader") }
        reader.add(readerOutput)

        // Writer: saves the frames into the new Live Photo video.
        let size = outputSize(for: naturalSize)
        let writer = try AVAssetWriter(outputURL: outputURL, fileType: .mov)
        writer.metadata = [contentIdentifierItem(identifier)]

        let videoInput = AVAssetWriterInput(mediaType: .video, outputSettings: [
            AVVideoCodecKey: AVVideoCodecType.h264,
            AVVideoWidthKey: Int(size.width),
            AVVideoHeightKey: Int(size.height),
            AVVideoScalingModeKey: AVVideoScalingModeResizeAspectFill
        ])
        videoInput.expectsMediaDataInRealTime = false
        videoInput.transform = transform // keeps portrait videos the right way up
        let pixelAdaptor = AVAssetWriterInputPixelBufferAdaptor(assetWriterInput: videoInput, sourcePixelBufferAttributes: nil)
        guard writer.canAdd(videoInput) else { throw AppError.conversionFailed("video writer") }
        writer.add(videoInput)

        // A tiny extra track that marks the moment the cover photo comes from.
        let metadataInput = try stillImageTimeInput()
        let metadataAdaptor = AVAssetWriterInputMetadataAdaptor(assetWriterInput: metadataInput)
        guard writer.canAdd(metadataInput) else { throw AppError.conversionFailed("metadata writer") }
        writer.add(metadataInput)

        guard writer.startWriting() else {
            throw AppError.conversionFailed(writer.error?.localizedDescription ?? "start writing")
        }
        guard reader.startReading() else {
            throw AppError.conversionFailed(reader.error?.localizedDescription ?? "start reading")
        }
        writer.startSession(atSourceTime: .zero)

        let stillGroup = AVTimedMetadataGroup(
            items: [stillImageTimeItem()],
            timeRange: CMTimeRange(start: stillTime, duration: CMTime(value: 1, timescale: 100))
        )
        if !metadataAdaptor.append(stillGroup) {
            throw AppError.conversionFailed(writer.error?.localizedDescription ?? "still image time")
        }
        metadataInput.markAsFinished()

        // Copy the frames, moving them so the clip starts at zero.
        let queue = DispatchQueue(label: "LivePhotoMaker.video")
        await withCheckedContinuation { (continuation: CheckedContinuation<Void, Never>) in
            let state = CopyState()
            videoInput.requestMediaDataWhenReady(on: queue) {
                guard !state.finished else { return }
                while videoInput.isReadyForMoreMediaData {
                    guard let sample = readerOutput.copyNextSampleBuffer() else {
                        state.finished = true
                        videoInput.markAsFinished()
                        continuation.resume()
                        return
                    }
                    guard let pixels = CMSampleBufferGetImageBuffer(sample) else { continue }
                    var time = CMSampleBufferGetPresentationTimeStamp(sample) - timeRange.start
                    if time < .zero { time = .zero }
                    if time <= state.lastTime { continue } // frame times must always go forward
                    if time >= timeRange.duration { continue }
                    if !pixelAdaptor.append(pixels, withPresentationTime: time) {
                        state.finished = true
                        reader.cancelReading()
                        videoInput.markAsFinished()
                        continuation.resume()
                        return
                    }
                    state.lastTime = time
                }
            }
        }

        if reader.status == .failed {
            writer.cancelWriting()
            throw AppError.conversionFailed(reader.error?.localizedDescription ?? "reading video")
        }
        writer.endSession(atSourceTime: timeRange.duration)
        await writer.finishWriting()
        guard writer.status == .completed else {
            throw AppError.conversionFailed(writer.error?.localizedDescription ?? "writing video")
        }
    }

    /// Progress of the frame copy (only touched on the copy queue).
    private final class CopyState: @unchecked Sendable {
        var lastTime = CMTime.negativeInfinity
        var finished = false
    }

    private static func contentIdentifierItem(_ identifier: String) -> AVMetadataItem {
        let item = AVMutableMetadataItem()
        item.keySpace = .quickTimeMetadata
        item.key = "com.apple.quicktime.content.identifier" as NSString
        item.value = identifier as NSString
        item.dataType = kCMMetadataBaseDataType_UTF8 as String
        return item
    }

    private static func stillImageTimeItem() -> AVMetadataItem {
        let item = AVMutableMetadataItem()
        item.keySpace = .quickTimeMetadata
        item.key = "com.apple.quicktime.still-image-time" as NSString
        item.value = 0 as NSNumber
        item.dataType = kCMMetadataBaseDataType_SInt8 as String
        return item
    }

    private static func stillImageTimeInput() throws -> AVAssetWriterInput {
        let spec: [String: Any] = [
            kCMMetadataFormatDescriptionMetadataSpecificationKey_Identifier as String:
                "mdta/com.apple.quicktime.still-image-time",
            kCMMetadataFormatDescriptionMetadataSpecificationKey_DataType as String:
                kCMMetadataBaseDataType_SInt8 as String
        ]
        var description: CMFormatDescription?
        let status = CMMetadataFormatDescriptionCreateWithMetadataSpecifications(
            allocator: kCFAllocatorDefault,
            metadataType: kCMMetadataFormatType_Boxed,
            metadataSpecifications: [spec] as CFArray,
            formatDescriptionOut: &description
        )
        guard status == noErr, let description else {
            throw AppError.conversionFailed("metadata format \(status)")
        }
        return AVAssetWriterInput(mediaType: .metadata, outputSettings: nil, sourceFormatHint: description)
    }

    private static func outputSize(for size: CGSize) -> CGSize {
        let width = abs(size.width), height = abs(size.height)
        let longSide = max(width, height, 1)
        let scale = min(1, largestLongSide / longSide)
        func even(_ value: CGFloat) -> CGFloat { max(2, (value * scale / 2).rounded() * 2) }
        return CGSize(width: even(width), height: even(height))
    }

    // MARK: The photo half

    private static func writePairedPhoto(fromVideo videoURL: URL, at time: CMTime,
                                         identifier: String, to photoURL: URL) async throws {
        let generator = AVAssetImageGenerator(asset: AVURLAsset(url: videoURL))
        generator.appliesPreferredTrackTransform = true
        generator.requestedTimeToleranceBefore = .zero
        generator.requestedTimeToleranceAfter = .zero
        let image = try await generator.image(at: time).image

        guard let destination = CGImageDestinationCreateWithURL(photoURL as CFURL,
                                                                UTType.jpeg.identifier as CFString, 1, nil) else {
            throw AppError.conversionFailed("photo file")
        }
        // Key "17" in Apple's maker notes holds the Live Photo ID.
        let properties: [CFString: Any] = [
            kCGImagePropertyMakerAppleDictionary: ["17": identifier],
            kCGImageDestinationLossyCompressionQuality: 0.95
        ]
        CGImageDestinationAddImage(destination, image, properties as CFDictionary)
        guard CGImageDestinationFinalize(destination) else {
            throw AppError.conversionFailed("saving photo")
        }
    }
}
