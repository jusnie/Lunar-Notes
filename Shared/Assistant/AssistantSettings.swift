import Foundation
import Security

/// The assistant's settings. The on-device model is always tried first; a cloud model is used only when one is chosen,
/// with a key or, for a server of the person's own, an address. The key lives in the keychain, never in the notebook or
/// in iCloud; the address is a setting like any other.
enum AssistantSettings {
    static let enabledKey = "assistant.enabled"
    static let cloudKey = "assistant.cloud"
    /// The model chosen for each provider, by provider. Nil means the provider's own first choice.
    static let modelKey = "assistant.model"
    /// Where the custom server answers.
    static let addressKey = "assistant.address"
    /// Which shape of request the custom server takes: "auto" unless one is chosen or a test worked out which answers.
    static let styleKey = "assistant.style"

    /// Which cloud models the app can talk to, each with the endpoint and request it needs.
    enum Cloud: String, CaseIterable, Sendable, Identifiable {
        case openAI, anthropic
        /// A server of the person's own: OpenRouter, Groq, Ollama and the like. The address and the shape of the request
        /// come from settings, so anything that speaks either shape works. Its key is optional, as a server run on this
        /// device or the local network may want none.
        case custom

        var id: String { rawValue }

        var name: String {
            switch self {
            case .openAI: "OpenAI"
            case .anthropic: "Anthropic"
            case .custom: String(localized: "Custom Server")
            }
        }

        var keyHint: String {
            switch self {
            case .openAI: "sk-…"
            case .anthropic: "sk-ant-…"
            case .custom: String(localized: "Optional, often none")
            }
        }

        /// What is used until a model is picked from the key's own list.
        var defaultModel: String {
            switch self {
            case .openAI: "gpt-4o-mini"
            case .anthropic: "claude-3-5-haiku-latest"
            case .custom: ""
            }
        }

        /// A server of the person's own rather than one of the two built in.
        var isCustom: Bool { self == .custom }
    }

    /// How a custom server is spoken to. Two families cover nearly every server: OpenAI's `chat/completions` and
    /// Anthropic's `messages`, and `auto` works out which by asking.
    enum Wire: String, CaseIterable, Sendable, Identifiable {
        case auto, openAI, anthropic

        var id: String { rawValue }

