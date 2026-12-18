import Foundation

/// The assistant at a cloud model, used only when the person chooses one and saves their own key. Nothing is sent
/// until they ask a question, and only the notes on show and the question itself are sent.
struct CloudAssistant: AssistantProvider {
    let cloud: AssistantSettings.Cloud
    let key: String
    /// One of the models the key lists, or the provider's first choice until one is picked.
    let model: String
    /// Where a server of the person's own is, when that's the provider chosen.
    let target: CustomTarget?
    let autoStyle: Bool
    let source: AssistantSource = .cloud

    @MainActor
    init(cloud: AssistantSettings.Cloud, key: String) {
        self.cloud = cloud
        self.key = key
        self.model = AssistantSettings.model(for: cloud)
        self.target = cloud.isCustom ? AssistantSettings.customTarget : nil
        self.autoStyle = cloud.isCustom && AssistantSettings.style == .auto
    }

    func answer(_ request: AssistantRequest) async throws -> AssistantAnswer {
        let text = try await Self.send(body(for: request), cloud: cloud, key: key, target: target, autoStyle: autoStyle)
        return AssistantAnswer(lines: AssistantOutput.parse(text, for: request.task), source: .cloud)
    }

    /// OpenAI and Anthropic take the same three things in different shapes; this builds each. A custom server is built
    /// the shape it was found to speak.
    private func body(for request: AssistantRequest) -> Data {
        let instructions = AssistantPrompts.instructions(for: request.task)
        let prompt = AssistantPrompts.prompt(for: request)
        let object: [String: Any]
        switch target?.wire ?? Self.wire(for: cloud) {
        case .openAI, .auto:
            object = [
                "model": model,
                "messages": [["role": "system", "content": instructions],
                             ["role": "user", "content": prompt]],
                "temperature": 0.4
            ]
        case .anthropic:
            object = [
                "model": model,
                "max_tokens": 1400,
                "system": instructions,
                "messages": [["role": "user", "content": prompt]]
            ]
        }
        return (try? JSONSerialization.data(withJSONObject: object)) ?? Data()
    }

    /// The shape the built-in providers speak.
    private static func wire(for cloud: AssistantSettings.Cloud) -> AssistantSettings.Wire {
        cloud == .anthropic ? .anthropic : .openAI
    }

    /// A request to `url`, with the key in the place its provider puts it. A server of the person's own may want no key.
    static func request(_ url: URL, _ body: Data, wire: AssistantSettings.Wire, key: String) -> URLRequest {
        var request = URLRequest(url: url)
        request.httpMethod = "POST"
        request.httpBody = body
        request.timeoutInterval = 60
        request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        guard !key.isEmpty else { return request }
        switch wire {
        case .openAI, .auto: request.setValue("Bearer \(key)", forHTTPHeaderField: "Authorization")
        case .anthropic:
            request.setValue(key, forHTTPHeaderField: "x-api-key")
            request.setValue("2023-06-01", forHTTPHeaderField: "anthropic-version")
        }
        return request
    }

    static func url(for cloud: AssistantSettings.Cloud, target: CustomTarget?) -> URL? {
        if cloud.isCustom {
            guard let target else { return nil }
            return target.endpoint
        }
        return URL(string: cloud == .anthropic ? "https://api.anthropic.com/v1/messages"
                                               : "https://api.openai.com/v1/chat/completions")
    }

    private static func send(_ body: Data, cloud: AssistantSettings.Cloud, key: String,
                             target: CustomTarget?, autoStyle: Bool) async throws -> String {
        guard let url = url(for: cloud, target: target) else {
            throw AssistantError.transport(String(localized: "Add the server's address in Settings › Assistant."))
        }
        let wire = target?.wire ?? wire(for: cloud)
        // A server of the person's own is asked once in the shape it was left to be worked out to, and the shape it
        // prefers is what is kept for the questions after.
        if let target, cloud.isCustom, autoStyle {
            do {
                let text = try await once(body, at: url, wire: wire, key: key)
                return text
            } catch let first as AssistantError {
                // Only a request the server didn't recognise is worth asking again in the other shape; a model it
                // refused is refused either way, and asking twice would just take twice as long to say so.
                guard case .transport(let reason) = first, reason.contains("404") else { throw first }
                let text = try await once(body, at: target.other.endpoint, wire: target.other.wire, key: key)
                return text
            }
        }
        return try await once(body, at: url, wire: wire, key: key)
    }

    /// One request, and the words that come back.
    private static func once(_ body: Data, at url: URL, wire: AssistantSettings.Wire, key: String) async throws -> String {
        let (data, response) = try await URLSession.shared.data(for: request(url, body, wire: wire, key: key))
        if let http = response as? HTTPURLResponse, !(200..<300).contains(http.statusCode) {
            throw refusal(data, status: http.statusCode)
        }
        let text = reply(in: data, wire: wire)
        guard !text.isEmpty else { throw AssistantError.transport(String(localized: "The cloud model sent nothing back.")) }
        return text
    }

    /// A failed answer, in the provider's own words where it sends them rather than a bare code.
    static func refusal(_ data: Data, status: Int) -> AssistantError {
        let reason = message(in: data) ?? String(localized: "The cloud model answered %lld.", defaultValue: "The cloud model answered \(status).")
        if status == 404 || (status == 400 && reason.localizedCaseInsensitiveContains("model")) {
            return .transport(reason + " " + String(localized: "Pick another model in Settings › Assistant."))
        }
        return .transport(reason)
    }

    /// The words of the reply, whichever shape the provider puts them in.
    static func reply(in data: Data, wire: AssistantSettings.Wire) -> String {
        guard let object = try? JSONSerialization.jsonObject(with: data) as? [String: Any] else { return "" }
        switch wire {
        case .openAI, .auto:
            let choices = object["choices"] as? [[String: Any]]
            return choices?.first?["message"].flatMap { ($0 as? [String: Any])?["content"] as? String } ?? ""
        case .anthropic:
            let blocks = object["content"] as? [[String: Any]]
            return blocks?.compactMap { $0["text"] as? String }.joined(separator: "\n") ?? ""
        }
    }

    /// The provider's own complaint, when it sends one.
    static func message(in data: Data) -> String? {
        guard let object = try? JSONSerialization.jsonObject(with: data) as? [String: Any] else { return nil }
        if let error = object["error"] as? [String: Any], let words = error["message"] as? String { return words }
        // Some servers say it plainly, and some name the error instead.
        if let words = object["error"] as? String { return words }
        if let words = object["message"] as? String { return words }
        if let words = object["detail"] as? String { return words }
        return nil
    }
}
