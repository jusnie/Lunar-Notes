import PencilKit
import UIKit

/// Turns the assistant's diagram into real PenKit strokes, so what it draws is ink: it sits under the pen, it can be
/// erased, moved and selected, and it exports with the page. No part of it is a picture.
@MainActor
enum AssistantInk {
    /// The width every line of a diagram is drawn at, in page points.
    static let width: CGFloat = 3

    /// Strokes for the answer's shapes, in a square of the page.
    static func strokes(for lines: [AssistantLine], in square: CGRect, ink: UIColor) -> [PKStroke] {
        let tool = PKInkingTool(.pen, color: ink, width: width)
        var strokes: [PKStroke] = []
        for line in lines {
            guard case .shape(let kind, let unit) = line else { continue }
            let box = CGRect(x: square.minX + unit.minX * square.width, y: square.minY + unit.minY * square.height,
                             width: unit.width * square.width, height: unit.height * square.height)
            switch kind {
            case .roundedRect:
                strokes.append(contentsOf: roundedRectangle(box, tool: tool))
            case .ellipse:
                strokes.append(contentsOf: ellipse(box, tool: tool))
            case .circle:
                let side = min(box.width, box.height)
                let centre = CGPoint(x: box.midX, y: box.midY)
                strokes.append(contentsOf: ellipse(CGRect(x: centre.x - side / 2, y: centre.y - side / 2,
                                                          width: side, height: side), tool: tool))
            case .line, .arrow:
                // A segment runs corner to corner of its box.
                let from = CGPoint(x: box.minX, y: box.maxY), to = CGPoint(x: box.maxX, y: box.minY)
                strokes.append(stroke([from, to], tool: tool))
                if kind == .arrow { strokes.append(contentsOf: arrowHead(from: from, to: to, tool: tool)) }
            case .point:
                let radius: CGFloat = 2.2
                let centre = CGPoint(x: box.midX, y: box.midY)
                strokes.append(stroke([CGPoint(x: centre.x - radius, y: centre.y),
                                       CGPoint(x: centre.x + radius, y: centre.y)], tool: tool))
            }
        }
        return strokes
    }

    // MARK: Shapes

    private static func roundedRectangle(_ box: CGRect, tool: PKInkingTool) -> [PKStroke] {
        let radius = min(box.width, box.height) * 0.18
        var path: [CGPoint] = []
        // Each corner as a quarter circle, so the rectangle reads as a drawn outline rather than four lines.
        let corners: [(CGPoint, CGFloat)] = [
            (CGPoint(x: box.maxX - radius, y: box.minY + radius), -.pi / 2),
            (CGPoint(x: box.maxX - radius, y: box.maxY - radius), 0),
            (CGPoint(x: box.minX + radius, y: box.maxY - radius), .pi / 2),
            (CGPoint(x: box.minX + radius, y: box.minY + radius), .pi)
        ]
        for (centre, start) in corners {
            for step in 0...6 {
                let angle = start + CGFloat(step) / 6 * (.pi / 2)
                path.append(CGPoint(x: centre.x + radius * cos(angle), y: centre.y + radius * sin(angle)))
            }
        }
        path.append(path[0])
        return [stroke(path, tool: tool)]
    }

    private static func ellipse(_ box: CGRect, tool: PKInkingTool) -> [PKStroke] {
        let centre = CGPoint(x: box.midX, y: box.midY)
        let rx = box.width / 2, ry = box.height / 2
        var path: [CGPoint] = []
        for step in 0...48 {
            let angle = CGFloat(step) / 48 * 2 * .pi
            path.append(CGPoint(x: centre.x + rx * cos(angle), y: centre.y + ry * sin(angle)))
        }
        return [stroke(path, tool: tool)]
    }

    /// The two barbs of an arrowhead, at 30° to the shaft.
    private static func arrowHead(from: CGPoint, to: CGPoint, tool: PKInkingTool) -> [PKStroke] {
        let angle = atan2(to.y - from.y, to.x - from.x)
        let length = min(18, hypot(to.x - from.x, to.y - from.y) * 0.35)
        return [0.5, -0.5].map { spread in
            let barb = CGPoint(x: to.x - length * cos(angle + spread), y: to.y - length * sin(angle + spread))
            return stroke([to, barb], tool: tool)
        }
    }

    // MARK: Strokes

    /// One stroke through the points, at the tool's width and colour.
    private static func stroke(_ points: [CGPoint], tool: PKInkingTool) -> PKStroke {
        let ink = PKInk(tool.inkType, color: tool.color)
        let control = points.map { point($0, width: tool.width) }
        let path = PKStrokePath(controlPoints: control, creationDate: Date())
        return PKStroke(ink: ink, path: path)
    }

    private static func point(_ location: CGPoint, width: CGFloat) -> PKStrokePoint {
        PKStrokePoint(location: location, timeOffset: 0, size: CGSize(width: width, height: width),
                      opacity: 1, force: 1, azimuth: 0, altitude: .pi / 2)
    }
}
