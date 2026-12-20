import AppKit

/// Experimental vertical candidate panel for macOS.
/// The compact state stays the native single row; expanding shows this vertical
/// layout with a header, scrolling/paged suggestions, info button and optional
/// shortcut panel on the right.
@MainActor
final class VerticalCandidatePanel {
    static let shared = VerticalCandidatePanel()

    private final class PanelWindow: NSPanel {
        override var canBecomeKey: Bool { false }
        override var canBecomeMain: Bool { false }
    }

    private let panelWidth: CGFloat = 184
    private let cornerRadius: CGFloat = 10
    private let topPad: CGFloat = 6
    private let headerHeight: CGFloat = 28
    private let rowHeight: CGFloat = 27
    private let rowGap: CGFloat = 1
    private let footerGap: CGFloat = 4
    private let footerHeight: CGFloat = 23
    private let bottomPad: CGFloat = 5
    private let buttonSide: CGFloat = 24
    private let maxVisibleRows = 4

    private let window: PanelWindow
    private let effect: NSVisualEffectView
    private let panelView: VerticalPanelView
    private let infoButton: VerticalInfoButton

    private let hintWindow: PanelWindow
    private let hintEffect: NSVisualEffectView
    private let hintView: VerticalShortcutView

    private var allRows: [String] = []
    private var visibleRows: [String] = []
    private var selectedIndex = 0
    private var hiddenCount = 0
    private var rowOffset = 0
    private var isShowingAll = false
    private var currentMode = ""
    private var currentChoices: [String] = []
    private var currentLetters: String?
    private var currentSelected: String?
    private var shortcutsVisible = false

    private init() {
        window = PanelWindow(contentRect: NSRect(x: 0, y: 0, width: panelWidth, height: 177),
                             styleMask: [.borderless, .nonactivatingPanel], backing: .buffered, defer: true)
        window.isOpaque = false
        window.backgroundColor = .clear
        window.hasShadow = true
        window.level = .popUpMenu
        window.collectionBehavior = [.canJoinAllSpaces, .fullScreenAuxiliary, .transient]
        window.hidesOnDeactivate = false

        effect = NSVisualEffectView(frame: NSRect(x: 0, y: 0, width: panelWidth, height: 177))
        effect.material = .popover
        effect.state = .active
        effect.wantsLayer = true
        effect.layer?.cornerRadius = cornerRadius
        effect.layer?.masksToBounds = true
        effect.layer?.borderWidth = 0.5

        panelView = VerticalPanelView(frame: NSRect(x: 0, y: 0, width: panelWidth, height: 177))
        effect.addSubview(panelView)

        infoButton = VerticalInfoButton(frame: NSRect(x: panelWidth - 6 - buttonSide, y: 0, width: buttonSide, height: buttonSide))
        infoButton.isBordered = false
        infoButton.title = ""
        infoButton.toolTip = "Shortcut hints"
        infoButton.setAccessibilityLabel("Shortcut hints")
        effect.addSubview(infoButton)

        window.contentView = effect

        hintWindow = PanelWindow(contentRect: NSRect(x: 0, y: 0, width: 228, height: 131),
                                 styleMask: [.borderless, .nonactivatingPanel], backing: .buffered, defer: true)
        hintWindow.isOpaque = false
        hintWindow.backgroundColor = .clear
        hintWindow.hasShadow = true
        hintWindow.level = .popUpMenu
        hintWindow.collectionBehavior = [.canJoinAllSpaces, .fullScreenAuxiliary, .transient]
        hintWindow.hidesOnDeactivate = false
        hintWindow.ignoresMouseEvents = true

        hintEffect = NSVisualEffectView(frame: NSRect(x: 0, y: 0, width: 228, height: 131))
        hintEffect.material = .popover
        hintEffect.state = .active
        hintEffect.wantsLayer = true
        hintEffect.layer?.cornerRadius = cornerRadius
        hintEffect.layer?.masksToBounds = true
        hintEffect.layer?.borderWidth = 0.5

        hintView = VerticalShortcutView(frame: NSRect(x: 0, y: 0, width: 228, height: 131))
        hintEffect.addSubview(hintView)
        hintWindow.contentView = hintEffect
        infoButton.target = self
        infoButton.action = #selector(toggleShortcuts(_:))
    }

