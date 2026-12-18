import SwiftUI

/// Beside the page: ask about the notes on show, and take the answer onto the page. Built like the presenter and
/// transcript panels: a Surface column with the panels' rule on the page's side.
struct AssistantPanel: View {
    let session: EditorSession
    var side = HorizontalEdge.trailing
    @Environment(FlashcardLibrary.self) private var flashcards
    @Environment(\.dynamicTypeSize) private var dynamicTypeSize

    @State private var question = ""
    @State private var answer: AssistantAnswer?
    @State private var error: String?
    @State private var working = false
    @State private var placed = false
    @FocusState private var asking: Bool

    private var document: NotebookDocument { session.document }
    private var readOnly: Bool { document.isReadOnly }

    /// Whether there are words for the assistant to read on this page or beside it.
    @State private var hasWords = false

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: Space.x5) {
                header
                if !AssistantSettings.isEnabled {
                    Text("The assistant is off. Turn it on in Settings › Assistant.")
                        .font(.subheadline).foregroundStyle(Color.textSecondary)
                } else {
                    if AssistantSettings.cloud == nil && !AssistantSettings.onDeviceAvailable {
                        setupHint
                    }
                    questions
                    if let answer = self.answer { answerCard(answer) }
                    if let error = self.error { errorLine(error) }
                }
            }
            .padding(Space.x4)
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .background(Color.surface)
        .overlay(alignment: Alignment(horizontal: side.other.alignment, vertical: .center)) {
            Rectangle().fill(Color.hairline).frame(width: 1).ignoresSafeArea()
        }
        .accessibilityElement(children: .contain)
        .accessibilityLabel(Text("Assistant"))
        .accessibilityIdentifier("assistant.panel")
        .task(id: session.currentPage) {
            hasWords = !(await AssistantContext.notes(for: document, around: session.currentPage)).text.isEmpty
        }
    }

    private var header: some View {
        VStack(alignment: .leading, spacing: Space.x2) {
            Text("Assistant").displayFont(22, relativeTo: .title3).foregroundStyle(Color.ink)
                .accessibilityAddTraits(.isHeader)
            Text(hasWords ? String(localized: "It reads what was written on this page and the pages around it.")
                          : String(localized: "This page has no words to read yet. Write something first."))
                .font(.footnote).foregroundStyle(Color.textSecondary)
                .fixedSize(horizontal: false, vertical: true)
        }
    }

    private var setupHint: some View {
        VStack(alignment: .leading, spacing: Space.x2) {
            Text("No on-device model here").metaStyle(.footnote)
            Text("This device can't answer on its own. Add an API key in Settings › Assistant, or turn on Apple Intelligence.")
                .font(.subheadline).foregroundStyle(Color.textSecondary)
                .fixedSize(horizontal: false, vertical: true)
        }
        .padding(Space.x3)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(Color.paper)
        .clipShape(.rect(cornerRadius: Radius.plate, style: .continuous))
    }

    /// The four things it can do, then a place to ask something of its own.
    private var questions: some View {
        VStack(alignment: .leading, spacing: Space.x3) {
            ForEach(AssistantTask.allCases) { task in
                Button { run(task) } label: {
                    Label {
                        Text(task.title).font(.subheadline.weight(.medium))
                    } icon: {
                        Image(systemName: task.symbol).font(.subheadline)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                }
                .buttonStyle(.lunarNotes(.secondary))
                .disabled(working || readOnly && task.drawsInk)
                .accessibilityIdentifier("assistant.\(task.rawValue)")
            }
            HStack(spacing: Space.x2) {
                TextField("Ask about this page", text: $question, axis: .vertical)
                    .textFieldStyle(.plain)
                    .font(.subheadline)
                    .lineLimit(1...4)
                    .focused($asking)
                    .onSubmit { run(.explain) }
                    .accessibilityIdentifier("assistant.question")
                Button {
                    run(.explain)
                } label: {
                    Image(systemName: "arrow.up.circle.fill").font(.title3)
                }
                .buttonStyle(.plain)
                .foregroundStyle(question.isEmpty ? Color.textSecondary : Color.accentColor)
                .disabled(question.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || working)
                .accessibilityLabel(Text("Ask"))
                .accessibilityIdentifier("assistant.send")
            }
            .padding(Space.x3)
            .background(Color.paper)
            .clipShape(.rect(cornerRadius: Radius.plate, style: .continuous))
            .overlay { RoundedRectangle(cornerRadius: Radius.plate, style: .continuous).strokeBorder(Color.hairline) }
        }
    }

    private func answerCard(_ answer: AssistantAnswer) -> some View {
        VStack(alignment: .leading, spacing: Space.x3) {
            HStack(spacing: Space.x2) {
                Text("Answer").metaStyle(.footnote)
                Spacer()
                Text(answer.source.rawValue).metaStyle(.footnote).foregroundStyle(Color.textSecondary)
            }
            if answer.lines.contains(where: \.isShape) {
                AssistantDiagramView(lines: answer.lines)
                    .frame(maxWidth: .infinity)
                    .aspectRatio(1, contentMode: .fit)
                    .background(Color.paper)
                    .clipShape(.rect(cornerRadius: Radius.plate, style: .continuous))
                    .accessibilityLabel(Text("A diagram of the notes"))
            }
            Text(answer.text)
                .font(.subheadline)
                .foregroundStyle(Color.ink)
                .fixedSize(horizontal: false, vertical: true)
                .textSelection(.enabled)
                .accessibilityIdentifier("assistant.answer")
            actions(for: answer)
        }
        .padding(Space.x3)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(Color.surface)
        .clipShape(.rect(cornerRadius: Radius.plate, style: .continuous))
        .overlay { RoundedRectangle(cornerRadius: Radius.plate, style: .continuous).strokeBorder(Color.hairline) }
    }

    /// What can be done with the answer: written on the page, drawn on it, or made into cards.
    private func actions(for answer: AssistantAnswer) -> some View {
        let draws = answer.lines.contains(where: \.isShape)
        let hasCards = answer.lines.contains { line in
            if case .text(let words) = line { return words.contains("\n") }
            return false
        }
        return VStack(alignment: .leading, spacing: Space.x2) {
            if hasCards {
                Button {
                    AssistantPlacement.makeCards(answer, in: session, store: flashcards)
                    placed = true
                } label: { Label("Make Flashcards", systemImage: "rectangle.on.rectangle") }
                    .buttonStyle(.lunarNotes(.primary, compact: true))
                    .disabled(readOnly)
                    .accessibilityIdentifier("assistant.makeCards")
            } else if draws {
                Button {
                    Task {
                        await AssistantPlacement.drawInk(answer, in: session)
                        placed = true
                    }
                } label: { Label("Draw on the Page", systemImage: "scribble") }
                    .buttonStyle(.lunarNotes(.primary, compact: true))
                    .disabled(readOnly)
                    .accessibilityIdentifier("assistant.draw")
            } else {
                Button {
                    AssistantPlacement.placeText(answer, in: session)
                    placed = true
                } label: { Label("Put on the Page", systemImage: "text.badge.plus") }
                    .buttonStyle(.lunarNotes(.primary, compact: true))
                    .disabled(readOnly)
                    .accessibilityIdentifier("assistant.place")
            }
            if placed {
                Text("On the page. One Undo takes it away.")
                    .font(.footnote).foregroundStyle(Color.textSecondary)
                    .accessibilityIdentifier("assistant.placed")
            }
        }
    }

    private func errorLine(_ error: String) -> some View {
        Text(error)
            .font(.footnote)
            .foregroundStyle(Color.textSecondary)
            .fixedSize(horizontal: false, vertical: true)
            .accessibilityIdentifier("assistant.error")
    }

    // MARK: Asking

    private func run(_ task: AssistantTask) {
        guard !working else { return }
        let page = session.currentPage
        let asked = question.trimmingCharacters(in: .whitespacesAndNewlines)
        if task != .diagram { asking = false }
        working = true
        answer = nil
        error = nil
        placed = false
        Task {
            let notes = await AssistantContext.notes(for: document, around: page)
            let request = AssistantRequest(task: task, question: asked, notes: notes.text, pageTitle: notes.title)
            do {
                answer = try await AssistantCoordinator.answer(request)
                if !asked.isEmpty { question = "" }
            } catch {
                self.error = (error as? LocalizedError)?.errorDescription ?? error.localizedDescription
            }
            working = false
        }
    }
}

