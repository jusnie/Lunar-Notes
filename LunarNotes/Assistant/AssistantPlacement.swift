import PencilKit
import UIKit

/// Puts an answer on a page: written as a text box, drawn as ink, or made into flashcards. Everything goes through
/// the document's own undo steps and card store, so one Undo takes the writing and drawing away, and the cards are
/// made the way a card made by hand is.
@MainActor
enum AssistantPlacement {
    /// The ink the diagram is drawn with: the first pen in the tray, on the page's own paper.
    private static var diagramInk: UIColor {
        let preset = ToolPreset.starters.first ?? ToolPreset(ink: .pen, color: 0x1B22_30FF, width: 2.7)
        return preset.uiColor
    }

    /// A text box with the answer, laid on the page on show.
    static func placeText(_ answer: AssistantAnswer, in session: EditorSession) {
        let words = answer.text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !words.isEmpty, let page = session.shownPage else { return }
        var box = TextBox(string: words)
        box.fontSize = 17
        let width = min(max(box.naturalWidth(limit: page.sheetSize.width * 0.6), 220), page.sheetSize.width * 0.6)
        session.addItem(.text(box), size: CGSize(width: width, height: box.height(width: width)),
                        actionName: String(localized: "Assistant Answer"))
    }

    /// The diagram, drawn as ink in the middle of the page on show.
    static func drawInk(_ answer: AssistantAnswer, in session: EditorSession) async {
        guard let page = session.shownPage, !session.document.isReadOnly else { return }
        let shapes = answer.lines.compactMap { line -> (AssistantShapeKind, CGRect)? in
            if case .shape(let kind, let box) = line { return (kind, box) }
            return nil
        }
        guard !shapes.isEmpty else { return }

        let side = min(page.sheetSize.width, page.sheetSize.height) * 0.62
        let square = CGRect(x: (page.sheetSize.width - side) / 2, y: (page.sheetSize.height - side) / 2,
                            width: side, height: side)
        let strokes = AssistantInk.strokes(for: answer.lines, in: square, ink: diagramInk)
        guard !strokes.isEmpty else { return }

        // The page's ink may not be in memory yet; loading it is what the canvas does before it draws.
        let existing = await session.document.ink(page.id)
        let drawn = PKDrawing(strokes: existing.strokes + strokes)
        _ = session.document.updateInk([page.id: drawn], actionName: String(localized: "Assistant Diagram"))
    }

    /// The cards, made from `Q:/A:` lines, on the page they came from, through the same store hand-made cards use.
    static func makeCards(_ answer: AssistantAnswer, in session: EditorSession, store: FlashcardLibrary) {
        guard let page = session.shownPage, !session.document.isReadOnly else { return }
        let cards = answer.lines.compactMap { line -> Flashcard? in
            guard case .text(let words) = line else { return nil }
            let sides = words.components(separatedBy: "\n").map { $0.trimmingCharacters(in: .whitespaces) }
            guard sides.count >= 2, !sides[0].isEmpty, !sides[1].isEmpty else { return nil }
            return Flashcard(front: CardSide(text: sides[0]), back: CardSide(text: sides[1]), pageID: page.id)
        }
        guard !cards.isEmpty else { return }
        _ = store.add(cards, to: session.document.id)
    }
}
