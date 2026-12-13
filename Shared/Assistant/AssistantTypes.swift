import Foundation
import CoreGraphics

/// What the assistant is asked to do with a page's notes.
enum AssistantTask: String, CaseIterable, Sendable, Identifiable {
    case summary, explain, study, diagram

    var id: String { rawValue }

    var title: String {
        switch self {
        case .summary: String(localized: "Summarise")
        case .explain: String(localized: "Explain")
        case .study: String(localized: "Make Study Cards")
        case .diagram: String(localized: "Draw a Diagram")
        }
    }

    var symbol: String {
        switch self {
        case .summary: "text.redaction"
        case .explain: "questionmark.bubble"
        case .study: "rectangle.on.rectangle"
        case .diagram: "scribble.variable"
        }
    }

    /// Whether the answer is drawn as ink rather than written as text.
    var drawsInk: Bool { self == .diagram }
}

/// One line of an answer, and how it should be laid on the page.
enum AssistantLine: Sendable, Hashable {
    /// A paragraph or a bullet, set as typed text.
    case text(String)
    /// A label for a diagram, set small and in ink-colour type, at a point in the drawing's unit square (0…1, y down).
    case label(String, CGPoint)
    /// A shape in the diagram, its kind and its box in the drawing's own unit square (0…1, y down).
    case shape(AssistantShapeKind, CGRect)

    /// Whether the line is a drawing rather than words.
    var isShape: Bool { if case .shape = self { return true }; return false }
}

/// The kinds of shape the assistant may draw. They are the shapes a pen would leave, not clip art.
enum AssistantShapeKind: String, Sendable, CaseIterable {
    case line, arrow, roundedRect, ellipse, circle, point

    /// Whether the shape's box is a segment between two points rather than a rectangle.
    var isSegment: Bool { self == .line || self == .arrow }
}

/// A whole answer: the lines, and whether it came from the on-device model.
struct AssistantAnswer: Sendable {
    var lines: [AssistantLine]
    var source: AssistantSource

    var text: String {
        lines.compactMap { line in
            switch line {
            case .text(let words), .label(let words, _): words
            case .shape: nil
            }
        }.joined(separator: "\n")
    }
}

enum AssistantSource: String, Sendable {
    case onDevice = "On device"
    case cloud = "Cloud"
}

/// A failure the panel can say out loud.
enum AssistantError: LocalizedError, Sendable {
    case unavailable(String)
    case notConfigured
    case refused
    case transport(String)

    var errorDescription: String? {
        switch self {
        case .unavailable(let reason): reason
        case .notConfigured: String(localized: "Add an API key in Settings › Assistant to use a cloud model.")
        case .refused: String(localized: "The model preferred not to answer that.")
        case .transport(let reason): reason
        }
    }
}

/// Anything that can answer a question about notes. Not `Sendable`: the on-device model is used on the main actor,
/// and the cloud provider is an immutable value either way.
protocol AssistantProvider {
    var source: AssistantSource { get }
    func answer(_ request: AssistantRequest) async throws -> AssistantAnswer
}

/// What a provider is given: the notes in front of the person, and what they asked for.
struct AssistantRequest: Sendable {
    var task: AssistantTask
    var question: String
    /// The recognised words of the page(s), as the app already read them.
    var notes: String
    var pageTitle: String
}
