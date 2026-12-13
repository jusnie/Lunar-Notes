import Foundation

/// A test of a saved key or server, before anyone relies on it: one small question, no notes, and the words that came
/// back. Nothing here touches the notebook, and nothing is posted to the page: it is for the answer to "is it working?".
enum AssistantCheck {
    /// What the test found.
    struct Result: Sendable, Equatable {
        /// The server answered, and this is what it said.
        var reply: String
        /// Where the answer came from, spoken plainly: "OpenAI", "Anthropic", or the custom server's address.
        var source: String
        /// How long the answer took, in seconds.
        var seconds: Double
        /// For a custom server left to be worked out: the shape of request it turned out to take.
        var wire: AssistantSettings.Wire?

        /// A line to show under the key or the address: where it answered, how quickly, and what it said.
        func spoken() -> String {
            let took = String(format: "%.1f", seconds)
            guard let wire else {
                return String(localized: "Working, in %@ s: “%@”",
                              defaultValue: "Working, in \(took) s: “\(trimmed(reply))”")
            }
            return String(localized: "Working. It answers as %@ in %@ s: “%@”",
                          defaultValue: "Working. It answers as \(wire.name) in \(took) s: “\(trimmed(reply))”")
        }

        /// One line of the reply, at a readable length.
        private func trimmed(_ words: String) -> String {
            let line = words.split(whereSeparator: \.isNewline).first.map { $0.trimmingCharacters(in: .whitespaces) } ?? words
            return line.count > 90 ? String(line.prefix(90)) + "…" : line
        }
    }

    /// Asks the chosen provider whether it can answer at all.
    ///
    /// A custom server left on "work it out" is tried with the shape its address suggests, and then the other one, so
    /// the result says which shape it speaks; that shape is kept for the questions that follow. A server that wants no
    /// key is tested without one.
    @MainActor
    static func run(cloud: AssistantSettings.Cloud, key: String) async throws -> Result {
        let prompt = "Reply with the single word: ready."
        let instructions = "You are answering a one-line connection test. Reply in one short line."
        switch cloud {
        case .openAI, .anthropic:
            let wire = cloud == .anthropic ? AssistantSettings.Wire.anthropic : .openAI
            let url = URL(string: cloud == .anthropic ? "https://api.anthropic.com/v1/messages"
                                                      : "https://api.openai.com/v1/chat/completions")!
            let started = Date()
            let body = try Self.body(model: AssistantSettings.model(for: cloud), wire: wire,
                                     instructions: instructions, prompt: prompt)
            let reply = try await once(body, at: url, wire: wire, key: key)
            return Result(reply: reply, source: cloud.name, seconds: Date().timeIntervalSince(started))
        case .custom:
            guard let target = AssistantSettings.customTarget else {
                throw AssistantError.transport(String(localized: "Add the server's address in Settings › Assistant."))
            }
            guard !AssistantSettings.model(for: .custom).isEmpty else {
                throw AssistantError.transport(String(localized: "Choose a model to test with."))
            }
            // Left to be worked out, both shapes are tried, and the one that answers is what is kept.
            let discovering = AssistantSettings.style == .auto
            let shapes: [AssistantSettings.Wire] = discovering ? [target.wire, target.other.wire] : [target.wire]
            var firstFailure: AssistantError?
            for wire in shapes {
                let started = Date()
                do {
                    let body = try Self.body(model: AssistantSettings.model(for: .custom), wire: wire,
                                             instructions: instructions, prompt: prompt)
                    let reply = try await once(body, at: wire == target.wire ? target.endpoint : target.other.endpoint,
                                               wire: wire, key: key)
                    if discovering { AssistantSettings.style = wire }
                    return Result(reply: reply, source: target.base.absoluteString, seconds: Date().timeIntervalSince(started),
                                  wire: discovering ? wire : nil)
                } catch let failure as AssistantError {
                    firstFailure = firstFailure ?? failure
                }
            }
            throw firstFailure ?? .transport(String(localized: "The server didn't answer."))
        }
    }

    /// The smallest request the shape allows: one short question, a small ceiling on the answer.
    private static func body(model: String, wire: AssistantSettings.Wire, instructions: String, prompt: String) throws -> Data {
        let object: [String: Any]
        switch wire {
        case .openAI, .auto:
            object = ["model": model,
                      "messages": [["role": "system", "content": instructions], ["role": "user", "content": prompt]],
                      "temperature": 0,
                      "max_tokens": 24]
        case .anthropic:
            // Anthropic requires a ceiling, and a smaller one than its minimum would be refused.
            object = ["model": model, "max_tokens": 24, "system": instructions,
                      "messages": [["role": "user", "content": prompt]]]
        }
        do {
            return try JSONSerialization.data(withJSONObject: object)
        } catch {
            throw AssistantError.transport(String(localized: "The request couldn't be built."))
        }
    }

    /// One request, and the words back. A refused request is reported the same way a question's refusal is.
    private static func once(_ body: Data, at url: URL, wire: AssistantSettings.Wire, key: String) async throws -> String {
        let request = CloudAssistant.request(url, body, wire: wire, key: key)
        let (data, response) = try await URLSession.shared.data(for: request)
        if let http = response as? HTTPURLResponse, !(200..<300).contains(http.statusCode) {
            throw CloudAssistant.refusal(data, status: http.statusCode)
        }
        let text = CloudAssistant.reply(in: data, wire: wire)
        guard !text.isEmpty else { throw AssistantError.transport(String(localized: "The model sent nothing back.")) }
        return text
    }
}
