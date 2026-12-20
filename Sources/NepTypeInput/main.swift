import AppKit
import InputMethodKit
import CryptoKit
import NepaliCore

enum SharedPanel {
    nonisolated(unsafe) static var instance: IMKCandidates?
    /// `selected` is the word now shown in the text. The panel keeps its own
    /// highlight, so it must be moved to match after every update.
    nonisolated(unsafe) private static var expanded = false
    /// Counts every show and hide, so a timed list never closes a newer one.
    nonisolated(unsafe) private static var generation = 0
    /// `hidden` is how many suggestions the row leaves out; `expanded` shows them all in a grid.
    /// `letters` are the letters typed. They lead the row and are not a choice, so the highlight starts after them.
    /// `hint` replaces the key names under the list, and `seconds` closes the list by itself.
    static func show(_ choices: [String], letters: String? = nil, selected: String? = nil, hidden: Int = 0, expanded: Bool = false, showAllVertical: Bool = false, mode: String = "", hint: String? = nil, caret: NSRect = .zero, for seconds: Double? = nil) {
        DispatchQueue.main.async {
            generation &+= 1
            guard let panel = instance else { return }
            SharedPanel.expanded = expanded
            let words = row(choices, letters: letters, expanded: expanded)
            if expanded {
                // Experimental vertical layout: keep the compact row for the native
                // path and replace the grid with a vertical candidate panel.
                panel.hide()
                MainActor.assumeIsolated {
                    KeyHintStrip.shared.hide()
                    ShortcutHints.hideIfNeeded()
                    VerticalCandidatePanel.shared.show(choices: choices, letters: letters,
                                                       selected: selected, mode: mode,
                                                       showAll: showAllVertical, caret: caret)
                }
            } else {
                if panel.panelType() != kIMKSingleRowSteppingCandidatePanel {
                    panel.setPanelType(kIMKSingleRowSteppingCandidatePanel)
                }
                panel.setCandidateData(words)
                panel.show(kIMKLocateCandidatesBelowHint)
                if let selected, let index = choices.firstIndex(of: selected) { highlight(index + words.count - choices.count, of: words, in: panel) }
                MainActor.assumeIsolated {
                    VerticalCandidatePanel.shared.hide()
                    KeyHintStrip.shared.hide()
                    let candidateWindow = NSApp.windows.first { $0.isVisible && String(describing: type(of: $0)) == "IMKUIPanel" }
                    let frame = KeyHintStrip.resolvedFrame(reported: panel.candidateFrame(), visible: candidateWindow?.frame, caret: caret)
                    ShortcutHints.shared.update(rowFrame: frame, mode: mode, stop: hint == KeyHintStrip.stopText,
                                                hidden: hidden, expanded: expanded,
                                                appearance: candidateWindow?.effectiveAppearance)
                }
            }
            guard let seconds else { return }
            let shown = generation
            DispatchQueue.main.asyncAfter(deadline: .now() + seconds) { if generation == shown { hide() } }
        }
    }
    static let separator = "  │"
    /// What the panel lists: the letters typed and a bar, then the choices. Text that can only stay as typed
    /// (a link, an email) is listed once. The grid has no letters: on macOS 26 its highlight
    /// cannot be moved off the first entry, which must be a choice.
    static func row(_ choices: [String], letters: String?, expanded: Bool) -> [String] {
        guard let letters, !expanded, choices != [letters] else { return choices }
        // The bar sets the letters apart from the words. It also keeps them different from the
        // same English word: macOS draws only one of two equal entries. The panel's text is
        // never written to the document.
        return [letters + separator] + choices
    }
    /// Moves the panel's highlight from the first word, where a reload puts it, to `index`.
    @MainActor static func highlight(_ index: Int, of words: [String], in panel: IMKCandidates) {
        guard index > 0 else { return }
        let id = panel.candidateStringIdentifier(words[index])
        if id != NSNotFound, id != panel.candidateStringIdentifier(words[0]) {
            panel.selectCandidate(withIdentifier: id)
        } else if panel.panelType() == kIMKSingleRowSteppingCandidatePanel {
            // macOS 26 gives every word the identifier 0 and ignores selection by
            // identifier, so step there. Only in the row: stepping the grid raises an
            // exception inside InputMethodKit.
            for _ in 0..<index { panel.moveRight(nil) }
        }
    }
    static func hide() {
        DispatchQueue.main.async {
            generation &+= 1
            instance?.hide()
            MainActor.assumeIsolated {
                VerticalCandidatePanel.shared.hide()
                KeyHintStrip.shared.hide()
                ShortcutHints.hideIfNeeded()
            }
        }
    }
}

/// A brief notice under the caret after a mode switch. It never takes focus or mouse events.
@MainActor
final class KeyHintStrip {
    static let shared = KeyHintStrip()
    nonisolated static let stopText = "Tab: । or ."
    private let window: NSPanel
    private let label: NSTextField
    private let background: NSVisualEffectView

    private init() {
        label = NSTextField(labelWithString: "")
        label.font = .systemFont(ofSize: 11)
        label.textColor = .secondaryLabelColor
        label.sizeToFit()
        let size = NSSize(width: ceil(label.frame.width) + 16, height: ceil(label.frame.height) + 6)
        window = NSPanel(contentRect: NSRect(origin: .zero, size: size), styleMask: [.borderless, .nonactivatingPanel], backing: .buffered, defer: true)
        window.isOpaque = false
        window.backgroundColor = .clear
        window.hasShadow = false
        window.ignoresMouseEvents = true
        window.level = .popUpMenu
        window.collectionBehavior = [.canJoinAllSpaces, .fullScreenAuxiliary, .transient]
        background = NSVisualEffectView(frame: NSRect(origin: .zero, size: size))
        background.material = .toolTip
        background.state = .active
        background.wantsLayer = true
        background.layer?.cornerRadius = 6
        background.layer?.masksToBounds = true
        label.frame.origin = NSPoint(x: 8, y: 3)
        background.addSubview(label)
        window.contentView = background
    }

    private func setText(_ value: String) {
        guard label.stringValue != value else { return }
        label.stringValue = value
        label.sizeToFit()
        let size = NSSize(width: ceil(label.frame.width) + 16, height: ceil(label.frame.height) + 6)
        window.setContentSize(size)
        background.frame = NSRect(origin: .zero, size: size)
    }

    private var flashGeneration = 0
    /// Shows the new mode and its shortcut under the caret for a moment after a switch.
    func flash(_ value: String, under caret: NSRect) {
        flashGeneration &+= 1
        let generation = flashGeneration
        setText(value)
        place(near: caret)
        DispatchQueue.main.asyncAfter(deadline: .now() + 1.5) { [weak self] in
            guard let self, self.flashGeneration == generation else { return }
            self.hide()
        }
    }

    /// Sits just under the word list, or just above it when there is no room below.
    /// macOS 26 reports `candidateFrame()` with its origin at zero. Use a valid reported
    /// frame, then the real visible IMK panel window, then the caret line; otherwise hide.
    nonisolated static func resolvedFrame(reported: NSRect, visible: NSRect?, caret: NSRect) -> NSRect {
        if reported.width > 0, reported.height > 0, reported.origin != .zero { return reported }
        if let visible, visible.width > 0, visible.height > 0, visible.origin != .zero { return visible }
        if caret.width > 0, caret.height > 0, reported.height > 0 {
            // The system row sits just below the caret line; callers hide it when that estimate is off screen.
            return NSRect(x: caret.minX, y: caret.minY - reported.height - 6,
                          width: max(reported.width, caret.width), height: reported.height)
        }
        return .zero
    }

    func place(near panelFrame: NSRect) {
        guard panelFrame.width > 0, panelFrame.height > 0 else { hide(); return }
        let size = window.frame.size
        let screen = NSScreen.screens.first { $0.frame.intersects(panelFrame) }?.visibleFrame ?? .infinite
        var origin = NSPoint(x: panelFrame.minX + 4, y: panelFrame.minY - size.height - 2)
        if origin.y < screen.minY { origin.y = panelFrame.maxY + 2 }
        origin.x = min(max(origin.x, screen.minX), screen.maxX - size.width)
        window.setFrameOrigin(origin)
        window.orderFrontRegardless()
    }

    func hide() { window.orderOut(nil) }
}

/// Local backing is injectable so persistence can be verified without writing
/// user preferences during tests. Only hashed bundle IDs and modes are stored.
protocol ModeBacking: AnyObject {
    func read() -> Data?
    func write(_ value: Data?)
}
final class DefaultsModeBacking: ModeBacking {
    private let defaults: UserDefaults
    private let key = "NepType.PerAppModes.v1"
    init(_ defaults: UserDefaults = .standard) { self.defaults = defaults }
    func read() -> Data? { defaults.data(forKey: key) }
    func write(_ value: Data?) {
        if let value { defaults.set(value, forKey: key) }
        else { defaults.removeObject(forKey: key) }
    }
}
private struct PersistedModes: Codable {
    let version: Int
    let enabled: Bool
    let entries: [String: String]
    let order: [String]
}
/// Bounded manual language choices. Persistence is explicit opt-in and stores
/// hashed app IDs and language only, never input, document or website content.
final class ModeMemory: @unchecked Sendable {
    private let lock = NSLock()
    private var entries: [String: TypingLanguage] = [:]
    private var order: [String] = []
    private var diskEntries: [String: String] = [:]
    private var diskOrder: [String] = []
    private var enabled = false
    private let backing: ModeBacking?
    private let limit = 64
    init(backing: ModeBacking? = nil) {
        self.backing = backing
        guard let data = backing?.read(), data.count <= 32768,
              let saved = try? JSONDecoder().decode(PersistedModes.self, from: data),
              saved.version == 1, saved.enabled,
              saved.order.count <= limit, saved.entries.count <= limit,
              saved.order.count == Set(saved.order).count,
              Set(saved.order) == Set(saved.entries.keys),
              saved.entries.allSatisfy({ key, value in
                  key.utf8.count == 64 && key.utf8.allSatisfy { (48...57).contains($0) || (97...102).contains($0) } && TypingLanguage(rawValue: value) != nil
              }) else { return }
        enabled = true; diskEntries = saved.entries; diskOrder = saved.order
    }
    private func digest(_ id: String) -> String {
        SHA256.hash(data: Data(id.utf8)).map { String(format: "%02x", $0) }.joined()
    }
    private func saveLocked() {
        guard enabled else { backing?.write(nil); return }
        let value = PersistedModes(version: 1, enabled: true, entries: diskEntries, order: diskOrder)
        if let encoded = try? JSONEncoder().encode(value) { backing?.write(encoded) }
    }
    var persistenceEnabled: Bool { lock.lock(); defer { lock.unlock() }; return enabled }
    func setPersistence(_ value: Bool) {
        lock.lock(); defer { lock.unlock() }
        guard enabled != value else { return }
        enabled = value
        // Opting in does not retroactively persist earlier session choices.
        diskEntries.removeAll(); diskOrder.removeAll(); saveLocked()
    }
    func get(_ id: String) -> TypingLanguage? {
        lock.lock(); defer { lock.unlock() }
        if let value = entries[id] {
            order.removeAll { $0 == id }; order.append(id)
            return value
        }
        guard enabled, let raw = diskEntries[digest(id)] else { return nil }
        return TypingLanguage(rawValue: raw)
    }
    func set(_ value: TypingLanguage, for id: String) {
        guard !id.isEmpty, id.utf8.count <= 255 else { return }
        lock.lock(); defer { lock.unlock() }
        order.removeAll { $0 == id }; order.append(id); entries[id] = value
        if order.count > limit { entries.removeValue(forKey: order.removeFirst()) }
        if enabled {
            let key = digest(id)
            diskOrder.removeAll { $0 == key }; diskOrder.append(key); diskEntries[key] = value.rawValue
            if diskOrder.count > limit { diskEntries.removeValue(forKey: diskOrder.removeFirst()) }
            saveLocked()
        }
    }
}
enum SharedModeMemory { static let instance = ModeMemory(backing: DefaultsModeBacking()) }

