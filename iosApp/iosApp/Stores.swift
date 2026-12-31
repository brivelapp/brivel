import Foundation
import Security
import Shared

/// Los datos de la app, cada clave en su fichero (Application Support), solo en este iPhone: fuera de la copia de iCloud y del
/// ordenador, porque Apple no deja guardar ahí datos de salud (App Review 5.1.3), y cifrados por el sistema mientras el iPhone no
/// se haya desbloqueado tras encenderlo.
final class FileStore: KeyValueStore {
    private let defaults = UserDefaults.standard
    private let data = FileStore.folder("brivel")
    private let activities = FileStore.folder("activities")

    init() { moveFromDefaults() }

    /// Hasta el 2026-12-31 los datos iban en UserDefaults, que sí entra en la copia. Se traen una sola vez, y nunca encima de lo que
    /// ya hay aquí: UserDefaults puede tardar en borrar, y hacerle caso otra vez devolvería la app a datos viejos (CI 52936464701).
    private func moveFromDefaults() {
        let done = data.appendingPathComponent("traidos")
        guard !FileManager.default.fileExists(atPath: done.path) else { return }
        let launch = defaults.volatileDomain(forName: UserDefaults.argumentDomain)
        let old = defaults.dictionaryRepresentation().filter { $0.key.hasPrefix("brivel.") && launch[$0.key] == nil }
        for (key, value) in old {
            guard let text = value as? String, !FileManager.default.fileExists(atPath: file(key).path) else { continue }
            guard save(text, key) else { return }  // sin sitio: siguen donde estaban y se intenta la próxima vez
        }
        guard (try? Data().write(to: done)) != nil else { return }
        old.keys.forEach { defaults.removeObject(forKey: $0) }
    }

    private static func folder(_ name: String) -> URL {
        var url = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0].appendingPathComponent(name)
        try? FileManager.default.createDirectory(at: url, withIntermediateDirectories: true)
        var values = URLResourceValues()
        values.isExcludedFromBackup = true  // vale para todo lo de dentro
        try? url.setResourceValues(values)
        return url
    }

    private func file(_ key: String) -> URL {
        (key.hasPrefix("brivel.activity.") ? activities : data)
            .appendingPathComponent(key.replacingOccurrences(of: "[^A-Za-z0-9.-]", with: "_", options: .regularExpression))
    }

    private func save(_ value: String, _ key: String) -> Bool {
        (try? Data(value.utf8).write(to: file(key), options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication])) != nil
    }

    func read(key: String) -> String? {
        // Lo que se pasa al lanzar la app (`-brivel.data {}`, capturas del CI) manda y no se guarda
        if let launch = defaults.volatileDomain(forName: UserDefaults.argumentDomain)[key] { return launch as? String }
        return try? String(contentsOf: file(key), encoding: .utf8)
    }

    func write(key: String, value: String?) {
        if let value { _ = save(value, key) } else { try? FileManager.default.removeItem(at: file(key)) }
    }
}

/// La clave de intervals.icu en el Llavero de iOS, solo en este dispositivo y sin copia en iCloud.
final class KeychainStore: KeyValueStore {
    private let service = "app.brivel"

    private func query(_ key: String) -> [String: Any] {
        [kSecClass as String: kSecClassGenericPassword, kSecAttrService as String: service, kSecAttrAccount as String: key]
    }

    func read(key: String) -> String? {
        var q = query(key)
        q[kSecReturnData as String] = true
        q[kSecMatchLimit as String] = kSecMatchLimitOne
        var result: AnyObject?
        guard SecItemCopyMatching(q as CFDictionary, &result) == errSecSuccess, let data = result as? Data else { return nil }
        return String(data: data, encoding: .utf8)
    }

    func write(key: String, value: String?) {
        SecItemDelete(query(key) as CFDictionary)
        guard let value else { return }
        var q = query(key)
        q[kSecValueData as String] = Data(value.utf8)
        q[kSecAttrAccessible as String] = kSecAttrAccessibleWhenUnlockedThisDeviceOnly
        SecItemAdd(q as CFDictionary, nil)
    }
}
