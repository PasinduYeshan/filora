// Settings, from android/.../ui/SettingsScreen.kt at 5570daf, laid out for iPad: a sheet that
// opens with how each account stands and the choices changed most; the rest is one tap in.
import KinemaCore
import KinemaServices
import SwiftUI

private let INTRODB_NOTE =
    "Times come from IntroDB, a shared list kept by viewers, and also say when the credits start. It gets the IMDb ID, season and episode you play."

/// The pages one tap into Settings.
enum SettingsPage: Hashable {
    case debrid, tmdb, openSubtitles, subtitles, catalog, about
}

/// Settings as a sheet over every tab, with its own stack of pages.
struct SettingsSheet: View {
    @Environment(AppModel.self) private var app
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        @Bindable var app = app
        NavigationStack(path: $app.settingsPath) {
            SettingsHome()
                .toolbar {
                    ToolbarItem(placement: .confirmationAction) { Button("Done") { dismiss() } }
                }
                .navigationDestination(for: SettingsPage.self) { page in
                    switch page {
                    case .debrid: DebridPage()
                    case .tmdb: TmdbPage()
                    case .openSubtitles: OpenSubtitlesPage()
                    case .subtitles: SubtitlesPage()
                    case .catalog: CatalogPage()
                    case .about: AboutPage()
                    }
                }
        }
        .tint(Palette.accent)
    }
}

/// The first page: accounts and their state, then playback, then the rest with a summary of each.
private struct SettingsHome: View {
    @Environment(AppModel.self) private var app

    var body: some View {
        let prefs = app.settings.state
        let debrid = debridSecret(prefs)
        Form {
            Section {
                NavigationLink(value: SettingsPage.debrid) {
                    AccountRow(name: "Debrid", detail: prefs.debrid.label, secret: debrid, needed: true)
                }
                NavigationLink(value: SettingsPage.tmdb) {
                    AccountRow(name: "TMDB", detail: "optional", secret: .tmdb)
                }
                NavigationLink(value: SettingsPage.openSubtitles) {
                    AccountRow(name: "OpenSubtitles", detail: "optional", secret: .openSubtitlesKey)
                }
            } header: {
                Text("Accounts")
            } footer: {
                Text("Keys stay in this iPad's Keychain. Tap one to add, replace, check or remove it.")
            }

            Section("Watching") {
                NavigationLink {
                    ChoicePage(title: "When you press Play", options: PlayMode.allCases, selection: binding(\.playMode), label: \.label, help: \.help)
                } label: {
                    LabeledContent("When you press Play", value: prefs.playMode.label)
                }
                Toggle(isOn: binding(\.autoplayNext)) {
                    TwoLines("Play the next episode", "Counts down from 10 when the credits start.")
                }
                NavigationLink {
                    ChoicePage(title: "Skip intros and recaps", options: SkipMode.allCases, selection: binding(\.skipMode), label: \.label, help: \.help, footer: INTRODB_NOTE)
                } label: {
                    LabeledContent("Skip intros and recaps", value: prefs.skipMode.label)
                }
                Toggle(isOn: binding(\.externalPlayer)) {
                    TwoLines("External player", "Opens sources in VLC or Infuse instead. That app gets the debrid link, and progress isn't tracked.")
                }
            }

            Section("More") {
                NavigationLink(value: SettingsPage.subtitles) {
                    TwoLines("Subtitles and audio", subtitlesSummary(prefs))
                }
                NavigationLink(value: SettingsPage.catalog) {
                    TwoLines("Catalog and sources", "\((prefs.providers.first ?? .cinemeta).label) first · \(prefs.indexer.label)")
                }
                NavigationLink(value: SettingsPage.about) {
                    TwoLines("About Kinema", "Version \(appVersion) · credits and help")
                }
            }
        }
        .settingsPage("Settings")
        .task(id: debrid) {
            // Check the saved keys not checked yet, side by side, so each row can say where it stands.
            for secret in [debrid, Secret.tmdb, .openSubtitlesKey] where app.secrets.has(secret) && app.accountChecks[secret] == nil {
                Task { await app.checkAccount(secret) }
            }
        }
    }