/// Nepali + EN or All Nepali, for every app, kept until the person picks the other.
/// Only this one word is stored. English is a per-app choice (ModeMemory), so
/// switching English off always comes back to this mode.
final class NepaliModePreference: @unchecked Sendable {
    nonisolated(unsafe) static var shared = NepaliModePreference(.standard)
    private let defaults: UserDefaults
    private let key = "NepType.NepaliMode.v1"
    init(_ defaults: UserDefaults) { self.defaults = defaults }
    var mode: TypingLanguage {
        get { defaults.string(forKey: key) == TypingLanguage.allNepali.rawValue ? .allNepali : .nepali }
        set { if newValue != .english { defaults.set(newValue.rawValue, forKey: key) } }
    }
    static func name(_ language: TypingLanguage) -> String {
        ModeSwitch.name(language)
    }
}

/// "Nepali digits (१२३)": whether 0–9 types ०–९. Nothing is stored until the person picks it
/// in the menu; until then the mode decides (the engine's default). Only All Nepali types ०–९:
/// Nepali + EN and English keep 0–9 whatever is saved.
/// The value is shared with the typing pad (see MacNepaliDigits).
final class NepaliDigitsPreference: @unchecked Sendable {
    nonisolated(unsafe) static var shared = NepaliDigitsPreference(
        MacNepaliDigits.shared(legacyKey: "NepType.NepaliDigits.v1") ?? MacNepaliDigits(.standard))
    private let store: MacNepaliDigits
    init(_ defaults: UserDefaults) { store = MacNepaliDigits(defaults) }
    init(_ store: MacNepaliDigits) { self.store = store }
    var saved: Bool? {
        get { store.saved }
        set { store.saved = newValue }
    }
    func enabled(in language: TypingLanguage) -> Bool {
        language == .allNepali && (saved ?? InputSession.nepaliDigitsDefault(language))
    }
}

/// A conservative local identity guard, not proof that a host's selected
/// document or marked range is unchanged. IMK may supply a new proxy for the
/// same client; in that case this deliberately pauses rather than guessing.
private final class CompositionOwner {
    private var owner: AnyObject?
    func bind(_ candidate: AnyObject) { owner = candidate }
    func matches(_ candidate: AnyObject?) -> Bool {
        guard let owner, let candidate else { return false }
        return owner === candidate
    }
    func clear() { owner = nil }
}

/// A stand-in text field for --mode-menu-check. It records inserts and reports a caret.
final class ShortcutProbe: NSObject, IMKTextInput {
    var inserted: [String] = []
    func insertText(_ string: Any!, replacementRange: NSRange) { inserted.append("\(string ?? "")") }
    func setMarkedText(_ string: Any!, selectionRange: NSRange, replacementRange: NSRange) {}
    func selectedRange() -> NSRange { NSRange(location: 0, length: 0) }
    func markedRange() -> NSRange { NSRange(location: NSNotFound, length: 0) }
    func attributedSubstring(from range: NSRange) -> NSAttributedString! { NSAttributedString() }
    func length() -> Int { 0 }
    func characterIndex(for point: NSPoint, tracking mappingMode: IMKLocationToOffsetMappingMode, inMarkedRange: UnsafeMutablePointer<ObjCBool>!) -> Int { 0 }
    func attributes(forCharacterIndex index: Int, lineHeightRectangle lineRect: UnsafeMutablePointer<NSRect>!) -> [AnyHashable: Any]! { [:] }
    func validAttributesForMarkedText() -> [Any]! { [] }
    func overrideKeyboard(withKeyboardNamed keyboardUniqueName: String!) {}
    func selectMode(_ modeIdentifier: String!) {}
    func supportsUnicode() -> Bool { true }
    func bundleIdentifier() -> String! { "local.neptype.shortcut-probe" }
    func windowLevel() -> CGWindowLevel { 0 }
    func supportsProperty(_ property: TSMDocumentPropertyTag) -> Bool { false }
    func uniqueClientIdentifierString() -> String! { "probe" }
    func string(from range: NSRange, actualRange: NSRangePointer!) -> String! { "" }
    func firstRect(forCharacterRange aRange: NSRange, actualRange: NSRangePointer!) -> NSRect { .zero }
}

/// A small text document for --mode-menu-check, with a caret, a marked range and
/// replacement ranges. `ignoresReplacement` acts like an app that drops those ranges.
final class DocumentProbe: NSObject, IMKTextInput {
    var text: NSMutableString
    var caret: NSRange
    var marked = NSRange(location: NSNotFound, length: 0)
    var ignoresReplacement = false
    var staleMarkedRange = false
    var lengthExcludesMarkedText = false
    private var staleMarked = NSRange(location: NSNotFound, length: 0)
    init(_ value: String, caret: Int) { text = NSMutableString(string: value); self.caret = NSRange(location: caret, length: 0) }
    private func put(_ string: Any!, _ range: NSRange) -> NSRange {
        let value = (string as? NSAttributedString)?.string ?? string as? String ?? ""
        let target = marked.location != NSNotFound ? marked : range.location != NSNotFound && !ignoresReplacement ? range : caret
        text.replaceCharacters(in: target, with: value)
        return NSRange(location: target.location, length: (value as NSString).length)
    }
    func insertText(_ string: Any!, replacementRange: NSRange) {
        let placed = put(string, replacementRange)
        marked.location = NSNotFound
        staleMarked = NSRange(location: NSNotFound, length: 0)
        caret = NSRange(location: NSMaxRange(placed), length: 0)
    }
    func setMarkedText(_ string: Any!, selectionRange: NSRange, replacementRange: NSRange) {
        let previousCaret = caret.location
        let placed = put(string, replacementRange)
        marked = placed.length == 0 ? NSRange(location: NSNotFound, length: 0) : placed
        staleMarked = staleMarkedRange && replacementRange.location != NSNotFound && placed.length > 0
            ? NSRange(location: previousCaret, length: placed.length) : marked
        caret = NSRange(location: placed.location + selectionRange.location, length: 0)
    }
    func selectedRange() -> NSRange { caret }
    func markedRange() -> NSRange { staleMarkedRange ? staleMarked : marked }
    func attributedSubstring(from range: NSRange) -> NSAttributedString! {
        guard NSMaxRange(range) <= text.length else { return nil }
        return NSAttributedString(string: text.substring(with: range))
    }
    func length() -> Int {
        lengthExcludesMarkedText && marked.location != NSNotFound ? text.length - marked.length : text.length
    }
    func characterIndex(for point: NSPoint, tracking mappingMode: IMKLocationToOffsetMappingMode, inMarkedRange: UnsafeMutablePointer<ObjCBool>!) -> Int { 0 }
    func attributes(forCharacterIndex index: Int, lineHeightRectangle lineRect: UnsafeMutablePointer<NSRect>!) -> [AnyHashable: Any]! { [:] }
    func validAttributesForMarkedText() -> [Any]! { [] }
    func overrideKeyboard(withKeyboardNamed keyboardUniqueName: String!) {}
    func selectMode(_ modeIdentifier: String!) {}
    func supportsUnicode() -> Bool { true }
    func bundleIdentifier() -> String! { "local.neptype.document-probe" }
    func windowLevel() -> CGWindowLevel { 0 }
    func supportsProperty(_ property: TSMDocumentPropertyTag) -> Bool { false }
    func uniqueClientIdentifierString() -> String! { "document-probe" }
    func string(from range: NSRange, actualRange: NSRangePointer!) -> String! { text.substring(with: range) }
    func firstRect(forCharacterRange aRange: NSRange, actualRange: NSRangePointer!) -> NSRect { .zero }
}

@objc(NepTypeInputController)
class NepTypeInputController: IMKInputController {
    /// The word being typed, with every letter converted. Reading it waits for letters still being
    /// converted, so Space or a choice never acts on an older word. Code that runs on every letter
    /// reads `isComposing`, `shownText` and `convertedSession` instead, which never wait.
    private var session: InputSession {
        get { convertedSession = pending.finish(convertedSession); return convertedSession }
        set { pending.clear(); convertedSession = newValue }
    }
    /// The word as last converted, without the letters in `pending`.
    private var convertedSession = InputSession()
    private lazy var pending: PendingLetters = {
        let pending = PendingLetters()
        pending.ready = { [weak self] in self?.showConversion() }
        return pending
    }()
    private var isComposing: Bool { !pending.isEmpty || convertedSession.isComposing }
    private var activationBlocked = false
    private let compositionOwner = CompositionOwner()
    private var lastEventClient: AnyObject?
    private var lastCaret = NSRect.zero
    private let replacement = NSRange(location: NSNotFound, length: 0)
    private struct ReturnBoundary {
        let client: AnyObject
        let caret: Int
        let length: Int
    }
    /// Where Return left the caret after committing, so the next letter starts a new word.
    private var newWordAfterReturn: ReturnBoundary?
    /// The word being typed continues one already in the text, and more text follows it.
    private var textFollowsWord = false
    /// A finished word right after the one being typed, what both read as together, and
    /// whether that is the highlighted choice. The text keeps the Roman letters until then.
    private var joined: (after: String, value: String, selected: Bool)?
    /// Roman typed for words committed by this controller. Memory only, never stored.
    private var typedRoman: [String: String] = [:]
    /// The last word finished in this app, for "Report a wrong word…". Memory only, never stored.
    private var lastWord = WordReport()
    /// The full stop just written after a finished word. Tab swaps । and . while the two are shown.
    private struct Stop {
        let marks: [String]
        var written = 0
        let typed: String // what the mark replaced, with the full stop as typed
        let caret: Int
        var shownAt = ProcessInfo.processInfo.systemUptime
    }
    private var stop: Stop?
    private static let stopSeconds = 5.0

    private func clientID(_ sender: Any?) -> String? {
        guard let client = sender as? IMKTextInput,
              let id = client.bundleIdentifier(), !id.isEmpty, id.utf8.count <= 255 else { return nil }
        return id
    }
    private func rememberMode(for sender: Any?) {
        if let id = clientID(sender) { SharedModeMemory.instance.set(session.language, for: id) }
    }

    private func prepareActivation() -> Bool {
        guard !session.isComposing else {
            // The activation sender is not proven to own the previous marked
            // range. Never insert that text into a possibly different client.
            activationBlocked = true
            SharedPanel.hide()
            return false
        }
        activationBlocked = false
        return true
    }

    override func activateServer(_ sender: Any!) {
        super.activateServer(sender)
        newWordAfterReturn = nil
        guard prepareActivation() else { return }
        lastEventClient = nil
        // Unknown identity stays in this controller's own session mode.
        // Known clients without a prior explicit choice start in Nepali.
        // Only English is per app; Nepali + EN or All Nepali is the same everywhere.
        let saved = clientID(sender).map { SharedModeMemory.instance.get($0) == .english ? .english : NepaliModePreference.shared.mode }
        session.setLanguage(saved ?? (session.language == .english ? .english : NepaliModePreference.shared.mode))
    }

    private func refresh(_ sender: Any!, replacing range: NSRange? = nil) {
        guard let client = sender as? IMKTextInput else { return }
        lastCaret = caretRect(for: client)
        if !pending.isEmpty {
            // The letters show at once. The panel follows when they are converted.
            let text = convertedSession.roman + pending.letters
            client.setMarkedText(text, selectionRange: NSRange(location: text.utf16.count, length: 0), replacementRange: range ?? replacement)
            return
        }
        updateJoined()
        // Until a word is picked with Tab, show the letters typed, so a typing mistake is easy
        // to see. The panel highlights the word Space will write.
        // composingText is the Roman typed, or the number in Nepali digits (same length).
        let picked = session.selection != 0 && joined?.selected != true
        let text = picked ? session.markedText : session.composingText
        // The caret may stand between the Roman letters of a word being corrected.
        let caret = picked ? text.utf16.count : session.romanBeforeCaret.utf16.count
        client.setMarkedText(text, selectionRange: NSRange(location: caret, length: 0), replacementRange: range ?? replacement)
        showPanel()
    }

    private func caretRect(for client: IMKTextInput) -> NSRect {
        var caret = NSRect.zero
        let at = client.selectedRange().location
        _ = client.attributes(forCharacterIndex: at == NSNotFound ? 0 : at, lineHeightRectangle: &caret)
        return caret
    }

    private func showPanel() {
        if session.isComposing {
            SharedPanel.show(visibleCandidates(), letters: session.roman, selected: joined?.selected == true ? joined!.value : session.markedText, hidden: hiddenCandidateCount(), expanded: showsAllCandidates, showAllVertical: showsAllVertical,
                             mode: NepaliModePreference.name(session.language), caret: lastCaret)
        } else { showsAllCandidates = false; showsAllVertical = false; SharedPanel.hide() }
    }

