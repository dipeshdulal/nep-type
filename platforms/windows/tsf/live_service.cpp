#include "windows_support.h"
#include "field_policy.h"
#include "candidate_window.h"
#include "owned_range.h"
#include "keyboard_session.h"
#include "keyboard_engine.h"
#include "candidate_lookups.h"
#include "input_mode.h"
#include "nepali_digits.h"
#include <array>
#include <atomic>
#include <functional>
#include <map>
#include <memory>
#include <mutex>
#include <thread>
#ifdef NEPTYPE_TSF_DIAGNOSTICS
#include <cstdio>
#endif

namespace neptype::tsf {
namespace {
std::atomic<long> server_locks{0};
std::atomic<std::uint64_t> next_session{1};
void activation_trace(const char* stage, HRESULT result, TfClientId client) {
#ifdef NEPTYPE_TSF_DIAGNOSTICS
    // CI-only API diagnostics. Never includes host text or engine input.
    std::fprintf(stderr,"NepType activation %s: hr=0x%08lx client=%lu\n",stage,
        static_cast<unsigned long>(result),static_cast<unsigned long>(client));
    std::fflush(stderr);
#else
    (void)stage; (void)result; (void)client;
#endif
}

// Only synchronous key edits can consume events. Cleanup is asynchronous and
// only ends an owned composition, never rewrites text or moves the caret.
class Edit final : public ITfEditSession, private Lifetime {
public:
    explicit Edit(std::function<HRESULT(TfEditCookie)> work) : work_(std::move(work)) {}
    HRESULT STDMETHODCALLTYPE QueryInterface(REFIID iid, void** out) override {
        if (!out) return E_POINTER; *out = nullptr;
        if (iid != IID_IUnknown && iid != IID_ITfEditSession) return E_NOINTERFACE;
        *out = static_cast<ITfEditSession*>(this); AddRef(); return S_OK;
    }
    ULONG STDMETHODCALLTYPE AddRef() override { return ++refs_; }
    ULONG STDMETHODCALLTYPE Release() override { auto n = --refs_; if (!n) delete this; return n; }
    HRESULT STDMETHODCALLTYPE DoEditSession(TfEditCookie cookie) override {
        if (owner_ != std::this_thread::get_id() || closed_.load() || called_) return E_UNEXPECTED;
        called_ = true;
        try { return work_(cookie); } catch (...) { return E_FAIL; }
    }
    void close() { closed_.store(true); work_ = {}; }
    bool called() const { return called_; }
private:
    std::atomic<ULONG> refs_{1};
    std::function<HRESULT(TfEditCookie)> work_;
    std::thread::id owner_ = std::this_thread::get_id();
    std::atomic<bool> closed_{false};
    bool called_ = false;
};

struct State;
class CompositionSink final : public ITfCompositionSink, private Lifetime {
public:
    explicit CompositionSink(std::weak_ptr<State> state) : state_(std::move(state)) {}
    HRESULT STDMETHODCALLTYPE QueryInterface(REFIID iid, void** out) override {
        if (!out) return E_POINTER; *out = nullptr;
        if (iid != IID_IUnknown && iid != IID_ITfCompositionSink) return E_NOINTERFACE;
        *out = static_cast<ITfCompositionSink*>(this); AddRef(); return S_OK;
    }
    ULONG STDMETHODCALLTYPE AddRef() override { return ++refs_; }
    ULONG STDMETHODCALLTYPE Release() override { auto n = --refs_; if (!n) delete this; return n; }
    HRESULT STDMETHODCALLTYPE OnCompositionTerminated(TfEditCookie, ITfComposition* composition) override;
private:
    std::atomic<ULONG> refs_{1};
    std::weak_ptr<State> state_;
};
struct State {
    State(ITfContext* c, KeyboardSession::Convert convert, KeyboardSession::Continue continued)
        : context(c), host(c), adapter(next_session.fetch_add(1)), policy(adapter, std::move(convert), std::move(continued)) {}
    ComPtr<ITfContext> context;
    OwnedRange host;
    CandidateAdapter adapter;
    KeyboardSession policy;
    ComPtr<ITfCompositionSink> sink;
    ComPtr<ITfSource> source;
    DWORD edit_sink_cookie = TF_INVALID_COOKIE;
    bool terminated = false, disabled = false, editing = false, retired = false, literal_tail = false;
    std::optional<AutomaticSpace> automatic_space; // the space a pick wrote, until the next key or a caret move
    std::optional<StopChoice> stop; // । and . are on screen for the full stop just written
    bool text_follows = false; // more text on the line after the word being typed or joined
    // The number being typed stays 0-9: it follows letters (covid|19) or sits inside `code`.
    bool literal_number = false;
    // The suggestions for the word as it is now are still being worked out off this thread.
    struct PendingLookup { std::uint64_t ticket = 0; KeyboardSession::Lookup asked; CandidateLookups::Work work; };
    std::optional<PendingLookup> lookup;
    // The lookup whose answer the window is about to show.
    std::uint64_t answered = 0;
    void reset() {
        lookup.reset(); answered = 0;
        adapter = CandidateAdapter(next_session.fetch_add(1));
        policy.reset(); text_follows = false; stop.reset(); automatic_space.reset(); literal_number = false;
        terminated = false;
    }
};
HRESULT CompositionSink::OnCompositionTerminated(TfEditCookie, ITfComposition* composition) {
    if (auto state = state_.lock()) { state->host.terminated(composition); state->terminated = true; }
    return S_OK;
}

struct Key {
    WPARAM virtual_key = 0;
    char16_t text = 0;
    bool control = false, shift = false, alt = false, windows = false, repeat = false;
    // Ctrl+Shift+Space: English on/off. Ctrl+Shift+Alt+Space: Nepali + EN / All Nepali.
    bool english_switch() const { return control && shift && !alt && !windows && virtual_key == VK_SPACE; }
    bool nepali_switch() const { return control && shift && alt && !windows && virtual_key == VK_SPACE; }
    bool mode() const { return english_switch() || nepali_switch(); }
    int choice() const { return control && !shift && !alt && !windows && virtual_key >= '1' && virtual_key <= '9' ? static_cast<int>(virtual_key - '1') : -1; }
    bool shortcut() const { return control || alt || windows; }
};
bool modifier_key(WPARAM key) {
    return key == VK_SHIFT || key == VK_LSHIFT || key == VK_RSHIFT ||
        key == VK_CONTROL || key == VK_LCONTROL || key == VK_RCONTROL ||
        key == VK_MENU || key == VK_LMENU || key == VK_RMENU ||
        key == VK_LWIN || key == VK_RWIN || key == VK_CAPITAL;
}
// English stays on in this app (this process) until turned off here, also when the
// keyboard is switched away and back. Other apps keep their own choice. Windows keeps
// one text service per UI thread, so every window of the app reads this at focus.
std::atomic<bool> app_english{false};
std::wstring this_app_digest() {
    static const std::wstring digest = [] {
        std::wstring path(32768, L'\0');
        const DWORD n = GetModuleFileNameW(nullptr, path.data(), static_cast<DWORD>(path.size()));
        path.resize(n);
        return app_digest(app_name(path));
    }();
    return digest;
}

Key translate(WPARAM key, LPARAM flags) {
    Key value; value.virtual_key = key; value.repeat = (flags & (1LL << 30)) != 0;
    BYTE state[256]{};
    if (!GetKeyboardState(state)) return value;
    value.control = (state[VK_CONTROL] & 0x80) != 0;
    value.shift = (state[VK_SHIFT] & 0x80) != 0;
    value.alt = (state[VK_MENU] & 0x80) != 0;
    value.windows = (state[VK_LWIN] & 0x80) || (state[VK_RWIN] & 0x80);
    if (!value.shortcut()) {
        wchar_t out[8]{};
        // Flag 4 leaves the dead-key state untouched (Windows 10 1607+).
        int n = ToUnicodeEx(static_cast<UINT>(key), static_cast<UINT>((flags >> 16) & 0xff), state, out, 8, 4, GetKeyboardLayout(0));
        if (n == 1 && out[0] >= 33 && out[0] <= 126) value.text = static_cast<char16_t>(out[0]);
    }
    return value;
}

class TextService final : public ITfTextInputProcessorEx, public ITfKeyEventSink,
                          public ITfThreadMgrEventSink, public ITfTextEditSink, private Lifetime {
public:
    ~TextService() { close_lookups(); }
    HRESULT STDMETHODCALLTYPE QueryInterface(REFIID iid, void** out) override {
        if (!out) return E_POINTER; *out = nullptr;
        if (iid == IID_IUnknown || iid == IID_ITfTextInputProcessor || iid == IID_ITfTextInputProcessorEx)
            *out = static_cast<ITfTextInputProcessorEx*>(this);
        else if (iid == IID_ITfKeyEventSink) *out = static_cast<ITfKeyEventSink*>(this);
        else if (iid == IID_ITfThreadMgrEventSink) *out = static_cast<ITfThreadMgrEventSink*>(this);
        else if (iid == IID_ITfTextEditSink) *out = static_cast<ITfTextEditSink*>(this);
        else return E_NOINTERFACE;
        AddRef(); return S_OK;
    }
    ULONG STDMETHODCALLTYPE AddRef() override { return ++refs_; }
    ULONG STDMETHODCALLTYPE Release() override { auto n = --refs_; if (!n) delete this; return n; }
    HRESULT STDMETHODCALLTYPE Activate(ITfThreadMgr* thread, TfClientId client) override { return ActivateEx(thread, client, 0); }
    HRESULT STDMETHODCALLTYPE ActivateEx(ITfThreadMgr* thread, TfClientId client, DWORD flags) override {
        activation_trace("begin",S_OK,client);
        if (!thread || client == TF_CLIENTID_NULL) return E_INVALIDARG;
        if (thread_) return E_UNEXPECTED;
        // Never instantiate the engine or sink on the Windows secure desktop.
        if (flags & TF_TMAE_SECUREMODE) return E_ACCESSDENIED;
        try {
            // The 32-bit keyboard (for 32-bit apps such as 32-bit Word) has its own engine
            // beside it; both map the one neptype.pack in this folder.
            auto path = std::filesystem::path(module_path()).parent_path() / (sizeof(void*) == 4 ? L"NepTypeEngine32.dll" : L"NepTypeEngine.dll");
            engine_ = std::make_shared<Engine>(path.u8string(), "");
            // Without it, numbers stay 0-9 unless the person turned Nepali digits on.
            try { digit_defaults_ = std::make_unique<NepaliDigitsDefaults>(path.u8string()); } catch (...) {}
            activation_trace("engine",S_OK,client);
            auto hr = thread->QueryInterface(IID_ITfKeystrokeMgr, reinterpret_cast<void**>(keys_.put()));
            activation_trace("query-keys",hr,client);
            if (FAILED(hr)) return hr;
            hr = thread->QueryInterface(IID_ITfSource, reinterpret_cast<void**>(source_.put()));
            activation_trace("query-source",hr,client);
            if (FAILED(hr)) return hr;
            hr = source_->AdviseSink(IID_ITfThreadMgrEventSink, static_cast<ITfThreadMgrEventSink*>(this), &sink_cookie_);
            activation_trace("advise-thread-events",hr,client);
            if (FAILED(hr)) { source_.reset(); keys_.reset(); engine_.reset(); return hr; }
            hr = keys_->AdviseKeyEventSink(client, static_cast<ITfKeyEventSink*>(this), TRUE);
            activation_trace("advise-keys",hr,client);
            if (FAILED(hr)) { source_->UnadviseSink(sink_cookie_); sink_cookie_ = TF_INVALID_COOKIE; source_.reset(); keys_.reset(); engine_.reset(); return hr; }
            thread_ = ComPtr<ITfThreadMgr>(thread); client_ = client; active_ = true;
            // English if it was left on in this app (while it runs, or saved when the person asked);
            // otherwise the Nepali mode chosen for every app.
            if (!app_english && remember_apps() && load_english_apps().english(this_app_digest())) app_english = true;
            mode_ = app_english ? kEnglish : load_mode();
            load_digits();
            open_notify();
            return S_OK;
        } catch (...) { activation_trace("exception",E_FAIL,client); engine_.reset(); return E_FAIL; }
    }
    HRESULT STDMETHODCALLTYPE Deactivate() override {
        active_ = false; window_.hide();
        leave();
        // The worker thread ends here, before the engine it reads and before this DLL can unload.
        close_lookups();
        if (!states_.empty()) return E_FAIL;
        if (keys_) {
            const auto hr = keys_->UnadviseKeyEventSink(client_);
            if (FAILED(hr)) return hr;
            keys_.reset();
        }
        if (source_ && sink_cookie_ != TF_INVALID_COOKIE) {
            const auto hr = source_->UnadviseSink(sink_cookie_);
            if (FAILED(hr)) return hr;
            sink_cookie_ = TF_INVALID_COOKIE;
        }
        source_.reset(); thread_.reset(); engine_.reset(); digit_defaults_.reset(); client_ = TF_CLIENTID_NULL;
        return S_OK;
    }
    HRESULT STDMETHODCALLTYPE OnSetFocus(BOOL focused) override {
        if (!focused) leave(); return S_OK;
    }
    HRESULT STDMETHODCALLTYPE OnInitDocumentMgr(ITfDocumentMgr*) override { return S_OK; }
    HRESULT STDMETHODCALLTYPE OnUninitDocumentMgr(ITfDocumentMgr*) override { leave(); return S_OK; }
    HRESULT STDMETHODCALLTYPE OnSetFocus(ITfDocumentMgr*, ITfDocumentMgr*) override {
        leave();
        // English may have been turned on or off in another window of this app, and
        // Nepali + EN or All Nepali changed in another app: pick both up here.
        if (active_) { mode_ = app_english ? kEnglish : load_mode(); load_digits(); }
        return S_OK;
    }
    HRESULT STDMETHODCALLTYPE OnPushContext(ITfContext*) override { leave(); return S_OK; }
    HRESULT STDMETHODCALLTYPE OnPopContext(ITfContext*) override { leave(); return S_OK; }
    HRESULT STDMETHODCALLTYPE OnEndEdit(ITfContext* context, TfEditCookie cookie, ITfEditRecord*) override {
        auto found = states_.find(context);
        if (found == states_.end() || found->second->editing) return S_OK;
        auto state = found->second;
        // The caret or the text may have moved away from the full stop just written.
        if (state->stop && !at_stop(*state, cookie)) { state->stop.reset(); window_.hide(); window_.forget_caret(); }
        // A click or an edit elsewhere: a space before the caret is now the user's own.
        if (state->automatic_space && !at_automatic_space(*state, cookie)) state->automatic_space.reset();
        if (state->host.active() && (!state->host.can_edit(cookie) || !allows_conversion(context, cookie))) {
            // Mouse selection or an external edit invalidates candidate UI
            // immediately, before another key can select an obsolete choice.
            window_.hide(); window_.forget_caret(); state->retired = true; cleanup(state);
            if (unadvise(state)) states_.erase(context);
        }
        return S_OK;
    }
    HRESULT STDMETHODCALLTYPE OnTestKeyDown(ITfContext* context, WPARAM key, LPARAM flags, BOOL* eaten) override {
        if (!eaten) return E_POINTER; *eaten = FALSE;
        if (!active_ || !context || modifier_key(key)) return S_OK;
        const auto value = translate(key, flags);
        const auto found = states_.find(context);
        const bool composing = found != states_.end() && found->second->host.active();
        // Testing never edits, creates a context, calls the engine or changes
        // candidate/mode state. Field/ownership checks happen under a cookie.
        const bool tail = found != states_.end() && found->second->literal_tail;
        const bool stop = found != states_.end() && found->second->stop;
        // A space key after a pick is the space the pick already wrote.
        const bool automatic = found != states_.end() &&
            space_already_written(found->second->automatic_space.has_value(), key == VK_SPACE, value.shortcut());
        *eaten = value.mode() || (mode_ != 1 && value.text) || composing || tail || stop || automatic;
        return S_OK;
    }
    HRESULT STDMETHODCALLTYPE OnKeyDown(ITfContext* context, WPARAM key, LPARAM flags, BOOL* eaten) override {
        if (!eaten) return E_POINTER; *eaten = FALSE;
        if (!active_ || !context || modifier_key(key)) return S_OK;
        bool consumed = false;
        try {
            auto state = get(context);
            if (state->retired) return S_OK;
            auto value = translate(key, flags);
            // After an edit the app did not accept, the rest of that word goes in as typed.
            if (state->disabled && !resumes_after_failure(value.text)) return S_OK;
            auto* edit = new Edit([&, state](TfEditCookie cookie) {
                if (state->disabled) {
                    // A new word: let go of the failed one, its text exactly as it is, then carry
                    // on with this key. While the app keeps that word, keys pass through.
                    if (!state->host.recover(cookie)) return S_OK;
                    state->disabled = false; state->reset(); window_.hide();
                }
                if (state->terminated) { state->reset(); window_.hide(); }
                if (!allows_conversion(context, cookie)) {
                    state->host.finish(cookie); state->reset(); window_.hide(); return S_OK;
                }
                if (state->host.active() && !state->host.can_edit(cookie)) {
                    // Selection/cursor/undo changed outside this composition.
                    // Preserve the text in place; never follow a moved range.
                    if (!state->host.finish(cookie)) { state->disabled = true; return E_FAIL; }
                    state->reset(); window_.hide();
                }
                if (state->stop && !at_stop(*state, cookie)) { state->stop.reset(); window_.hide(); }
                if (state->stop) {
                    // Any key but the ones that choose closes । and . and does what it always does.
                    const auto stop = *state->stop;
                    state->stop.reset(); window_.hide();
                    const bool other = !value.shortcut() &&
                        (key == VK_UP || key == VK_DOWN || key == VK_LEFT || key == VK_RIGHT);
                    if (other || (value.choice() >= 0 && value.choice() < static_cast<int>(stop.marks.size()))) {
                        auto next = stop;
                        next.written = other ? 1 - stop.written : static_cast<std::size_t>(value.choice());
                        consumed = true;
                        if (next.written == stop.written || write_stop(*state, cookie, stop.mark(), next.mark())) show_stop(*state, cookie, next);
                        return S_OK;
                    }
                    if (!value.shortcut() && key == VK_ESCAPE) { consumed = true; return S_OK; }
                    // More than one full stop is an ellipsis. Put back what was typed.
                    if (value.text == u'.' && stop.mark() != u".") write_stop(*state, cookie, stop.mark(), stop.typed());
                    if (state->disabled) return E_FAIL;
                }
                auto& composition = state->adapter.composition();
                const bool composing = !composition.original().empty();
                if (value.mode()) {
                    if (!state->host.finish(cookie)) { state->disabled = true; return E_FAIL; }
                    state->reset(); window_.hide();
                    if (!value.repeat) {
                        const int saved = load_mode();
                        mode_ = value.nepali_switch() ? swap_nepali(mode_, static_cast<unsigned long>(saved))
                                                      : toggle_english(mode_, static_cast<unsigned long>(saved));
                        if (saves_mode(mode_) && value.nepali_switch()) save_mode(mode_);
                        remember_english(mode_ == kEnglish);
                        load_digits();
                        window_.show_mode(context, cookie, mode_);
                    }
                    state->literal_tail = false;
                    consumed = true; return S_OK;
                }
                // The mode note goes away with the next key.
                if (window_.showing_mode()) window_.hide();
                if (mode_ == 1) return S_OK;
                if (state->literal_tail) {
                    if (key == VK_SPACE || key == VK_RETURN || key == VK_TAB || value.shortcut() || !value.text)
                        state->literal_tail = false;
                    return S_OK;
                }
                Intent intent;
                bool forward = false;
                const bool letter = (value.text >= u'a' && value.text <= u'z') || (value.text >= u'A' && value.text <= u'Z');
                const auto tail = composition.tail();
                const auto roman = composition.original();
                if (composing && state->lookup) {
                    // A key that acts on the suggestions first gets them for every letter typed.
                    // Letters and Backspace only change the word, and Esc keeps it as typed.
                    const bool plain = !value.shortcut();
                    if (plain && key == VK_ESCAPE) {
                        const auto asked = state->lookup->asked;
                        state->lookup.reset(); state->policy.accept_roman(asked);
                    } else if (value.choice() >= 0 || (value.text && tail > 0 && !letter) ||
                               (plain && (key == VK_NEXT || key == VK_PRIOR || key == VK_UP || key == VK_DOWN ||
                                          key == VK_LEFT || key == VK_RIGHT ||
                                          key == VK_SPACE || key == VK_RETURN || key == VK_TAB))) {
                        finish_lookup(*state);
                    }
                }
                std::optional<std::u16string> joined;
                // Space is not added again when a corrected word already has text after it.
                bool spaced = false, picked = false;
                const auto choose = [&](std::size_t index, bool space, bool passes) {
                    joined = state->policy.joins(index);
                    const bool add = space && !((tail > 0 || joined) && state->text_follows);
                    spaced = add;
                    return state->policy.choose(index, add, passes);
                };
                // The space a pick wrote is here until this key; a mark takes its place.
                const bool automatic = state->automatic_space && at_automatic_space(*state, cookie);
                state->automatic_space.reset();
                if (automatic && !value.shortcut() && value.text != u'.') {
                    if (const auto mark = mark_after_space(automatic, value.text)) {
                        if (write_stop(*state, cookie, u" ", *mark)) { consumed = true; return S_OK; }
                        if (state->disabled) { consumed = true; return E_FAIL; }
                    }
                }
                if (!composing && value.text == u'.') {
                    if (const auto stop = full_stop(*state, cookie)) {
                        if (write_stop(*state, cookie, stop->replaced_space ? u" " : u"", stop->mark())) {
                            consumed = true; show_stop(*state, cookie, *stop); return S_OK;
                        }
                        if (state->disabled) { consumed = true; return E_FAIL; }
                    }
                    // The space a pick wrote becomes the full stop typed after it.
                    if (automatic && write_stop(*state, cookie, u" ", u".")) { consumed = true; return S_OK; }
                    if (state->disabled) { consumed = true; return E_FAIL; }
                }
                if (composing && value.choice() >= 0) {
                    const auto total = state->adapter.candidates().size();
                    const auto index = window_.choice_for_row(total, static_cast<std::size_t>(value.choice()));
                    if (index >= total) { consumed = true; return S_OK; }
                    // Mid-line the space after the word is already there.
                    intent = choose(index, pick_writes_space(state->text_follows), false); picked = true;
                    if (intent.kind == Kind::Block) return S_OK;
                } else if (composing && !value.shortcut() && (key == VK_NEXT || key == VK_PRIOR)) {
                    const bool expand = key == VK_NEXT;
                    window_.expand(expand);
                    if (!expand) {
                        window_.arrange(state->adapter.candidates(), state->policy.selected());
                        const auto visible = window_.visible_count();
                        const auto total = state->adapter.candidates().size();
                        for (std::size_t guard = 0; guard < total && state->policy.selected() >= visible; ++guard)
                            state->policy.cycle(1);
                    }
                    window_.show(context, cookie, state->adapter.candidates(), state->policy.selected(), mode_);
                    consumed = true; return S_OK;
                } else if (composing && !value.shortcut() &&
                           (key == VK_UP || key == VK_DOWN || key == VK_LEFT || key == VK_RIGHT)) {
                    window_.arrange(state->adapter.candidates(), state->policy.selected());
                    const auto visible = std::max<std::size_t>(1, window_.visible_count());
                    const auto total = state->adapter.candidates().size();
                    const int direction = (key == VK_UP || key == VK_LEFT) ? -1 : 1;
                    // Arrow keys cycle the strip's visible page; hidden suggestions open with PgDn.
                    for (std::size_t guard = 0; guard < total; ++guard) {
                        state->policy.cycle(direction);
                        if (state->policy.selected() < visible) break;
                    }
                    window_.show(context, cookie, state->adapter.candidates(), state->policy.selected(), mode_);
                    consumed = true; return S_OK;
                } else if (composing && !value.shortcut() && key == VK_ESCAPE) {
                    intent = state->policy.commit(false, false, true);
                } else if (composing && !value.shortcut() && key == VK_BACK && roman.size() > tail) {
                    intent = composition.backspace();
                } else if (composing && !value.shortcut() && key == VK_SPACE) {
                    intent = choose(state->policy.selected(), true, false);
                } else if (composing && !value.shortcut() && (key == VK_RETURN || key == VK_TAB)) {
                    intent = choose(state->policy.selected(), false, true); forward = true;
                } else if (!composing && space_already_written(automatic, key == VK_SPACE, value.shortcut())) {
                    // The pick already wrote this space.
                    consumed = true; return S_OK;
                } else if (value.text && tail > 0 && !letter) {
                    // Punctuation inside a corrected word finishes it, then goes in after it.
                    intent = choose(state->policy.selected(), false, true); forward = true;
                } else if (letter && !composing) {
                    const auto word = touched(*state, cookie);
                    if (word && !word->editable) return S_OK; // the letter goes into an email, a link or code as typed
                    if (word && !word->before.empty() && word->roman.size() < 128 && state->host.begin(cookie, word->before, word->after))
                        intent = state->policy.correct(*word, value.text);
                    else {
                        if (word && word->before.empty()) state->policy.join(*word);
                        intent = composition.character(value.text);
                    }
                } else if (value.text && composition.original().size() < 128) {
                    if (!composing && value.text >= u'0' && value.text <= u'9') state->literal_number = literal_number(*state, cookie);
                    intent = composition.character(value.text);
                } else if (composing) {
                    // Navigation, shortcuts, dead keys and long tokens retain
                    // exactly what was typed before letting Windows handle it.
                    if (!state->host.finish(cookie)) state->disabled = true;
                    if (value.text && composition.original().size() >= 128) state->literal_tail = true;
                    state->reset(); window_.hide(); return S_OK;
                } else return S_OK;
                if (state->retired || !active_) return S_OK;
                bool applied = false;
                if (joined) {
                    // Take the following word into the composition, then replace both.
                    if (!state->host.finish(cookie)) { state->disabled = true; window_.hide(); consumed = true; return E_FAIL; }
                    if (!state->host.begin(cookie, roman, *joined)) { state->reset(); window_.hide(); consumed = !forward; return S_OK; }
                }
                const auto chosen = intent.text;
                try { applied = state->host.apply(cookie, intent); }
                catch (...) {
                    consumed = state->host.mutation_attempted(); state->disabled = true;
                    window_.hide(); return E_FAIL;
                }
                state->adapter.composition().acknowledge(intent.generation, applied);
                if (!applied) {
                    consumed = state->host.mutation_attempted();
                    state->disabled = true; state->host.finish(cookie); window_.hide(); return E_FAIL;
                }
                consumed = !forward;
                if (intent.kind == Kind::Commit && !joined) remember(roman, chosen);
                if (intent.kind == Kind::Commit || state->adapter.composition().original().empty()) {
                    state->host.finish(cookie); state->reset(); window_.hide();
                    // The next mark takes the place of the space this pick wrote.
                    if (spaced && picked && !joined && !forward) {
                        AutomaticSpace written;
                        if (state->host.around(cookie, written.before, written.after) && written.at(written.before, written.after))
                            state->automatic_space = std::move(written);
                    }
                } else {
                    // A new word reads the setting again, so a change in the tray or pad applies at once.
                    if (!composing) load_digits();
                    // The letter is in the text. Its suggestions follow, off this thread.
                    start_lookup(*state, cookie);
                }
                return S_OK;
            });
            HRESULT result = E_FAIL;
            state->editing = true;
            const auto request = context->RequestEditSession(client_, edit, TF_ES_SYNC | TF_ES_READWRITE, &result);
            const bool called = edit->called(); edit->close(); edit->Release();
            state->editing = false;
            // Denied/unrun synchronous requests pass through; no replay, no
            // deferred typing and no later callback can write using stack data.
            if (!called || FAILED(request)) {
                window_.hide(); state->retired = true; cleanup(state);
                if (unadvise(state)) states_.erase(context);
            }
            (void)result;
        } catch (...) { window_.hide(); }
        // Even allocation/cleanup failure after SetText must not replay a key
        // that the host already accepted. Keep this outside the exception path.
        *eaten = consumed ? TRUE : FALSE;
        if (consumed && key < eaten_.size()) eaten_[key] = true;
        return S_OK;
    }
    HRESULT STDMETHODCALLTYPE OnTestKeyUp(ITfContext*, WPARAM key, LPARAM, BOOL* eaten) override {
        if (!eaten) return E_POINTER; *eaten = key < eaten_.size() && eaten_[key]; return S_OK;
    }
    HRESULT STDMETHODCALLTYPE OnKeyUp(ITfContext*, WPARAM key, LPARAM, BOOL* eaten) override {
        if (!eaten) return E_POINTER; *eaten = key < eaten_.size() && eaten_[key];
        if (key < eaten_.size()) eaten_[key] = false; return S_OK;
    }
    HRESULT STDMETHODCALLTYPE OnPreservedKey(ITfContext*, REFGUID, BOOL* eaten) override {
        if (!eaten) return E_POINTER; *eaten = FALSE; return S_OK;
    }
private:
    // Nepali + EN or All Nepali, kept per Windows user. Only this one number is stored.
    static constexpr const wchar_t* kModeKey = L"Software\\NepType\\Keyboard";
    // How far back to look for the start of the line before a number (UTF-16 units).
    static constexpr LONG kNumberContextUnits = 1024;
    static int load_mode() {
        DWORD value = 0, size = sizeof(value);
        if (RegGetValueW(HKEY_CURRENT_USER, kModeKey, L"NepaliMode", RRF_RT_REG_DWORD, nullptr, &value, &size) != ERROR_SUCCESS) return kNepaliEn;
        return saved_mode(value);
    }
    // English on or off in this app; saved across restarts only when the person turned that on.
    static void remember_english(bool english) {
        app_english = english;
        if (!remember_apps()) return;
        auto apps = load_english_apps();
        apps.set(this_app_digest(), english);
        save_english_apps(apps);
    }
    static void save_mode(int mode) {
        const DWORD value = static_cast<DWORD>(mode);
        RegSetKeyValueW(HKEY_CURRENT_USER, kModeKey, L"NepaliMode", REG_DWORD, &value, sizeof(value));
    }
    // "Nepali digits (१२३)": in All Nepali the saved choice, else the engine's default; 0-9 elsewhere.
    static constexpr UINT kLookupReady = WM_APP + 0x4e;
    // Starts working out the suggestions for the word as it is now. A newer word's lookup
    // takes the place of one that has not started.
    void start_lookup(State& state, TfEditCookie cookie) {
        state.lookup.reset(); state.answered = 0;
        const auto asked = state.policy.lookup(mode_);
        if (!asked) return;
        const auto engine = engine_;
        const auto gate = engine_gate_;
        const auto job = *asked;
        const bool digits = nepali_digits_ && !state.literal_number;
        // One lookup at a time uses the engine's document, on whichever thread runs it.
        CandidateLookups::Work work = [engine, gate, job, digits] {
            std::lock_guard<std::mutex> lock(*gate);
            try { engine->set_nepali_digits(digits); } catch (...) {}
            return KeyboardSession::rank(job,
                [&engine](const std::u16string& token, int mode) { return keyboard_candidates(*engine, token, mode); },
                [&engine](const TouchedWord& word, const std::u16string& roman, int mode) { return keyboard_continued(*engine, word, roman, mode); });
        };
        try {
            if (!notify_) throw std::runtime_error("No window to hear from the worker");
            if (!lookups_) {
                const HWND window = notify_;
                lookups_ = std::make_unique<CandidateLookups>([window] { PostMessageW(window, kLookupReady, 0, 0); });
            }
            State::PendingLookup pending;
            pending.asked = job; pending.work = work;
            pending.ticket = lookups_->submit(work);
            state.lookup = std::move(pending);
        } catch (...) {
            // No worker thread: the key waits for its suggestions, as it always did.
            state.lookup.reset();
            try { state.policy.accept(job, work()); } catch (...) { state.policy.accept_roman(job); }
            window_.show(state.context.get(), cookie, state.adapter.candidates(), state.policy.selected(), mode_);
        }
    }
    // The suggestions for every letter typed, now: waits for a lookup that is running, or works
    // out one that has not started.
    void finish_lookup(State& state) {
        if (!state.lookup) return;
        const auto pending = std::move(*state.lookup);
        state.lookup.reset();
        try {
            std::optional<KeyboardSession::Ranked> ranked;
            if (lookups_) ranked = lookups_->finish(pending.ticket);
            if (!ranked) ranked = pending.work();
            state.policy.accept(pending.asked, *ranked);
        } catch (...) { state.policy.accept_roman(pending.asked); }
        window_.arrange(state.adapter.candidates(), state.policy.selected());
    }
    // On this thread, after the worker posted that an answer is ready.
    void lookup_ready() {
        if (!active_ || !lookups_) return;
        const auto answer = lookups_->take();
        if (!answer) return;
        for (const auto& item : states_) {
            const auto state = item.second;
            if (!state->lookup || state->lookup->ticket != answer->first) continue;
            const auto ticket = answer->first;
            const auto asked = state->lookup->asked;
            state->lookup.reset();
            if (state->retired || state->disabled || !state->policy.accept(asked, answer->second)) return;
            state->answered = ticket;
            // The window is placed at the caret, which is read under a lock the app grants.
            ComPtr<ITfTextInputProcessorEx> self(static_cast<ITfTextInputProcessorEx*>(this));
            auto* edit = new(std::nothrow) Edit([this, self, state, ticket](TfEditCookie cookie) -> HRESULT {
                if (!active_ || state->retired || state->disabled || state->lookup || state->answered != ticket || !state->host.active()) return S_OK;
                window_.show(state->context.get(), cookie, state->adapter.candidates(), state->policy.selected(), mode_);
                return S_OK;
            });
            if (!edit) return;
            HRESULT result = E_FAIL;
            state->context->RequestEditSession(client_, edit, TF_ES_ASYNCDONTCARE | TF_ES_READ, &result);
            edit->Release();
            return;
        }
    }
    // A hidden window of this thread, only to hear from the worker.
    void open_notify() {
        if (notify_) return;
        notify_ = CreateWindowExW(0, L"STATIC", L"", 0, 0, 0, 0, 0, HWND_MESSAGE, nullptr, module, nullptr);
        if (!notify_) return;
        SetWindowLongPtrW(notify_, GWLP_USERDATA, reinterpret_cast<LONG_PTR>(this));
        notify_default_ = reinterpret_cast<WNDPROC>(SetWindowLongPtrW(notify_, GWLP_WNDPROC, reinterpret_cast<LONG_PTR>(&TextService::notify_proc)));
    }
    static LRESULT CALLBACK notify_proc(HWND window, UINT message, WPARAM first, LPARAM second) {
        auto* self = reinterpret_cast<TextService*>(GetWindowLongPtrW(window, GWLP_USERDATA));
        if (message == kLookupReady) {
            if (self) { try { self->lookup_ready(); } catch (...) {} }
            return 0;
        }
        if (self && self->notify_default_) return CallWindowProcW(self->notify_default_, window, message, first, second);
        return DefWindowProcW(window, message, first, second);
    }
    // Waits for a lookup that is running, so no thread of this DLL outlives the service.
    void close_lookups() {
        lookups_.reset();
        if (!notify_) return;
        const HWND window = notify_; const WNDPROC original = notify_default_;
        notify_ = nullptr; notify_default_ = nullptr;
        SetWindowLongPtrW(window, GWLP_USERDATA, 0);
        if (original) SetWindowLongPtrW(window, GWLP_WNDPROC, reinterpret_cast<LONG_PTR>(original));
        DestroyWindow(window);
    }
    void load_digits() {
        nepali_digits_ = nepali_digits_for(mode_, load_nepali_digits(), [this](int mode) {
            if (!digit_defaults_) throw std::runtime_error("Nepali digits default unavailable");
            return (*digit_defaults_)(mode);
        });
    }
    std::shared_ptr<State> get(ITfContext* context) {
        auto found = states_.find(context);
        if (found != states_.end()) return found->second;
        // At most one focused composition is retained. Focus events also call
        // leave; this guard covers hosts that omit a notification.
        leave();
        if (states_.size() >= 16) throw std::runtime_error("Context cleanup failed");
        auto engine = engine_;
        auto state = std::make_shared<State>(context, [engine](const std::u16string& token, int mode) {
            return keyboard_candidates(*engine, token, mode);
        }, [engine](const TouchedWord& word, const std::u16string& roman, int mode) {
            return keyboard_continued(*engine, word, roman, mode);
        });
        auto* sink = new CompositionSink(state);
        *state->sink.put() = sink; state->host.set_sink(sink);
        if (FAILED(context->QueryInterface(IID_ITfSource, reinterpret_cast<void**>(state->source.put()))) ||
            FAILED(state->source->AdviseSink(IID_ITfTextEditSink, static_cast<ITfTextEditSink*>(this), &state->edit_sink_cookie)))
            throw std::runtime_error("Context edit notification unavailable");
        states_.emplace(context, state); return state;
    }
    // The word at the caret, when the host shares its text. Reads only; nothing
    // read here is stored or sent.
    std::optional<TouchedWord> touched(State& state, TfEditCookie cookie) {
        try {
            std::u16string before, after;
            state.text_follows = false;
            if (!state.host.around(cookie, before, after)) return std::nullopt;
            auto word = keyboard_touched(*engine_, before, after, typed_roman_);
            // A new word has nothing of its own after the caret.
            const auto end = word ? word->after.size() : 0;
            if (after.size() > end) {
                const auto next = after[end];
                state.text_follows = next != u'\n' && next != u'\r' && next != 0x2028 && next != 0x2029;
            }
            return word;
        } catch (...) { return std::nullopt; } // then the letter starts a new word
    }
    // Whether a number starting at the caret must stay 0-9 because of the text before it.
    // Reads only; nothing read here is stored or sent.
    bool literal_number(State& state, TfEditCookie cookie) {
        if (mode_ != kAllNepali) return false;
        try {
            // Inline code is decided by the backticks on the caret's line, so read back to the
            // start of the line. When even this much text does not reach it, the line could be
            // inside a code span that started earlier: the number stays as typed.
            std::u16string before, after;
            bool clipped = false;
            if (!state.host.around(cookie, before, after, kNumberContextUnits, &clipped)) return false;
            if (clipped && before.find_first_of(u"\r\n") == std::u16string::npos) return true;
            return !engine_->nepali_digits_at(keyboard_utf8(before), mode_);
        } catch (...) { return false; }
    }
    // The mark for a full stop typed at the caret, when it follows a finished Nepali word.
    std::optional<StopChoice> full_stop(State& state, TfEditCookie cookie) {
        try {
            std::u16string before, after;
            if (!state.host.around(cookie, before, after)) return std::nullopt;
            return keyboard_full_stop(*engine_, before, mode_);
        } catch (...) { return std::nullopt; } // then it stays a full stop
    }
    // False with the text as it was, or with the context disabled after a failed edit.
    bool write_stop(State& state, TfEditCookie cookie, const std::u16string& old, const std::u16string& value) {
        const bool written = state.host.replace(cookie, old, value);
        if (!written) {
            state.host.finish(cookie);
            if (state.host.mutation_attempted() || !state.host.usable()) state.disabled = true;
        }
        state.terminated = false; // this composition was ours to end
        return written;
    }
    // Whether the caret still sits right after the space the last pick wrote.
    static bool at_automatic_space(const State& state, TfEditCookie cookie) {
        std::u16string before, after;
        return state.automatic_space && state.host.around(cookie, before, after) && state.automatic_space->at(before, after);
    }
    static bool at_stop(const State& state, TfEditCookie cookie) {
        std::u16string before, after;
        return state.host.around(cookie, before, after) && !before.empty() && before.substr(before.size() - 1) == state.stop->mark();
    }
    void show_stop(State& state, TfEditCookie cookie, const StopChoice& stop) {
        state.stop = stop;
        window_.show(state.context.get(), cookie, stop.marks, stop.written, mode_, true);
    }
    void remember(const std::u16string& roman, std::u16string word) {
        if (!word.empty() && word.back() == u' ') word.pop_back();
        if (typed_roman_.size() < 400 && word != roman) typed_roman_[word] = roman;
    }
    void cleanup(const std::shared_ptr<State>& state) {
        if (!state->host.active()) return;
        auto* edit = new(std::nothrow) Edit([state](TfEditCookie cookie) {
            return state->host.finish(cookie) ? S_OK : E_FAIL;
        });
        if (!edit) return;
        HRESULT result = E_FAIL;
        state->context->RequestEditSession(client_, edit, TF_ES_ASYNCDONTCARE | TF_ES_READWRITE, &result);
        edit->Release();
    }
    void leave() {
        window_.hide();
        window_.forget_caret();
        // An answer for a word that was left is not kept.
        if (lookups_) lookups_->drop();
        for (auto item = states_.begin(); item != states_.end();) {
            auto state = item->second; state->retired = true; state->lookup.reset(); state->answered = 0; cleanup(state);
            if (unadvise(state)) item = states_.erase(item); else ++item;
        }
        eaten_.fill(false);
    }
    bool unadvise(const std::shared_ptr<State>& state) {
        if (state->source && state->edit_sink_cookie != TF_INVALID_COOKIE) {
            if (FAILED(state->source->UnadviseSink(state->edit_sink_cookie))) return false;
            state->edit_sink_cookie = TF_INVALID_COOKIE;
        }
        state->source.reset(); return true;
    }
    std::atomic<ULONG> refs_{1};
    ComPtr<ITfThreadMgr> thread_;
    ComPtr<ITfKeystrokeMgr> keys_;
    ComPtr<ITfSource> source_;
    DWORD sink_cookie_ = TF_INVALID_COOKIE;
    TfClientId client_ = TF_CLIENTID_NULL;
    bool active_ = false;
    int mode_ = 0;
    std::shared_ptr<Engine> engine_;
    std::shared_ptr<std::mutex> engine_gate_ = std::make_shared<std::mutex>();
    std::unique_ptr<CandidateLookups> lookups_;
    HWND notify_ = nullptr;
    WNDPROC notify_default_ = nullptr;
    std::unique_ptr<NepaliDigitsDefaults> digit_defaults_;
    bool nepali_digits_ = false;
    std::map<ITfContext*, std::shared_ptr<State>> states_;
    std::array<bool, 256> eaten_{};
    // Roman typed for words in this app. Memory only, never stored.
    std::map<std::u16string, std::u16string> typed_roman_;
    CandidateWindow window_;
};

class Factory final : public IClassFactory, private Lifetime {
public:
    HRESULT STDMETHODCALLTYPE QueryInterface(REFIID iid, void** out) override {
        if (!out) return E_POINTER; *out = nullptr;
        if (iid != IID_IUnknown && iid != IID_IClassFactory) return E_NOINTERFACE;
        *out = static_cast<IClassFactory*>(this); AddRef(); return S_OK;
    }
    ULONG STDMETHODCALLTYPE AddRef() override { return ++refs_; }
    ULONG STDMETHODCALLTYPE Release() override { auto n = --refs_; if (!n) delete this; return n; }
    HRESULT STDMETHODCALLTYPE CreateInstance(IUnknown* outer, REFIID iid, void** out) override {
        if (!out) return E_POINTER; *out = nullptr;
        if (outer) return CLASS_E_NOAGGREGATION;
        try { auto* service = new TextService; auto hr = service->QueryInterface(iid, out); service->Release(); return hr; }
        catch (...) { return E_OUTOFMEMORY; }
    }
    HRESULT STDMETHODCALLTYPE LockServer(BOOL lock) override {
        if (lock) { ++server_locks; return S_OK; }
        auto n = server_locks.load();
        do { if (n <= 0) return E_UNEXPECTED; } while (!server_locks.compare_exchange_weak(n, n - 1));
        return S_OK;
    }
private:
    std::atomic<ULONG> refs_{1};
};
}
}

BOOL WINAPI DllMain(HINSTANCE instance, DWORD reason, LPVOID) {
    if (reason == DLL_PROCESS_ATTACH) {
        neptype::tsf::module = instance; DisableThreadLibraryCalls(instance);
    }
    return TRUE;
}
extern "C" HRESULT __stdcall DllGetClassObject(REFCLSID clsid, REFIID iid, void** out) {
    using namespace neptype::tsf;
    if (!out) return E_POINTER; *out = nullptr;
    if (clsid != service_id) return CLASS_E_CLASSNOTAVAILABLE;
    auto* factory = new(std::nothrow) Factory;
    if (!factory) return E_OUTOFMEMORY;
    const auto hr = factory->QueryInterface(iid, out); factory->Release(); return hr;
}
extern "C" HRESULT __stdcall DllCanUnloadNow() {
    return neptype::live_edit_sessions.load() == 0 && neptype::tsf::server_locks.load() == 0 ? S_OK : S_FALSE;
}