    func show(choices: [String], letters: String?, selected: String?, mode: String, showAll: Bool, caret: NSRect) {
        currentChoices = choices
        currentLetters = letters
        currentSelected = selected
        currentMode = mode
        let previousRows = allRows
        let previousSelected = selectedIndex
        let previousShowAll = isShowingAll
        let appearance = NSApp.windows.first {
            $0.isVisible && String(describing: type(of: $0)) == "IMKUIPanel"
        }?.effectiveAppearance ?? NSApp.effectiveAppearance
        appearance.performAsCurrentDrawingAppearance {
            effect.layer?.borderColor = NSColor.separatorColor.withAlphaComponent(0.4).cgColor
            hintEffect.layer?.borderColor = NSColor.separatorColor.withAlphaComponent(0.4).cgColor
            window.appearance = appearance
            hintWindow.appearance = appearance
        }
        rebuildRows(choices: choices, letters: letters, selected: selected, showAll: showAll)
        if let screen = visibleScreen(for: caret) {
            let panelSize = NSSize(width: panelWidth, height: panelHeight())
            let origin = panelOrigin(size: panelSize, caret: caret, screen: screen)
            window.setFrame(NSRect(origin: origin, size: panelSize), display: true)
            panelView.frame = NSRect(origin: .zero, size: panelSize)
            effect.frame = NSRect(origin: .zero, size: panelSize)
            infoButton.frame = NSRect(x: panelSize.width - 6 - buttonSide,
                                      y: panelSize.height - topPad - headerHeight + (headerHeight - buttonSide) / 2,
                                      width: buttonSide, height: buttonSide)
            panelView.configure(rows: visibleRows, selectedIndex: selectedIndex - rowOffset,
                                hiddenCount: hiddenCount, showAll: isShowingAll,
                                totalRowCount: allRows.count, rowOffset: rowOffset,
                                mode: currentMode, width: panelSize.width,
                                topPad: topPad, headerHeight: headerHeight,
                                rowHeight: rowHeight, rowGap: rowGap,
                                footerGap: footerGap, footerHeight: footerHeight,
                                bottomPad: bottomPad)
            panelView.needsDisplay = true
            window.orderFrontRegardless()
            if shortcutsVisible {
                positionAndShowShortcuts(screen: screen)
            }
        }
        _ = previousRows
        _ = previousSelected
        _ = previousShowAll
    }

    func hide() {
        shortcutsVisible = false
        hintWindow.orderOut(nil)
        window.orderOut(nil)
    }

    var isVisible: Bool { window.isVisible }

    @objc private func toggleShortcuts(_ sender: Any?) {
        shortcutsVisible.toggle()
        infoButton.active = shortcutsVisible
        if shortcutsVisible {
            if let screen = visibleScreen(for: window.frame) {
                positionAndShowShortcuts(screen: screen)
            }
        } else {
            hintWindow.orderOut(nil)
        }
    }

    private func rebuildRows(choices: [String], letters: String?, selected: String?, showAll: Bool) {
        var rows: [String] = []
        if let letters, !letters.isEmpty, choices != [letters] {
            if choices.first == letters {
                rows = choices
            } else {
                rows = [letters] + choices
            }
        } else {
            rows = choices
        }
        allRows = rows
        var index = 0
        if let selected, let found = rows.firstIndex(of: selected) {
            index = found
        } else if rows.first == letters, rows.count > 1 {
            index = 1
        }
        selectedIndex = index
        isShowingAll = showAll
        if showAll || rows.count <= maxVisibleRows {
            rowOffset = 0
            visibleRows = rows
        } else {
            let maxOffset = max(0, rows.count - maxVisibleRows)
            rowOffset = min(max(0, index - maxVisibleRows + 1), maxOffset)
            visibleRows = Array(rows[rowOffset..<(rowOffset + maxVisibleRows)])
        }
        hiddenCount = max(0, rows.count - maxVisibleRows)
    }

