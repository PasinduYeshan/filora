// Settings › Backup: the library, progress, history and settings to a file, and back from one.
import KinemaServices
import SwiftUI
import UniformTypeIdentifiers

private struct BackupDocument: FileDocument {
    static let readableContentTypes: [UTType] = [.json]
    let data: Data

    init(data: Data) { self.data = data }
    init(configuration: ReadConfiguration) throws { data = configuration.file.regularFileContents ?? Data() }
    func fileWrapper(configuration: WriteConfiguration) throws -> FileWrapper { FileWrapper(regularFileWithContents: data) }
}

struct BackupPage: View {
    private struct Outcome {
        let ok: Bool
        let title: String
        let detail: String
    }

    @Environment(AppModel.self) private var app
    @State private var document: BackupDocument?
    @State private var saving = false
    @State private var choosing = false
    @State private var busy = false
    @State private var outcome: Outcome?

    var body: some View {
        SettingsForm {
            if let outcome {
                Section {
                    Label {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(outcome.title)
                            Text(outcome.detail).font(.footnote).foregroundStyle(Palette.muted)
                        }
                    } icon: {
                        Image(systemName: outcome.ok ? "checkmark.circle.fill" : "exclamationmark.circle.fill")
                            .foregroundStyle(outcome.ok ? Palette.ok : Palette.error)
                    }
                }
            }
            Section {
                Button("Save a backup") { save() }
            } footer: {
                Text("A file with your watchlist, progress, history and settings. Filora on a TV or Android phone can use it too. Your keys are never in it.")
            }
            Section {
                Button("Restore from a file") { choosing = true }
                    // Its own modifier: two file sheets on one view, and only the last opens.
                    .fileImporter(isPresented: $choosing, allowedContentTypes: [.json, .plainText, .data]) { result in
                        switch result {
                        case .success(let url): Task { await restore(url) }
                        case .failure(let error): outcome = Outcome(ok: false, title: "Couldn't restore", detail: error.localizedDescription)
                        }
                    }
            } footer: {
                Text("Adds to what this \(Device.name) has and removes nothing. The backup's settings replace this \(Device.name)'s.")
            }
        }
        .disabled(busy)
        .settingsPage("Backup")
        .fileExporter(isPresented: $saving, document: document, contentType: .json, defaultFilename: Backup.fileName()) { result in
            document = nil
            switch result {
            case .success: outcome = Outcome(ok: true, title: "Backup saved", detail: "Keep the file somewhere other than this \(Device.name).")
            case .failure(let error): outcome = Outcome(ok: false, title: "Couldn't save the backup", detail: error.localizedDescription)
            }
        }
    }

    private func save() {
        outcome = nil
        do {
            document = BackupDocument(data: try Backup.write(library: app.library.state, prefs: app.settings.state))
            saving = true
        } catch {
            outcome = Outcome(ok: false, title: "Couldn't save the backup", detail: error.localizedDescription)
        }
    }

    private func restore(_ url: URL) async {
        busy = true
        outcome = nil
        defer { busy = false }
        let (library, settings, secrets) = (app.library, app.settings, app.secrets)
        let debrid = settings.state.debrid
        do {
            // Off the main thread: a file in iCloud Drive may have to download first.
            let restored = try await Task.detached {
                let scoped = url.startAccessingSecurityScopedResource()
                defer { if scoped { url.stopAccessingSecurityScopedResource() } }
                if let size = try url.resourceValues(forKeys: [.fileSizeKey]).fileSize, size > Backup.maxBytes {
                    throw BackupError(message: "This file is too large to be a Filora backup.")
                }
                return try Backup(reading: Data(contentsOf: url)).restore(library: library, settings: settings, secrets: secrets)
            }.value
            // The backup can name another debrid service when this device has no key yet.
            if settings.state.debrid != debrid { app.playback.onCredentialChanged() }
            outcome = Outcome(ok: true, title: "Backup restored", detail: restored.summary)
        } catch {
            outcome = Outcome(ok: false, title: "Couldn't restore", detail: error.localizedDescription)
        }
    }
}
