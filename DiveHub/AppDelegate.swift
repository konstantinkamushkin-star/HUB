//
//  AppDelegate.swift
//  DiveHub — APNs token + notification tap → divehub:// deep links (Android FCM parity).
//

import UIKit
import UserNotifications
import GoogleSignIn

final class AppDelegate: NSObject, UIApplicationDelegate, UNUserNotificationCenterDelegate {
    func application(
        _ application: UIApplication,
        didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]? = nil
    ) -> Bool {
        // Must be set before returning so cold-start taps deliver `didReceive`.
        UNUserNotificationCenter.current().delegate = self

        // Coil parity: AsyncImage / URLSession.shared resign private media on 401/403.
        PrivateMediaResign.registerURLProtocolIfNeeded()

        if let raw = Bundle.main.object(forInfoDictionaryKey: "GIDClientID") as? String {
            let clientID = raw.trimmingCharacters(in: .whitespacesAndNewlines)
            if !clientID.isEmpty, !clientID.contains("YOUR_IOS_CLIENT_ID") {
                GIDSignIn.sharedInstance.configuration = GIDConfiguration(clientID: clientID)
            }
        }
        Task { @MainActor in
            PhotoEnhancementBackgroundService.shared.resumeIncompleteJobs()
            VideoEnhancementBackgroundService.shared.resumeIncompleteJobs()
        }

        // Rare path: remote notification in launchOptions without UN delegate delivery.
        if let remote = launchOptions?[.remoteNotification] as? [AnyHashable: Any],
           let url = DiveHubPushDeepLink.url(fromUserInfo: remote) {
            DiveHubDeepLinkBus.open(url)
        }

        return true
    }

    func applicationDidBecomeActive(_ application: UIApplication) {
        Task { @MainActor in
            PhotoEnhancementBackgroundService.shared.resumeIncompleteJobs()
            VideoEnhancementBackgroundService.shared.resumeIncompleteJobs()
        }
        // Reconcile home-screen badge with unread chat + notifications (APNs payload may lag).
        AppIconBadgeSync.syncFromServer()
    }

    func application(
        _ application: UIApplication,
        handleEventsForBackgroundURLSession identifier: String,
        completionHandler: @escaping () -> Void
    ) {
        if identifier == UVMVideoRequestBuilder.sessionIdentifier {
            UVMBackgroundVideoSession.shared.reconnect(completionHandler: completionHandler)
        } else {
            completionHandler()
        }
    }

    // OAuth callback обрабатывается только в DiveHubApp.onOpenURL — дубль здесь вызывал краш
    // «OIDExternalUserAgentSession after it already completed».

    func application(
        _ application: UIApplication,
        didRegisterForRemoteNotificationsWithDeviceToken deviceToken: Data
    ) {
        let token = deviceToken.map { String(format: "%02.2hhx", $0) }.joined()
        Task {
            await Self.uploadPushToken(token)
        }
    }

    func application(
        _ application: UIApplication,
        didFailToRegisterForRemoteNotificationsWithError error: Error
    ) {
        PushTokenStore.lastError = error.localizedDescription
        #if DEBUG
        print("APNs registration failed: \(error.localizedDescription)")
        #endif
    }

    // MARK: - UNUserNotificationCenterDelegate

    func userNotificationCenter(
        _ center: UNUserNotificationCenter,
        willPresent notification: UNNotification,
        withCompletionHandler completionHandler: @escaping (UNNotificationPresentationOptions) -> Void
    ) {
        completionHandler([.banner, .sound, .badge])
        // Foreground push — refresh absolute badge from unread totals (not APNs relative).
        AppIconBadgeSync.syncFromServer()
    }

    func userNotificationCenter(
        _ center: UNUserNotificationCenter,
        didReceive response: UNNotificationResponse,
        withCompletionHandler completionHandler: @escaping () -> Void
    ) {
        let userInfo = response.notification.request.content.userInfo
        if let url = DiveHubPushDeepLink.url(fromUserInfo: userInfo) {
            DiveHubDeepLinkBus.open(url)
        }
        completionHandler()
    }

    /// Upload (or retry) APNs token. Failures are persisted for later retry — not silent forever.
    static func uploadPushToken(_ token: String) async {
        guard !token.isEmpty else { return }
        guard AuthenticationService.shared.isAuthenticated else {
            PushTokenStore.markPending(token: token, error: "Not authenticated")
            return
        }
        if token == PushTokenStore.lastRegisteredToken { return }
        do {
            try await NetworkService.shared.registerPushDeviceToken(token)
            PushTokenStore.lastRegisteredToken = token
        } catch {
            PushTokenStore.markPending(token: token, error: NetworkError.userFacingMessage(error))
            #if DEBUG
            print("APNs token upload failed (queued for retry): \(error.localizedDescription)")
            #endif
        }
    }

    /// Call on foreground / after login when a prior POST failed.
    static func retryPendingPushTokenIfNeeded() {
        guard let pending = PushTokenStore.pendingToken, !pending.isEmpty else { return }
        Task { await uploadPushToken(pending) }
    }
}
