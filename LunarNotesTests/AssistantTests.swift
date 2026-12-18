import XCTest
@testable import LunarNotes

/// The assistant's two halves that can be checked without a model: what it sends, and how it reads an answer back.
@MainActor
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

    // MARK: The key's own models

    func testOnlyModelsThatAnswerAreListed() {
        // OpenAI lists embeddings, audio and image models on the same endpoint; a person shouldn't have to know that.
        XCTAssertTrue(CloudModel(id: "gpt-4o-mini", name: "", note: nil).canAnswer(.openAI))
        XCTAssertTrue(CloudModel(id: "o3-mini", name: "", note: nil).canAnswer(.openAI))
        XCTAssertFalse(CloudModel(id: "text-embedding-3-small", name: "", note: nil).canAnswer(.openAI))
        XCTAssertFalse(CloudModel(id: "whisper-1", name: "", note: nil).canAnswer(.openAI))
        XCTAssertFalse(CloudModel(id: "dall-e-3", name: "", note: nil).canAnswer(.openAI))
        XCTAssertFalse(CloudModel(id: "gpt-4o-realtime-preview", name: "", note: nil).canAnswer(.openAI))
        XCTAssertFalse(CloudModel(id: "gpt-3.5-turbo", name: "", note: nil).canAnswer(.openAI))
        // A fine-tune the person made answers, and is theirs alone.
        XCTAssertTrue(CloudModel(id: "ft:gpt-4o-mini:org:suffix:id", name: "", note: nil).canAnswer(.openAI))
        XCTAssertTrue(CloudModel(id: "claude-3-5-haiku-latest", name: "", note: nil).canAnswer(.anthropic))
        XCTAssertFalse(CloudModel(id: "claude-2.1", name: "", note: nil).canAnswer(.anthropic))
    }

    func testModelNamesReadPlainly() {
        XCTAssertEqual(CloudModel.readable(id: "gpt-4o-mini-2024-07-18", displayName: nil), "GPT-4o Mini")
        XCTAssertEqual(CloudModel.readable(id: "claude-3-5-sonnet-20241022", displayName: nil), "Claude 3.5 Sonnet")
        XCTAssertEqual(CloudModel.readable(id: "claude-sonnet-4-20250514", displayName: nil), "Claude Sonnet 4")
        // The provider's own name wins when it sends one.
        XCTAssertEqual(CloudModel.readable(id: "claude-3-5-haiku-latest", displayName: "Claude Haiku 3.5"), "Claude Haiku 3.5")
    }

    func testTheProviderListIsRead() throws {
        let json = #"{"object":"list","data":[{"id":"gpt-4o"},{"id":"gpt-4o-mini"},{"id":"text-embedding-3-small"}]}"#
        let models = CloudModels.parse(Data(json.utf8), cloud: .openAI)
        XCTAssertEqual(models.map(\.id), ["gpt-4o", "gpt-4o-mini", "text-embedding-3-small"])
        XCTAssertTrue(models.contains { $0.id == "text-embedding-3-small" }, "filtering happens after parsing")
    }

    /// A model saved before the key changed, or before the provider dropped it, still reads plainly in the row.
    func testAModelTheListNoLongerHoldsStillReads() {
        let listed = [CloudModel(id: "gpt-4o", name: "GPT-4o", note: nil)]
        let saved = "gpt-4.1"
        XCTAssertFalse(listed.contains { $0.id == saved }, "the pick is not in the list")
        XCTAssertEqual(CloudModel.readable(id: saved, displayName: nil), "GPT-4.1", "and still has a name to show")
        // The row keeps the saved pick, then the list, so the menu is never blank and never loses the choice.
        XCTAssertEqual([saved] + listed.map(\.id), ["gpt-4.1", "gpt-4o"])
    }

    /// Anthropic sends its own readable names, a retirement mark and a cursor for the next page.
    func testAnthropicListIsRead() throws {
        let json = #"""
        {"data":[{"id":"claude-sonnet-4-20250514","display_name":"Claude Sonnet 4","type":"model","lifecycle":"active"},
                 {"id":"claude-3-opus-20240229","display_name":"Claude Opus 3","type":"model","lifecycle":"retired"}],
         "has_more":true,"first_id":"claude-sonnet-4-20250514","last_id":"claude-3-opus-20240229"}
        """#
        let models = CloudModels.parse(Data(json.utf8), cloud: .anthropic)
        XCTAssertEqual(models.map(\.name), ["Claude Sonnet 4", "Claude Opus 3"])
        XCTAssertEqual(models.filter { $0.isRetired }.map(\.id), ["claude-3-opus-20240229"])
        // Retired models fail when named, so they never reach the picker.
        XCTAssertTrue(models.filter { !$0.isRetired }.allSatisfy { $0.canAnswer(.anthropic) })
        let page = try XCTUnwrap(CloudModels.page(Data(json.utf8)))
        XCTAssertTrue(page.hasMore)
        XCTAssertEqual(page.lastID, "claude-3-opus-20240229")
    }

    // MARK: A server of one's own

    /// An address is written the way people write them down, not the way URL parsers want them.
    func testAServerAddressIsReadAsPeopleWriteIt() {
        XCTAssertEqual(CustomServer.base(from: "http://localhost:11434")?.absoluteString, "http://localhost:11434")
        // A bare host and port is the usual way to write a server run by hand, and it is plain HTTP.
        XCTAssertEqual(CustomServer.base(from: "localhost:11434")?.absoluteString, "http://localhost:11434")
        XCTAssertEqual(CustomServer.base(from: " ollama ")?.absoluteString, "http://ollama")
        // A trailing slash is not part of the address, and a query isn't part of a base.
        XCTAssertEqual(CustomServer.base(from: "https://openrouter.ai/api/v1/")?.absoluteString, "https://openrouter.ai/api/v1")
        XCTAssertEqual(CustomServer.base(from: "https://example.com/v1?x=1")?.absoluteString, "https://example.com/v1")
        // An address over plain HTTP elsewhere is taken as written; nothing is upgraded behind the person's back.
        XCTAssertEqual(CustomServer.base(from: "http://192.168.1.20:11434/v1")?.absoluteString, "http://192.168.1.20:11434/v1")
        // An address written in brackets, as IPv6 is, is a host too.
        XCTAssertEqual(CustomServer.base(from: "[::1]:8080")?.absoluteString, "http://[::1]:8080")
        XCTAssertEqual(CustomServer.base(from: "my-server.local")?.absoluteString, "http://my-server.local")
        for wrong in ["", "  ", "has a space", ":8080", "http://", "ftp://example.com", "localhost:http",
                      "localhost:", "-bad.com", "bad-.com", ".hidden"] {
            XCTAssertNil(CustomServer.base(from: wrong), wrong)
        }
    }

    /// Both request families take `chat/completions` or `messages` under `v1`; the path is filled in, not assumed.
    func testThePathIsFilledInOnlyWhereItIsMissing() throws {
        let base = try XCTUnwrap(CustomServer.base(from: "http://localhost:11434"))
        XCTAssertEqual(CustomServer.endpoint(base, .openAI).absoluteString, "http://localhost:11434/v1/chat/completions")
        XCTAssertEqual(CustomServer.endpoint(base, .anthropic).absoluteString, "http://localhost:11434/v1/messages")
        XCTAssertEqual(CustomServer.models(base).absoluteString, "http://localhost:11434/v1/models")

        let versioned = try XCTUnwrap(CustomServer.base(from: "https://openrouter.ai/api/v1"))
        XCTAssertEqual(CustomServer.endpoint(versioned, .openAI).absoluteString, "https://openrouter.ai/api/v1/chat/completions")
        XCTAssertEqual(CustomServer.models(versioned).absoluteString, "https://openrouter.ai/api/v1/models")

        // An address already naming the whole path is left exactly as it is.
        let whole = try XCTUnwrap(CustomServer.base(from: "http://localhost:11434/v1/chat/completions"))
        XCTAssertEqual(CustomServer.endpoint(whole, .openAI).absoluteString, "http://localhost:11434/v1/chat/completions")
        let models = try XCTUnwrap(CustomServer.base(from: "http://localhost:11434/v1/models"))
        XCTAssertEqual(CustomServer.models(models).absoluteString, "http://localhost:11434/v1/models")
        // A gateway with its own prefix keeps it, and gets `v1` once, as its own models endpoint does.
        let prefixed = try XCTUnwrap(CustomServer.base(from: "https://api.z.ai/api/anthropic"))
        XCTAssertEqual(CustomServer.endpoint(prefixed, .anthropic).absoluteString, "https://api.z.ai/api/anthropic/v1/messages")
        XCTAssertEqual(CustomServer.models(prefixed).absoluteString, "https://api.z.ai/api/anthropic/v1/models")
    }

    /// Nearly every such server speaks OpenAI's shape; an address that names the Messages API is taken at its word.
    func testTheShapeAServerLikelyTakesIsGuessedFromItsAddress() throws {
        XCTAssertEqual(CustomServer.suggested(try XCTUnwrap(CustomServer.base(from: "http://localhost:11434"))), .openAI)
        XCTAssertEqual(CustomServer.suggested(try XCTUnwrap(CustomServer.base(from: "https://openrouter.ai/api/v1"))), .openAI)
        XCTAssertEqual(CustomServer.suggested(try XCTUnwrap(CustomServer.base(from: "https://proxy.example.com/v1/messages"))), .anthropic)
    }

    /// A server of one's own lists what it serves, in whatever way it names it, and all of it answers.
    func testAServerOfOnesOwnKeepsWhatItLists() {
        XCTAssertTrue(CloudModel(id: "llama3.2", name: "", note: nil).canAnswer(.custom))
        XCTAssertTrue(CloudModel(id: "qwen2.5:7b", name: "", note: nil).canAnswer(.custom))
        XCTAssertFalse(CloudModel(id: "", name: "", note: nil).canAnswer(.custom))
        // OpenAI's own filter still holds for OpenAI, so the two don't blur.
        XCTAssertFalse(CloudModel(id: "text-embedding-3-small", name: "", note: nil).canAnswer(.openAI))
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
