import SwiftUI
import PhotosUI
import AVKit
import UniformTypeIdentifiers

struct ContentView: View {
    @StateObject private var model = StickerViewModel()
    @State private var pickerItem: PhotosPickerItem?
    @State private var showingFileImporter = false
    @State private var showingHelp = false

    var body: some View {
        NavigationStack {
            Group {
                switch model.stage {
                case .pickMedia:
                    pickView
                case .working(let message):
                    WorkingView(message: message)
                case .editing:
                    editView
                case .finished(let result):
                    finishedView(result)
                }
            }
            .padding()
            .safeAreaInset(edge: .bottom, spacing: 0) {
                if showsBanner {
                    BannerAdView()
                }
            }
            .navigationTitle("Live Sticker Maker")
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button {
                        showingHelp = true
                    } label: {
                        Label("How to make a sticker", systemImage: "questionmark.circle")
                    }
                }
                if model.stage != .pickMedia {
                    ToolbarItem(placement: .topBarLeading) {
                        Button("Start Over") {
                            pickerItem = nil
                            model.reset()
                        }
                        .disabled(model.isBusy)
                    }
                }
            }
            .sheet(isPresented: $showingHelp) {
                HelpView()
            }
            .alert("Something went wrong",
                   isPresented: Binding(get: { model.errorMessage != nil },
                                        set: { if !$0 { model.errorMessage = nil } })) {
                Button("OK", role: .cancel) { model.errorMessage = nil }
            } message: {
                Text(model.errorMessage ?? "")
            }
            .task {
                await AdsManager.shared.start()
            }
            .onChange(of: pickerItem) { _, newItem in
                guard let newItem else { return }
                Task { await model.load(pickerItem: newItem) }
            }
            .fileImporter(isPresented: $showingFileImporter,
                          allowedContentTypes: [.movie, .gif],
                          allowsMultipleSelection: false) { result in
                switch result {
                case .success(let urls):
                    if let url = urls.first {
                        Task { await model.load(fileURL: url) }
                    }
                case .failure(let error):
                    model.errorMessage = error.localizedDescription
                }
            }
        }
    }

    /// Banners go on the first two screens only, so the finished sticker screen stays clean.
    private var showsBanner: Bool {
        switch model.stage {
        case .pickMedia, .editing: return true
        case .working, .finished: return false
        }
    }

    // MARK: Step 1 – choose a video or GIF

    private var pickView: some View {
        VStack(spacing: 24) {
            Spacer()
            Image(systemName: "sparkles.rectangle.stack")
                .font(.system(size: 72))
                .foregroundStyle(.tint)
            Text("Turn a video or GIF into a Live Photo, then make it a moving sticker.")
                .font(.title3)
                .multilineTextAlignment(.center)

            PhotosPicker(selection: $pickerItem,
                         matching: .any(of: [.videos, .images]),
                         photoLibrary: .shared()) {
                Label("Choose from Photos", systemImage: "photo.on.rectangle")
                    .frame(maxWidth: .infinity)
            }
            .buttonStyle(.borderedProminent)
            .controlSize(.large)

            Button {
                showingFileImporter = true
            } label: {
                Label("Choose from Files", systemImage: "folder")
                    .frame(maxWidth: .infinity)
            }
            .buttonStyle(.bordered)
            .controlSize(.large)

            Text("Tip: GIFs saved from the web usually live in Files or Photos.")
                .font(.footnote)
                .foregroundStyle(.secondary)
            Spacer()
        }
        .frame(maxWidth: 500)
    }

    // MARK: Step 2 – pick which part to use

    private var editView: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 20) {
                if let player = model.player {
                    VideoPlayer(player: player)
                        .aspectRatio(model.videoAspectRatio, contentMode: .fit)
                        .frame(maxHeight: 420)
                        .clipShape(RoundedRectangle(cornerRadius: 12))
                        .frame(maxWidth: .infinity)
                }

                if model.sourceDuration > model.minimumClipLength {
                    VStack(alignment: .leading) {
                        Text("Length: \(model.clipLength, specifier: "%.1f") seconds")
                            .font(.headline)
                        Slider(value: $model.clipLength,
                               in: model.minimumClipLength...model.maximumClipLength,
                               step: 0.1)
                            .onChange(of: model.clipLength) { _, _ in model.clipSettingsChanged() }
                    }

                    if model.latestStart > 0 {
                        VStack(alignment: .leading) {
                            Text("Start at: \(model.clipStart, specifier: "%.1f") seconds")
                                .font(.headline)
                            Slider(value: $model.clipStart, in: 0...model.latestStart)
                                .onChange(of: model.clipStart) { _, _ in model.clipSettingsChanged() }
                        }
                    }
                } else {
                    Text("This clip is \(model.sourceDuration, specifier: "%.1f") seconds long, so all of it will be used.")
                        .foregroundStyle(.secondary)
                }

                Text("Live Photos are usually about 3 seconds. Pick the part where your subject is easy to see.")
                    .font(.footnote)
                    .foregroundStyle(.secondary)

                Button {
                    Task { await model.makeLivePhoto() }
                } label: {
                    Label("Make Live Photo", systemImage: "livephoto")
                        .frame(maxWidth: .infinity)
                }
                .buttonStyle(.borderedProminent)
                .controlSize(.large)
            }
            .frame(maxWidth: 600)
            .frame(maxWidth: .infinity)
        }
    }

    // MARK: Step 3 – preview and save

    private func finishedView(_ result: LivePhotoResult) -> some View {
        ScrollView {
            VStack(spacing: 20) {
                if let livePhoto = model.previewLivePhoto {
                    LivePhotoPreview(livePhoto: livePhoto)
                        .aspectRatio(livePhoto.size.width / max(livePhoto.size.height, 1), contentMode: .fit)
                        .frame(maxHeight: 420)
                        .clipShape(RoundedRectangle(cornerRadius: 12))
                    Text("Touch and hold the picture to play it.")
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                } else {
                    ProgressView("Loading preview…")
                        .frame(height: 200)
                }

                if model.didSave {
                    Label("Saved to your Photos!", systemImage: "checkmark.circle.fill")
                        .font(.title3.bold())
                        .foregroundStyle(.green)
                    StickerSteps()
                    Button("Make Another") {
                        pickerItem = nil
                        model.reset()
                    }
                    .buttonStyle(.borderedProminent)
                    .controlSize(.large)
                } else {
                    Button {
                        Task { await model.save(result) }
                    } label: {
                        Label("Save to Photos", systemImage: "square.and.arrow.down")
                            .frame(maxWidth: .infinity)
                    }
                    .buttonStyle(.borderedProminent)
                    .controlSize(.large)
                }
            }
            .frame(maxWidth: 600)
            .frame(maxWidth: .infinity)
        }
    }
}

