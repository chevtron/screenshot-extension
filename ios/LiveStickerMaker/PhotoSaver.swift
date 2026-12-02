import Photos

enum PhotoSaver {
    /// Adds the photo + video pair to the photo library as one Live Photo.
    static func saveLivePhoto(_ result: LivePhotoResult) async throws {
        let status = await PHPhotoLibrary.requestAuthorization(for: .addOnly)
        guard status == .authorized || status == .limited else {
            throw AppError.notAllowedToSave
        }
        try await PHPhotoLibrary.shared().performChanges {
            let request = PHAssetCreationRequest.forAsset()
            let options = PHAssetResourceCreationOptions()
            options.shouldMoveFile = false
            request.addResource(with: .photo, fileURL: result.photoURL, options: options)
            request.addResource(with: .pairedVideo, fileURL: result.videoURL, options: options)
        }
    }
}
