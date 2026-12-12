// Settings, from android/.../ui/SettingsScreen.kt at 5570daf, as an iPad form.
import KinemaCore
import KinemaServices
import SwiftUI

private let INTRODB_NOTE =
    "Times come from IntroDB, a shared list kept by viewers, and also say when the credits start. It gets the IMDb ID, season and episode you play."

/// Every setting in one form, in the TV app's groups. Keys are pasted straight in.
struct SettingsScreen: View {
    @Environment(AppModel.self) private var app

    var body: some View {
        let prefs = app.settings.state
        Form {
            // Debrid account
            Section {
                Picker("Service", selection: binding(\.debrid)) {
                    ForEach(DebridService.allCases, id: \.self) { Text($0.label).tag($0) }
                }
                let secret: Secret = prefs.debrid == .realDebrid ? .realDebrid : .allDebrid
                AccountCard(
                    secret: secret,
                    check: { [app] in try await app.playback.check(prefs.debrid) },
                    help: secret == .realDebrid
                        ? "Get your token at real-debrid.com/apitoken, then paste it here."
                        : "Create an API key at alldebrid.com/apikeys, then paste it here.",
                    onChanged: { [app] in app.playback.onCredentialChanged() }
                )
                .id(secret)
            } header: {
                SectionHeader(title: "Debrid account", body: "Sources play through your own debrid account.")
            }

            // Sources
            Section {
                Picker("Indexer", selection: binding(\.indexer)) {
                    ForEach(Indexer.allCases, id: \.self) { Text($0.label).tag($0) }
                }
            } header: {
                SectionHeader(title: "Sources", body: "One public indexer is asked for streams. No account details are sent to it.")
            }

            // Catalog
            Section {
                Picker("Browse and search with", selection: Binding(
                    get: { prefs.providers.first ?? .cinemeta },
                    set: { first in app.settings.update { var p = $0; p.providers = [first] + p.providers.filter { $0 != first }; return p } }
                )) {
                    ForEach(MetadataProvider.allCases, id: \.self) { Text("\($0.label) first").tag($0) }
                }
                AccountCard(
                    secret: .tmdb,
                    check: { [app] in try await app.catalog.checkTmdb() },
                    help: "Copy the API Read Access Token from themoviedb.org/settings/api. "
                        + "This product uses the TMDB API but is not endorsed or certified by TMDB.",
                    title: "TMDB account (optional)"
                )
            } header: {
                SectionHeader(title: "Catalog", body: "The first provider runs browse and search; the other only fills in missing details.")
            }

            // Playback
            Section {
                Picker(selection: binding(\.playMode)) {
                    ForEach(PlayMode.allCases, id: \.self) { mode in
                        VStack(alignment: .leading) {
                            Text(mode.label)
                            Text(mode.help).font(.footnote).foregroundStyle(Palette.muted)
                        }
                        .tag(mode)
                    }
                } label: {
                    Text("When you press Play")
                }
                .pickerStyle(.navigationLink)
                Toggle(isOn: binding(\.autoplayNext)) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text("Play the next episode")
                        Text("Counts down from 10 when the credits start.").font(.footnote).foregroundStyle(Palette.muted)
                    }
                }
                Picker(selection: binding(\.skipMode)) {
                    ForEach(SkipMode.allCases, id: \.self) { mode in
                        VStack(alignment: .leading) {
                            Text(mode.label)
                            Text(mode.help).font(.footnote).foregroundStyle(Palette.muted)
                        }
                        .tag(mode)
                    }
                } label: {
                    VStack(alignment: .leading, spacing: 2) {
                        Text("Skip intros and recaps")
                        Text(prefs.skipMode == .off ? prefs.skipMode.help : "Times come from IntroDB, which gets the episode you play.")
                            .font(.footnote).foregroundStyle(Palette.muted)
                    }
                }
                .pickerStyle(.navigationLink)
                Toggle(isOn: binding(\.externalPlayer)) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text("External player")
                        Text("Opens sources in VLC or Infuse instead. That app gets the debrid link, and progress isn't tracked.")
                            .font(.footnote).foregroundStyle(Palette.muted)
                    }
                }
            } header: {
                SectionHeader(title: "Playback", body: nil)
            } footer: {
                Text(INTRODB_NOTE)
            }

            SubtitlesSection()

            Section {
                AboutCard()
            } header: {
                SectionHeader(title: "About", body: nil)
            }
        }
        .formStyle(.grouped)
        .scrollContentBackground(.hidden)
        .background(Palette.background)
        .navigationTitle("Settings")
    }

    private func binding<T>(_ key: WritableKeyPath<Prefs, T>) -> Binding<T> {
        Binding(
            get: { app.settings.state[keyPath: key] },
            set: { value in app.settings.update { var p = $0; p[keyPath: key] = value; return p } }
        )
    }
}

