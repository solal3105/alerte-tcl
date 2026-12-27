import Foundation
import UserNotifications
import UIKit
import Shared

@MainActor
final class NotificationService: NSObject, ObservableObject {
    static let shared = NotificationService()

    /// Ce que demande la notification touchée, gardé jusqu'à ce que l'application l'ouvre : au lancement, elle arrive avant les écrans.
    @Published private(set) var touchedLink: WidgetLink?

    private let center = UNUserNotificationCenter.current()
    private let seenKeysKey = "notificationSeenKeys"
    /// Version 2 depuis le passage à une identité d'alerte tirée du contenu : les clés déjà vues
    /// portaient l'ancien numéro de rang, il faut donc réapprendre le silence une fois.
    private let baselineDoneKey = "notifBaselineDone.v2"
    /// Dans une notification, le nom de sa ligne.
    private static let lineKey = "line"
    
    private override init() {
        super.init()
        registerNotificationCategories()
    }

    /// Écoute les notifications touchées. À appeler avant la fin du lancement : celle qui ouvre l'application n'est transmise qu'à qui
    /// l'écoute déjà.
    func listen() { center.delegate = self }

    /// La notification touchée a été ouverte.
    func forgetTouchedLink() { touchedLink = nil }

    private func registerNotificationCategories() {
        let alertCategory = UNNotificationCategory(
            identifier: "TCL_ALERT",
            actions: [],
            intentIdentifiers: [],
            options: []
        )
        center.setNotificationCategories([alertCategory])
    }
    
    // MARK: - Permission Management
    
    /// Demande au téléphone le droit d'envoyer des notifications, au moment où l'on suit une ligne ; sans question si la
    /// personne a déjà répondu.
    func requestPermission() async {
        do {
            let granted = try await center.requestAuthorization(options: [.alert, .sound, .badge])
            AppLogger.debug("✅ Notifications: Permission \(granted ? "accordée" : "refusée")")
        } catch {
            AppLogger.error("Notifications: Erreur permission - \(error)", category: .notifications)
        }
    }

    // MARK: - Alert Notifications

    /// Applique la règle commune (`AlertNotifications`) : premier passage silencieux, puis une
    /// notification par alerte et par phase (annoncée, en cours) pour les lignes abonnées.
    func processNewAlerts(_ alerts: [TCLAlert], subscriptionService: SubscriptionService) {
        let subscriptions = subscriptionService.subscriptions
        guard !subscriptions.isEmpty else { return }
        let rules = AlertNotifications.shared
        let sharedAlerts = alerts.map(\.shared)
        let defaults = UserDefaults.standard

        if !defaults.bool(forKey: baselineDoneKey) {
            let baseline = rules.baselineKeys(alerts: sharedAlerts, subscriptions: subscriptions)
            saveSeen(rules.remember(seenKeys: [], newKeys: Array(baseline)))
            defaults.set(true, forKey: baselineDoneKey)
            AppLogger.debug("ℹ️ Notifications: baseline (\(baseline.count / 2) alertes silencieuses)")
            return
        }

        let pending = rules.pending(
            alerts: sharedAlerts,
            subscriptions: subscriptions,
            seenKeys: Set(seenKeys),
            nowEpoch: Int64(Date().timeIntervalSince1970)
        )
        AppLogger.debug("📬 Notifications: \(pending.count) notification(s) à émettre")
        pending.forEach(schedule)
    }

    private func schedule(_ pending: AlertNotifications.Pending) {
        let alert = pending.alert
        let rules = AlertNotifications.shared
        let content = UNMutableNotificationContent()
        content.title = rules.title(alert: alert, phase: pending.phase)
        content.subtitle = rules.subtitle(alert: alert, phase: pending.phase)
        content.body = alert.message
        content.sound = .default
        content.categoryIdentifier = "TCL_ALERT"
        content.threadIdentifier = "tcl-alerts-\(alert.ligneCom)"
        content.userInfo = [Self.lineKey: LinesHub.shared.lineOf(alert: alert), "type": "tcl_alert"]

        let request = UNNotificationRequest(
            identifier: "alert-\(alert.id)-\(pending.phase.name)",
            content: content,
            trigger: UNTimeIntervalNotificationTrigger(timeInterval: 1, repeats: false)
        )
        let key = pending.key
        let title = content.title
        center.add(request) { [weak self] error in
            Task { @MainActor [weak self] in
                guard let self else { return }
                if let error {
                    AppLogger.debug("❌ Notifications: Erreur planification - \(error)")
                } else {
                    self.saveSeen(AlertNotifications.shared.remember(seenKeys: self.seenKeys, newKeys: [key]))
                    self.updateBadgeCount()
                    AppLogger.debug("✅ Notifications: \(title) planifiée")
                }
            }
        }
    }

    // MARK: - Deduplication

    private var seenKeys: [String] {
        UserDefaults.standard.stringArray(forKey: seenKeysKey) ?? []
    }

    private func saveSeen(_ keys: [String]) {
        UserDefaults.standard.set(keys, forKey: seenKeysKey)
    }

    // MARK: - Badge Management
    
    func updateBadgeCount() {
        Task {
            let pending = await center.pendingNotificationRequests()
            let delivered = await center.deliveredNotifications()
            let count = pending.filter { $0.content.userInfo["type"] as? String == "tcl_alert" }.count
                + delivered.filter { $0.request.content.userInfo["type"] as? String == "tcl_alert" }.count
            do {
                try await center.setBadgeCount(count)
            } catch {
                AppLogger.error("Notifications: Erreur mise à jour badge - \(error)", category: .notifications)
            }
        }
    }

    func clearBadge() {
        Task {
            do {
                try await center.setBadgeCount(0)
            } catch {
                AppLogger.error("Notifications: Erreur réinitialisation badge - \(error)", category: .notifications)
            }
        }
    }
}

// MARK: - UNUserNotificationCenterDelegate

extension NotificationService: @preconcurrency UNUserNotificationCenterDelegate {
    func userNotificationCenter(_ center: UNUserNotificationCenter, willPresent notification: UNNotification, withCompletionHandler completionHandler: @escaping (UNNotificationPresentationOptions) -> Void) {
        // Afficher la notification même si l'app est au premier plan
        completionHandler([.banner, .sound, .badge])
    }
    
    /// Une notification ouvre la page de sa ligne. Celles d'une version d'avant n'en disent pas le nom : elles ouvrent « Lignes et horaires ».
    func userNotificationCenter(_ center: UNUserNotificationCenter, didReceive response: UNNotificationResponse, withCompletionHandler completionHandler: @escaping () -> Void) {
        let line = response.notification.request.content.userInfo[Self.lineKey] as? String
        touchedLink = line.map(WidgetLink.line) ?? .traffic
        completionHandler()
    }
}
