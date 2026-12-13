import Foundation

/// A model the person's own key can reach, as the provider lists it.
struct CloudModel: Identifiable, Hashable, Sendable {
    var id: String
    /// What the provider calls it, tidied for reading.
    var name: String
    /// The provider's description, when it sends one that says something useful.
    var note: String?

    /// The provider marks a model retired when requests naming it fail.
    var isRetired = false

    /// Whether it can answer a question: chat, vision and text models can, embedding and audio models cannot.
    func canAnswer(_ cloud: AssistantSettings.Cloud) -> Bool {
        let name = id.lowercased()
        switch cloud {
        case .openAI:
            // The list has no type, so the models that do something other than answer are named out: embeddings,
            // moderation, speech, images, realtime and the families before Chat Completions. What is left answers.
            let other = ["embedding", "moderation", "whisper", "tts", "dall-e", "audio", "realtime", "transcribe",
                         "image", "sora", "search", "computer-use", "babbage", "davinci", "curie", "ada", "gpt-3.",
                         "gpt-4-", "omni-moderation"]
            // A fine-tune of a chat model answers too, and its own models are only ever its own.
            if name.hasPrefix("ft:") { return true }
            return !other.contains(where: name.contains) && !name.isEmpty
        case .anthropic:
            // The Messages API serves Claude. Claude 2 and Instant are retired.
            return name.hasPrefix("claude-") && !name.contains("instant") && !name.contains("claude-2")
        case .custom:
            // A server of the person's own lists what it serves, in whatever way it names it. Anything it offers is
            // taken at its word: it is the server that answers, and there is no other list to go by.
            return !name.isEmpty
        }
    }

    /// A name to read: the provider's display name, or its ID with the dashes opened up and its date dropped.
    static func readable(id: String, displayName: String?) -> String {
        let shown = displayName?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        if !shown.isEmpty { return shown }
        // "gpt-4o-mini-2024-07-18" reads as "GPT-4o mini"; "claude-3-5-sonnet-20241022" as "Claude 3.5 Sonnet".
        var kept: [String] = []
        for part in id.split(separator: "-").map(String.init) {
            // A date ends the name: 2024-07-18, or 20241022.
            if kept.count >= 2, Int(part) != nil, part.count == 4 || part.count == 8 || part.count == 2 { break }
            kept.append(part)
        }
        var words: [String] = []
        for (index, part) in kept.enumerated() {
            let lower = part.lowercased()
            if lower == "gpt" || lower == "chatgpt" {
                // "gpt" and what follows it are one word: GPT-4o, ChatGPT-4o.
                words.append(lower == "gpt" ? "GPT-" : "ChatGPT-")
            } else if lower.hasPrefix("o1") || lower.hasPrefix("o3") || lower.hasPrefix("o4") {
                // O3 Mini: the family keeps its capital, the tier its letters.
                words.append("O" + part.dropFirst())
            } else if ["codex", "claude", "gemini"].contains(lower) {
                words.append(lower.capitalized)
            } else if part.count == 1, Int(part) != nil, let last = words.last, last.allSatisfy(\.isNumber) {
                // "3" then "5" make "3.5".
                words[words.count - 1] = "\(last).\(part)"
            } else if ["sonnet", "opus", "haiku", "mini", "turbo", "pro", "nano"].contains(lower) {
                words.append(lower.capitalized)
            } else {
                words.append(part)
            }
        }
        // A word that ends in a dash takes the next one with it, as its ID has them.
        var joined = ""
        for word in words {
            if joined.hasSuffix("-") { joined += word }
            else if joined.isEmpty { joined = word }
            else { joined += " " + word }
        }
        return joined
    }
}

/// Asks the provider which models the key can use. Nothing here is answered from a list in the app: the list is the
/// key's own.
enum CloudModels {
    /// `-fakeModels` answers the list from a script, so the picker can be tried without a network or a key. It lives
    /// here, in Shared, because the widget builds this file too and it has no launch options of the app's.
    static var usesFakeModels: Bool {
        #if DEBUG
        ProcessInfo.processInfo.arguments.contains("-fakeModels")
        #else
        false
        #endif
    }

    /// Every model the key can answer with, newest first, or an error said in words.
    ///
    /// Anthropic pages its list, a hundred at a time as asked for here, so the pages are followed until the provider
    /// says it has no more: a person's key shouldn't be shown a fifth of what it can use.
    static func list(for cloud: AssistantSettings.Cloud, key: String) async throws -> [CloudModel] {
        #if DEBUG
        if usesFakeModels { return scripted(cloud) }
        #endif
        if cloud.isCustom { return try await custom(key: key) }
        var found: [CloudModel] = []
        var after: String?
        for _ in 0..<5 {
            let (data, response) = try await URLSession.shared.data(for: request(cloud, key: key, after: after))
            if let http = response as? HTTPURLResponse, !(200..<300).contains(http.statusCode) {
                throw AssistantError.transport(complaint(in: data) ?? String(localized: "The key was refused (%lld).", defaultValue: "The key was refused (\(http.statusCode))."))
            }
            found += parse(data, cloud: cloud)
            guard let page = page(data), page.hasMore, let next = page.lastID, next != after else { break }
            after = next
        }
        let answering = found.filter { $0.canAnswer(cloud) && !$0.isRetired }
        guard !answering.isEmpty else {
            throw AssistantError.transport(String(localized: "The key can't use any model that answers questions."))
        }
        // The provider sends newest first; a stable order keeps the list from moving about.
        return answering.sorted { $0.id > $1.id }
    }