        var name: String {
            switch self {
            case .auto: String(localized: "Work It Out")
            case .openAI: "OpenAI"
            case .anthropic: "Anthropic"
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
    @MainActor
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

    /// How the person wrote the custom server down.
    @MainActor
    static var address: String {
        get { UserDefaults.standard.string(forKey: addressKey) ?? "" }
        set { UserDefaults.standard.set(newValue, forKey: addressKey) }
    }

    /// The shape of request the custom server takes, or `auto` to take the one its address suggests.
    @MainActor
    static var style: Wire {
        get { UserDefaults.standard.string(forKey: styleKey).flatMap(Wire.init(rawValue:)) ?? .auto }
        set { UserDefaults.standard.set(newValue.rawValue, forKey: styleKey) }
    }

    /// Where the custom server answers, or nil while no address has been given.
    @MainActor
    static var customBase: URL? { CustomServer.base(from: address) }

    /// The custom server as the rest of the app reaches it: its address, and the shape of request to send it.
    @MainActor
    static var customTarget: CustomTarget? {
        guard let base = customBase else { return nil }
        return CustomTarget(base: base, wire: style == .auto ? CustomServer.suggested(base) : style)
    }
}

/// A server of the person's own, and the shape of request it takes.
struct CustomTarget: Sendable, Equatable {
    var base: URL
    var wire: AssistantSettings.Wire

    /// The other shape, for the one request that finds out a server prefers it.
    var other: CustomTarget {
        CustomTarget(base: base, wire: wire == .anthropic ? .openAI : .anthropic)
    }

    /// Where a question goes.
    var endpoint: URL { CustomServer.endpoint(base, wire) }
    /// Where its list of models is.
    var models: URL { CustomServer.models(base) }
}

/// The address of a server of the person's own, read the way people write one down.
enum CustomServer {
    /// "ollama", "localhost:11434", "http://localhost:11434/v1" and so on all become a base URL. A bare host, or one with
    /// a port, is taken to be plain HTTP on the local network, which is where a server run by hand usually is; anything
    /// else needs its scheme written out.
    static func base(from text: String) -> URL? {
        var written = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !written.isEmpty, !written.contains(" "), !written.contains("\n") else { return nil }
        // A pasted address with a path on it keeps its path; a query or fragment isn't part of a base.
        if let cut = written.firstIndex(where: { $0 == "?" || $0 == "#" }) { written = String(written[..<cut]) }
        if !written.contains("://") {
            guard looksLikeHost(written) else { return nil }
            written = "http://" + written
        }
        while written.hasSuffix("/") { written.removeLast() }
        guard let url = URL(string: written), let host = url.host(), !host.isEmpty,
              let scheme = url.scheme?.lowercased(), scheme == "http" || scheme == "https"
        else { return nil }
        return url
    }

    /// Whether the words before any path are a host one could reach: a name, or an address, each with an optional port.
    static func looksLikeHost(_ written: String) -> Bool {
        let host = written.split(separator: "/").first.map(String.init) ?? ""
        guard !host.isEmpty, !host.hasPrefix(":") else { return false }
        // An address written in brackets, as IPv6 is, keeps its brackets together: "[::1]:8080".
        if host.hasPrefix("["), let close = host.firstIndex(of: "]") {
            let inside = host[host.index(after: host.startIndex)..<close]
            let after = host[host.index(after: close)...]
            guard inside.contains(":"), !inside.contains("["), after.isEmpty || (after.hasPrefix(":") && after.dropFirst().allSatisfy(\.isNumber))
            else { return false }
            return true
        }
        let parts = host.split(separator: ":", omittingEmptySubsequences: false)
        guard parts.count <= 2 else { return false }
        // A port is digits, and "host:" is a half-written one, not a host.
        if parts.count == 2, !(parts[1].allSatisfy(\.isNumber)), !parts[1].isEmpty { return false }
        if parts.count == 2, parts[1].isEmpty { return false }
        let name = String(parts[0])
        // A name is labels of letters, digits and dashes, and no label leads or trails with a dash ("bad-.com").
        guard name != ".", name != "..", !name.hasPrefix(".") else { return false }
        return name.split(separator: ".", omittingEmptySubsequences: false).allSatisfy { label in
            !label.isEmpty && !label.hasPrefix("-") && !label.hasSuffix("-")
                && label.allSatisfy { $0.isLetter || $0.isNumber || $0 == "-" || $0 == "_" }
        }
    }

    /// The address a request goes to. A base that already ends in the API's own path is left alone; otherwise the
    /// family's path is added, so "https://openrouter.ai/api" works as well as "https://openrouter.ai/api/v1".
    static func endpoint(_ base: URL, _ wire: AssistantSettings.Wire) -> URL {
        path(base, wire == .anthropic ? "messages" : "chat/completions")
    }

    /// Where the list of models is: the base's `models`, which every server that speaks either family puts under `v1`.
    static func models(_ base: URL) -> URL {
        path(base, "models")
    }

    /// `leaf` under the base, with `v1` put before it exactly once. A base that already ends in `v1` only takes the
    /// leaf, and one that already ends in the leaf is left alone, so nothing is ever written twice.
    static func path(_ base: URL, _ leaf: String) -> URL {
        let path = base.path.lowercased()
        guard !path.hasSuffix(leaf) else { return base }
        let versioned = path.hasSuffix("/v1") || path.hasSuffix("/v1/")
        return base.appending(path: versioned ? leaf : "v1/" + leaf)
    }

    /// The shape an address suggests before anything has been tried: an address that names the Messages API is taken at
    /// its word, and nearly every other server speaks OpenAI's.
    static func suggested(_ base: URL) -> AssistantSettings.Wire {
        base.path.lowercased().contains("messages") ? .anthropic : .openAI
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
        let account: [String: Any] = [kSecAttrService as String: service, kSecAttrAccount as String: cloud.rawValue,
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
