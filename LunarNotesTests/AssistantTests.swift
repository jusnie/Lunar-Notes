import XCTest
@testable import LunarNotes

/// The assistant's two halves that can be checked without a model: what it sends, and how it reads an answer back.
final class AssistantTests: XCTestCase {
    // MARK: What is asked

    func testThePromptCarriesTheNotesAndTheQuestion() {
        let request = AssistantRequest(task: .explain, question: "Why does ATP matter?",
                                       notes: "Page 1:\nATP stores energy.", pageTitle: "Biology")
        let prompt = AssistantPrompts.prompt(for: request)
        XCTAssertTrue(prompt.contains("ATP stores energy."))
        XCTAssertTrue(prompt.contains("Why does ATP matter?"))
        XCTAssertTrue(prompt.contains("Biology"))
    }

    func testEachTaskAsksForItsOwnShape() {
        // The diagram task is the only one that asks for shapes, and it says how they are written.
        let diagram = AssistantPrompts.instructions(for: .diagram)
        XCTAssertTrue(diagram.contains("SHAPE"))
        XCTAssertTrue(diagram.contains("LABEL"))
        // Cards come back as questions and answers.
        XCTAssertTrue(AssistantPrompts.instructions(for: .study).contains("Q:"))
    }

    // MARK: Reading a plain answer

    func testMarkdownIsTakenOutOfPlainAnswers() {
        let lines = AssistantOutput.parse("- **ATP** is the cell's energy currency.\n* Made in mitochondria.", for: .summary)
        XCTAssertEqual(lines, [.text("ATP is the cell's energy currency."), .text("Made in mitochondria.")])
    }

    func testAnEmptyAnswerIsEmpty() {
        XCTAssertTrue(AssistantOutput.parse("\n  \n", for: .summary).isEmpty)
    }

    // MARK: Cards

    func testCardsAreReadFromQuestionsAndAnswers() {
        let text = """
        Q: What does ATP stand for?
        A: Adenosine triphosphate.
        Q: Where is it made?
        A: Mostly in mitochondria.
        """
        let lines = AssistantOutput.parse(text, for: .study)
        XCTAssertEqual(lines, [.text("What does ATP stand for?\nAdenosine triphosphate."),
                               .text("Where is it made?\nMostly in mitochondria.")])
        // A card is its question and its answer on two lines, which is how a card made by hand holds them.
        XCTAssertTrue(lines.allSatisfy { line in
            if case .text(let words) = line { return words.contains("\n") }
            return false
        })
    }

    func testAnUnlabelledAnswerStillMakesLines() {
        let lines = AssistantOutput.parse("Mitochondria make ATP.", for: .study)
        XCTAssertEqual(lines, [.text("Mitochondria make ATP.")])
    }

    // MARK: Diagrams

    func testDiagramShapesAndLabelsAreRead() {
        let text = """
        SHAPE rect 0.1 0.1 0.3 0.2
        SHAPE arrow 0.4 0.3 0.2 0.1
        LABEL 0.25 0.2 Mitochondrion
        """
        let lines = AssistantOutput.parse(text, for: .diagram)
        XCTAssertEqual(lines, [.shape(.roundedRect, CGRect(x: 0.1, y: 0.1, width: 0.3, height: 0.2)),
                               .shape(.arrow, CGRect(x: 0.4, y: 0.3, width: 0.2, height: 0.1)),
                               .label("Mitochondrion", CGPoint(x: 0.25, y: 0.2))])
    }

    func testShapesOutsideTheSquareAreBroughtBackIn() {
        let lines = AssistantOutput.parse("SHAPE ellipse 0.8 0.8 0.6 0.6", for: .diagram)
        guard case .shape(_, let box) = lines.first else { return XCTFail("no shape") }
        XCTAssertLessThanOrEqual(box.maxX, 1)
        XCTAssertLessThanOrEqual(box.maxY, 1)
        XCTAssertGreaterThan(box.width, 0)
    }

    func testAnUnknownShapeIsSkippedButTheRestSurvives() {
        let lines = AssistantOutput.parse("SHAPE triangle 0.1 0.1 0.2 0.2\nLABEL 0.5 0.5 Nucleus", for: .diagram)
        XCTAssertEqual(lines, [.label("Nucleus", CGPoint(x: 0.5, y: 0.5))])
    }

    func testAnswersInWordsWhenItWasAskedForADiagramAreStillShown() {
        // A model that ignores the grammar shouldn't leave the panel blank.
        let lines = AssistantOutput.parse("A cell has a nucleus and mitochondria.", for: .diagram)
        XCTAssertEqual(lines, [.text("A cell has a nucleus and mitochondria.")])
    }
}
