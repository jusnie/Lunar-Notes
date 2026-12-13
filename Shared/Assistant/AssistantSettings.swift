import Foundation
import Security

/// The assistant's settings. The on-device model is always tried first; a cloud model is used only when one is chosen
/// and a key is saved. The key lives in the keychain, never in the notebook or in iCloud.
enum AssistantSettings {
    static let enabledKey = "assistant.enabled"
    static let cloudKey = "assistant.cloud"
    /// The model chosen for each provider, by provider. Nil means the provider's own first choice.
    static let modelKey = "assistant.model"

    /// Which cloud models the app can talk to, each with the endpoint and request it needs.
    enum Cloud: String, CaseIterable, Sendable, Identifiable {
        case openAI, anthropic

        var id: String { rawValue }

        var name: String {
            switch self {
            case .openAI: "OpenAI"
            case .anthropic: "Anthropic"
            }
        }

        var keyHint: String {
            switch self {
            case .openAI: "sk-…"
            case .anthropic: "sk-ant-…"
            }
        }

        /// What is used until a model is picked from the key's own list.
        var defaultModel: String {
            switch self {
            case .openAI: "gpt-4o-mini"
            case .anthropic: "claude-3-5-haiku-latest"
            }
        }
    }

    @MainActor
    static var isEnabled: Bool { UserDefaults.standard.object(forKey: enabledKey) as? Bool ?? true }

    /// The cloud model chosen. When none is chosen the on-device model answers alone.
    @MainActor
    static var cloud: Cloud? {
        get { UserDefaults.standard.string(forKey: cloudKey).flatMap(Cloud.init(rawValue:)) }
        set { UserDefaults.standard.set(newValue?.rawValue, forKey: cloudKey) }
    }

    /// Whether the on-device model can answer on this device.
    static var onDeviceAvailable: Bool { OnDeviceAssistant.isAvailable }

    /// The model chosen for `cloud`, or the provider's first choice when none has been.
    @MainActor
    static func model(for cloud: Cloud) -> String {
        let saved = UserDefaults.standard.dictionary(forKey: modelKey) as? [String: String]
        return saved?[cloud.rawValue] ?? cloud.defaultModel
    }

    @MainActor
    static func setModel(_ model: String?, for cloud: Cloud) {
        var saved = UserDefaults.standard.dictionary(forKey: modelKey) as? [String: String] ?? [:]
        saved[cloud.rawValue] = model
        UserDefaults.standard.set(saved, forKey: modelKey)
    }
}

/// The keychain, one item per cloud model, kept out of backups and never synced.
enum AssistantKeys {
    private static let service = "com.yasuda.LunarNotes.assistant"

    @MainActor
    static func key(for cloud: AssistantSettings.Cloud) -> String? {
        var query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: service,
            kSecAttrAccount as String: cloud.rawValue,
            kSecReturnData as String: true,
            kSecMatchLimit as String: kSecMatchLimitOne
        ]
        var item: CFTypeRef?
        guard SecItemCopyMatching(query as CFDictionary, &item) == errSecSuccess,
              let data = item as? Data, let key = String(data: data, encoding: .utf8)
        else { return nil }
        query[kSecReturnData as String] = nil
        return key
    }

    @MainActor
    static func setKey(_ key: String?, for cloud: AssistantSettings.Cloud) {
        let account = [kSecAttrService as String: service, kSecAttrAccount as String: cloud.rawValue,
                       kSecClass as String: kSecClassGenericPassword]
        let trimmed = key?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        if trimmed.isEmpty {
            SecItemDelete(account as CFDictionary)
            return
        }
        let data = Data(trimmed.utf8)
        if SecItemUpdate(account as CFDictionary, [kSecValueData as String: data] as CFDictionary) != errSecSuccess {
            var add = account
            add[kSecValueData as String] = data
            add[kSecAttrAccessible as String] = kSecAttrAccessibleWhenUnlockedThisDeviceOnly
            SecItemAdd(add as CFDictionary, nil)
        }
    }

    @MainActor
    static func hasKey(for cloud: AssistantSettings.Cloud) -> Bool { key(for: cloud)?.isEmpty == false }
}
