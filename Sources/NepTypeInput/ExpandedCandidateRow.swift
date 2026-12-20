import AppKit

/// Experimental single-row expanded candidate strip for macOS.
/// Keeps the native candidate row for the collapsed state and mirrors the
/// Windows Option B layout when every suggestion is shown at once.
@MainActor
final class ExpandedCandidateRow {
    static let shared = ExpandedCandidateRow()

    private final class RowWindow: NSPanel {
        override var canBecomeKey: Bool { false }
        override var canBecomeMain: Bool { false }
    }

    fileprivate struct Item {
        let text: String
        let number: Int
        let isPrefix: Bool
        let width: CGFloat
    }

    private let rowHeight: CGFloat = 28
    private let rowPadX: CGFloat = 5
    private let itemHeight: CGFloat = 24
    private let itemPadX: CGFloat = 7
    private let numberGap: CGFloat = 4
    private let itemGap: CGFloat = 2
    private let dividerGap: CGFloat = 4
    private let chevronWidth: CGFloat = 20
    private let font = NSFont.systemFont(ofSize: 15, weight: .semibold)
    private let numberFont = NSFont.monospacedDigitSystemFont(ofSize: 10, weight: .regular)

    private var items: [Item] = []
    private var selectedIndex = 0
    private var hasPrefix = false

    private let window: RowWindow
    private let effect: NSVisualEffectView
    private let stripView: StripView

    private init() {
        window = RowWindow(contentRect: NSRect(x: 0, y: 0, width: 320, height: rowHeight),
                           styleMask: [.borderless, .nonactivatingPanel], backing: .buffered, defer: true)
        window.isOpaque = false
        window.backgroundColor = .clear
        window.hasShadow = true
        window.level = .popUpMenu
        window.collectionBehavior = [.canJoinAllSpaces, .fullScreenAuxiliary, .transient]
        window.hidesOnDeactivate = false
        window.ignoresMouseEvents = true

        effect = NSVisualEffectView(frame: NSRect(x: 0, y: 0, width: 320, height: rowHeight))
        effect.material = .popover
        effect.state = .active
        effect.wantsLayer = true
        effect.layer?.cornerRadius = rowHeight / 2
        effect.layer?.masksToBounds = true
        effect.layer?.borderWidth = 0.5

        stripView = StripView(frame: NSRect(x: 0, y: 0, width: 320, height: rowHeight))
        effect.addSubview(stripView)
        window.contentView = effect
    }

    func show(choices: [String], letters: String?, selected: String?, caret: NSRect) {
        guard !choices.isEmpty else { hide(); return }
        let resolved = resolveAppearance()
        resolved.performAsCurrentDrawingAppearance {
            effect.layer?.borderColor = NSColor.separatorColor.withAlphaComponent(0.4).cgColor
            window.appearance = resolved
        }
        let hasLetters = letters != nil && choices != [letters!]
        var displayChoices = choices
        if hasLetters, choices.count > 1, choices.first == letters {
            // The Roman original is shown once, in the leading slot.
            displayChoices.removeFirst()
        }
        let limit = hasLetters ? 8 : 9
        let visibleChoices = Array(displayChoices.prefix(limit))
        var display: [(text: String, prefix: Bool)] = []
        if let letters, hasLetters {
            display.append((letters, true))
        }
        display.append(contentsOf: visibleChoices.map { ($0, false) })
        items = makeItems(display: display)
        hasPrefix = hasLetters
        selectedIndex = resolveSelected(selected, letters: letters, hasPrefix: hasLetters,
                                        visibleChoices: visibleChoices)
        let size = rowSize()
        stripView.frame = NSRect(origin: .zero, size: size)
        stripView.configure(items: items, selectedIndex: selectedIndex, hasPrefix: hasPrefix,
                            itemHeight: itemHeight, itemPadX: itemPadX, numberGap: numberGap,
                            itemGap: itemGap, dividerGap: dividerGap, chevronWidth: chevronWidth,
                            font: font, numberFont: numberFont)
        stripView.needsDisplay = true
        effect.frame = NSRect(origin: .zero, size: size)
        effect.layer?.cornerRadius = rowHeight / 2
        window.setContentSize(size)
        window.setFrameOrigin(rowOrigin(size: size, caret: caret))
        window.orderFrontRegardless()
    }