    private func panelHeight() -> CGFloat {
        let rowsHeight = CGFloat(visibleRows.count) * rowHeight
            + CGFloat(max(0, visibleRows.count - 1)) * rowGap
        let footerOn = hiddenCount > 0 || (isShowingAll && allRows.count > maxVisibleRows)
        let footer = footerOn ? footerGap + footerHeight : 0
        return topPad + headerHeight + rowsHeight + footer + bottomPad
    }

    private func visibleScreen(for rect: NSRect) -> NSRect? {
        let screens = NSScreen.screens
        if let match = screens.first(where: { $0.frame.intersects(rect) }) {
            return match.visibleFrame
        }
        return screens.first?.visibleFrame
    }

    private func panelOrigin(size: NSSize, caret: NSRect, screen: NSRect) -> NSPoint {
        var x = caret.minX
        var y = caret.minY - size.height - 6
        if y < screen.minY + 6 {
            y = caret.maxY + 6
        }
        x = min(max(x, screen.minX + 8), screen.maxX - size.width - 8)
        y = min(max(y, screen.minY + 8), screen.maxY - size.height - 8)
        return NSPoint(x: x, y: y)
    }

    private func shortcutRows() -> [VerticalShortcutRow] {
        [
            VerticalShortcutRow(keys: ["Space", "Return"], text: "Pick highlighted word"),
            VerticalShortcutRow(keys: ["↑", "↓"], text: "Choose suggestion"),
            VerticalShortcutRow(keys: ["Tab", "⇧Tab"], text: "Next / previous suggestion"),
            VerticalShortcutRow(keys: ["PgDn", "PgUp"], text: isShowingAll ? "Show fewer" : "Show all"),
            VerticalShortcutRow(keys: ["Esc"], text: "Keep Roman letters"),
        ]
    }

    private func positionAndShowShortcuts(screen: NSRect) {
        let rows = shortcutRows()
        let size = VerticalShortcutView.panelSize(mode: currentMode, rows: rows)
        hintView.frame = NSRect(origin: .zero, size: size)
        hintView.configure(mode: currentMode, rows: rows)
        hintView.needsDisplay = true
        hintWindow.setContentSize(size)
        hintEffect.frame = NSRect(origin: .zero, size: size)
        let panel = window.frame
        var x = panel.maxX + 8
        if x + size.width > screen.maxX - 8 {
            x = panel.minX - size.width - 8
        }
        x = min(max(x, screen.minX + 8), screen.maxX - size.width - 8)
        var y = panel.maxY - size.height
        y = min(max(y, screen.minY + 8), screen.maxY - size.height - 8)
        hintWindow.setFrameOrigin(NSPoint(x: x, y: y))
        hintWindow.orderFrontRegardless()
    }
}

struct VerticalShortcutRow: Equatable {
    let keys: [String]
    let text: String
}

@MainActor
private final class VerticalPanelView: NSView {
    private var rows: [String] = []
    private var selectedIndex = 0
    private var hiddenCount = 0
    private var showAll = false
    private var totalRowCount = 0
    private var rowOffset = 0
    private var mode = ""
    private var panelWidth: CGFloat = 184
    private var topPad: CGFloat = 6
    private var headerHeight: CGFloat = 28
    private var rowHeight: CGFloat = 27
    private var rowGap: CGFloat = 1
    private var footerGap: CGFloat = 4
    private var footerHeight: CGFloat = 23
    private var bottomPad: CGFloat = 5

    private let rowFont = NSFont.systemFont(ofSize: 14.5, weight: .regular)
    private let selectedFont = NSFont.systemFont(ofSize: 14.5, weight: .medium)
    private let headerFont = NSFont.systemFont(ofSize: 11.5, weight: .medium)
    private let footerFont = NSFont.systemFont(ofSize: 10.5, weight: .regular)

    override var isFlipped: Bool { true }

