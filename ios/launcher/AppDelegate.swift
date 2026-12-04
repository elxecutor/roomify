import UIKit
import RoomifyKit

@main
final class AppDelegate: UIResponder, UIApplicationDelegate {
    var window: UIWindow?

    func application(
        _ application: UIApplication,
        didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]?
    ) -> Bool {
        let window = UIWindow(frame: UIScreen.main.bounds)
        let lecturer = Bundle.main.bundleIdentifier?.hasSuffix(".lecturer") == true
        window.rootViewController = ScreenKt.makeRoomifyScreen(lecturer: lecturer)
        window.makeKeyAndVisible()
        self.window = window
        return true
    }
}
