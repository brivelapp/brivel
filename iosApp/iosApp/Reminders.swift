import Foundation
import SwiftUI
import UserNotifications
import Shared

/// Recordatorio diario opcional (VISION fase 3). iOS no deja calcular el texto al sonar, así que se programan los
/// próximos 7 días con lo que toca cada uno y se rehacen al abrir la app o tras cada cambio.
enum Reminders {
    static func requestAccess() async throws -> Bool {
        try await UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound])
    }

    static func reschedule(_ core: Shared.BrivelApp) {
        let center = UNUserNotificationCenter.current()
        let calendar = Calendar.current
        let now = Date()
        // Solo los del recordatorio: el de fin de descanso (RestAlert) se queda
        center.removePendingNotificationRequests(withIdentifiers: (0...7).compactMap { offset in
            calendar.date(byAdding: .day, value: offset, to: now).map { day in
                let p = calendar.dateComponents([.year, .month, .day], from: day)
                return String(format: "reminder-%04d-%02d-%02d", p.year!, p.month!, p.day!)
            }
        })
        guard let hour = core.data.reminderHour?.intValue else { return }
        for offset in 0..<7 {
            guard let day = calendar.date(byAdding: .day, value: offset, to: now),
                  let fire = calendar.date(bySettingHour: hour, minute: 0, second: 0, of: day), fire > now else { continue }
            let parts = calendar.dateComponents([.year, .month, .day], from: day)
            let date = String(format: "%04d-%02d-%02d", parts.year!, parts.month!, parts.day!)
            guard let text = try? core.reminderText(date: date) else { continue }  // descanso o ya hecho: no avisa
            let content = UNMutableNotificationContent()
            content.title = "Hoy toca"
            content.body = text
            content.sound = .default
            let trigger = UNCalendarNotificationTrigger(
                dateMatching: calendar.dateComponents([.year, .month, .day, .hour, .minute], from: fire), repeats: false)
            center.add(UNNotificationRequest(identifier: "reminder-\(date)", content: content, trigger: trigger))
        }
    }
}

/// Aviso de fin de descanso con la app cerrada o tapada: se programa al salir de la app (también en `.inactive`: una
/// llamada en banner no la pasa a segundo plano) con un descanso en marcha y se quita al volver (con la app delante ya
/// vibra ella). Como RestAlert.kt de Android. Sin `timeSensitive`: pide un derecho que la firma de SideStore no tiene.
enum RestAlert {
    private static let id = "rest"

    /// `date`: la sesión que abre al tocarlo (RestOpener). `exercise` y `set`: la serie que viene, para decirlo en el aviso.
    static func schedule(at end: Date, date: String, exercise: String?, set: Int) {
        cancel()
        let left = end.timeIntervalSinceNow
        guard left > 1 else { return }
        let content = UNMutableNotificationContent()
        content.title = RestKt.REST_DONE
        content.body = RestKt.restNextText(exercise: exercise, set: Int32(clamping: set))  // «Siguiente: serie 3 de Sentadilla», del núcleo
        content.sound = .default
        content.userInfo = ["date": date]
        UNUserNotificationCenter.current().add(UNNotificationRequest(identifier: id, content: content,
            trigger: UNTimeIntervalNotificationTrigger(timeInterval: left, repeats: false)))
    }

    static func cancel() {
        let center = UNUserNotificationCenter.current()
        center.removePendingNotificationRequests(withIdentifiers: [id])
        center.removeDeliveredNotifications(withIdentifiers: [id])
    }

    static func allowed() async -> Bool {
        await UNUserNotificationCenter.current().notificationSettings().authorizationStatus == .authorized
    }
}

/// Tocar «Descanso terminado» abre la sesión de ese día (UX T4, R4 P-04). Es el delegado de las notificaciones desde el
/// arranque (BrivelMain.init); con la app cerrada, la fecha espera a que AppModel ponga `open`.
final class RestOpener: NSObject, UNUserNotificationCenterDelegate {
    static let shared = RestOpener()
    private var pending: String?
    var open: ((String) -> Void)? {
        didSet { if let date = pending, let open { pending = nil; open(date) } }
    }

    // iOS lo llama en el hilo principal
    func userNotificationCenter(_ center: UNUserNotificationCenter, didReceive response: UNNotificationResponse,
                                withCompletionHandler completionHandler: @escaping () -> Void) {
        if let date = response.notification.request.content.userInfo["date"] as? String {
            if let open { open(date) } else { pending = date }
        }
        completionHandler()
    }
}

extension View {
    /// Notificaciones denegadas (UX T6, P12): el texto sale del núcleo y la alerta lleva a los ajustes de notificaciones de Brivel.
    func notificationsDeniedAlert(_ isPresented: Binding<Bool>) -> some View {
        alert(TextsKt.PERMISSION_NOTIFICATIONS_DENIED, isPresented: isPresented) {
            Button(TextsKt.PERMISSION_OPEN_SETTINGS_IOS) {
                if let url = URL(string: UIApplication.openNotificationSettingsURLString) { UIApplication.shared.open(url) }
            }
            Button("Ahora no", role: .cancel) {}
        }
    }
}
