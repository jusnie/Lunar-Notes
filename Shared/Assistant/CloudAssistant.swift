import Foundation

/// The assistant at a cloud model, used only when the person chooses one and saves their own key. Nothing is sent
/// until they ask a question, and only the notes on show and the question itself are sent.
struct CloudAssistant: AssistantProvider {
    let cloud: AssistantSettings.Cloud
    let key: String
    var model: String { Self.model(for: cloud) }
    let source: AssistantSource = .cloud

    static func model(for cloud: AssistantSettings.Cloud) -> String {
        switch cloud {
        case .openAI: "gpt-4o-mini"
        case .anthropic: "claude-3-5-haiku-latest"
        }
    }

    func answer(_ request: AssistantRequest) async throws -> AssistantAnswer {
        let text = try await Self.send(body(for: request), cloud: cloud, key: key)
        return AssistantAnswer(lines: AssistantOutput.parse(text, for: request.task), source: .cloud)
    }

    /// OpenAI and Anthropic take the same three things in different shapes; this builds each.
    private func body(for request: AssistantRequest) -> Data {
        let instructions = AssistantPrompts.instructions(for: request.task)
        let prompt = AssistantPrompts.prompt(for: request)
        let object: [String: Any]
        switch cloud {
        case .openAI:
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

    private static func send(_ body: Data, cloud: AssistantSettings.Cloud, key: String) async throws -> String {
        var request = URLRequest(url: endpoint(cloud))
        request.httpMethod = "POST"
        request.httpBody = body
        request.timeoutInterval = 60
        request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        switch cloud {
        case .openAI: request.setValue("Bearer \(key)", forHTTPHeaderField: "Authorization")
        case .anthropic:
            request.setValue(key, forHTTPHeaderField: "x-api-key")
            request.setValue("2023-06-01", forHTTPHeaderField: "anthropic-version")
        }
        let (data, response) = try await URLSession.shared.data(for: request)
        if let http = response as? HTTPURLResponse, !(200..<300).contains(http.statusCode) {
            throw AssistantError.transport(message(in: data) ?? "The cloud model answered \(http.statusCode).")
        }
        let text = reply(in: data, cloud: cloud)
        guard !text.isEmpty else { throw AssistantError.transport(String(localized: "The cloud model sent nothing back.")) }
        return text
    }

    private static func endpoint(_ cloud: AssistantSettings.Cloud) -> URL {
        switch cloud {
        case .openAI: URL(string: "https://api.openai.com/v1/chat/completions")!
        case .anthropic: URL(string: "https://api.anthropic.com/v1/messages")!
        }
    }

    /// The words of the reply, whichever shape the provider puts them in.
    private static func reply(in data: Data, cloud: AssistantSettings.Cloud) -> String {
        guard let object = try? JSONSerialization.jsonObject(with: data) as? [String: Any] else { return "" }
        switch cloud {
        case .openAI:
            let choices = object["choices"] as? [[String: Any]]
            return choices?.first?["message"].flatMap { ($0 as? [String: Any])?["content"] as? String } ?? ""
        case .anthropic:
            let blocks = object["content"] as? [[String: Any]]
            return blocks?.compactMap { $0["text"] as? String }.joined(separator: "\n") ?? ""
        }
    }

    /// The provider's own complaint, when it sends one.
    private static func message(in data: Data) -> String? {
        guard let object = try? JSONSerialization.jsonObject(with: data) as? [String: Any] else { return nil }
        if let error = object["error"] as? [String: Any], let words = error["message"] as? String { return words }
        return nil
    }
}