    func configure(rows: [String], selectedIndex: Int, hiddenCount: Int, showAll: Bool,
                   totalRowCount: Int, rowOffset: Int,
                   mode: String, width: CGFloat, topPad: CGFloat, headerHeight: CGFloat,
                   rowHeight: CGFloat, rowGap: CGFloat, footerGap: CGFloat,
                   footerHeight: CGFloat, bottomPad: CGFloat) {
        self.rows = rows
        self.selectedIndex = selectedIndex
        self.hiddenCount = hiddenCount
        self.showAll = showAll
        self.totalRowCount = totalRowCount
        self.rowOffset = rowOffset
        self.mode = mode
        self.panelWidth = width
        self.topPad = topPad
        self.headerHeight = headerHeight
        self.rowHeight = rowHeight
        self.rowGap = rowGap
        self.footerGap = footerGap
        self.footerHeight = footerHeight
        self.bottomPad = bottomPad
        setAccessibilityElement(true)
        setAccessibilityRole(.list)
        setAccessibilityLabel("Suggestions")
        setAccessibilityValue(rows.joined(separator: ", "))
    }

    override func draw(_ dirtyRect: NSRect) {
        super.draw(dirtyRect)
        let headerAttrs: [NSAttributedString.Key: Any] = [
            .font: headerFont,
            .foregroundColor: NSColor.secondaryLabelColor,
        ]
        let header = mode as NSString
        let headerSize = header.size(withAttributes: headerAttrs)
        header.draw(at: NSPoint(x: 11, y: topPad + (headerHeight - headerSize.height) / 2),
                    withAttributes: headerAttrs)

        var y = topPad + headerHeight
        for (index, candidate) in rows.enumerated() {
            let scrollbarInset: CGFloat = (!showAll && totalRowCount > rows.count) ? 12 : 6
            let rect = NSRect(x: 6, y: y, width: panelWidth - 6 - scrollbarInset, height: rowHeight)
            let selected = index == selectedIndex
            if selected {
                NSColor.controlAccentColor.setFill()
                NSBezierPath(roundedRect: rect, xRadius: 6, yRadius: 6).fill()
            }
            let attrs: [NSAttributedString.Key: Any] = [
                .font: selected ? selectedFont : rowFont,
                .foregroundColor: selected ? NSColor.white : NSColor.labelColor,
            ]
            let text = candidate as NSString
            let size = text.size(withAttributes: attrs)
            text.draw(at: NSPoint(x: rect.minX + 8, y: rect.midY - size.height / 2),
                      withAttributes: attrs)
            if index < rows.count - 1 {
                // Japanese-style hairline between quiet rows (hidden around the accent pill).
                if !selected && index + 1 != selectedIndex {
                    let lineY = y + rowHeight + rowGap / 2
                    NSColor.labelColor.withAlphaComponent(0.11).setFill()
                    NSRect(x: 8, y: lineY - 0.5, width: panelWidth - 16, height: 1).fill()
                }
                y += rowHeight + rowGap
            } else {
                y += rowHeight
            }
        }

        drawScrollbar(rowsTop: topPad + headerHeight, rowsBottom: y)
        let footerOn = hiddenCount > 0 || (showAll && rows.count > 4)
        guard footerOn else { return }
        let footerTop = y + footerGap
        NSColor.labelColor.withAlphaComponent(0.16).setFill()
        NSRect(x: 8, y: footerTop, width: panelWidth - 16, height: 1).fill()
        let footerText: String
        if showAll {
            footerText = "⌃ PgUp: show fewer"
        } else {
            footerText = "⌄ \(hiddenCount) more · PgDn: show all"
        }
        let footerAttrs: [NSAttributedString.Key: Any] = [
            .font: footerFont,
            .foregroundColor: NSColor.secondaryLabelColor,
        ]
        let footer = footerText as NSString
        let footerSize = footer.size(withAttributes: footerAttrs)
        footer.draw(at: NSPoint(x: 11, y: footerTop + (footerHeight - footerSize.height) / 2),
                    withAttributes: footerAttrs)
    }