struct SectionHeader: View {
    let title: String
    let body_: String?

    init(title: String, body: String?) {
        self.title = title
        self.body_ = body
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(title).font(.title3.weight(.semibold)).foregroundStyle(Palette.text).textCase(nil)
            if let body_ { Text(body_).font(.footnote).foregroundStyle(Palette.muted).textCase(nil) }
        }
        .padding(.top, 10)
    }
}

/// Subtitles and audio: languages in order, the audio language, the style, and OpenSubtitles.
private struct SubtitlesSection: View {
    @Environment(AppModel.self) private var app
    @State private var picking: Picking?
    @State private var hasKey = false

    private enum Picking: String, Identifiable {
        case subtitle, audio
        var id: String { rawValue }
    }

    var body: some View {
        let prefs = app.settings.state
        let codes = prefs.subtitleLanguages
        Section {
            Toggle(isOn: Binding(get: { prefs.autoSubtitles }, set: { on in update { $0.autoSubtitles = on } })) {
                VStack(alignment: .leading, spacing: 2) {
                    Text("Subtitles on when available")
                    Text("Forced subtitles for foreign dialogue always show.").font(.footnote).foregroundStyle(Palette.muted)
                }
            }
        } header: {
            SectionHeader(title: "Subtitles and audio", body: "While watching, change tracks with the captions button in the player controls.")
        }

        Section {
            ForEach(Array(codes.enumerated()), id: \.element) { i, code in
                HStack {
                    Text("\(i + 1)").foregroundStyle(Palette.muted).frame(width: 22)
                    Text(name(code))
                }
            }
            .onMove { from, to in
                update { p in
                    var list = p.subtitleLanguages
                    list.move(fromOffsets: from, toOffset: to)
                    p.subtitleLanguages = list
                }
            }
            .onDelete { offsets in
                // At least one language stays: search needs one.
                update { p in
                    var list = p.subtitleLanguages
                    list.remove(atOffsets: offsets)
                    if !list.isEmpty { p.subtitleLanguages = list }
                }
            }
            .deleteDisabled(codes.count <= 1)
            Button { picking = .subtitle } label: { Label("Add language", systemImage: "plus") }
        } header: {
            Text("Subtitle languages, most wanted first")
        } footer: {
            Text("Drag to reorder; swipe to remove.")
        }
        .environment(\.editMode, .constant(.active))

        Section("Audio language") {
            let shown: [String?] = [nil] + uniq(codes + [prefs.audioLanguage].compactMap { $0 })
            Picker("Audio language", selection: Binding(get: { prefs.audioLanguage }, set: { code in update { $0.audioLanguage = code } })) {
                ForEach(shown, id: \.self) { code in
                    Text(code.map(name) ?? "Video's default").tag(code)
                }
            }
            .pickerStyle(.inline)
            .labelsHidden()
            Button { picking = .audio } label: { Label("Other", systemImage: "globe") }
        }

        Section("Subtitle style") {
            HStack(spacing: Spacing.buttons) {
                ForEach(SubtitleStyle.allCases, id: \.self) { style in
                    StyleTile(style: style, selected: prefs.subtitleStyle == style) { update { $0.subtitleStyle = style } }
                }
            }
            .padding(.vertical, 6)
            Picker("Size", selection: Binding(get: { prefs.subtitleSize }, set: { size in update { $0.subtitleSize = size } })) {
                ForEach(SubtitleSize.allCases, id: \.self) { Text($0.label).tag($0) }
            }
            .pickerStyle(.segmented)
        }

        Section {
            AccountCard(
                secret: .openSubtitlesKey,
                check: { [app] in try await app.openSubtitles.checkKey() },
                help: "Finds subtitles from the player when a video has none in your language. Uses your own free API key, from API consumers in your opensubtitles.com profile.",
                onChanged: { [app] in
                    app.openSubtitles.reset()
                    hasKey = app.secrets.has(.openSubtitlesKey)
                },
                noun: "key",
                title: "OpenSubtitles (optional)"
            )
            if hasKey { LoginCard() }
        }
        .onAppear { hasKey = app.secrets.has(.openSubtitlesKey) }
        .sheet(item: $picking) { which in
            LanguagePicker(
                options: commonLanguages().filter { l in
                    which == .subtitle ? !codes.contains(l.code) : (l.code != prefs.audioLanguage && !codes.contains(l.code))
                },
                title: which == .subtitle ? "Add a subtitle language" : "Audio language"
            ) { code in
                if which == .subtitle {
                    update { $0.subtitleLanguages = uniq($0.subtitleLanguages + [code]) }
                } else {
                    update { $0.audioLanguage = code }
                }
            }
        }
    }