    private func showConversion() {
        _ = session
        if !activationBlocked { showPanel() }
    }

    /// Whether `text` goes into the text field at once and is converted after. A letter of a new
    /// word only shows as typed, so nothing it writes depends on the engine. Other keys, English
    /// and words taken up again from the text are converted first.
    private func convertsLater(_ text: String) -> Bool {
        text.count == 1 && text.allSatisfy { $0.isASCII && $0.isLetter } && convertedSession.language != .english
            && convertedSession.tail == 0 && !convertedSession.continuesNepali && joined == nil
            && convertedSession.composingText == convertedSession.roman
    }

    /// Letters typed right before a word may be a new word or the start of that one
    /// (m before aile). The new word comes first; both read as one is the next choice.
    private func updateJoined() {
        guard let after = joined?.after else { return }
        guard session.isComposing else { joined = nil; return }
        var whole = InputSession()
        whole.setLanguage(session.language)
        let value = whole.resume(before: "", after: after, typed: typedRoman[after] ?? "") && whole.append(session.roman) ? whole.candidates.first ?? "" : ""
        joined?.value = session.candidates.contains(value) ? "" : value
        if joined?.value.isEmpty == true { joined?.selected = false }
    }

    private var choices: [String] {
        var values = session.candidates
        if let value = joined?.value, !value.isEmpty { values.insert(value, at: min(1, values.count)) }
        return values
    }

    /// Replaces the letters being typed and the word after them with the two read as one.
    /// Where an app does not allow that, the Roman letters stay in front of the word.
    private func joinWords(_ after: String, as value: String, in client: IMKTextInput) {
        let start = client.markedRange().location
        let shown = session.composingText
        if let original = cancelShown() { client.insertText(original, replacementRange: replacement) }
        let whole = shown + after
        guard start != NSNotFound else { return }
        _ = replace(whole, at: start, with: value, in: client)
    }

    /// Whether the last `setMarkedText` replaced `range`. An app that ignored the range inserts
    /// another copy at the caret; TextEdit's `markedRange` location is stale after replacing a
    /// range, so check the resulting length and treat unclear reports as success.
    private func placedReplacement(_ range: NSRange, lengthBefore: Int, shown: String, in client: IMKTextInput) -> Bool {
        guard client.length() == lengthBefore + shown.utf16.count else { return true }
        client.setMarkedText("", selectionRange: NSRange(location: 0, length: 0), replacementRange: replacement)
        return false
    }

    /// Writes `value` over `old`, which must be the text at `start`. False, with the text as
    /// it was, where the text is different or the app does not allow it.
    private func replace(_ old: String, at start: Int, with value: String, in client: IMKTextInput) -> Bool {
        let range = NSRange(location: start, length: old.utf16.count)
        guard start >= 0, NSMaxRange(range) <= client.length(), client.attributedSubstring(from: range)?.string == old else { return false }
        let lengthBefore = client.length()
        client.setMarkedText(value, selectionRange: NSRange(location: value.utf16.count, length: 0), replacementRange: range)
        guard placedReplacement(range, lengthBefore: lengthBefore, shown: value, in: client) else { return false }
        client.insertText(value, replacementRange: replacement)
        return true
    }

    /// A full stop typed after a finished Nepali word. The engine decides the mark: । after a
    /// word, . after a short form such as डा. Both are then shown, and Tab swaps them.
    private func writeStop(in client: IMKTextInput) -> Bool {
        let caret = client.selectedRange()
        guard session.language != .english, !session.inCode, caret.location != NSNotFound, caret.length == 0,
              caret.location > 0, caret.location <= client.length() else { return false }
        let start = max(0, caret.location - 64)
        guard let before = client.attributedSubstring(from: NSRange(location: start, length: caret.location - start))?.string,
              before.utf16.count == caret.location - start,
              let mark = Transliterator().fullStop(after: before, language: session.language) else { return false }
        if mark.replacesSpace {
            guard replace(" ", at: caret.location - 1, with: mark.mark, in: client) else { return false }
        } else {
            client.insertText(mark.mark, replacementRange: replacement)
        }
        let marks = Transliterator().fullStopChoices(after: String(before.dropLast(mark.replacesSpace ? 1 : 0)) + mark.mark, language: session.language)
        // The sentence ends here, unless this is a short form.
        if mark.mark != "." { session.reset() }
        stop = Stop(marks: marks, typed: mark.replacesSpace ? " ." : ".", caret: caret.location + (mark.replacesSpace ? 0 : 1))
        showStop(caret: caretRect(for: client))
        return true
    }

    private func showStop(caret: NSRect) {
        guard let stop else { return }
        SharedPanel.show(stop.marks, selected: stop.marks[stop.written], hint: KeyHintStrip.stopText, caret: caret, for: Self.stopSeconds)
    }

    /// Handles the key after a full stop while । and . are shown. Any key but Tab and Esc
    /// closes them and then does what it always does.
    private func keyAfterStop(_ event: NSEvent, in client: IMKTextInput) -> Bool {
        guard var current = stop else { return false }
        stop = nil
        SharedPanel.hide()
        guard event.modifierFlags.intersection([.command, .control, .option]).isEmpty,
              ProcessInfo.processInfo.systemUptime - current.shownAt < Self.stopSeconds,
              client.selectedRange() == NSRange(location: current.caret, length: 0) else { return false }
        let mark = current.marks[current.written]
        if event.keyCode == 48 {
            current.written = (current.written + 1) % current.marks.count
            guard replace(mark, at: current.caret - 1, with: current.marks[current.written], in: client) else { return true }
            current.shownAt = ProcessInfo.processInfo.systemUptime
            stop = current
            showStop(caret: caretRect(for: client))
            return true
        }
        if event.characters == ".", mark != "." {
            // More than one full stop is an ellipsis. Put back what was typed.
            _ = replace(mark, at: current.caret - 1, with: current.typed, in: client)
        }
        return event.keyCode == 53
    }

    /// A letter typed against a finished word corrects that word: all of it is marked again
    /// with the new letter at the caret, so the suggestions are for the whole word.
    private enum Correction { case newWord, corrected, typeAsIs }
    private func correctTouchedWord(typing value: String, in client: IMKTextInput, startsNewWord: Bool = false) -> Correction {
        guard !isComposing, session.language != .english, value.count == 1,
              value.allSatisfy({ $0.isASCII && $0.isLetter }) else { return .newWord }
        let caret = client.selectedRange(), length = client.length()
        // Apps that do not share their text keep the plain behavior.
        guard caret.location != NSNotFound, caret.length == 0, caret.location <= length else { return .newWord }
        let start = max(0, caret.location - 64)
        guard let before = caret.location == 0 ? "" : client.attributedSubstring(from: NSRange(location: start, length: caret.location - start))?.string,
              before.utf16.count == caret.location - start else { return .newWord }
        let rest = min(64, length - caret.location)
        let after = rest > 0 ? client.attributedSubstring(from: NSRange(location: caret.location, length: rest))?.string ?? "" : ""
        guard let word = TouchedWord(before: before, after: after) else { return .newWord }
        guard word.editable else { return .typeAsIs }
        if startsNewWord { return .newWord }
        let next = after.unicodeScalars.dropFirst(word.after.unicodeScalars.count).first
        textFollowsWord = next != nil && next != "\n"
        if word.before.isEmpty { joined = (word.after, "", false); return .newWord }
        let untouched = session
        session.reset()
        guard session.resume(before: word.before, after: word.after, typed: typedRoman[word.text] ?? ""), session.append(value) else {
            session = untouched
            return .newWord
        }
        let range = NSRange(location: caret.location - word.before.utf16.count, length: word.text.utf16.count)
        let lengthBefore = client.length()
        let shown = session.composingText
        refresh(client, replacing: range)
        guard placedReplacement(range, lengthBefore: lengthBefore, shown: shown, in: client) else {
            session.reset()
            return .newWord
        }
        return .corrected
    }

    private func commit(_ sender: Any!, keepContext: Bool, keepLiteralState: Bool = false) {
        guard session.isComposing, let client = sender as? IMKTextInput, compositionOwner.matches(sender as AnyObject?) else { return }
        let roman = session.roman
        if let word = joined, word.selected {
            joinWords(word.after, as: word.value, in: client)
            joined = nil
            compositionOwner.clear()
            SharedPanel.hide()
            return
        }
        // A number in Nepali digits is not a spelling to remember or report.
        let number = session.composingText != roman
        if typedRoman.count < 400, !number, session.markedText != roman { typedRoman[session.markedText] = roman }
        lastWord = session.language == .english || number ? WordReport() : WordReport(typed: roman, gave: session.markedText, choices: choices)
        if let text = session.commit(keepContext: keepContext, keepLiteralState: keepLiteralState) { client.insertText(text, replacementRange: replacement) }
        compositionOwner.clear()
        SharedPanel.hide()
    }

    // When focus or editing changes mid-token we cannot know whether more
    // characters would have revealed a URL or identifier. Preserve the raw
    // input rather than committing a potentially premature conversion.
    private func commitOriginal(_ sender: Any!) {
        guard session.isComposing, let client = sender as? IMKTextInput, compositionOwner.matches(sender as AnyObject?) else { return }
        if let original = cancelShown() { client.insertText(original, replacementRange: replacement) }
        compositionOwner.clear()
        SharedPanel.hide()
    }

    /// Ends the word as it is shown: the Roman typed, or a number already shown in Nepali
    /// digits, which must not turn back into 0–9 when focus or the mode changes.
    private func cancelShown() -> String? {
        let shown = session.composingText
        return session.cancel().map { _ in shown }
    }

    /// 0–9 typed here: the saved "Nepali digits" choice, or the mode's default, unless the
    /// text before the caret makes the number part of a word, an email or code.
    private func localizesDigit(_ text: String, in client: IMKTextInput?) -> Bool {
        guard session.language != .english, text.count == 1, let digit = text.unicodeScalars.first, ("0"..."9").contains(digit) else { return false }
        var before = "", clipped = true
        if let client {
            let caret = client.selectedRange()
            if caret.location != NSNotFound, caret.location <= client.length() {
                let start = max(0, caret.location - 129)
                if caret.location == 0 { clipped = false }
                else if let value = client.attributedSubstring(from: NSRange(location: start, length: caret.location - start))?.string,
                        value.utf16.count == caret.location - start { before = value; clipped = start > 0 }
            }
        }
        return session.digitKeys(before: before, clippedBefore: clipped, enabled: NepaliDigitsPreference.shared.saved) != "0123456789"
    }

