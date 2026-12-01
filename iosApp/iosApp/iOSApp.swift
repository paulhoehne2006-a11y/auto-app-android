import SwiftUI
import Shared
import WidgetKit

/** Die App meldet neue Werte (Tank, Reichweite, Parkplatz) – dann das Widget neu zeichnen. */
private let widgetObserver = NotificationCenter.default.addObserver(
    forName: Notification.Name("AutoAppWidgetChanged"), object: nil, queue: .main
) { _ in WidgetCenter.shared.reloadAllTimelines() }

@main
struct iOSApp: App {
    init() { _ = widgetObserver }

    var body: some Scene {
        WindowGroup {
            ComposeView()
                .ignoresSafeArea()
                .background(Color("LaunchBackground").ignoresSafeArea())
        }
    }
}

struct ComposeView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        Platform_iosKt.MainViewController()
    }
    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}