    private func name(_ code: String) -> String {
        commonLanguages().first { $0.code == code }?.name ?? languageName(code) ?? code.uppercased()
    }

    private func update(_ change: @escaping (inout Prefs) -> Void) {
        app.settings.update { var p = $0; change(&p); return p }
    }

    private func uniq(_ list: [String]) -> [String] {
        var seen = Set<String>()
        return list.filter { seen.insert($0).inserted }
    }
}

/// A searchable list of languages; picking one closes it.
private struct LanguagePicker: View {
    let options: [Language]
    let title: String
    let pick: (String) -> Void

    @Environment(\.dismiss) private var dismiss
    @State private var query = ""

    var body: some View {
        NavigationStack {
            List(options.filter { query.isEmpty || $0.name.localizedCaseInsensitiveContains(query) }, id: \.code) { l in
                Button {
                    pick(l.code)
                    dismiss()
                } label: {
                    Text(l.name).foregroundStyle(Palette.text)
                }
            }
            .searchable(text: $query, placement: .navigationBarDrawer(displayMode: .always))
            .navigationTitle(title)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } } }
        }
    }
}

/// A picture-like tile that shows the subtitle style it selects.
private struct StyleTile: View {
    let style: SubtitleStyle
    let selected: Bool
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            ZStack(alignment: .bottom) {
                LinearGradient(colors: [Color(hex: 0x5E6B4A), Color(hex: 0x9DA98A)], startPoint: .topLeading, endPoint: .bottomTrailing)
                Group {
                    if style == .shadow {
                        Text(style.label).font(.subheadline.bold()).foregroundStyle(.white)
                            .shadow(color: .black.opacity(0.8), radius: 4, y: 2)
                    } else {
                        Text(style.label).font(.subheadline).foregroundStyle(.white)
                            .padding(.horizontal, 8).padding(.vertical, 2).background(.black)
                    }
                }
                .padding(.bottom, 10)
            }
            .frame(width: 180, height: 72)
            .clipShape(RoundedRectangle(cornerRadius: 12))
            .overlay(RoundedRectangle(cornerRadius: 12).stroke(selected ? Palette.accent : Palette.outline, lineWidth: selected ? 2.5 : 1))
        }
        .buttonStyle(PressStyle())
    }
}
