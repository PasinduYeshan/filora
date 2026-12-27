import SwiftUI

@main
struct KinemaApp: App {
    @UIApplicationDelegateAdaptor private var delegate: AppDelegate
    @State private var app = AppModel()
    @Environment(\.scenePhase) private var phase

    var body: some Scene {
        WindowGroup {
            RootView()
                .environment(app)
                .preferredColorScheme(.dark)
                .tint(Palette.accent)
        }
        .onChange(of: phase, initial: true) { _, now in
            if now == .active {
                app.library.reread()
                app.settings.reread()
                app.secrets.reread()
            }
        }
    }
}