    private func binding<T>(_ key: WritableKeyPath<Prefs, T>) -> Binding<T> {
        settingsBinding(app, key)
    }

    private func subtitlesSummary(_ prefs: Prefs) -> String {
        let names = prefs.subtitleLanguages.map(languageLabel)
        let languages = names.count > 2 ? names.prefix(2).joined(separator: ", ") + " +\(names.count - 2)" : names.joined(separator: ", ")
        return [prefs.autoSubtitles ? "On" : "Off", languages, "\(prefs.subtitleSize.label), \(prefs.subtitleStyle.label.lowercased())"]
            .filter { !$0.isEmpty }
            .joined(separator: " · ")
    }
}

/// An account in the list: its name, then where its key stands.
private struct AccountRow: View {
    let name: String
    let detail: String
    let secret: Secret
    /// Kinema can't play without it, so a missing key is shown in the accent colour.
    var needed = false

    @Environment(AppModel.self) private var app

    var body: some View {
        let _ = app.secrets.revision
        HStack(spacing: 10) {
            (Text(name) + Text("  ·  \(detail)").foregroundStyle(Palette.muted))
            Spacer(minLength: 8)
            state
        }
        // The status dot is a Label icon; keep the row's divider at the row's start, not at the dot.
        .alignmentGuide(.listRowSeparatorLeading) { _ in 0 }
    }

    @ViewBuilder private var state: some View {
        if !app.secrets.has(secret) {
            Text(needed ? "Not connected" : "Not added").foregroundStyle(needed ? Palette.accent : Palette.muted)
        } else {
            switch app.accountChecks[secret] {
            case .ok: Label { Text("Connected") } icon: { Circle().fill(Palette.ok).frame(width: 8, height: 8) }.foregroundStyle(Palette.ok)
            case .failed: Label { Text("Check failed") } icon: { Circle().fill(Palette.error).frame(width: 8, height: 8) }.foregroundStyle(Palette.error)
            case .checking: HStack(spacing: 6) { ProgressView().controlSize(.small); Text("Checking").foregroundStyle(Palette.muted) }
            case nil: Text("Saved").foregroundStyle(Palette.muted)
            }
        }
    }
}

/// A title with a quieter line under it.
private struct TwoLines: View {
    let title: String
    let detail: String

    init(_ title: String, _ detail: String) {
        self.title = title
        self.detail = detail
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(title)
            Text(detail).font(.footnote).foregroundStyle(Palette.muted)
        }
    }
}

/// One choice out of a few, each with a line saying what it does.
private struct ChoicePage<Option: Hashable>: View {
    let title: String
    let options: [Option]
    @Binding var selection: Option
    let label: (Option) -> String
    let help: (Option) -> String
    var footer: String? = nil

    var body: some View {
        Form {
            Section {
                ForEach(options, id: \.self) { option in
                    Button { selection = option } label: {
                        HStack(spacing: 12) {
                            VStack(alignment: .leading, spacing: 2) {
                                Text(label(option)).foregroundStyle(Palette.text)
                                Text(help(option)).font(.footnote).foregroundStyle(Palette.muted)
                            }
                            Spacer(minLength: 8)
                            if option == selection {
                                Image(systemName: "checkmark").fontWeight(.semibold).foregroundStyle(Palette.accent)
                            }
                        }
                        .contentShape(Rectangle())
                    }
                    .accessibilityAddTraits(option == selection ? .isSelected : [])
                }
            } footer: {
                if let footer { Text(footer) }
            }
        }
        .settingsPage(title)
    }
}

private struct DebridPage: View {
    @Environment(AppModel.self) private var app

    var body: some View {
        let prefs = app.settings.state
        let secret = debridSecret(prefs)
        Form {
            Section {
                Picker("Service", selection: settingsBinding(app, \.debrid)) {
                    ForEach(DebridService.allCases, id: \.self) { Text($0.label).tag($0) }
                }
                .pickerStyle(.segmented)
                .listRowBackground(Color.clear)
                .listRowInsets(EdgeInsets())
            } footer: {
                Text("Sources play through your own debrid account.")
            }
            Section {
                AccountCard(
                    secret: secret,
                    help: secret == .realDebrid
                        ? "Get your token at real-debrid.com/apitoken, then paste it here."
                        : "Create an API key at alldebrid.com/apikeys, then paste it here.",
                    onChanged: { [app] in app.playback.onCredentialChanged() }
                )
                .id(secret)
            }
        }
        .settingsPage("Debrid")
    }
}