    func hide() {
        window.orderOut(nil)
    }

    var frame: NSRect { window.frame }

    private func resolveAppearance() -> NSAppearance {
        let candidate = NSApp.windows.first {
            $0.isVisible && String(describing: type(of: $0)) == "IMKUIPanel"
        }
        return candidate?.effectiveAppearance ?? NSApp.effectiveAppearance
    }

    private func makeItems(display: [(text: String, prefix: Bool)]) -> [Item] {
        var result: [Item] = []
        for (index, entry) in display.enumerated() {
            let number = index + 1
            let textWidth = ceil((entry.text as NSString).size(withAttributes: [.font: font]).width)
            let numberWidth = ceil(("\(number)" as NSString).size(withAttributes: [.font: numberFont]).width)
            let width = itemPadX * 2 + numberWidth + numberGap + textWidth
            result.append(Item(text: entry.text, number: number, isPrefix: entry.prefix, width: width))
        }
        return result
    }

    private func resolveSelected(_ selected: String?, letters: String?, hasPrefix: Bool,
                                 visibleChoices: [String]) -> Int {
        guard let selected else { return hasPrefix ? 0 : 1 }
        if hasPrefix, selected == letters { return 0 }
        if let index = visibleChoices.firstIndex(of: selected) {
            return index + (hasPrefix ? 1 : 0)
        }
        return 0
    }

    private func rowSize() -> NSSize {
        var width = rowPadX * 2
        for (index, item) in items.enumerated() {
            width += item.width
            if index == 0 && hasPrefix {
                width += dividerGap * 2 + 1
            } else if index == items.count - 1 {
                width += itemGap + dividerGap * 2 + 1 + chevronWidth
            } else if index > 0 {
                width += itemGap
            }
        }
        return NSSize(width: ceil(width), height: rowHeight)
    }

    private func rowOrigin(size: NSSize, caret: NSRect) -> NSPoint {
        let screens = NSScreen.screens
        let screen = screens.first { $0.frame.intersects(caret) }?.visibleFrame ?? screens.first?.visibleFrame ?? .zero
        var origin = NSPoint(x: caret.minX - rowPadX - itemPadX,
                             y: caret.minY - size.height - 6)
        if origin.y < screen.minY + 4 {
            origin.y = caret.maxY + 6
        }
        origin.x = min(max(origin.x, screen.minX + 8), screen.maxX - size.width - 8)
        origin.y = min(max(origin.y, screen.minY + 8), screen.maxY - size.height - 8)
        return origin
    }
}

@MainActor
private final class StripView: NSView {
    private var items: [ExpandedCandidateRow.Item] = []
    private var selectedIndex = 0
    private var hasPrefix = false
    private var itemHeight: CGFloat = 24
    private var itemPadX: CGFloat = 7
    private var numberGap: CGFloat = 4
    private var itemGap: CGFloat = 2
    private var dividerGap: CGFloat = 4
    private var chevronWidth: CGFloat = 20
    private var font = NSFont.systemFont(ofSize: 15, weight: .semibold)
    private var numberFont = NSFont.monospacedDigitSystemFont(ofSize: 10, weight: .regular)

    override var isFlipped: Bool { true }