    /// A server of the person's own, and what it says it serves.
    ///
    /// Many such servers list no models at all, and some refuse to list them without a key they don't need for a
    /// question. That isn't a failure worth stopping for: the list falls back to the one model chosen, so the picker
    /// still shows the model in force and the Test button is what says whether the server answers.
    static func custom(key: String) async throws -> [CloudModel] {
        guard let target = await AssistantSettings.customTarget else {
            throw AssistantError.transport(String(localized: "Add the server's address in Settings › Assistant."))
        }
        var request = URLRequest(url: target.models)
        request.httpMethod = "GET"
        request.timeoutInterval = 20
        if !key.isEmpty {
            request.setValue("Bearer \(key)", forHTTPHeaderField: "Authorization")
            request.setValue(key, forHTTPHeaderField: "x-api-key")
        }
        let chosen = await AssistantSettings.model(for: .custom)
        func fallback() -> [CloudModel] {
            chosen.isEmpty ? [] : [CloudModel(id: chosen, name: CloudModel.readable(id: chosen, displayName: nil), note: nil)]
        }
        guard let (data, response) = try? await URLSession.shared.data(for: request),
              let http = response as? HTTPURLResponse, (200..<300).contains(http.statusCode)
        else { return fallback() }
        let listed = parse(data, cloud: .custom).filter { $0.canAnswer(.custom) && !$0.isRetired }
        guard !listed.isEmpty else { return fallback() }
        return listed.sorted { $0.id > $1.id }
    }

    /// The page's cursor, for the providers that send one.
    static func page(_ data: Data) -> (hasMore: Bool, lastID: String?)? {
        guard let object = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              let hasMore = object["has_more"] as? Bool
        else { return nil }
        return (hasMore, object["last_id"] as? String)
    }

    static func request(_ cloud: AssistantSettings.Cloud, key: String, after: String? = nil) -> URLRequest {
        var request = URLRequest(url: endpoint(cloud, after: after))
        request.httpMethod = "GET"
        request.timeoutInterval = 20
        switch cloud {
        case .openAI, .custom:
            request.setValue("Bearer \(key)", forHTTPHeaderField: "Authorization")
        case .anthropic:
            request.setValue(key, forHTTPHeaderField: "x-api-key")
            request.setValue("2023-06-01", forHTTPHeaderField: "anthropic-version")
        }
        return request
    }

    /// Every endpoint but a custom server's, which is where the person pointed it.
    static func endpoint(_ cloud: AssistantSettings.Cloud, after: String? = nil) -> URL {
        switch cloud {
        case .custom:
            return URL(string: "about:blank")!
        case .openAI:
            // OpenAI lists every model in one answer, so there is nothing to page through.
            return URL(string: "https://api.openai.com/v1/models")!
        case .anthropic:
            var components = URLComponents(string: "https://api.anthropic.com/v1/models")!
            var items = [URLQueryItem(name: "limit", value: "100")]
            // Retired models fail when named, so they needn't be fetched at all.
            items.append(URLQueryItem(name: "lifecycle[]", value: "active"))
            items.append(URLQueryItem(name: "lifecycle[]", value: "deprecated"))
            if let after { items.append(URLQueryItem(name: "after_id", value: after)) }
            components.queryItems = items
            return components.url!
        }
    }

    /// Both providers answer with a `data` array of objects carrying an `id`; Anthropic adds the name, a lifecycle and a
    /// cursor, OpenAI a creation time. So one reading serves both, and `cloud` says whose answer it was.
    static func parse(_ data: Data, cloud: AssistantSettings.Cloud) -> [CloudModel] {
        guard let object = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
              let entries = object["data"] as? [[String: Any]]
        else { return [] }
        return entries.compactMap { (entry: [String: Any]) -> CloudModel? in
            guard let id = entry["id"] as? String else { return nil }
            let display = entry["display_name"] as? String
            var model = CloudModel(id: id, name: CloudModel.readable(id: id, displayName: display), note: nil)
            model.isRetired = (entry["lifecycle"] as? String) == "retired"
            return model
        }
    }

    #if DEBUG
    /// `-fakeModels`: what a key's list looks like, unasked, so a UI test can try the picker without a network or a key.
    static func scripted(_ cloud: AssistantSettings.Cloud) -> [CloudModel] {
        switch cloud {
        case .openAI: ["gpt-4o-mini", "gpt-4o", "gpt-5"].map { CloudModel(id: $0, name: CloudModel.readable(id: $0, displayName: nil), note: nil) }
        case .anthropic: ["claude-sonnet-4-20250514", "claude-3-5-haiku-latest"].map {
            CloudModel(id: $0, name: CloudModel.readable(id: $0, displayName: nil), note: nil)
        }
        case .custom: ["llama3.2", "qwen2.5:7b"].map {
            CloudModel(id: $0, name: CloudModel.readable(id: $0, displayName: nil), note: nil)
        }
        }
    }
    #endif

    /// The provider's own complaint, when it sends one.
    static func complaint(in data: Data) -> String? {
        guard let object = try? JSONSerialization.jsonObject(with: data) as? [String: Any] else { return nil }
        if let error = object["error"] as? [String: Any] {
            // Anthropic nests its words; OpenAI puts them at the top of the error.
            if let words = error["message"] as? String { return words }
        }
        if let words = object["message"] as? String { return words }
        return nil
    }
}
