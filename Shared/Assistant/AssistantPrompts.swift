import Foundation

/// The words sent to a model, and the rules for reading back what it says. Kept apart so the on-device and cloud
/// paths ask the same question and their answers can be read by the same parser.
enum AssistantPrompts {
    static func instructions(for task: AssistantTask) -> String {
        switch task {
        case .summary:
            """
            You summarise a student's own notes. Write plainly, in their language, in short lines. \
            Keep to what the notes say; if they leave something out, say so rather than inventing it. \
            Answer with lines only, no heading, no greeting, no markdown.
            """
        case .explain:
            """
            You help a student understand their own notes. Explain the thing asked about simply, with one concrete \
            example, in their language. Do not invent facts the notes contradict. Answer with lines only, no heading, \
            no markdown.
            """
        case .study:
            """
            You make flashcards from a student's own notes. Each card is a question then its answer, one card per line, \
            in the form Q: … / A: …. Ask about one fact at a time, and use only what the notes say. \
            Answer with cards only, no heading, no markdown.
            """
        case .diagram:
            """
            You draw a simple labelled diagram of what a student's notes describe. Answer in exactly this form and \
            nothing else:
            SHAPE <kind> <x> <y> <width> <height>
            LABEL <x> <y> <words>
            where kind is rect, ellipse, line, arrow or point; x, y, width and height are fractions of the drawing's \
            square from 0 to 1, y downward; and each LABEL sits at its own point. Use five to twelve shapes, draw the \
            parts and their connections, and label every part. No other text.
            """
        }
    }

    /// The question, with the notes laid under it.
    static func prompt(for request: AssistantRequest) -> String {
        var text = ""
        if !request.pageTitle.isEmpty { text += "Notes titled \(request.pageTitle).\n\n" }
        text += "The notes:\n\(request.notes)\n\n"
        switch request.task {
        case .summary: text += "Summarise these notes."
        case .explain:
            text += request.question.isEmpty ? "Explain these notes simply." : "Question: \(request.question)"
        case .study: text += "Make flashcards from these notes."
        case .diagram: text += "Draw a labelled diagram of what these notes describe."
        }
        return text
    }
}

/// Reads a model's plain text back into the lines the app can lay on a page.
enum AssistantOutput {
    static func parse(_ text: String, for task: AssistantTask) -> [AssistantLine] {
        let lines = text.split(separator: "\n").map { $0.trimmingCharacters(in: .whitespaces) }.filter { !$0.isEmpty }
        switch task {
        case .diagram:
            let diagram = parseDiagram(lines)
            // A model that answered with words instead of shapes still gives something worth showing.
            return diagram.isEmpty ? lines.map { .text(clean($0)) } : diagram
        case .study:
            return parseCards(lines)
        case .summary, .explain:
            return lines.map { .text(clean($0)) }
        }
    }

    /// Strips the markdown a model reaches for anyway: list markers, bold, and a heading underline.
    private static func clean(_ line: String) -> String {
        var words = line
        if ["- ", "* ", "• "].contains(where: { words.hasPrefix($0) }) { words = String(words.dropFirst(2)) }
        words = words.replacingOccurrences(of: "**", with: "")
        if words.hasPrefix("{") && words.hasSuffix("}") { words = String(words.dropFirst().dropLast()) }
        return words.trimmingCharacters(in: .whitespaces)
    }

    /// `Q:` and `A:` lines become one card each: the question, then its answer on the next line.
    private static func parseCards(_ lines: [String]) -> [AssistantLine] {
        var cards: [AssistantLine] = []
        var question: String?
        for line in lines {
            let cleaned = clean(line)
            let lower = cleaned.lowercased()
            if lower.hasPrefix("q:") || lower.hasPrefix("question:") {
                question = String(cleaned.drop { $0 != ":" }.dropFirst()).trimmingCharacters(in: .whitespaces)
            } else if (lower.hasPrefix("a:") || lower.hasPrefix("answer:")), let asked = question {
                cards.append(.text("\(asked)\n\(String(cleaned.drop { $0 != ":" }.dropFirst()).trimmingCharacters(in: .whitespaces))"))
                question = nil
            } else if !cleaned.isEmpty && question == nil && !cards.isEmpty {
                // Unlabelled lines after the first card are its continuation.
                if case .text(let last) = cards[cards.count - 1] { cards[cards.count - 1] = .text(last + " " + cleaned) }
            }
        }
        if let question { cards.append(.text(question)) }
        return cards.isEmpty ? lines.map { .text(clean($0)) } : cards
    }

    /// The diagram grammar: `SHAPE kind x y w h` and `LABEL x y words`.
    private static func parseDiagram(_ lines: [String]) -> [AssistantLine] {
        var output: [AssistantLine] = []
        for line in lines {
            let parts = line.split(separator: " ", omittingEmptySubsequences: true).map(String.init)
            let head = parts.first?.uppercased()
            if head == "SHAPE", parts.count >= 6,
               let kind = shapeKind(parts[1]), let numbers = numbers(parts[2...5], count: 4) {
                output.append(.shape(kind, clamped(CGRect(x: numbers[0], y: numbers[1],
                                                          width: numbers[2], height: numbers[3]))))
            } else if head == "LABEL", parts.count >= 4,
                      let x = fraction(parts[1]), let y = fraction(parts[2]) {
                let words = parts.dropFirst(3).joined(separator: " ")
                if !words.isEmpty {
                    output.append(.label(words, CGPoint(x: min(max(x, 0), 1), y: min(max(y, 0), 1))))
                }
            }
        }
        return output
    }

    /// `count` fractions, or nil if any of them isn't one.
    private static func numbers<E: Collection>(_ parts: E, count: Int) -> [CGFloat]? where E.Element == String {
        let values = parts.compactMap { fraction($0) }
        return values.count == count ? Array(values.prefix(count)) : nil
    }

    private static func shapeKind(_ name: String) -> AssistantShapeKind? {
        switch name.lowercased() {
        case "rect", "rectangle", "roundedrect", "box": .roundedRect
        case "ellipse", "oval": .ellipse
        case "circle": .circle
        case "line": .line
        case "arrow": .arrow
        case "point", "dot": .point
        default: nil
        }
    }

    private static func fraction(_ text: String) -> CGFloat? {
        let trimmed = text.trimmingCharacters(in: CharacterSet(charactersIn: ",()"))
        guard let value = Double(trimmed), value.isFinite else { return nil }
        return CGFloat(value)
    }

    /// A box the model may have sent outside the square, brought back inside it.
    private static func clamped(_ box: CGRect) -> CGRect {
        let x = min(max(box.minX, 0), 1), y = min(max(box.minY, 0), 1)
        return CGRect(x: x, y: y, width: min(max(box.width, 0.01), 1 - x), height: min(max(box.height, 0.01), 1 - y))
    }
}