    private func drawScrollbar(rowsTop: CGFloat, rowsBottom: CGFloat) {
        guard !showAll, totalRowCount > rows.count, rows.count > 0 else { return }
        let trackHeight = max(1, rowsBottom - rowsTop - 4)
        let visible = CGFloat(rows.count)
        let total = CGFloat(totalRowCount)
        let thumbHeight = max(22, trackHeight * visible / total)
        let scrollable = total - visible
        let progress = scrollable > 0 ? CGFloat(rowOffset) / scrollable : 0
        let thumbY = rowsTop + 2 + (trackHeight - thumbHeight) * progress
        let thumbRect = NSRect(x: panelWidth - 8, y: thumbY, width: 4, height: thumbHeight)
        NSColor.labelColor.withAlphaComponent(0.34).setFill()
        NSBezierPath(roundedRect: thumbRect, xRadius: 2, yRadius: 2).fill()
    }
}

@MainActor
private final class VerticalInfoButton: NSButton {
    private var hovered = false
    private var pressed = false
    private var tracking: NSTrackingArea?
    var active = false {
        didSet {
            guard active != oldValue else { return }
            needsDisplay = true
        }
    }

    override func acceptsFirstMouse(for event: NSEvent?) -> Bool { true }
    override var mouseDownCanMoveWindow: Bool { false }

    override func updateTrackingAreas() {
        super.updateTrackingAreas()
        if let tracking { removeTrackingArea(tracking) }
        let area = NSTrackingArea(rect: bounds,
                                  options: [.mouseEnteredAndExited, .activeAlways, .inVisibleRect],
                                  owner: self, userInfo: nil)
        addTrackingArea(area)
        tracking = area
    }

    override func mouseEntered(with event: NSEvent) {
        hovered = true
        needsDisplay = true
    }

    override func mouseExited(with event: NSEvent) {
        hovered = false
        pressed = false
        needsDisplay = true
    }

    override func mouseDown(with event: NSEvent) {
        pressed = true
        needsDisplay = true
        super.mouseDown(with: event)
        pressed = false
        needsDisplay = true
    }

    override func resetCursorRects() {
        addCursorRect(bounds, cursor: .pointingHand)
    }

    override func draw(_ dirtyRect: NSRect) {
        let intensity: CGFloat = active ? 0.10 : (pressed ? 0.12 : (hovered ? 0.07 : 0))
        if intensity > 0 {
            NSColor.labelColor.withAlphaComponent(intensity).setFill()
            NSBezierPath(ovalIn: bounds.insetBy(dx: 1, dy: 1)).fill()
        }
        let color: NSColor = active ? .labelColor : .secondaryLabelColor
        let config = NSImage.SymbolConfiguration(pointSize: 14, weight: .regular)
            .applying(NSImage.SymbolConfiguration(paletteColors: [color]))
        if let icon = NSImage(systemSymbolName: "info.circle", accessibilityDescription: nil)?
            .withSymbolConfiguration(config) {
            let size = icon.size
            let rect = NSRect(x: bounds.midX - size.width / 2, y: bounds.midY - size.height / 2,
                              width: size.width, height: size.height)
            icon.draw(in: rect, from: .zero, operation: .sourceOver, fraction: 1,
                      respectFlipped: true, hints: nil)
        }
    }
}

@MainActor
private final class VerticalShortcutView: NSView {
    private var mode = ""
    private var rows: [VerticalShortcutRow] = []
    private let horizontalPadding: CGFloat = 11
    private let verticalPadding: CGFloat = 9
    private let headerHeight: CGFloat = 14
    private let headerGap: CGFloat = 6
    private let rowHeight: CGFloat = 21
    private let rowSpacing: CGFloat = 3
    private let columnGap: CGFloat = 11
    private let keyHeight: CGFloat = 18
    private let keyGap: CGFloat = 3
    private let keyFont = NSFont.systemFont(ofSize: 10.5, weight: .medium)
    private let bodyFont = NSFont.systemFont(ofSize: 11)
    private let modeFont = NSFont.systemFont(ofSize: 10.5)
    private let headerFont = NSFont.systemFont(ofSize: 11, weight: .semibold)

    override var isFlipped: Bool { true }

    func configure(mode: String, rows: [VerticalShortcutRow]) {
        self.mode = mode
        self.rows = rows
    }

    private func keyTextWidth(_ key: String) -> CGFloat {
        ceil((key as NSString).size(withAttributes: [.font: keyFont]).width) + 10
    }

