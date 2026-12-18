import Foundation

/// What the assistant is shown: the words the app already read on the pages, never the ink itself. The page on show
/// comes first, then its neighbours, up to a limit a model can hold.
@MainActor
enum AssistantContext {
    /// About two thousand words, which both the on-device and the small cloud models can take comfortably.
    static let limit = 12_000

    static func notes(for document: NotebookDocument, around index: Int) async -> (text: String, title: String) {
        let pages = document.pages
        guard pages.indices.contains(index) else { return ("", document.title) }
        // The page on show, then the ones before it, nearest first, then the ones after.
        let order = [index] + Array((0..<index).reversed()) + Array((index + 1)..<pages.count)
        var text = ""
        for position in order where pages.indices.contains(position) {
            let page = pages[position]
            let words = await pageWords(document: document, page: page, number: position + 1)
            guard !words.isEmpty else { continue }
            let block = "Page \(position + 1):\n\(words)\n\n"
            if text.count + block.count > limit {
                let room = max(0, limit - text.count)
                if room > 200 { text += String(block.prefix(room)) }
                break
            }
            text += block
        }
        return (text.trimmingCharacters(in: .whitespacesAndNewlines), document.title)
    }

    /// A page's words: what was read from its writing, its typed boxes, and what its pictures and PDFs said.
    private static func pageWords(document: NotebookDocument, page: NotebookPage, number: Int) async -> String {
        var parts: [String] = []
        if let read = await document.package.readText(page.id), !read.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            parts.append(read)
        }
        for item in page.items {
            if let box = item.text, !box.string.isEmpty { parts.append(box.string) }
        }
        // What the page's pictures and PDFs were read as, kept beside the pages by the handwriting indexer.
        for (key, lines) in await document.package.readPictureText(page.id).sorted(by: { $0.key < $1.key }) {
            _ = key
            let words = lines.joined(separator: " ").trimmingCharacters(in: .whitespacesAndNewlines)
            if !words.isEmpty { parts.append(words) }
        }
        return parts.joined(separator: "\n").trimmingCharacters(in: .whitespacesAndNewlines)
    }
}