private struct TmdbPage: View {
    var body: some View {
        Form {
            Section {
                AccountCard(
                    secret: .tmdb,
                    help: "Copy the long API Read Access Token from themoviedb.org/settings/api, not the shorter API Key."
                )
            } footer: {
                Text("Adds Trending, Top rated, cast, More like this and more filters. This product uses the TMDB API but is not endorsed or certified by TMDB.")
            }
        }
        .settingsPage("TMDB")
    }
}

private struct OpenSubtitlesPage: View {
    @Environment(AppModel.self) private var app

    var body: some View {
        let _ = app.secrets.revision
        Form {
            Section {
                AccountCard(
                    secret: .openSubtitlesKey,
                    help: "Finds subtitles from the player when a video has none in your language. Uses your own free API key, from API consumers in your opensubtitles.com profile.",
                    onChanged: { [app] in app.openSubtitles.reset() },
                    noun: "key"
                )
            }
            if app.secrets.has(.openSubtitlesKey) {
                Section {
                    LoginCard()
                } header: {
                    Text("Sign in")
                }
            }
        }
        .settingsPage("OpenSubtitles")
    }
}

private struct SubtitlesPage: View {
    var body: some View {
        Form { SubtitlesSection() }.settingsPage("Subtitles and audio")
    }
}

private struct CatalogPage: View {
    @Environment(AppModel.self) private var app

    var body: some View {
        let prefs = app.settings.state
        Form {
            Section {
                Picker("Browse and search with", selection: Binding(
                    get: { prefs.providers.first ?? .cinemeta },
                    set: { first in app.settings.update { var p = $0; p.providers = [first] + p.providers.filter { $0 != first }; return p } }
                )) {
                    ForEach(MetadataProvider.allCases, id: \.self) { Text("\($0.label) first").tag($0) }
                }
            } header: {
                Text("Catalog")
            } footer: {
                Text("The first provider runs browse and search; the other only fills in missing details.")
            }
            Section {
                Picker("Indexer", selection: settingsBinding(app, \.indexer)) {
                    ForEach(Indexer.allCases, id: \.self) { Text($0.label).tag($0) }
                }
            } header: {
                Text("Sources")
            } footer: {
                Text("One public indexer is asked for streams. No account details are sent to it.")
            }
        }
        .settingsPage("Catalog and sources")
    }
}

private struct AboutPage: View {
    var body: some View {
        Form { Section { AboutCard() } }.settingsPage("About Kinema")
    }
}

private extension View {
    /// The look every Settings page shares.
    func settingsPage(_ title: String) -> some View {
        formStyle(.grouped)
            .scrollContentBackground(.hidden)
            .background(Palette.background)
            .navigationTitle(title)
            .navigationBarTitleDisplayMode(.inline)
    }
}

@MainActor private func settingsBinding<T>(_ app: AppModel, _ key: WritableKeyPath<Prefs, T>) -> Binding<T> {
    Binding(
        get: { app.settings.state[keyPath: key] },
        set: { value in app.settings.update { var p = $0; p[keyPath: key] = value; return p } }
    )
}

private func debridSecret(_ prefs: Prefs) -> Secret {
    prefs.debrid == .realDebrid ? .realDebrid : .allDebrid
}

private var appVersion: String {
    Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "–"
}

private func languageLabel(_ code: String) -> String {
    commonLanguages().first { $0.code == code }?.name ?? languageName(code) ?? code.uppercased()
}

/// Subtitles and audio: on or off, languages in order, the audio language and the style.
private struct SubtitlesSection: View {
    @Environment(AppModel.self) private var app
    @State private var picking: Picking?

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
        } footer: {
            Text("While watching, change tracks with the captions button in the player controls.")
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

    private func name(_ code: String) -> String { languageLabel(code) }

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