private struct WorkingView: View {
    let message: String
    var body: some View {
        VStack(spacing: 16) {
            ProgressView()
                .controlSize(.large)
            Text(message)
                .font(.headline)
                .multilineTextAlignment(.center)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }
}

struct StickerSteps: View {
    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("Now make your sticker:")
                .font(.headline)
            step(1, "Open the Photos app and tap your new Live Photo.")
            step(2, "Touch and hold the person, pet or thing in the picture until it glows.")
            step(3, "Let go and tap “Add Sticker”.")
            step(4, "Make sure the sticker effect is set to “Live” so it moves.")
            step(5, "Find it in Messages: tap +, then Stickers.")
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding()
        .background(.thinMaterial, in: RoundedRectangle(cornerRadius: 12))
    }

    private func step(_ number: Int, _ text: String) -> some View {
        HStack(alignment: .firstTextBaseline, spacing: 8) {
            Text("\(number).").bold()
            Text(text)
        }
    }
}

private struct HelpView: View {
    @Environment(\.dismiss) private var dismiss
    @ObservedObject private var ads = AdsManager.shared
    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 20) {
                    Text("1. Choose a video or GIF.\n2. Pick the few seconds you want.\n3. Tap “Make Live Photo”, then “Save to Photos”.")
                    StickerSteps()
                    Text("Tips for good stickers")
                        .font(.headline)
                    Text("• A single subject on a plain background works best.\n• Keep the subject fully in view the whole time.\n• Short clips (2–3 seconds) make the smoothest stickers.")
                    if ads.isPrivacyOptionsRequired {
                        Button("Ad Privacy Choices") {
                            Task { await ads.showPrivacyOptions() }
                        }
                    }
                }
                .padding()
            }
            .navigationTitle("How it works")
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("Done") { dismiss() }
                }
            }
        }
    }
}
