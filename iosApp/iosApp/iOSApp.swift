import Sample
import SwiftUI

@main
struct iOSApp: App {
    var body: some Scene {
        WindowGroup { ComposeView().ignoresSafeArea() }
    }
}

struct ComposeView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        Provider_iosKt.MainViewController()
    }

    func updateUIViewController(_ controller: UIViewController, context: Context) {}
}