/// The diagram as it will be drawn on the page, in the same shapes, so it can be seen before it lands.
private struct AssistantDiagramView: View {
    let lines: [AssistantLine]

    var body: some View {
        GeometryReader { proxy in
            let square = CGRect(origin: .zero, size: proxy.size)
            Canvas { context, _ in
                for line in lines {
                    switch line {
                    case .shape(let kind, let unit):
                        let box = CGRect(x: unit.minX * square.width, y: unit.minY * square.height,
                                         width: unit.width * square.width, height: unit.height * square.height)
                        context.stroke(AssistantDiagramView.path(kind, box), with: .color(.ink),
                                       style: StrokeStyle(lineWidth: 1.6, lineCap: .round, lineJoin: .round))
                    case .label(let words, let point):
                        let text = context.resolve(Text(words).font(.caption2).foregroundStyle(Color.textSecondary))
                        context.draw(text, at: CGPoint(x: point.x * square.width, y: point.y * square.height))
                    case .text:
                        // An answer in words has nothing to draw.
                        break
                    }
                }
            }
        }
    }

    private static func path(_ kind: AssistantShapeKind, _ box: CGRect) -> Path {
        switch kind {
        case .roundedRect:
            return Path(roundedRect: box, cornerRadius: min(box.width, box.height) * 0.18, style: .continuous)
        case .ellipse:
            return Path(ellipseIn: box)
        case .circle:
            let side = min(box.width, box.height)
            return Path(ellipseIn: CGRect(x: box.midX - side / 2, y: box.midY - side / 2, width: side, height: side))
        case .line, .arrow:
            var path = Path()
            path.move(to: CGPoint(x: box.minX, y: box.maxY))
            path.addLine(to: CGPoint(x: box.maxX, y: box.minY))
            return path
        case .point:
            let radius: CGFloat = 2
            return Path(ellipseIn: CGRect(x: box.midX - radius, y: box.midY - radius, width: radius * 2, height: radius * 2))
        }
    }
}
