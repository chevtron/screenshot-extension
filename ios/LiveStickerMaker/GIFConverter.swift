import AVFoundation
import ImageIO
import CoreGraphics
import UniformTypeIdentifiers

/// Turns an animated GIF into an ordinary video file.
enum GIFConverter {
    /// Very short GIFs are repeated until the video is at least this long.
    static let minimumVideoLength: Double = 3
    /// Small GIFs are enlarged so stickers don't look blurry.
    static let smallestLongSide: CGFloat = 720
    static let largestLongSide: CGFloat = 1920

    static func makeVideo(fromGIF gifURL: URL) async throws -> URL {
        guard let source = CGImageSourceCreateWithURL(gifURL as CFURL, nil) else {
            throw AppError.gifUnreadable
        }
        let frameCount = CGImageSourceGetCount(source)
        guard frameCount > 1 else {
            throw AppError.unsupportedFile // a single-frame GIF is just a still picture
        }

        let delays = (0..<frameCount).map { frameDelay(source: source, index: $0) }
        let oneLoop = delays.reduce(0, +)
        let loops = min(10, max(1, Int((minimumVideoLength / oneLoop).rounded(.up))))

        guard let first = CGImageSourceCreateImageAtIndex(source, 0, nil) else {
            throw AppError.gifUnreadable
        }
        let size = outputSize(for: CGSize(width: first.width, height: first.height))

        let outputURL = TempFiles.newURL(extension: "mov")
        let writer = try AVAssetWriter(outputURL: outputURL, fileType: .mov)
        let input = AVAssetWriterInput(mediaType: .video, outputSettings: [
            AVVideoCodecKey: AVVideoCodecType.h264,
            AVVideoWidthKey: Int(size.width),
            AVVideoHeightKey: Int(size.height)
        ])
        input.expectsMediaDataInRealTime = false
        let adaptor = AVAssetWriterInputPixelBufferAdaptor(assetWriterInput: input, sourcePixelBufferAttributes: [
            kCVPixelBufferPixelFormatTypeKey as String: kCVPixelFormatType_32BGRA,
            kCVPixelBufferWidthKey as String: Int(size.width),
            kCVPixelBufferHeightKey as String: Int(size.height)
        ])
        guard writer.canAdd(input) else { throw AppError.conversionFailed("GIF video setup") }
        writer.add(input)

        guard writer.startWriting() else {
            throw AppError.conversionFailed(writer.error?.localizedDescription ?? "GIF writer")
        }
        writer.startSession(atSourceTime: .zero)

        var time = 0.0
        for _ in 0..<loops {
            for index in 0..<frameCount {
                try Task.checkCancellation()
                guard let image = CGImageSourceCreateImageAtIndex(source, index, nil) else { continue }
                while !input.isReadyForMoreMediaData {
                    try await Task.sleep(nanoseconds: 5_000_000)
                }
                guard let buffer = makePixelBuffer(from: image, size: size, pool: adaptor.pixelBufferPool) else {
                    throw AppError.conversionFailed("GIF frame")
                }
                let presentationTime = CMTime(seconds: time, preferredTimescale: 600)
                if !adaptor.append(buffer, withPresentationTime: presentationTime) {
                    throw AppError.conversionFailed(writer.error?.localizedDescription ?? "GIF frame")
                }
                time += delays[index]
            }
        }

        input.markAsFinished()
        writer.endSession(atSourceTime: CMTime(seconds: time, preferredTimescale: 600))
        await writer.finishWriting()
        guard writer.status == .completed else {
            throw AppError.conversionFailed(writer.error?.localizedDescription ?? "GIF video")
        }
        return outputURL
    }

    /// How long one GIF frame is shown, the same way web browsers treat it.
    private static func frameDelay(source: CGImageSource, index: Int) -> Double {
        guard let properties = CGImageSourceCopyPropertiesAtIndex(source, index, nil) as? [CFString: Any],
              let gif = properties[kCGImagePropertyGIFDictionary] as? [CFString: Any] else {
            return 0.1
        }
        let delay = (gif[kCGImagePropertyGIFUnclampedDelayTime] as? Double)
            ?? (gif[kCGImagePropertyGIFDelayTime] as? Double)
            ?? 0.1
        return delay < 0.02 ? 0.1 : delay
    }

    private static func outputSize(for size: CGSize) -> CGSize {
        let longSide = max(size.width, size.height, 1)
        var scale: CGFloat = 1
        if longSide < smallestLongSide { scale = smallestLongSide / longSide }
        if longSide > largestLongSide { scale = largestLongSide / longSide }
        // Video encoders need even numbers for width and height.
        func even(_ value: CGFloat) -> CGFloat { max(2, (value * scale / 2).rounded() * 2) }
        return CGSize(width: even(size.width), height: even(size.height))
    }

    private static func makePixelBuffer(from image: CGImage, size: CGSize, pool: CVPixelBufferPool?) -> CVPixelBuffer? {
        var buffer: CVPixelBuffer?
        if let pool {
            CVPixelBufferPoolCreatePixelBuffer(nil, pool, &buffer)
        } else {
            CVPixelBufferCreate(nil, Int(size.width), Int(size.height), kCVPixelFormatType_32BGRA,
                                [kCVPixelBufferCGImageCompatibilityKey: true,
                                 kCVPixelBufferCGBitmapContextCompatibilityKey: true] as CFDictionary,
                                &buffer)
        }
        guard let buffer else { return nil }

        CVPixelBufferLockBaseAddress(buffer, [])
        defer { CVPixelBufferUnlockBaseAddress(buffer, []) }

        guard let context = CGContext(
            data: CVPixelBufferGetBaseAddress(buffer),
            width: Int(size.width),
            height: Int(size.height),
            bitsPerComponent: 8,
            bytesPerRow: CVPixelBufferGetBytesPerRow(buffer),
            space: CGColorSpaceCreateDeviceRGB(),
            bitmapInfo: CGImageAlphaInfo.premultipliedFirst.rawValue | CGBitmapInfo.byteOrder32Little.rawValue
        ) else { return nil }

        // Transparent parts of the GIF become white.
        let rect = CGRect(origin: .zero, size: size)
        context.setFillColor(CGColor(red: 1, green: 1, blue: 1, alpha: 1))
        context.fill(rect)
        context.interpolationQuality = .high
        context.draw(image, in: rect)
        return buffer
    }
}