    private func keyAreaWidth(_ row: VerticalShortcutRow) -> CGFloat {
        let widths = row.keys.map(keyTextWidth)
        return widths.reduce(0, +) + CGFloat(max(0, widths.count - 1)) * keyGap
    }

    private func metrics() -> (width: CGFloat, height: CGFloat, keyColumn: CGFloat) {
        let bodyWidth = rows.map { ceil(($0.text as NSString).size(withAttributes: [.font: bodyFont]).width) }.max() ?? 0
        let keyColumn = rows.map(keyAreaWidth).max() ?? 0
        let headerText = "Shortcut keys"
        let headerWidth = ceil((headerText as NSString).size(withAttributes: [.font: headerFont]).width)
        let modeWidth = mode.isEmpty ? 0 : ceil((mode as NSString).size(withAttributes: [.font: modeFont]).width)
        let headerRowWidth = headerWidth + (mode.isEmpty ? 0 : columnGap + modeWidth)
        let contentWidth = max(keyColumn + columnGap + bodyWidth, headerRowWidth)
        let rowsHeight = CGFloat(rows.count) * rowHeight + CGFloat(max(0, rows.count - 1)) * rowSpacing
        let height = verticalPadding * 2 + headerHeight + headerGap + rowsHeight
        return (contentWidth + horizontalPadding * 2, height, keyColumn)
    }

    static func panelSize(mode: String, rows: [VerticalShortcutRow]) -> NSSize {
        let probe = VerticalShortcutView(frame: .zero)
        probe.mode = mode
        probe.rows = rows
        let size = probe.metrics()
        return NSSize(width: ceil(size.width), height: ceil(size.height))
    }

    override func draw(_ dirtyRect: NSRect) {
        super.draw(dirtyRect)
        let metrics = metrics()
        var y = verticalPadding
        let headerAttrs: [NSAttributedString.Key: Any] = [.font: headerFont, .foregroundColor: NSColor.labelColor]
        let header = "Shortcut keys" as NSString
        let headerSize = header.size(withAttributes: headerAttrs)
        header.draw(at: NSPoint(x: horizontalPadding, y: y + (headerHeight - headerSize.height) / 2),
                    withAttributes: headerAttrs)
        if !mode.isEmpty {
            let attrs: [NSAttributedString.Key: Any] = [.font: modeFont, .foregroundColor: NSColor.secondaryLabelColor]
            let size = (mode as NSString).size(withAttributes: attrs)
            (mode as NSString).draw(at: NSPoint(x: bounds.width - horizontalPadding - size.width,
                                                y: y + (headerHeight - size.height) / 2),
                                    withAttributes: attrs)
        }
        y += headerHeight + headerGap
        for row in rows {
            var x = horizontalPadding
            let chipY = y + (rowHeight - keyHeight) / 2
            for key in row.keys {
                let width = keyTextWidth(key)
                let rect = NSRect(x: x, y: chipY, width: width, height: keyHeight)
                let path = NSBezierPath(roundedRect: rect, xRadius: 4.5, yRadius: 4.5)
                NSColor.labelColor.withAlphaComponent(0.07).setFill()
                path.fill()
                NSColor.separatorColor.withAlphaComponent(0.55).setStroke()
                path.lineWidth = 0.5
                path.stroke()
                let attrs: [NSAttributedString.Key: Any] = [.font: keyFont, .foregroundColor: NSColor.labelColor]
                let text = key as NSString
                let size = text.size(withAttributes: attrs)
                text.draw(at: NSPoint(x: rect.midX - size.width / 2, y: rect.midY - size.height / 2),
                          withAttributes: attrs)
                x += width + keyGap
            }
            let bodyX = horizontalPadding + metrics.keyColumn + columnGap
            let attrs: [NSAttributedString.Key: Any] = [.font: bodyFont, .foregroundColor: NSColor.labelColor]
            let text = row.text as NSString
            let size = text.size(withAttributes: attrs)
            text.draw(at: NSPoint(x: bodyX, y: y + (rowHeight - size.height) / 2),
                      withAttributes: attrs)
            y += rowHeight + rowSpacing
        }
    }
}