    /// IMK asks for this menu each time macOS draws the input-source menu.
    /// It reports this controller's mode, not a global or per-app preference.
    override func menu() -> NSMenu! {
        let menu = NSMenu(title: "NepType")
        menu.autoenablesItems = false
        // Read only the converted state: a menu redraw must not consume a pending lookup.
        let state = convertedSession
        let nepali = NSMenuItem(title: "Nepali + EN", action: #selector(selectNepali(_:)), keyEquivalent: "")
        nepali.state = state.language == .nepali ? .on : .off
        let english = NSMenuItem(title: "English", action: #selector(selectEnglish(_:)), keyEquivalent: "")
        english.state = state.language == .english ? .on : .off
        let allNepali = NSMenuItem(title: "All Nepali", action: #selector(selectAllNepali(_:)), keyEquivalent: "")
        allNepali.state = state.language == .allNepali ? .on : .off
        nepali.isEnabled = !activationBlocked
        english.isEnabled = !activationBlocked
        allNepali.isEnabled = !activationBlocked
        menu.addItem(nepali)
        menu.addItem(english)
        menu.addItem(allNepali)
        menu.addItem(.separator())
        let report = NSMenuItem(title: "Report a wrong word…", action: #selector(reportWrongWord(_:)), keyEquivalent: "")
        report.image = NSImage(systemSymbolName: "flag", accessibilityDescription: nil)
        report.target = self
        menu.addItem(report)
        menu.addItem(.separator())
        let digits = NSMenuItem(title: "Nepali digits (१२३)", action: #selector(toggleNepaliDigits(_:)), keyEquivalent: "")
        digits.target = self
        digits.state = NepaliDigitsPreference.shared.enabled(in: state.language) ? .on : .off
        digits.isEnabled = state.language == .allNepali
        menu.addItem(digits)
        let remember = NSMenuItem(title: "Remember my language for each app", action: #selector(toggleModePersistence(_:)), keyEquivalent: "")
        remember.target = self
        remember.state = SharedModeMemory.instance.persistenceEnabled ? .on : .off
        menu.addItem(remember)
        let privacy = NSMenuItem(title: "Saved only on this Mac. Turn off to erase.", action: nil, keyEquivalent: "")
        privacy.isEnabled = false
        menu.addItem(privacy)
        let hint = NSMenuItem(title: activationBlocked ? "Input paused: composition ownership unresolved" : ModeSwitch.hint, action: nil, keyEquivalent: "")
        hint.isEnabled = false
        menu.addItem(.separator())
        menu.addItem(hint)
        if !activationBlocked {
            let candidatesHint = NSMenuItem(title: "Tab / Shift-Tab: review choices · Backspace: restore", action: nil, keyEquivalent: "")
            candidatesHint.isEnabled = false
            menu.addItem(candidatesHint)
        }
        if retainedOriginalForRecovery() != nil {
            menu.addItem(.separator())
            let recover = NSMenuItem(title: "Copy retained Roman text", action: #selector(copyRetainedOriginal(_:)), keyEquivalent: "")
            recover.target = self
            menu.addItem(recover)
        }
        return menu
    }

    /// The word being typed, or the last one finished here. The menu never names it, for the reason below.
    private func wordToReport() -> WordReport {
        guard !activationBlocked, session.isComposing, session.language != .english, session.composingText == session.roman else { return lastWord }
        return WordReport(typed: session.roman, gave: session.markedText, choices: choices)
    }

    /// Opens the form in the browser. Nothing is sent until Send is pressed there.
    @objc func reportWrongWord(_ sender: Any?) {
        let report = wordToReport()
        if activationBlocked {
            report.open(language: convertedSession.language)
            return
        }
        let language = session.language
        if session.isComposing { showPanel() }
        report.open(language: language)
    }

    // Exercised only by --mode-menu-check. No page is opened.
    func checkReport() -> Bool {
        session.reset(); activationBlocked = false; lastWord = WordReport()
        session.setLanguage(.nepali)
        guard menu()!.items.contains(where: { $0.title == "Report a wrong word…" && $0.isEnabled && $0.action == #selector(reportWrongWord(_:)) }),
              wordToReport() == WordReport(), session.append("jharna") else { return false }
        let typing = wordToReport()
        let probe = ShortcutProbe()
        compositionOwner.bind(probe)
        commit(probe, keepContext: false)
        guard typing.typed == "jharna", typing.gave != "jharna", typing.choices.count > 1, !session.isComposing, wordToReport() == typing else { return false }
        // Nothing about the word may come before #, the part a website receives.
        let link = typing.link(language: .nepali, version: "1.2").absoluteString
        let details = link.components(separatedBy: "#")
        guard details.count == 2, details[0] == "https://neptype.com/report/",
              details[1].hasPrefix("platform=mac&mode=mixed&version=1.2&typed=jharna&gave=%E0") else { return false }
        session.setLanguage(.english)
        if session.append("secret") { compositionOwner.bind(probe); commit(probe, keepContext: false) }
        let english = wordToReport()
        lastWord = WordReport(); session.reset(); session.setLanguage(.nepali)
        return english == WordReport() || english == typing
    }

    // Only an explicit user action copies a retained token. Do not put the
    // token itself in the menu, which could expose it to an observer.
    private func retainedOriginalForRecovery() -> String? {
        guard activationBlocked, isComposing else { return nil }
        return convertedSession.roman + pending.letters
    }

    @objc func copyRetainedOriginal(_ sender: Any?) {
        guard let original = retainedOriginalForRecovery() else { return }
        let board = NSPasteboard.general
        board.clearContents()
        board.setString(original, forType: .string)
    }

    /// Down arrow shows every suggestion in a grid; Up arrow goes back to the row.
    private var showsAllCandidates = false
    /// Experimental vertical panel: PgDn shows every row, PgUp returns to four.
    private var showsAllVertical = false

    /// The letters typed are a choice only when they are the first one, an English word such as
    /// office. Otherwise they only lead the row, and Esc keeps them.
    private func visibleCandidateList(_ candidates: [String], original: String, all: Bool = false) -> [String] {
        let list = candidates.enumerated().filter { $0.offset == 0 || $0.element != original }.map(\.element)
        return all ? list : Array(list.prefix(8))
    }

    /// Back to typing: the letters in the text and the first choice highlighted.
    private func unpick() -> Bool { session.candidates.first.map { session.select($0) } ?? false }

    private func visibleCandidates() -> [String] {
        guard session.isComposing else { return [] }
        return visibleCandidateList(choices, original: session.roman, all: showsAllCandidates)
    }

    /// Suggestions the row leaves out; zero while all are shown.
    private func hiddenCandidateCount() -> Int {
        guard session.isComposing, !showsAllCandidates else { return 0 }
        let all = visibleCandidateList(choices, original: session.roman, all: true)
        return all.count - visibleCandidateList(choices, original: session.roman).count
    }

    private func cycleVisibleCandidate(_ delta: Int) {
        let list = visibleCandidates()
        guard !list.isEmpty else { return }
        let current = list.firstIndex(of: joined?.selected == true ? joined!.value : session.markedText) ?? 0
        let step = delta < 0 ? -1 : 1
        let value = list[(current + step + list.count) % list.count]
        let joins = joined.map { $0.value == value } ?? false
        joined?.selected = joins
        if joined?.selected != true { _ = session.select(value) }
    }

    private func restorePreviewOrBackspace() -> Bool {
        guard session.isComposing else { return false }
        if joined?.selected == true {
            joined?.selected = false
            return unpick()
        }
        if session.selection != 0 { return unpick() }
        return session.backspace()
    }

    private func changeLanguage(_ language: TypingLanguage, command: Any?) {
        guard !activationBlocked, convertedSession.language != language else { return }
        let info = command as? [AnyHashable: Any]
        let currentClient = info?[kIMKCommandClientName] as? IMKTextInput
        if isComposing {
            // IMK passes the current client in the command dictionary. If it
            // is absent, do not discard or rewrite an uncommitted word.
            guard let currentClient else { return }
            commitOriginal(currentClient)
            guard !isComposing else { return }
        }
        session.setLanguage(language)
        stop = nil
        newWordAfterReturn = nil
        NepaliModePreference.shared.mode = language
        rememberMode(for: currentClient)
        SharedPanel.hide()
        announce(language, client: currentClient)
    }

    /// Names the new mode and how to switch back under the caret for a moment, and the mode to VoiceOver.
    private func announce(_ language: TypingLanguage, client: Any? = nil) {
        let name = NepaliModePreference.name(language)
        NSAccessibility.post(element: NSApp as Any, notification: .announcementRequested,
                             userInfo: [.announcement: name, .priority: NSAccessibilityPriorityLevel.high.rawValue])
        guard let client = client as? IMKTextInput else { return }
        var caret = NSRect.zero
        let at = client.selectedRange().location
        _ = client.attributes(forCharacterIndex: at == NSNotFound ? 0 : at, lineHeightRectangle: &caret)
        guard caret != .zero else { return }
        DispatchQueue.main.async { MainActor.assumeIsolated { KeyHintStrip.shared.flash(ModeSwitch.notice(language), under: caret) } }
    }

    // Exercised only by --mode-menu-check. No host client is used here.
    func checkMissingClientGuard() -> Bool {
        session.reset()
        session.setLanguage(.nepali)
        guard session.append("ma") else { return false }
        selectAllNepali(nil)
        selectEnglish(nil)
        let preserved = session.isComposing && session.roman == "ma" && session.language == .nepali
        _ = session.cancel()
        return preserved
    }

    /// Option-Shift-Z swaps Nepali + EN and All Nepali and saves it; Option-Z turns English
    /// on and back off to the saved mode. Runs the key handling without a text client.
    func checkModeShortcuts(shiftZ: NSEvent, optionZ: NSEvent, defaults: UserDefaults) -> Bool {
        session.reset(); activationBlocked = false
        NepaliModePreference.shared.mode = .nepali; session.setLanguage(.nepali)
        let probe = ShortcutProbe()
        guard handle(shiftZ, client: probe), session.language == .allNepali, NepaliModePreference(defaults).mode == .allNepali else { return false }
        guard handle(optionZ, client: probe), session.language == .english else { return false }
        guard handle(optionZ, client: probe), session.language == .allNepali else { return false }
        guard handle(optionZ, client: probe), handle(shiftZ, client: probe), session.language == .nepali,
              NepaliModePreference(defaults).mode == .nepali else { return false }
        // A new app (no per-app choice) starts in the saved mode.
        NepaliModePreference.shared.mode = .allNepali
        activateServer(probe)
        let fresh = session.language == .allNepali
        NepaliModePreference.shared.mode = .nepali
        activateServer(probe)
        return fresh && session.language == .nepali && probe.inserted.isEmpty
    }

    /// Read-only menu/candidates callbacks must not consume an in-flight lookup.
    func checkPendingReadCallbacks() -> Bool {
        session.reset(); activationBlocked = false; session.setLanguage(.nepali); compositionOwner.clear(); typedRoman = [:]; stop = nil
        pending.delay = 0.2
        defer { pending.delay = 0 }
        let document = DocumentProbe("", caret: 0)
        let key = NSEvent.keyEvent(with: .keyDown, location: .zero, modifierFlags: [], timestamp: 0,
                                   windowNumber: 0, context: nil, characters: "a", charactersIgnoringModifiers: "a",
                                   isARepeat: false, keyCode: 0)!
        guard handle(key, client: document), pending.letters == "a" else { return false }
        let menuSafe = menu() != nil && pending.letters == "a"
        let rows = candidates(document) as? [String]
        let candidatesSafe = pending.letters == "a" && rows == ["a  │"]
        let deadline = Date().addingTimeInterval(1.5)
        while !pending.isEmpty && Date() < deadline {
            RunLoop.main.run(until: Date().addingTimeInterval(0.02))
        }
        let settled = pending.isEmpty && convertedSession.roman == "a"
        _ = session.cancel()
        compositionOwner.clear()
        return menuSafe && candidatesSafe && settled
    }

    func checkAllNepaliComposition() -> Bool {
        session.reset(); activationBlocked = false; session.setLanguage(.nepali)
        selectAllNepali(nil)
        guard session.language == .allNepali, session.append("office") else { return false }
        let safe = session.markedText != "office" && session.candidates.contains("office")
        _ = session.cancel(); session.setLanguage(.nepali)
        return safe
    }

    /// Types without waiting for conversions made slow, and compares with the text slow typing gives.
    /// In `keys`, "<" is Backspace, ">" Tab, "!" Esc and "_" a pause.
    func checkFastTyping() -> Bool {
        func result(_ keys: String, _ language: TypingLanguage, slow: Bool) -> String {
            session.reset(); activationBlocked = false; session.setLanguage(language); compositionOwner.clear(); typedRoman = [:]; stop = nil
            pending.delay = slow ? 0.03 : 0
            defer { pending.delay = 0 }
            let document = DocumentProbe("", caret: 0)
            for key in keys {
                if key == "_" { RunLoop.main.run(until: Date().addingTimeInterval(slow ? 0.04 : 0.01)); continue }
                let code: UInt16 = key == ">" ? 48 : key == "!" ? 53 : key == "<" ? 51 : key == " " ? 49 : 0
                let event = NSEvent.keyEvent(with: .keyDown, location: .zero, modifierFlags: [], timestamp: 0, windowNumber: 0, context: nil,
                                             characters: key == ">" ? "\t" : String(key), charactersIgnoringModifiers: String(key), isARepeat: false, keyCode: code)!
                if !handle(event, client: document), !"<>!".contains(key) { document.insertText(String(key), replacementRange: replacement) }
                if !slow { _ = session }
            }
            let shown = document.text as String
            RunLoop.main.run(until: Date().addingTimeInterval(slow ? 0.1 : 0))
            // A late answer must not change the text.
            let late = document.text as String == shown ? "" : "|changed late"
            let word = session.markedText + session.roman
            _ = session.cancel(); compositionOwner.clear()
            return shown + "|" + word + late
        }
        var passed = true
        for language in [TypingLanguage.nepali, .allNepali] {
            for keys in ["mero ghar kathmandu ma chha ", "aaja farkinchhu bhanera chhutchha ", "nana nana na ", "na_ na_na na ", "namastek< ", "nam_astek<", "mama<<<<ghar ",
                         "pani> ", "pa_ni>< ", "ghar!", "ghar. ma ", "ghar3 ", "`ghar` ma ", "ram@gmail.com ", "namaste"] {
                let fast = result(keys, language, slow: true), steady = result(keys, language, slow: false)
                if fast != steady { print("Fast typing: \(keys) got \(fast), want \(steady)"); passed = false }
            }
        }
        // The letter shows while its conversion still runs, and a focus change keeps the letters typed.
        session.reset(); session.setLanguage(.nepali); pending.delay = 0.2
        defer { pending.delay = 0 }
        let document = DocumentProbe("", caret: 0)
        func press(_ key: String) {
            _ = handle(NSEvent.keyEvent(with: .keyDown, location: .zero, modifierFlags: [], timestamp: 0, windowNumber: 0, context: nil,
                                        characters: key, charactersIgnoringModifiers: key, isARepeat: false, keyCode: 0)!, client: document)
        }
        let start = ProcessInfo.processInfo.systemUptime
        "namaste".forEach { press(String($0)) }
        let quick = ProcessInfo.processInfo.systemUptime - start < 0.15 && !pending.isEmpty && document.text as String == "namaste"
        commitComposition(document)
        let kept = document.text as String == "namaste" && pending.isEmpty && !session.isComposing
        if !quick || !kept { print("Fast typing: shown at once \(quick), kept on focus change \(kept)") }
        session.reset(); compositionOwner.clear()
        return passed && quick && kept
    }

    /// Corrects letters inside words of a small document, through the real key handling.
    func checkWordCorrection() -> Bool {
        func result(_ text: String, _ caret: Int, _ keys: String, ignoring: Bool = false,
                    staleMarked: Bool = false, lengthExcludesMarked: Bool = false) -> String {
            session.reset(); activationBlocked = false; session.setLanguage(.nepali); compositionOwner.clear(); typedRoman = [:]; stop = nil
            newWordAfterReturn = nil; lastEventClient = nil
            let document = DocumentProbe(text, caret: caret)
            document.ignoresReplacement = ignoring
            document.staleMarkedRange = staleMarked
            document.lengthExcludesMarkedText = lengthExcludesMarked
            for key in keys {
                if key == "^" { document.caret.location = 0; continue } // a click at the start
                let code: UInt16 = key == ">" ? 48 : key == "!" ? 53 : key == "<" ? 51 : key == " " ? 49 : 0
                let event = NSEvent.keyEvent(with: .keyDown, location: .zero, modifierFlags: [], timestamp: 0, windowNumber: 0, context: nil,
                                             characters: key == ">" ? "\t" : String(key), charactersIgnoringModifiers: String(key), isARepeat: false, keyCode: code)!
                if !handle(event, client: document), !"<>!".contains(key) { document.insertText(String(key), replacementRange: replacement) }
            }
            let composing = session.isComposing
            _ = session.cancel(); compositionOwner.clear()
            return (document.text as String) + (composing ? "|" : "")
        }
        func second(_ roman: String) -> String {
            var typed = InputSession()
            typed.setLanguage(.nepali)
            return typed.append(roman) && typed.candidates.count > 1 ? typed.candidates[1] : "no second choice"
        }
        let checks = [
            // The letters typed stay in the text until Tab picks a word; Space writes the first one.
            (result("", 0, "ghar"), "ghar|"), (result("", 0, "ghar<"), "gha|"), (result("", 0, "ghar "), "घर "),
            (result("", 0, "pani>"), "\(second("pani"))|"), (result("", 0, "pani><"), "pani|"), (result("", 0, "pani>< "), "पनि "), (result("", 0, "pani!"), "pani"), (result("", 0, "pani>!"), "pani"), (result("", 0, "pani> "), "\(second("pani")) "),
            (result("ma mail", 7, "e"), "ma maile|"), (result("ma mail", 7, "e "), "ma मैले "),
            (result("male gare", 2, "i"), "maile gare|"), (result("male gare", 2, "ix< "), "मैले gare"),
            (result("मले गरे", 1, "i "), "मैले गरे"), (result("घर", 2, "ma "), "घरमा "), (result("male", 2, "i,"), "मैले,"),
            (result("me@gmil.com", 5, "a"), "me@gmail.com"), (result("ma ", 3, "ma "), "ma म "),
            (result("ghar", 0, "ma "), "म ghar"), (result("aile gare", 0, "m"), "maile gare|"),
            (result("aile gare", 0, "m>"), "maile gare|"), (result("aile gare", 0, "m> "), "मैले gare"), (result("ma aile", 3, "m> "), "ma मैले "),
            (result("aile", 0, "m><"), "maile|"), (result("aile", 0, "m> ", ignoring: true), "m aile"), (result("male", 1, "i<<<"), "ale|"), (result("mail", 4, "ma ", ignoring: true), "mailम "),
            // A full stop after a finished word: । first, Tab swaps it with . and back.
            (result("घर", 2, "."), "घर।"), (result("", 0, "ghar ."), "घर।"), (result("घर", 2, ".>"), "घर."), (result("घर", 2, ".>>"), "घर।"),
            (result("", 0, "ghar . ma "), "घर। म "), (result("घर गयो", 2, ".>"), "घर. गयो"), (result("डा", 2, ". ram "), "डा. राम "), (result("डा ", 3, ".>"), "डा।"),
            (result("घर", 2, ".!>"), "घर।"), (result("घर", 2, ". >"), "घर। "), (result("म। घर", 5, ".^>"), "म। घर।"),
            (result("घर", 2, "..."), "घर...|"), (result("घर ", 3, "... "), "घर ... "), (result("घर", 2, ".>."), "घर..|"),
            (result("घर ", 3, ".", ignoring: true), "घर .|"), (result("घर", 2, ".>", ignoring: true), "घर।"), (result("घर", 2, ".>", staleMarked: true), "घर."),
            (result("घर", 2, "ma ", staleMarked: true), "घरमा "), (result("घर", 2, "ma ", lengthExcludesMarked: true), "घरमा "),
            (result("", 0, "`ghar ."), "`ghar .|"), (result("ok ", 3, "."), "ok .|"), (result("३", 1, "."), "३.|")
        ]
        for (got, want) in checks where got != want { print("Word correction: got \(got), want \(want)") }
        return checks.allSatisfy { $0.0 == $0.1 }
    }

    /// "Nepali digits (१२३)" through the real key handling. `saved` is the menu choice (nil: never picked).
    /// In `keys`, "→" is the right arrow, which ends the word as shown.
    func checkNepaliDigits() -> Bool {
        let preference = NepaliDigitsPreference.shared
        func result(_ keys: String, _ language: TypingLanguage, saved: Bool?, text: String = "") -> String {
            session.reset(); activationBlocked = false; session.setLanguage(language); compositionOwner.clear(); typedRoman = [:]; stop = nil; lastWord = WordReport()
            preference.saved = saved
            let document = DocumentProbe(text, caret: (text as NSString).length)
            for key in keys {
                let code: UInt16 = key == " " ? 49 : key == "→" ? 124 : 0
                let event = NSEvent.keyEvent(with: .keyDown, location: .zero, modifierFlags: [], timestamp: 0, windowNumber: 0, context: nil,
                                             characters: String(key), charactersIgnoringModifiers: String(key), isARepeat: false, keyCode: code)!
                if !handle(event, client: document), key != "→" { document.insertText(String(key), replacementRange: replacement) }
            }
            let composing = session.isComposing
            _ = session.cancel(); compositionOwner.clear()
            return (document.text as String) + (composing ? "|" : "")
        }
        let checks = [
            (result("3 baje ", .nepali, saved: nil), "3 बजे "),
            (result("3 baje ", .allNepali, saved: nil), "३ बजे "),
            (result("2083/08/29 ", .allNepali, saved: nil), "२०८३/०८/२९ "),
            (result("3.5 ", .allNepali, saved: nil), "३.५ "),
            (result("10:30 ", .allNepali, saved: nil), "१०:३० "),
            (result("5kg ", .allNepali, saved: nil), "5kg "),
            (result("`12` ", .allNepali, saved: nil), "`12` "),
            (result("ram123@gmail.com ", .allNepali, saved: nil), "ram123@gmail.com "),
            (result("3 baje ", .allNepali, saved: false), "3 बजे "),
            (result("3 baje ", .nepali, saved: true), "3 बजे "),
            (result("3 baje ", .english, saved: true), "3 baje "),
            (result("5", .allNepali, saved: nil), "५|"),
            // Focus moves on: the number stays as it is shown.
            (result("12→", .allNepali, saved: nil), "१२"),
            (result("covid19 ", .allNepali, saved: nil), "covid19 "),
            (result("3", .allNepali, saved: nil, text: "abc"), "abc3|"), (result("3", .allNepali, saved: nil, text: "abc "), "abc ३|")
        ]
        for (got, want) in checks where got != want { print("Nepali digits: got \(got), want \(want)") }
        // A number is not a spelling: nothing about it is remembered or offered for a report.
        _ = result("42 ", .allNepali, saved: nil)
        let notRecorded = typedRoman.isEmpty && lastWord == WordReport()
        // The menu item shows the mode's default without saving; picking it saves the choice.
        preference.saved = nil
        session.reset(); session.setLanguage(.allNepali)
        let allOn = menu()!.items.first { $0.title == "Nepali digits (१२३)" }?.state == .on
        let allEnabled = menu()!.items.first { $0.title == "Nepali digits (१२३)" }?.isEnabled == true
        session.setLanguage(.nepali)
        let mixedItem = menu()!.items.first { $0.title == "Nepali digits (१२३)" }
        // Nepali + EN shows the item off and dimmed; picking it there changes nothing.
        let mixedOff = mixedItem?.state == .off && mixedItem?.isEnabled == false && allEnabled
        toggleNepaliDigits(nil)
        let unsaved = preference.saved == nil
        session.setLanguage(.allNepali); toggleNepaliDigits(nil)
        let saved = preference.saved == false
        session.setLanguage(.nepali); preference.saved = true
        let held = menu()!.items.first { $0.title == "Nepali digits (१२३)" }?.state == .off
            && result("3 baje ", .allNepali, saved: true) == "३ बजे "
        let modeItems = menu()!.items.prefix(3).map(\.title) == ["Nepali + EN", "English", "All Nepali"]
        preference.saved = nil; session.reset(); session.setLanguage(.nepali); lastWord = WordReport(); typedRoman = [:]
        print("Nepali digits: typing=\(checks.allSatisfy { $0.0 == $0.1 }) not-recorded=\(notRecorded) menu-default=\(allOn && mixedOff && unsaved) saved=\(saved) held=\(held) mode-items=\(modeItems)")
        return checks.allSatisfy { $0.0 == $0.1 } && notRecorded && allOn && mixedOff && unsaved && saved && held && modeItems
    }

    // Exercises a pending-word activation without using or mutating a client.
    func checkActivationGuard() -> Bool {
        session.reset(); session.setLanguage(.nepali); activationBlocked = false
        guard session.append("ma"), !prepareActivation() else { return false }
        let menu = menu()!
        selectEnglish(nil)
        let preserved = session.roman == "ma" && session.language == .nepali &&
            activationBlocked && !menu.items[0].isEnabled && !menu.items[1].isEnabled && !menu.items[2].isEnabled
        _ = session.cancel(); activationBlocked = false
        return preserved
    }

    // Tests a missing-client deactivation without touching a host.
    func checkDeactivationGuard() -> Bool {
        session.reset(); session.setLanguage(.nepali); activationBlocked = false
        guard session.append("ma") else { return false }
        prepareDeactivation(nil)
        let preserved = activationBlocked && session.roman == "ma" && session.isComposing
        _ = session.cancel(); activationBlocked = false
        return preserved
    }

    func checkOwnerGuard() -> Bool {
        let first = NSObject(), other = NSObject()
        let guardState = CompositionOwner()
        guardState.bind(first)
        let rejectsOther = guardState.matches(first) && !guardState.matches(other) && !guardState.matches(nil)
        guardState.clear()
        return rejectsOther && !guardState.matches(first)
    }

    private func prepareEventClient(_ eventClient: AnyObject) {
        if !isComposing, let lastEventClient, lastEventClient !== eventClient {
            // Do not carry context or an open literal span to another proxy.
            session.reset()
            stop = nil
            newWordAfterReturn = nil
        }
        lastEventClient = eventClient
    }

    func checkContextBoundary() -> Bool {
        let first = NSObject(), other = NSObject()
        session.reset(); lastEventClient = nil
        prepareEventClient(first)
        guard session.append("mero"), session.commit(keepContext: true) != nil,
              !session.context.isEmpty else { return false }
        prepareEventClient(other)
        return session.context.isEmpty
    }

    func checkCandidateNavigationAndRecovery() -> Bool {
        session.reset(); activationBlocked = false
        guard session.append("pani") else { return false }
        let initial = session.markedText
        let visible = visibleCandidates()
        guard !visible.contains("pani"), visible.count <= 8, visible.count > 1, visible.first == initial,
              candidates(nil) as? [String] == ["pani  │"] + visible else { return false }
        // An English word the engine puts first is a choice too; a link is listed once, as typed.
        guard visibleCandidateList(["office", "अफिस"], original: "office") == ["office", "अफिस"],
              SharedPanel.row(["office", "अफिस"], letters: "office", expanded: false) == ["office  │", "office", "अफिस"],
              SharedPanel.row(["a@b.com"], letters: "a@b.com", expanded: false) == ["a@b.com"],
              SharedPanel.row(["पनि", "पानी"], letters: "pani", expanded: true) == ["पनि", "पानी"] else { return false }
        let synthetic = (0..<12).map { "candidate-\($0)" }
        let limited = visibleCandidateList(synthetic, original: "original")
        guard limited == Array(synthetic.prefix(8)) else { return false }
        let everything = visibleCandidateList(synthetic + ["original"], original: "original", all: true)
        guard everything == synthetic else { return false }
        let allForWord = visibleCandidateList(choices, original: session.roman, all: true)
        guard hiddenCandidateCount() == allForWord.count - visible.count else { return false }
        showsAllCandidates = true
        guard hiddenCandidateCount() == 0 else { return false }
        showsAllCandidates = false
        guard hiddenCandidateCount() == allForWord.count - visible.count else { return false }
        cycleVisibleCandidate(1)
        let selected = session.markedText
        guard visible.contains(selected), selected != initial else { return false }
        guard restorePreviewOrBackspace(), session.roman == "pani" else { return false }
        guard session.selection == 0, session.markedText == initial else { return false }
        // Tab goes round the words and never stops on the letters typed.
        for _ in visible { guard session.markedText != "pani" else { return false }; cycleVisibleCandidate(1) }
        guard session.markedText == initial else { return false }
        activationBlocked = true
        let menu = menu()!
        let recovered = retainedOriginalForRecovery() == "pani" && menu.items.contains { $0.title == "Copy retained Roman text" } && !menu.items.contains { $0.title.contains("pani") }
        _ = session.cancel(); activationBlocked = false
        return recovered
    }

    @objc func toggleModePersistence(_ command: Any?) {
        let memory = SharedModeMemory.instance
        memory.setPersistence(!memory.persistenceEnabled)
    }

    /// Saves the opposite of what the menu shows. Only All Nepali offers the choice.
    @objc func toggleNepaliDigits(_ command: Any?) {
        let language = convertedSession.language
        guard language == .allNepali else { return }
        NepaliDigitsPreference.shared.saved = !NepaliDigitsPreference.shared.enabled(in: language)
    }

    @objc func selectNepali(_ command: Any?) { changeLanguage(.nepali, command: command) }
    @objc func selectAllNepali(_ command: Any?) { changeLanguage(.allNepali, command: command) }
    @objc func selectEnglish(_ command: Any?) { changeLanguage(.english, command: command) }

    override func commitComposition(_ sender: Any!) {
        guard !activationBlocked else { return }
        if session.isComposing && !compositionOwner.matches(sender as AnyObject?) {
            activationBlocked = true
            SharedPanel.hide()
            return
        }
        commitOriginal(sender)
    }
    private func prepareDeactivation(_ sender: Any?) {
        newWordAfterReturn = nil
        guard !activationBlocked else { return }
        if session.isComposing {
            // A missing/non-client sender cannot own the marked range. Keep
            // the token in memory and stop rather than silently resetting it.
            guard sender is IMKTextInput, compositionOwner.matches(sender as AnyObject?) else {
                activationBlocked = true
                SharedPanel.hide()
                return
            }
            commitOriginal(sender)
            guard !session.isComposing else {
                activationBlocked = true
                SharedPanel.hide()
                return
            }
        }
        session.reset()
        stop = nil
        lastEventClient = nil
    }

    override func deactivateServer(_ sender: Any!) {
        prepareDeactivation(sender)
        SharedPanel.hide()
        super.deactivateServer(sender)
    }

    override func candidates(_ sender: Any!) -> [Any]! {
        guard !activationBlocked, isComposing else { return [] }
        if !pending.isEmpty {
            // Never consume a pending lookup from this read-only callback and
            // never pair new letters with the previous word's suggestions.
            let letters = convertedSession.roman + pending.letters
            return SharedPanel.row([], letters: letters, expanded: false)
        }
        let state = session
        return SharedPanel.row(visibleCandidates(for: state), letters: state.roman, expanded: showsAllCandidates)
    }

    /// Read-only candidate list for one session snapshot.
    private func visibleCandidates(for state: InputSession) -> [String] {
        var values = state.candidates
        if let value = joined?.value, !value.isEmpty { values.insert(value, at: min(1, values.count)) }
        return visibleCandidateList(values, original: state.roman, all: showsAllCandidates)
    }

    override func candidateSelected(_ candidateString: NSAttributedString!) {
        // This callback carries only display text, with no source token or
        // generation. A queued click could select the same string for a newer
        // word. Tab/Shift-Tab select previews in the current event session.
    }

    private func acceptEventSender(_ sender: Any?) -> Bool {
        guard sender is IMKTextInput else {
            // An event without a text client may signal a focus transition.
            // Retain the token, but do not resume it in an unproven field.
            if session.isComposing { activationBlocked = true; SharedPanel.hide() }
            return false
        }
        return true
    }

    func checkInvalidEventSender() -> Bool {
        session.reset(); activationBlocked = false
        guard let event = NSEvent.keyEvent(with: .keyDown, location: .zero, modifierFlags: [], timestamp: 0, windowNumber: 0, context: nil, characters: "a", charactersIgnoringModifiers: "a", isARepeat: false, keyCode: 0),
              session.append("ma"), !handle(event, client: nil) else { return false }
        let retained = activationBlocked && session.isComposing && session.roman == "ma"
        let rejectsFurtherEvents = !handle(event, client: NSObject()) && !prepareActivation() && session.roman == "ma"
        let recoveredOriginal = retainedOriginalForRecovery() == "ma"
        _ = session.cancel(); activationBlocked = false
        guard !handle(event, client: NSObject()), !activationBlocked else { return false }
        return retained && rejectsFurtherEvents && recoveredOriginal
    }

    /// Exercise the actual key handler; a false return lets the host send or insert a newline.
    func checkReturnCommit() -> Bool {
        let cases: [(UInt16, String, NSEvent.ModifierFlags, String)] = [
            (36, "\r", [], "म"), (36, "\r", .shift, "म"),
            (76, "\u{3}", .numericPad, "म"),
            (36, "\r", .command, "म"), (36, "\r", .option, "म"),
            (36, "\r", .control, "म"), (0, "a", .command, "ma")
        ]
        var passed = true
        for (code, characters, modifiers, expected) in cases {
            session.reset()
            session.setLanguage(.allNepali)
            compositionOwner.clear()
            let client = ShortcutProbe()
            func key(_ code: UInt16, _ text: String, _ mods: NSEvent.ModifierFlags = []) -> NSEvent {
                NSEvent.keyEvent(with: .keyDown, location: .zero, modifierFlags: mods, timestamp: 0,
                                 windowNumber: 0, context: nil, characters: text, charactersIgnoringModifiers: text,
                                 isARepeat: false, keyCode: code)!
            }
            let typedM = handle(key(46, "m"), client: client)
            let typedA = handle(key(0, "a"), client: client)
            let handled = handle(key(code, characters, modifiers), client: client)
            passed = typedM && typedA && !handled && client.inserted == [expected] && !session.isComposing && passed
        }
        session.reset(); activationBlocked = false; session.setLanguage(.nepali); compositionOwner.clear(); typedRoman = [:]; stop = nil
        newWordAfterReturn = nil; lastEventClient = nil
        let document = DocumentProbe("", caret: 0)
        func press(_ key: String, code: UInt16 = 0) {
            let event = NSEvent.keyEvent(with: .keyDown, location: .zero, modifierFlags: [], timestamp: 0,
                                         windowNumber: 0, context: nil, characters: key, charactersIgnoringModifiers: key,
                                         isARepeat: false, keyCode: code)!
            if !handle(event, client: document), key == " " { document.insertText(key, replacementRange: replacement) }
        }
        "ma".forEach { press(String($0)) }
        press(" ", code: 49)
        "ghar".forEach { press(String($0)) }
        press("\r", code: 36)
        let afterReturn = document.text as String
        "na".forEach { press(String($0)) }
        press(" ", code: 49)
        let nextWord = document.text as String
        if afterReturn != "म घर" || nextWord != "म घरन " { print("Return next word: got \(afterReturn.debugDescription) -> \(nextWord.debugDescription)") }
        let nextWordSafe = afterReturn == "म घर" && nextWord == "म घरन "
        func afterReturnResult(_ text: String, _ typed: String) -> String {
            session.reset(); activationBlocked = false; session.setLanguage(.nepali); compositionOwner.clear(); typedRoman = [:]; stop = nil
            let document = DocumentProbe(text, caret: (text as NSString).length)
            lastEventClient = document
            newWordAfterReturn = ReturnBoundary(client: document, caret: document.caret.location, length: document.length())
            let event = NSEvent.keyEvent(with: .keyDown, location: .zero, modifierFlags: [], timestamp: 0,
                                         windowNumber: 0, context: nil, characters: typed, charactersIgnoringModifiers: typed,
                                         isARepeat: false, keyCode: 0)!
            if !handle(event, client: document) { document.insertText(typed, replacementRange: replacement) }
            let composing = session.isComposing
            _ = session.cancel(); compositionOwner.clear(); newWordAfterReturn = nil
            return (document.text as String) + (composing ? "|" : "")
        }
        let literalSafe = afterReturnResult("ram@gmail.com", "a") == "ram@gmail.coma"
            && afterReturnResult("`ghar", "a") == "`ghara"
        let navigation = DocumentProbe("", caret: 0)
        newWordAfterReturn = ReturnBoundary(client: navigation, caret: 0, length: 0)
        let arrow = NSEvent.keyEvent(with: .keyDown, location: .zero, modifierFlags: [], timestamp: 0,
                                     windowNumber: 0, context: nil, characters: "", charactersIgnoringModifiers: "",
                                     isARepeat: false, keyCode: 123)!
        _ = handle(arrow, client: navigation)
        let navigationSafe = newWordAfterReturn == nil
        if !literalSafe || !navigationSafe { print("Return next word: literal=\(literalSafe) navigation=\(navigationSafe)") }
        session.reset()
        session.setLanguage(.nepali)
        return passed && nextWordSafe && literalSafe && navigationSafe
    }

    override func handle(_ event: NSEvent!, client sender: Any!) -> Bool {
        guard !activationBlocked, let event, event.type == .keyDown, acceptEventSender(sender) else { return false }
        DispatchQueue.main.async { MainActor.assumeIsolated { ShortcutHints.hideHintIfNeeded() } }
        if isComposing && !compositionOwner.matches(sender as AnyObject?) {
            // Do not act on an unverified proxy or forget the original word.
            activationBlocked = true
            SharedPanel.hide()
            return false
        }
        let eventClient = sender as AnyObject
        prepareEventClient(eventClient)
        let isModifierKey = [54, 55, 56, 57, 58, 59, 60, 61, 62, 63].contains(event.keyCode)
        let afterReturn = isModifierKey ? nil : newWordAfterReturn
        if !isModifierKey { newWordAfterReturn = nil }
        if let client = sender as? IMKTextInput, keyAfterStop(event, in: client) { return true }
        let mods = event.modifierFlags.intersection([.command, .control, .option])
        let nonTypingKeys: Set<UInt16> = [36, 48, 49, 53, 76, 115, 116, 119, 121, 123, 124, 125, 126]
        let isPrintable = event.characters?.unicodeScalars.contains { $0.value >= 0x20 && $0.value != 0x7f } ?? false
        if mods.isEmpty && (event.keyCode == 51 || (isPrintable && !nonTypingKeys.contains(event.keyCode))) {
            MainActor.assumeIsolated { ShortcutHints.noteKeypress() }
        }
        // An explicit language toggle is handled before passing shortcuts to the host.
        // Commit first: changing language must never silently discard marked text.
        // Option-Z: English on/off. Option-Shift-Z: Nepali + EN / All Nepali (kept for every app).
        if mods == .option && event.charactersIgnoringModifiers?.lowercased() == "z" {
            commitOriginal(sender)
            let saved = NepaliModePreference.shared.mode
            if event.modifierFlags.contains(.shift) {
                let next = ModeSwitch.swapNepali(session.language, saved: saved)
                NepaliModePreference.shared.mode = next
                session.setLanguage(next)
            } else {
                session.setLanguage(ModeSwitch.toggleEnglish(session.language, saved: saved))
            }
            rememberMode(for: sender)
            SharedPanel.hide()
            announce(session.language, client: sender)
            return true
        }
        // Return (including keypad Enter and modified sends) finishes the
        // current word, but the host still owns the newline or send action.
        if event.keyCode == 36 || event.keyCode == 76 {
            let composing = isComposing
            commit(sender, keepContext: false, keepLiteralState: true)
            if composing, !isComposing, let client = sender as? IMKTextInput {
                let caret = client.selectedRange()
                if caret.location != NSNotFound, caret.length == 0 {
                    newWordAfterReturn = ReturnBoundary(client: eventClient, caret: caret.location, length: client.length())
                }
            }
            return false
        }
        if !mods.isEmpty {
            // Preserve the raw token before the host handles a shortcut.
            commitOriginal(sender)
            session.reset()
            return false
        }
        if event.keyCode == 51, !pending.isEmpty {
            // Not converted yet, so the letter just goes away.
            pending.removeLast()
            if !isComposing { compositionOwner.clear() }
            refresh(sender); return true
        }
        if event.keyCode == 51 {
            guard restorePreviewOrBackspace() else {
                if session.isComposing { return true } // the caret is at the start of the word
                session.reset(); return false
            }
            if !session.isComposing { compositionOwner.clear() }
            refresh(sender); return true
        }
        if event.keyCode == 53, session.isComposing {
            guard let client = sender as? IMKTextInput else { return false }
            if let original = session.cancel() { client.insertText(original, replacementRange: replacement) }
            compositionOwner.clear()
            SharedPanel.hide(); return true
        }
        if event.keyCode == 48, session.isComposing {
            cycleVisibleCandidate(event.modifierFlags.contains(.shift) ? -1 : 1)
            refresh(sender); return true
        }
        if event.keyCode == 125, session.isComposing {
            if showsAllCandidates {
                cycleVisibleCandidate(1)
            } else {
                showsAllVertical = false
                showsAllCandidates = true
            }
            refresh(sender); return true
        }
        if event.keyCode == 126, session.isComposing, showsAllCandidates {
            cycleVisibleCandidate(-1)
            refresh(sender); return true
        }
        if event.keyCode == 121, session.isComposing, showsAllCandidates {
            showsAllVertical = true
            refresh(sender); return true
        }
        if event.keyCode == 116, session.isComposing, showsAllCandidates {
            if showsAllVertical {
                showsAllVertical = false
            } else {
                showsAllCandidates = false
                // The word in the text must stay one the row can show.
                if !visibleCandidates().contains(session.markedText) { _ = unpick() }
            }
            refresh(sender); return true
        }
        if [123, 124, 125, 126, 115, 119].contains(event.keyCode) {
            commitOriginal(sender); session.reset(); return false
        }
        guard let text = event.characters, !text.isEmpty else { return false }
        let wasComposing = isComposing
        if !wasComposing {
            showsAllCandidates = false
            showsAllVertical = false
            textFollowsWord = false
            joined = nil
            if let client = sender as? IMKTextInput {
                if text == ".", writeStop(in: client) { return true }
                let caret = client.selectedRange()
                let startsNewWord = afterReturn.map {
                    $0.client === eventClient && $0.caret == caret.location && $0.length == client.length() && caret.length == 0
                } ?? false
                switch correctTouchedWord(typing: text, in: client, startsNewWord: startsNewWord) {
                case .corrected: compositionOwner.bind(sender as AnyObject); return true
                case .typeAsIs: return false // part of an email, a link or code
                case .newWord: break
                }
            }
        } else if convertedSession.tail > 0, !text.allSatisfy({ $0.isASCII && $0.isLetter }) {
            // Space or punctuation inside a corrected word finishes it; its space is there.
            let spaced = text == " " && textFollowsWord
            commit(sender, keepContext: text == " ")
            return spaced
        }
        if convertsLater(text) {
            pending.add(text, to: convertedSession)
            if !wasComposing { compositionOwner.bind(sender as AnyObject) }
            refresh(sender); return true
        }
        if session.append(text, localizeDigit: localizesDigit(text, in: sender as? IMKTextInput)) {
            joined?.selected = false
            if !wasComposing { compositionOwner.bind(sender as AnyObject) }
            refresh(sender); return true
        }
        // Keep one contiguous token marked until whitespace so punctuation can
        // reveal a URL, email, path or identifier before anything is committed.
        // Backtick state survives whitespace but never survives focus loss.
        let whitespace = text.unicodeScalars.allSatisfy { CharacterSet.whitespacesAndNewlines.contains($0) }
        if whitespace {
            // The joined word already has its space.
            let spaced = text == " " && textFollowsWord && joined?.selected == true
            commit(sender, keepContext: text == " ", keepLiteralState: true)
            if spaced { return true }
        } else {
            commitOriginal(sender)
            session.reset()
        }
        return false
    }
}

// A randomly named UserDefaults suite exercises real cross-process storage.
// No input source or personal preference is changed, and the suite is removed.
if let position = CommandLine.arguments.firstIndex(of: "--preference-probe-child"), CommandLine.arguments.count > position + 2 {
    let suite = CommandLine.arguments[position + 1]
    let expected = CommandLine.arguments[position + 2]
    guard let defaults = UserDefaults(suiteName: suite) else { exit(2) }
    let memory = ModeMemory(backing: DefaultsModeBacking(defaults))
    let actual = memory.get("org.example.preference-test")?.rawValue ?? "none"
    exit(actual == expected ? 0 : 1)
}
if CommandLine.arguments.contains("--preference-persistence-check") {
    let suite = "local.neptype.test." + UUID().uuidString
    guard let defaults = UserDefaults(suiteName: suite) else { exit(2) }
    let memory = ModeMemory(backing: DefaultsModeBacking(defaults))
    memory.setPersistence(true)
    memory.set(.english, for: "org.example.preference-test")
    defaults.synchronize()
    func probe(_ expected: String) -> Bool {
        let process = Process()
        process.executableURL = URL(fileURLWithPath: CommandLine.arguments[0])
        process.arguments = ["--preference-probe-child", suite, expected]
        do { try process.run(); process.waitUntilExit(); return process.terminationStatus == 0 }
        catch { return false }
    }
    let persisted = probe("english")
    memory.setPersistence(false)
    defaults.synchronize()
    let erased = probe("none")
    defaults.removePersistentDomain(forName: suite)
    defaults.synchronize()
    // CFPreferences may leave an empty plist for a removed test domain.
    let testPlist = FileManager.default.homeDirectoryForCurrentUser
        .appendingPathComponent("Library/Preferences", isDirectory: true)
        .appendingPathComponent(suite + ".plist")
    try? FileManager.default.removeItem(at: testPlist)
    print("Isolated preference suite: cross-process=\(persisted) opt-out-erases=\(erased)")
    exit(persisted && erased ? 0 : 1)
}

let application = NSApplication.shared
let server = IMKServer(name: "NepTypeInput_Connection", bundleIdentifier: Bundle.main.bundleIdentifier!)
if CommandLine.arguments.contains("--mode-menu-check") {
    guard let server else { fputs("IMKServer unavailable\n", stderr); exit(1) }
    ShortcutHints.animationsEnabled = false
    ShortcutHints.idleRevealEnabled = false
    // The saved mode goes to a throwaway preferences suite, never the person's own.
    let modeSuite = "local.neptype.test.mode." + UUID().uuidString
    guard let modeDefaults = UserDefaults(suiteName: modeSuite) else { exit(2) }
    NepaliModePreference.shared = NepaliModePreference(modeDefaults)
    guard let controller = NepTypeInputController(server: server, delegate: nil, client: nil) else { fputs("Controller unavailable\n", stderr); exit(1) }
    let initial = controller.menu()!
    let nepaliInitially = initial.items[0].state == .on && initial.items[1].state == .off
    controller.selectEnglish(nil)
    let changed = controller.menu()!
    let englishSelected = changed.items[0].state == .off && changed.items[1].state == .on && changed.items[2].state == .off
    controller.selectAllNepali(nil)
    let allMode = controller.menu()!
    let allSelected = allMode.items[0].state == .off && allMode.items[1].state == .off && allMode.items[2].state == .on
    let allKept = NepaliModePreference.shared.mode == .allNepali && NepaliModePreference(modeDefaults).mode == .allNepali
    controller.selectEnglish(nil)
    let englishLeavesSaved = NepaliModePreference(modeDefaults).mode == .allNepali
    let shiftZ = NSEvent.keyEvent(with: .keyDown, location: .zero, modifierFlags: [.option, .shift], timestamp: 0, windowNumber: 0, context: nil, characters: "¸", charactersIgnoringModifiers: "z", isARepeat: false, keyCode: 6)!
    let optionZ = NSEvent.keyEvent(with: .keyDown, location: .zero, modifierFlags: [.option], timestamp: 0, windowNumber: 0, context: nil, characters: "Ω", charactersIgnoringModifiers: "z", isARepeat: false, keyCode: 6)!
    let client = NSObject()  // not a text client: the shortcuts must still not reach it
    let shortcutsSafe = !controller.handle(optionZ, client: client)
    controller.selectNepali(nil)
    let restored = controller.menu()!
    let nepaliRestored = restored.items[0].state == .on && restored.items[1].state == .off && NepaliModePreference(modeDefaults).mode == .nepali
    let names = restored.items.prefix(3).map(\.title) == ["Nepali + EN", "English", "All Nepali"]
    let modeSwitch = controller.checkModeShortcuts(shiftZ: shiftZ, optionZ: optionZ, defaults: modeDefaults)
    let memory = ModeMemory()
    memory.set(.english, for: "org.example.one")
    let isolated = memory.get("org.example.one") == .english && memory.get("org.example.two") == nil
    for index in 0..<65 { memory.set(.nepali, for: "org.example.\(index)") }
    let bounded = memory.get("org.example.one") == nil && memory.get("org.example.64") == .nepali
    final class TestBacking: ModeBacking {
        var data: Data?
        func read() -> Data? { data }
        func write(_ value: Data?) { data = value }
    }
    let backing = TestBacking()
    let first = ModeMemory(backing: backing)
    first.set(.english, for: "org.example.private")
    let defaultOff = backing.data == nil
    first.setPersistence(true)
    let noRetroactive = ModeMemory(backing: backing).get("org.example.private") == nil
    first.set(.english, for: "org.example.private")
    first.set(.allNepali, for: "org.example.all")
    let restoredMemory = ModeMemory(backing: backing)
    let persisted = restoredMemory.persistenceEnabled && restoredMemory.get("org.example.private") == .english && restoredMemory.get("org.example.all") == .allNepali
    let noRawID = !(String(data: backing.data ?? Data(), encoding: .utf8) ?? "").contains("org.example.private")
    restoredMemory.setPersistence(false)
    let erased = backing.data == nil && !ModeMemory(backing: backing).persistenceEnabled
    backing.data = Data("{malformed".utf8)
    let corruptSafe = !ModeMemory(backing: backing).persistenceEnabled
    backing.data = nil
    let boundedStore = ModeMemory(backing: backing)
    boundedStore.setPersistence(true)
    for index in 0..<65 { boundedStore.set(.nepali, for: "org.test.\(index)") }
    let boundedReload = ModeMemory(backing: backing)
    let boundedDisk = boundedReload.get("org.test.0") == nil && boundedReload.get("org.test.64") == .nepali
    DispatchQueue.concurrentPerform(iterations: 200) { index in
        let id = "org.concurrent.\(index)"
        boundedStore.set(index.isMultiple(of: 2) ? .english : .nepali, for: id)
        _ = boundedStore.get(id)
    }
    let concurrentSaved = backing.data.flatMap { try? JSONDecoder().decode(PersistedModes.self, from: $0) }
    let concurrentSafe = concurrentSaved.map { $0.entries.count <= 64 && $0.order.count == $0.entries.count && Set($0.order) == Set($0.entries.keys) } ?? false
    let persistenceSafe = defaultOff && noRetroactive && persisted && noRawID && erased && corruptSafe && boundedDisk && concurrentSafe
    let preserved = controller.checkMissingClientGuard()
    let activationSafe = controller.checkActivationGuard()
    let deactivationSafe = controller.checkDeactivationGuard()
    let ownerSafe = controller.checkOwnerGuard()
    let invalidEventSafe = controller.checkInvalidEventSender()
    let contextSafe = controller.checkContextBoundary()
    let candidateSafe = controller.checkCandidateNavigationAndRecovery()
    let pendingReadSafe = controller.checkPendingReadCallbacks()
    let allCompositionSafe = controller.checkAllNepaliComposition()
    let correctionSafe = controller.checkWordCorrection()
    let fastSafe = controller.checkFastTyping()
    let reportSafe = controller.checkReport()
    // The digits choice goes to the same throwaway suite.
    NepaliDigitsPreference.shared = NepaliDigitsPreference(modeDefaults)
    let digitsSafe = controller.checkNepaliDigits()
    let hintRows = ShortcutHints.rows(stop: false)
    let hiddenRows = ShortcutHints.rows(stop: false, hidden: 4)
    let expandedRows = ShortcutHints.rows(stop: false, expanded: true)
    let stopRows = ShortcutHints.rows(stop: true)
    let baseHintRows = [
        ShortcutHintRow(keys: ["Tab", "⇧Tab"], text: "Next / previous word"),
        ShortcutHintRow(keys: ["Space", "Return"], text: "Pick highlighted word"),
        ShortcutHintRow(keys: ["Esc"], text: "Keep Roman letters"),
    ]
    let hintsContentSafe = hintRows == baseHintRows
        && hiddenRows == baseHintRows + [ShortcutHintRow(keys: ["↓"], text: "Show all 4 more")]
        && expandedRows == baseHintRows + [ShortcutHintRow(keys: ["↑"], text: "Show fewer")]
        && ShortcutHints.rows(stop: false, hidden: 0) == baseHintRows
        && ShortcutHints.badgeText(hidden: 4) == "+4"
        && ShortcutHints.badgeText(hidden: 0).isEmpty
        && ShortcutHints.badgeText(hidden: -2).isEmpty
        && ShortcutHints.typingTarget(for: 0.15) == 1
        && ShortcutHints.typingTarget(for: 0.95) == 0
        && abs(ShortcutHints.typingTarget(for: 0.525) - 0.5) < 0.0001
        && abs(ShortcutHints.nextPressure(0, gap: 0.15) - 0.7) < 0.0001
        && ShortcutHints.nextPressure(0.8, gap: 1.0) == 0
        && abs(ShortcutHints.nextPressure(0.3, gap: 0.525) - 0.44) < 0.0001
        && stopRows == [
            ShortcutHintRow(keys: ["Tab"], text: "Swap । and ."),
            ShortcutHintRow(keys: ["Esc"], text: "Close"),
        ]
    let testScreen = NSRect(x: 0, y: 0, width: 1440, height: 900)
    let testRow = NSRect(x: 400, y: 300, width: 220, height: 28)
    let chipSize = NSSize(width: 26, height: 26)
    let badgeChipSize = NSSize(width: 52, height: 26)
    let buttonPlacementSafe = ShortcutHints.chipOrigin(rowFrame: testRow, size: chipSize, screen: testScreen) == NSPoint(x: 624, y: 301)
        && ShortcutHints.chipOrigin(rowFrame: NSRect(x: 1218, y: 300, width: 220, height: 28), size: chipSize, screen: testScreen) == NSPoint(x: 1188, y: 301)
        && ShortcutHints.chipOrigin(rowFrame: NSRect(x: 400, y: -10, width: 220, height: 28), size: chipSize, screen: testScreen) == NSPoint(x: 624, y: 4)
        && ShortcutHints.chipOrigin(rowFrame: testRow, size: badgeChipSize, screen: testScreen) == NSPoint(x: 624, y: 301)
        && ShortcutHints.chipOrigin(rowFrame: NSRect(x: 1218, y: 300, width: 220, height: 28), size: badgeChipSize, screen: testScreen) == NSPoint(x: 1162, y: 301)
        && ShortcutHints.chipOrigin(rowFrame: NSRect(x: 20, y: 300, width: 1400, height: 28), size: badgeChipSize, screen: testScreen) == NSPoint(x: 1384, y: 301)
        && ShortcutHints.bestScreenIndex(for: testRow, frames: [testScreen]) == 0
        && ShortcutHints.bestScreenIndex(for: testRow, frames: [NSRect(x: 2000, y: 2000, width: 100, height: 100)]) == nil
        && ShortcutHints.bestScreenIndex(for: NSRect(x: 900, y: 100, width: 200, height: 100),
                                         frames: [NSRect(x: 0, y: 0, width: 1000, height: 800),
                                                  NSRect(x: 800, y: 0, width: 1000, height: 800)]) == 1
    let hintPanelSize = NSSize(width: 180, height: 120)
    let hintPlacementSafe = ShortcutHints.hintOrigin(rowFrame: testRow, size: hintPanelSize, screen: testScreen) == NSPoint(x: 400, y: 172)
        && ShortcutHints.hintOrigin(rowFrame: NSRect(x: 400, y: 10, width: 220, height: 28), size: hintPanelSize, screen: testScreen) == NSPoint(x: 400, y: 46)
        && ShortcutHints.hintOrigin(rowFrame: NSRect(x: 1400, y: 300, width: 30, height: 28), size: hintPanelSize, screen: testScreen) == NSPoint(x: 1254, y: 172)
    let testFrame = NSRect(x: 200, y: 300, width: 120, height: 28)
    ShortcutHints.shared.update(rowFrame: testFrame, mode: "Nepali + EN", stop: false, hidden: 4, expanded: false)
    let iconShown = ShortcutHints.shared.isButtonVisible && ShortcutHints.shared.buttonFrame.intersects(testFrame.insetBy(dx: -40, dy: -20))
    let badgeShown = ShortcutHints.shared.isBadgeVisible && ShortcutHints.shared.badgeText == "+4"
        && ShortcutHints.shared.chipFrame.width > ShortcutHints.buttonSide
        && ShortcutHints.shared.buttonFrame == ShortcutHints.shared.chipFrame
        && ShortcutHints.shared.hintRows == hiddenRows
    ShortcutHints.shared.toggleHintForCheck()
    let popoverShown = ShortcutHints.shared.isHintVisible
    ShortcutHints.shared.hideHint()
    let popoverHidden = !ShortcutHints.shared.isHintVisible
    ShortcutHints.shared.update(rowFrame: testFrame, mode: "Nepali + EN", stop: false, hidden: 4, expanded: true)
    let expandedSafe = ShortcutHints.shared.isButtonVisible && !ShortcutHints.shared.isBadgeVisible
        && ShortcutHints.shared.badgeText.isEmpty && ShortcutHints.shared.chipFrame.width == ShortcutHints.buttonSide
        && ShortcutHints.shared.hintRows == expandedRows
    ShortcutHints.shared.update(rowFrame: testFrame, mode: "Nepali + EN", stop: false, hidden: 0, expanded: false)
    let quietSafe = ShortcutHints.shared.isButtonVisible && !ShortcutHints.shared.isBadgeVisible
        && ShortcutHints.shared.badgeText.isEmpty && ShortcutHints.shared.chipFrame.width == ShortcutHints.buttonSide
        && ShortcutHints.shared.hintRows == baseHintRows
    ShortcutHints.shared.hide()
    let iconHidden = !ShortcutHints.shared.isButtonVisible
    let iconSafe = iconShown && popoverShown && popoverHidden && iconHidden && badgeShown && expandedSafe && quietSafe
    let hintsSafe = hintsContentSafe && iconSafe && buttonPlacementSafe && hintPlacementSafe
    let reported = NSRect(x: 0, y: 0, width: 128, height: 28)
    let actual = NSRect(x: 203, y: 857, width: 128, height: 28)
    let caret = NSRect(x: 219, y: 891, width: 1, height: 14)
    let validReported = NSRect(x: 10, y: 20, width: 100, height: 30)
    let hintFrameSafe = KeyHintStrip.resolvedFrame(reported: reported, visible: actual, caret: caret) == actual
        && KeyHintStrip.resolvedFrame(reported: validReported, visible: actual, caret: caret) == validReported
        && KeyHintStrip.resolvedFrame(reported: reported, visible: NSRect(x: 0, y: 0, width: 128, height: 28), caret: caret) == NSRect(x: 219, y: 857, width: 128, height: 28)
        && KeyHintStrip.resolvedFrame(reported: reported, visible: nil, caret: caret) == NSRect(x: 219, y: 857, width: 128, height: 28)
        && KeyHintStrip.resolvedFrame(reported: reported, visible: nil, caret: NSRect(x: 0, y: 12, width: 1, height: 14)) == NSRect(x: 0, y: -22, width: 128, height: 28)
        && KeyHintStrip.resolvedFrame(reported: reported, visible: nil, caret: .zero) == .zero
    let returnSafe = controller.checkReturnCommit()
    print("Return commit and passthrough: \(returnSafe)")
    print("Word correction: \(correctionSafe)")
    print("Fast typing: \(fastSafe)")
    print("Report a wrong word: \(reportSafe)")
    print("Nepali digits: \(digitsSafe)")
    print("Pending read callbacks: \(pendingReadSafe)")
    print("Shortcut hints: frame=\(hintFrameSafe) content=\(hintsContentSafe) icon=\(iconSafe) placement=\(buttonPlacementSafe) hint=\(hintPlacementSafe)")
    print("Saved Nepali mode: all-nepali-kept=\(allKept) english-leaves-saved=\(englishLeavesSaved) names=\(names) shortcuts=\(modeSwitch) non-client-ignored=\(shortcutsSafe)")
    print("Mode menu: initial=\(nepaliInitially) english=\(englishSelected) all-nepali=\(allSelected) all-composition=\(allCompositionSafe) restored=\(nepaliRestored) missing-client-preserves=\(preserved) isolated=\(isolated) bounded=\(bounded) activation-blocked=\(activationSafe) deactivation-preserves=\(deactivationSafe) owner-guard=\(ownerSafe) invalid-event-preserves=\(invalidEventSafe) context-boundary=\(contextSafe) candidate-navigation-recovery=\(candidateSafe) persistence=\(persistenceSafe)")
    modeDefaults.removePersistentDomain(forName: modeSuite)
    try? FileManager.default.removeItem(at: FileManager.default.homeDirectoryForCurrentUser
        .appendingPathComponent("Library/Preferences/\(modeSuite).plist"))
    exit(returnSafe && correctionSafe && fastSafe && reportSafe && digitsSafe && hintsSafe && hintFrameSafe && allKept && englishLeavesSaved && names && modeSwitch && shortcutsSafe && nepaliInitially && englishSelected && allSelected && nepaliRestored && preserved && isolated && bounded && activationSafe && deactivationSafe && ownerSafe && invalidEventSafe && contextSafe && candidateSafe && pendingReadSafe && allCompositionSafe && persistenceSafe ? 0 : 1)
}
if CommandLine.arguments.contains("--server-check") {
    print(server == nil ? "IMKServer unavailable" : "IMKServer created")
    exit(server == nil ? 1 : 0)
}
if let server {
    let panel = IMKCandidates(server: server, panelType: kIMKSingleRowSteppingCandidatePanel)
    // Candidate actions have no generation token. The controller must receive
    // keys first, and the panel must not use implicit number selection.
    panel?.setAttributes([IMKCandidatesSendServerKeyEventFirst: true])
    panel?.setSelectionKeys([])
    panel?.setDismissesAutomatically(false)
    SharedPanel.instance = panel
}
withExtendedLifetime(server) { application.run() }