    func configure(items: [ExpandedCandidateRow.Item], selectedIndex: Int, hasPrefix: Bool,
                   itemHeight: CGFloat, itemPadX: CGFloat, numberGap: CGFloat,
                   itemGap: CGFloat, dividerGap: CGFloat, chevronWidth: CGFloat,
                   font: NSFont, numberFont: NSFont) {
        self.items = items
        self.selectedIndex = selectedIndex
        self.hasPrefix = hasPrefix
        self.itemHeight = itemHeight
        self.itemPadX = itemPadX
        self.numberGap = numberGap
        self.itemGap = itemGap
        self.dividerGap = dividerGap
        self.chevronWidth = chevronWidth
        self.font = font
        self.numberFont = numberFont
        setAccessibilityElement(true)
        setAccessibilityRole(.list)
        setAccessibilityLabel("Suggestions")
        setAccessibilityValue(items.map(\.text).joined(separator: ", "))
    }

    override func draw(_ dirtyRect: NSRect) {
        super.draw(dirtyRect)
        let padX: CGFloat = 5
        var x = padX
        let y = (bounds.height - itemHeight) / 2
        for (index, item) in items.enumerated() {
            let rect = NSRect(x: x, y: y, width: item.width, height: itemHeight)
            let selected = index == selectedIndex
            if selected {
                NSColor.controlAccentColor.setFill()
                let radius = itemHeight / 2
                NSBezierPath(roundedRect: rect, xRadius: radius, yRadius: radius).fill()
            }
            let numberColor: NSColor = selected
                ? NSColor.white.withAlphaComponent(0.78)
                : NSColor.secondaryLabelColor.withAlphaComponent(0.62)
            let textColor: NSColor = selected ? .white : .labelColor
            let number = "\(item.number)" as NSString
            let numberAttrs: [NSAttributedString.Key: Any] = [
                .font: numberFont,
                .foregroundColor: numberColor,
            ]
            let numberSize = number.size(withAttributes: numberAttrs)
            number.draw(at: NSPoint(x: rect.minX + itemPadX,
                                    y: rect.midY - numberSize.height / 2 + 0.5),
                        withAttributes: numberAttrs)
            let text = item.text as NSString
            let textAttrs: [NSAttributedString.Key: Any] = [
                .font: font,
                .foregroundColor: textColor,
            ]
            let textSize = text.size(withAttributes: textAttrs)
            let textX = rect.minX + itemPadX + numberSize.width + numberGap
            text.draw(at: NSPoint(x: textX, y: rect.midY - textSize.height / 2),
                      withAttributes: textAttrs)
            x = rect.maxX
            if index == 0 && hasPrefix {
                x += dividerGap
                drawDivider(x: x)
                x += 1 + dividerGap
            } else if index == items.count - 1 {
                x += itemGap + dividerGap
                drawDivider(x: x)
                x += 1 + dividerGap
                drawChevrons(area: NSRect(x: x, y: 0, width: chevronWidth, height: bounds.height))
            } else {
                x += itemGap
            }
        }
    }

    private func drawDivider(x: CGFloat) {
        NSColor.labelColor.withAlphaComponent(0.18).setFill()
        let height = min(14, bounds.height - 10)
        NSRect(x: x, y: (bounds.height - height) / 2, width: 1, height: height).fill()
    }

    private func drawChevrons(area: NSRect) {
        let cx = area.midX
        let cy = area.midY
        let up = NSBezierPath()
        up.move(to: NSPoint(x: cx - 3.2, y: cy - 0.8))
        up.line(to: NSPoint(x: cx, y: cy - 4))
        up.line(to: NSPoint(x: cx + 3.2, y: cy - 0.8))
        up.lineWidth = 1.5
        up.lineCapStyle = .round
        up.lineJoinStyle = .round
        NSColor.labelColor.withAlphaComponent(0.86).setStroke()
        up.stroke()

        let down = NSBezierPath()
        down.move(to: NSPoint(x: cx - 3.2, y: cy + 1.2))
        down.line(to: NSPoint(x: cx, y: cy + 4.4))
        down.line(to: NSPoint(x: cx + 3.2, y: cy + 1.2))
        down.lineWidth = 1.5
        down.lineCapStyle = .round
        down.lineJoinStyle = .round
        NSColor.secondaryLabelColor.withAlphaComponent(0.32).setStroke()
        down.stroke()
    }
}
