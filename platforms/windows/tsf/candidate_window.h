#pragma once
#include "windows_support.h"
#include "candidate_help.h"
#include "candidate_rows.h"
#include "input_mode.h"
#include <gdiplus.h>
#include <algorithm>
#include <memory>
#include <mutex>
#include <string>
#include <vector>

namespace neptype::tsf {
// No activation, hooks, clipboard access or typed-text logging. The suggestion box
// and the shortcut panel are ownerdraw popups with no keyboard focus; the info
// button stays a real child BUTTON so Windows accessibility clients can read and
// press it. The box keeps its NepTypeCandidateBox class and title for tests/callers.
class CandidateWindow {
public:
    ~CandidateWindow() { hide(); }
    void hide() {
        hide_hint();
        if (panel_) { DestroyWindow(panel_); panel_ = nullptr; }
        if (window_) { DestroyWindow(window_); window_ = nullptr; }
        button_ = nullptr; button_original_ = nullptr;
        button_pressed_ = false; button_hover_ = false;
        notice_ = false; hint_visible_ = false;
    }
    void show(ITfContext* context, TfEditCookie cookie,
              const std::vector<std::u16string>& choices, std::size_t selected, int mode,
              bool stop = false) {
        if (choices.empty()) { hide(); return; }
        arrange(choices, selected);
        const std::wstring more = candidate_more_line(rows_, expanded_);
        RECT caret{};
        const auto placement = caret_rect(context, cookie, caret);
        if (placement == CaretResult::Clipped) { hide(); return; }
        if (placement == CaretResult::Unavailable) {
            // Chromium's TSF view can briefly report TF_E_NOLAYOUT while a key is
            // being composed. Keep the box at the last valid caret for this context
            // instead of making the suggestions flicker away.
            if (!have_caret_ || caret_context_ != context) { hide(); return; }
            caret = last_caret_;
        } else {
            last_caret_ = caret;
            caret_context_ = context;
            have_caret_ = true;
        }
        hide();
        if (!ensure_box_class()) return;
        mode_ = mode;
        stop_ = stop;
        box_dpi_ = dpi_for_window(GetForegroundWindow());
        const auto palette = make_palette();
        const auto monitor = MonitorFromRect(&caret, MONITOR_DEFAULTTONEAREST);
        MONITORINFO info{}; info.cbSize = sizeof(info); GetMonitorInfoW(monitor, &info);
        const int work_width = static_cast<int>(info.rcWork.right - info.rcWork.left);
        const int work_height = static_cast<int>(info.rcWork.bottom - info.rcWork.top);
        const std::wstring mode_text = mode_line(mode);
        const int max_width = std::max(px(120, box_dpi_), std::min(px(480, box_dpi_), work_width - px(12, box_dpi_)));
        BoxLayout layout = measure_box(box_dpi_, mode_text, choices, rows_, more, stop, max_width);
        const int width = std::max(1, layout.width);
        const int height = std::max(1, layout.height);
        const int x = std::max<int>(info.rcWork.left, std::min<int>(caret.left, info.rcWork.right - width));
        const int y = caret.bottom + px(3, box_dpi_) + height < info.rcWork.bottom
            ? caret.bottom + px(3, box_dpi_)
            : std::max<int>(info.rcWork.top, caret.top - height);
        window_ = CreateWindowExW(WS_EX_TOOLWINDOW | WS_EX_NOACTIVATE | WS_EX_TOPMOST,
            L"NepTypeCandidateBox", L"NepType keyboard choices", WS_POPUP,
            x, y, width, height, nullptr, nullptr, module, nullptr);
        if (!window_) return;
        SetWindowLongPtrW(window_, GWLP_USERDATA, reinterpret_cast<LONG_PTR>(this));
        style_popup(window_, palette, box_dpi_, width, height);
        const int button_side = px(kInfoButtonSide, box_dpi_);
        const int button_x = width - px(8, box_dpi_) - button_side;
        const int button_y = px(8, box_dpi_) + (layout.header_h - button_side) / 2;
        button_ = CreateWindowExW(0, L"BUTTON", L"Shortcut hints",
            WS_CHILD | WS_VISIBLE | BS_OWNERDRAW,
            button_x, button_y, button_side, button_side, window_,
            reinterpret_cast<HMENU>(static_cast<INT_PTR>(kInfoButtonId)), module, nullptr);
        if (button_) {
            button_original_ = reinterpret_cast<WNDPROC>(SetWindowLongPtrW(
                button_, GWLP_WNDPROC, reinterpret_cast<LONG_PTR>(&CandidateWindow::button_proc)));
            SetWindowLongPtrW(button_, GWLP_USERDATA, reinterpret_cast<LONG_PTR>(this));
        }
        ShowWindow(window_, SW_SHOWNOACTIVATE);
    }
    // A one-line note by the caret naming the new mode after Ctrl+Shift+Space. It hides
    // itself after 2 seconds, or with the next key. Its text is read by Narrator as a
    // live region (EVENT_OBJECT_LIVEREGIONCHANGED needs no focus).
    void show_mode(ITfContext* context, TfEditCookie cookie, int mode) {
        hide();
        RECT caret{};
        if (caret_rect(context, cookie, caret) != CaretResult::Ok) return;
        const std::wstring text = mode_notice(mode);
        const int width = 320, height = 26;
        const auto monitor = MonitorFromRect(&caret, MONITOR_DEFAULTTONEAREST);
        MONITORINFO info{}; info.cbSize = sizeof(info); GetMonitorInfoW(monitor, &info);
        const int x = std::max(info.rcWork.left, std::min(caret.left, info.rcWork.right - width));
        const int y = caret.bottom + height < info.rcWork.bottom ? caret.bottom + 3 : std::max(info.rcWork.top, caret.top - height);
        window_ = CreateWindowExW(WS_EX_TOOLWINDOW | WS_EX_NOACTIVATE | WS_EX_TOPMOST,
            L"STATIC", text.c_str(), WS_POPUP | WS_BORDER | SS_LEFT | SS_NOPREFIX | SS_CENTERIMAGE,
            x, y, width, height, nullptr, nullptr, module, nullptr);
        if (!window_) return;
        SendMessageW(window_, WM_SETFONT, reinterpret_cast<WPARAM>(GetStockObject(DEFAULT_GUI_FONT)), FALSE);
        ShowWindow(window_, SW_SHOWNOACTIVATE);
        NotifyWinEvent(EVENT_OBJECT_LIVEREGIONCHANGED, window_, OBJID_CLIENT, CHILDID_SELF);
        // Only hides; hide() still owns destroying it, so the handle is never reused.
        SetTimer(window_, 1, 2000, hide_note);
        notice_ = true;
    }
    bool showing_mode() const { return window_ && notice_; }
    // Drop the fallback caret when focus leaves this context.
    void forget_caret() { have_caret_ = false; caret_context_ = nullptr; }
    // Lays out the rows for these choices without drawing them, so Ctrl+N picks what the
    // window is about to show when a key comes before it.
    void arrange(const std::vector<std::u16string>& choices, std::size_t selected) {
        // A new word starts collapsed; PgDn expands it for that word.
        if (choices != shown_) { shown_ = choices; expanded_ = false; }
        selected_index_ = choices.empty() || selected >= choices.size() ? 0 : selected;
        rows_ = candidate_rows(choices.size(), selected, expanded_);
    }
    // PgDn shows up to 9 rows for the current word; PgUp goes back to 4.
    void expand(bool expanded) { expanded_ = expanded; }
    // The suggestion Ctrl+N (0-based) picks in what is on screen, or `total` for an empty row.
    std::size_t choice_for_row(std::size_t total, std::size_t n) const { return candidate_for_row(rows_, total, n); }
private:
    static constexpr UINT_PTR kInfoButtonId = 1001;
    static constexpr UINT_PTR kHintTimerId = 1;
    static constexpr int kHintTimeoutMs = 8000;
    static constexpr int kInfoButtonSide = 28;

    enum class CaretResult { Ok, Clipped, Unavailable };
    static void CALLBACK hide_note(HWND note, UINT, UINT_PTR id, DWORD) { KillTimer(note, id); ShowWindow(note, SW_HIDE); }
    static CaretResult caret_rect(ITfContext* context, TfEditCookie cookie, RECT& caret) {
        ComPtr<ITfContextView> view;
        TF_SELECTION selection{}; ULONG count = 0; BOOL clipped = FALSE;
        if (FAILED(context->GetActiveView(view.put())) || !view) return CaretResult::Unavailable;
        const auto selected = context->GetSelection(cookie, TF_DEFAULT_SELECTION, 1, &selection, &count);
        if (FAILED(selected) || !selection.range || count == 0) {
            if (selection.range) selection.range->Release();
            return CaretResult::Unavailable;
        }
        const auto hr = view->GetTextExt(cookie, selection.range, &caret, &clipped);
        selection.range->Release();
        if (FAILED(hr)) return CaretResult::Unavailable;
        return clipped ? CaretResult::Clipped : CaretResult::Ok;
    }

    struct Palette {
        COLORREF surface, border, divider, text, secondary, accent, accent_text;
        COLORREF key_bg, key_border, chip_hover, chip_hover_icon, chip_press, chip_press_icon;
        COLORREF icon, icon_active;
        bool high_contrast = false;
    };
    struct FontSet {
        HFONT mode = nullptr, word = nullptr, word_bold = nullptr;
        HFONT word_dev = nullptr, word_dev_bold = nullptr;
        HFONT footer = nullptr, panel_title = nullptr, panel_mode = nullptr;
        HFONT keycap = nullptr, hint = nullptr, symbol = nullptr;
        explicit FontSet(UINT dpi) {
            mode = make_font(ui_family(), 12, FW_SEMIBOLD, dpi);
            word = make_font(ui_family(), 15, FW_MEDIUM, dpi);
            word_bold = make_font(ui_family(), 15, FW_SEMIBOLD, dpi);
            word_dev = make_font(dev_family(), 15, FW_NORMAL, dpi);
            word_dev_bold = make_font(dev_family(), 15, FW_SEMIBOLD, dpi);
            footer = make_font(ui_family(), 12, FW_MEDIUM, dpi);
            panel_title = make_font(ui_family(), 13, FW_SEMIBOLD, dpi);
            panel_mode = make_font(ui_family(), 12, FW_MEDIUM, dpi);
            keycap = make_font(ui_family(), 11, FW_SEMIBOLD, dpi);
            hint = make_font(ui_family(), 12, FW_NORMAL, dpi);
            symbol = make_font(symbol_family(), 12, FW_SEMIBOLD, dpi);
        }
        ~FontSet() {
            for (HFONT font : {mode, word, word_bold, word_dev, word_dev_bold, footer,
                               panel_title, panel_mode, keycap, hint, symbol}) {
                if (font) DeleteObject(font);
            }
        }
        FontSet(const FontSet&) = delete;
        FontSet& operator=(const FontSet&) = delete;
    };
    struct BoxLayout {
        int width = 0, height = 0;
        int pad_x = 0, pad_top = 0, pad_bottom = 0;
        int header_h = 0, header_gap = 0;
        int row_h = 0, row_gap = 0, row_pad_x = 0, row_radius = 0;
        int footer_gap = 0, footer_rule = 0, footer_pad = 0, footer_line = 0;
        bool has_footer = false;
    };
    struct HintLayout {
        int width = 0, height = 0;
        int pad_x = 0, pad_y = 0;
        int header_h = 0, header_gap = 0;
        int row_h = 0, row_gap = 0, col_gap = 0;
        int key_h = 0, key_pad_x = 0, key_gap = 0, key_radius = 0;
        int key_column = 0, content_width = 0;
    };

    static int px(int logical, UINT dpi) { return MulDiv(logical, static_cast<int>(dpi), 96); }
    static float unit(UINT dpi) { return static_cast<float>(dpi) / 96.0f; }
    static ULONG_PTR gdiplus() {
        static ULONG_PTR token = [] {
            Gdiplus::GdiplusStartupInput input;
            ULONG_PTR value = 0;
            Gdiplus::GdiplusStartup(&value, &input, nullptr);
            return value;
        }();
        return token;
    }
    static Gdiplus::Color plus(COLORREF color, BYTE alpha = 255) {
        return Gdiplus::Color(alpha, GetRValue(color), GetGValue(color), GetBValue(color));
    }
    static void add_round_rect(Gdiplus::GraphicsPath& path, float x, float y, float w, float h, float r) {
        if (w <= 0 || h <= 0) return;
        if (r <= 0) { path.AddRectangle(Gdiplus::RectF(x, y, w, h)); return; }
        const float d = std::min({r * 2, w, h});
        path.AddArc(x, y, d, d, 180, 90);
        path.AddArc(x + w - d, y, d, d, 270, 90);
        path.AddArc(x + w - d, y + h - d, d, d, 0, 90);
        path.AddArc(x, y + h - d, d, d, 90, 90);
        path.CloseFigure();
    }
    static int CALLBACK font_enum(const LOGFONTW*, const TEXTMETRICW*, DWORD, LPARAM value) {
        *reinterpret_cast<bool*>(value) = true;
        return 0;
    }
    static bool has_font(const wchar_t* face) {
        HDC dc = GetDC(nullptr);
        if (!dc) return false;
        LOGFONTW lf{}; lf.lfCharSet = DEFAULT_CHARSET;
        wcsncpy_s(lf.lfFaceName, face, _TRUNCATE);
        bool found = false;
        EnumFontFamiliesExW(dc, &lf, &CandidateWindow::font_enum, reinterpret_cast<LPARAM>(&found), 0);
        ReleaseDC(nullptr, dc);
        return found;
    }
    static const std::wstring& ui_family() {
        static const std::wstring family = has_font(L"Segoe UI Variable Text") ? L"Segoe UI Variable Text" : L"Segoe UI";
        return family;
    }
    static const std::wstring& dev_family() {
        static const std::wstring family = has_font(L"Nirmala UI") ? L"Nirmala UI" : ui_family();
        return family;
    }
    static const std::wstring& symbol_family() {
        static const std::wstring family = has_font(L"Segoe UI Symbol") ? L"Segoe UI Symbol" : ui_family();
        return family;
    }
    static HFONT make_font(const std::wstring& family, int logical_px, int weight, UINT dpi) {
        LOGFONTW lf{};
        lf.lfHeight = -std::max(1, px(logical_px, dpi));
        lf.lfWeight = weight;
        lf.lfCharSet = DEFAULT_CHARSET;
        lf.lfOutPrecision = OUT_DEFAULT_PRECIS;
        lf.lfClipPrecision = CLIP_DEFAULT_PRECIS;
        lf.lfQuality = CLEARTYPE_QUALITY;
        lf.lfPitchAndFamily = DEFAULT_PITCH | FF_DONTCARE;
        wcsncpy_s(lf.lfFaceName, family.c_str(), _TRUNCATE);
        return CreateFontIndirectW(&lf);
    }
    static int text_width(HDC dc, HFONT font, const std::wstring& text) {
        if (!dc || !font || text.empty()) return 0;
        const HGDIOBJ old = SelectObject(dc, font);
        SIZE size{};
        GetTextExtentPoint32W(dc, text.c_str(), static_cast<int>(text.size()), &size);
        SelectObject(dc, old);
        return size.cx;
    }
    static int line_height(HDC dc, HFONT font) {
        if (!dc || !font) return 0;
        const HGDIOBJ old = SelectObject(dc, font);
        TEXTMETRICW tm{};
        GetTextMetricsW(dc, &tm);
        SelectObject(dc, old);
        return tm.tmHeight + tm.tmExternalLeading;
    }
    static std::wstring wide(const std::u16string& value) {
        std::wstring out;
        out.reserve(value.size());
        for (const char16_t ch : value) out.push_back(static_cast<wchar_t>(ch));
        return out;
    }
    static bool uses_devanagari(const std::wstring& text) {
        for (const wchar_t ch : text) if (ch >= 0x0900 && ch <= 0x097F) return true;
        return false;
    }
    static bool is_arrow(const std::wstring& key) { return key == L"↑" || key == L"↓"; }
    static HFONT word_font(const FontSet& fonts, const std::wstring& text, bool selected) {
        if (uses_devanagari(text)) return selected ? fonts.word_dev_bold : fonts.word_dev;
        return selected ? fonts.word_bold : fonts.word;
    }

    static UINT dpi_for_window(HWND hwnd) {
        using Fn = UINT(WINAPI*)(HWND);
        static const Fn get = [] {
            HMODULE user = GetModuleHandleW(L"user32.dll");
            return user ? reinterpret_cast<Fn>(GetProcAddress(user, "GetDpiForWindow")) : nullptr;
        }();
        UINT dpi = get && hwnd ? get(hwnd) : 0;
        if (!dpi) {
            HDC dc = GetDC(nullptr);
            dpi = dc ? static_cast<UINT>(GetDeviceCaps(dc, LOGPIXELSX)) : 96;
            if (dc) ReleaseDC(nullptr, dc);
        }
        return dpi ? dpi : 96;
    }
    static Palette make_palette() {
        Palette p{};
        HIGHCONTRASTW hc{}; hc.cbSize = sizeof(hc);
        const bool high = SystemParametersInfoW(SPI_GETHIGHCONTRAST, sizeof(hc), &hc, 0) && (hc.dwFlags & HCF_HIGHCONTRASTON);
        if (high) {
            p.high_contrast = true;
            p.surface = GetSysColor(COLOR_WINDOW);
            p.border = GetSysColor(COLOR_WINDOWTEXT);
            p.divider = GetSysColor(COLOR_WINDOWTEXT);
            p.text = GetSysColor(COLOR_WINDOWTEXT);
            p.secondary = GetSysColor(COLOR_WINDOWTEXT);
            p.accent = GetSysColor(COLOR_HIGHLIGHT);
            p.accent_text = GetSysColor(COLOR_HIGHLIGHTTEXT);
            p.key_bg = GetSysColor(COLOR_WINDOW);
            p.key_border = GetSysColor(COLOR_WINDOWTEXT);
            p.chip_hover = GetSysColor(COLOR_HIGHLIGHT);
            p.chip_hover_icon = GetSysColor(COLOR_HIGHLIGHTTEXT);
            p.chip_press = GetSysColor(COLOR_WINDOWTEXT);
            p.chip_press_icon = GetSysColor(COLOR_WINDOW);
            p.icon = GetSysColor(COLOR_WINDOWTEXT);
            p.icon_active = GetSysColor(COLOR_WINDOWTEXT);
            return p;
        }
        DWORD light = 1, size = sizeof(light);
        const bool dark = RegGetValueW(HKEY_CURRENT_USER,
            L"Software\\Microsoft\\Windows\\CurrentVersion\\Themes\\Personalize", L"AppsUseLightTheme",
            RRF_RT_REG_DWORD, nullptr, &light, &size) == ERROR_SUCCESS && light == 0;
        if (dark) {
            p.surface = RGB(43, 43, 43);
            p.border = RGB(75, 75, 75);
            p.divider = RGB(64, 64, 64);
            p.text = RGB(255, 255, 255);
            p.secondary = RGB(195, 197, 200);
            p.accent = RGB(40, 153, 245);
            p.accent_text = RGB(255, 255, 255);
            p.key_bg = RGB(55, 55, 55);
            p.key_border = RGB(92, 92, 92);
            p.chip_hover = RGB(63, 63, 63);
            p.chip_hover_icon = RGB(255, 255, 255);
            p.chip_press = RGB(77, 77, 77);
            p.chip_press_icon = RGB(255, 255, 255);
            p.icon = RGB(195, 197, 200);
            p.icon_active = RGB(255, 255, 255);
        } else {
            p.surface = RGB(249, 249, 249);
            p.border = RGB(219, 220, 222);
            p.divider = RGB(232, 233, 234);
            p.text = RGB(26, 26, 26);
            p.secondary = RGB(95, 99, 104);
            p.accent = RGB(0, 103, 192);
            p.accent_text = RGB(255, 255, 255);
            p.key_bg = RGB(255, 255, 255);
            p.key_border = RGB(212, 213, 216);
            p.chip_hover = RGB(234, 234, 236);
            p.chip_hover_icon = RGB(26, 26, 26);
            p.chip_press = RGB(221, 222, 224);
            p.chip_press_icon = RGB(26, 26, 26);
            p.icon = RGB(93, 97, 104);
            p.icon_active = RGB(26, 26, 26);
        }
        return p;
    }

    static ATOM ensure_box_class() {
        static std::once_flag once;
        static ATOM atom = 0;
        std::call_once(once, [] {
            WNDCLASSEXW wc{};
            wc.cbSize = sizeof(wc);
            wc.style = CS_DROPSHADOW | CS_HREDRAW | CS_VREDRAW;
            wc.lpfnWndProc = &CandidateWindow::candidate_proc;
            wc.hInstance = module;
            wc.hCursor = LoadCursorW(nullptr, IDC_ARROW);
            wc.lpszClassName = L"NepTypeCandidateBox";
            atom = RegisterClassExW(&wc);
        });
        return atom;
    }
    static ATOM ensure_panel_class() {
        static std::once_flag once;
        static ATOM atom = 0;
        std::call_once(once, [] {
            WNDCLASSEXW wc{};
            wc.cbSize = sizeof(wc);
            wc.style = CS_DROPSHADOW | CS_HREDRAW | CS_VREDRAW;
            wc.lpfnWndProc = &CandidateWindow::panel_proc;
            wc.hInstance = module;
            wc.hCursor = LoadCursorW(nullptr, IDC_ARROW);
            wc.lpszClassName = L"NepTypeShortcutPanel";
            atom = RegisterClassExW(&wc);
        });
        return atom;
    }
    static void style_popup(HWND hwnd, const Palette& palette, UINT dpi, int width, int height) {
        using DwmSet = HRESULT(WINAPI*)(HWND, DWORD, LPCVOID, DWORD);
        static const DwmSet set_attribute = [] {
            HMODULE dwm = LoadLibraryW(L"dwmapi.dll");
            return dwm ? reinterpret_cast<DwmSet>(GetProcAddress(dwm, "DwmSetWindowAttribute")) : nullptr;
        }();
        bool rounded = false;
        if (set_attribute) {
            const int preference = 2; // DWMWCP_ROUND
            if (SUCCEEDED(set_attribute(hwnd, 33 /* DWMWA_WINDOW_CORNER_PREFERENCE */, &preference, sizeof(preference))))
                rounded = true;
            const BOOL dark_mode = (GetRValue(palette.surface) + GetGValue(palette.surface) + GetBValue(palette.surface)) / 3 < 128 ? TRUE : FALSE;
            set_attribute(hwnd, 20 /* DWMWA_USE_IMMERSIVE_DARK_MODE */, &dark_mode, sizeof(dark_mode));
        }
        if (!rounded) {
            const int radius = std::max(2, px(8, dpi));
            HRGN region = CreateRoundRectRgn(0, 0, width + 1, height + 1, radius * 2, radius * 2);
            if (region) SetWindowRgn(hwnd, region, TRUE);
        }
    }

    static BoxLayout compute_box_layout(HDC dc, const FontSet& fonts, UINT dpi,
        const std::wstring& mode, const std::vector<std::u16string>& choices,
        const CandidateRows& rows, const std::wstring& more, bool stop, int max_width) {
        BoxLayout out{};
        out.pad_x = px(8, dpi);
        out.pad_top = px(8, dpi);
        out.pad_bottom = px(7, dpi);
        out.header_h = std::max(px(28, dpi), line_height(dc, fonts.mode) + px(8, dpi));
        out.header_gap = px(3, dpi);
        const int word_line = std::max({line_height(dc, fonts.word), line_height(dc, fonts.word_bold),
            line_height(dc, fonts.word_dev), line_height(dc, fonts.word_dev_bold)});
        out.row_h = std::max(px(32, dpi), word_line + px(10, dpi));
        out.row_gap = px(2, dpi);
        out.row_pad_x = px(10, dpi);
        out.row_radius = px(6, dpi);
        out.has_footer = !more.empty();
        out.footer_gap = px(5, dpi);
        out.footer_rule = std::max(1, px(1, dpi));
        out.footer_pad = px(4, dpi);
        out.footer_line = std::max(px(20, dpi), line_height(dc, fonts.footer));

        int row_width = 0;
        for (std::size_t row = 0; row < rows.count; ++row) {
            const auto text = wide(choices[rows.first + row]);
            const int normal = text_width(dc, word_font(fonts, text, false), text);
            const int bold = text_width(dc, word_font(fonts, text, true), text);
            row_width = std::max(row_width, std::max(normal, bold));
        }
        const int header_width = out.pad_x + px(4, dpi) + text_width(dc, fonts.mode, mode) +
            px(6, dpi) + px(kInfoButtonSide, dpi) + out.pad_x;
        int footer_width = 0;
        if (!more.empty()) {
            std::wstring rest = more;
            int chevron = 0;
            if (rest.rfind(L"⌄ ", 0) == 0) {
                rest = rest.substr(2);
                chevron = text_width(dc, fonts.symbol, L"⌄") + px(5, dpi);
            }
            footer_width = out.pad_x + px(8, dpi) + chevron + text_width(dc, fonts.footer, rest) + px(8, dpi) + out.pad_x;
        }
        const int desired = std::max({px(stop ? 164 : 212, dpi), header_width,
            out.pad_x + out.row_pad_x + row_width + out.row_pad_x + out.pad_x, footer_width});
        out.width = max_width > 0 ? std::min(desired, max_width) : desired;
        out.height = out.pad_top + out.header_h + out.header_gap + out.pad_bottom
            + static_cast<int>(rows.count) * out.row_h + (rows.count > 1 ? static_cast<int>(rows.count - 1) * out.row_gap : 0);
        if (out.has_footer) out.height += out.footer_gap + out.footer_rule + out.footer_pad + out.footer_line;
        out.height = std::max(out.height, 1);
        return out;
    }
    static BoxLayout measure_box(UINT dpi, const std::wstring& mode,
        const std::vector<std::u16string>& choices, const CandidateRows& rows,
        const std::wstring& more, bool stop, int max_width) {
        HDC dc = GetDC(nullptr);
        FontSet fonts(dpi);
        BoxLayout layout = compute_box_layout(dc, fonts, dpi, mode, choices, rows, more, stop, max_width);
        if (dc) ReleaseDC(nullptr, dc);
        return layout;
    }

    static HintLayout compute_hint_layout(HDC dc, const FontSet& fonts, UINT dpi,
        const std::wstring& mode, const std::vector<ShortcutHint>& rows, int max_width) {
        HintLayout out{};
        out.pad_x = px(14, dpi);
        out.pad_y = px(12, dpi);
        out.header_h = std::max(px(18, dpi),
            std::max(line_height(dc, fonts.panel_title), line_height(dc, fonts.panel_mode)));
        out.header_gap = px(8, dpi);
        out.key_h = std::max(px(20, dpi), line_height(dc, fonts.keycap) + px(4, dpi));
        out.key_pad_x = px(7, dpi);
        out.key_gap = px(4, dpi);
        out.key_radius = px(5, dpi);
        out.row_gap = px(4, dpi);
        out.row_h = std::max(px(24, dpi), std::max(out.key_h + px(4, dpi), line_height(dc, fonts.hint) + px(4, dpi)));
        out.col_gap = px(14, dpi);
        int body_width = 0;
        for (const auto& row : rows) body_width = std::max(body_width, text_width(dc, fonts.hint, row.text));
        out.key_column = 0;
        for (const auto& row : rows) {
            int width = 0;
            for (std::size_t i = 0; i < row.keys.size(); ++i) {
                if (i) width += out.key_gap;
                const bool arrow = is_arrow(row.keys[i]);
                width += text_width(dc, arrow ? fonts.symbol : fonts.keycap, row.keys[i]) +
                    (arrow ? px(6, dpi) : out.key_pad_x) * 2;
            }
            out.key_column = std::max(out.key_column, width);
        }
        const int header_width = text_width(dc, fonts.panel_title, kShortcutPanelTitle) +
            px(22, dpi) + text_width(dc, fonts.panel_mode, mode);
        out.content_width = std::max(out.key_column + out.col_gap + body_width, header_width);
        const int desired = std::max(px(240, dpi), out.content_width + 2 * out.pad_x);
        out.width = max_width > 0 ? std::min(desired, max_width) : desired;
        out.height = 2 * out.pad_y + out.header_h + out.header_gap +
            static_cast<int>(rows.size()) * out.row_h +
            (rows.size() > 1 ? static_cast<int>(rows.size() - 1) * out.row_gap : 0);
        out.height = std::max(out.height, 1);
        return out;
    }
    static HintLayout measure_hint(UINT dpi, const std::wstring& mode,
        const std::vector<ShortcutHint>& rows, int max_width) {
        HDC dc = GetDC(nullptr);
        FontSet fonts(dpi);
        HintLayout layout = compute_hint_layout(dc, fonts, dpi, mode, rows, max_width);
        if (dc) ReleaseDC(nullptr, dc);
        return layout;
    }

    void show_hint() {
        if (!window_) return;
        const auto rows = shortcut_hints(stop_);
        const std::wstring mode = mode_name(mode_);
        hint_dpi_ = dpi_for_window(window_);
        RECT box{}; GetWindowRect(window_, &box);
        const auto monitor_info = [&] {
            MONITORINFO info{}; info.cbSize = sizeof(info);
            GetMonitorInfoW(MonitorFromWindow(window_, MONITOR_DEFAULTTONEAREST), &info);
            return info;
        }();
        const int work_width = static_cast<int>(monitor_info.rcWork.right - monitor_info.rcWork.left);
        const int max_width = std::max(px(120, hint_dpi_), work_width - px(12, hint_dpi_));
        const HintLayout layout = measure_hint(hint_dpi_, mode, rows, max_width);
        const int width = layout.width;
        const int height = layout.height;
        int x = static_cast<int>(box.right) + px(8, hint_dpi_);
        if (x + width > static_cast<int>(monitor_info.rcWork.right) - px(6, hint_dpi_))
            x = static_cast<int>(box.left) - width - px(8, hint_dpi_);
        x = std::max<int>(static_cast<int>(monitor_info.rcWork.left) + px(6, hint_dpi_),
            std::min<int>(x, static_cast<int>(monitor_info.rcWork.right) - width - px(6, hint_dpi_)));
        int y = static_cast<int>(box.top);
        y = std::max<int>(static_cast<int>(monitor_info.rcWork.top) + px(6, hint_dpi_),
            std::min<int>(y, static_cast<int>(monitor_info.rcWork.bottom) - height - px(6, hint_dpi_)));
        const auto palette = make_palette();
        if (!panel_) {
            if (!ensure_panel_class()) return;
            panel_ = CreateWindowExW(WS_EX_TOOLWINDOW | WS_EX_NOACTIVATE | WS_EX_TOPMOST,
                L"NepTypeShortcutPanel", kShortcutPanelTitle, WS_POPUP,
                x, y, width, height, window_, nullptr, module, nullptr);
            if (!panel_) return;
            SetWindowLongPtrW(panel_, GWLP_USERDATA, reinterpret_cast<LONG_PTR>(this));
            style_popup(panel_, palette, hint_dpi_, width, height);
        }
        SetWindowPos(panel_, HWND_TOPMOST, x, y, width, height, SWP_NOACTIVATE | SWP_SHOWWINDOW);
        SetTimer(panel_, kHintTimerId, kHintTimeoutMs, nullptr);
        hint_visible_ = true;
        InvalidateRect(panel_, nullptr, TRUE);
        UpdateWindow(panel_);
    }
    void hide_hint() {
        if (panel_) {
            KillTimer(panel_, kHintTimerId);
            if (IsWindowVisible(panel_)) ShowWindow(panel_, SW_HIDE);
        }
        hint_visible_ = false;
    }
    void toggle_hint() {
        if (hint_visible_ && panel_ && IsWindowVisible(panel_)) hide_hint();
        else show_hint();
    }
    static bool cursor_in_window(HWND hwnd) {
        POINT point{};
        if (!GetCursorPos(&point)) return false;
        ScreenToClient(hwnd, &point);
        RECT client{}; GetClientRect(hwnd, &client);
        return PtInRect(&client, point) != FALSE;
    }

    static HDC create_buffer(HDC dc, int width, int height, HBITMAP& bitmap, HGDIOBJ& old) {
        HDC mem = CreateCompatibleDC(dc);
        if (!mem) return nullptr;
        BITMAPINFO info{};
        info.bmiHeader.biSize = sizeof(info.bmiHeader);
        info.bmiHeader.biWidth = width;
        info.bmiHeader.biHeight = -height;
        info.bmiHeader.biPlanes = 1;
        info.bmiHeader.biBitCount = 32;
        info.bmiHeader.biCompression = BI_RGB;
        void* bits = nullptr;
        bitmap = CreateDIBSection(dc, &info, DIB_RGB_COLORS, &bits, nullptr, 0);
        if (!bitmap) { DeleteDC(mem); return nullptr; }
        old = SelectObject(mem, bitmap);
        return mem;
    }
    static void destroy_buffer(HDC dc, HDC mem, HBITMAP bitmap, HGDIOBJ old, int width, int height) {
        if (mem) {
            if (old) SelectObject(mem, old);
            if (bitmap) DeleteObject(bitmap);
            DeleteDC(mem);
        }
        (void)dc; (void)width; (void)height;
    }
    static void draw_text(HDC dc, HFONT font, COLORREF color, RECT rect, const std::wstring& text, UINT format) {
        if (!font || text.empty()) return;
        const HGDIOBJ old = SelectObject(dc, font);
        SetBkMode(dc, TRANSPARENT);
        SetTextColor(dc, color);
        DrawTextW(dc, text.c_str(), static_cast<int>(text.size()), &rect, format | DT_NOPREFIX);
        SelectObject(dc, old);
    }

    static void draw_panel_surface(Gdiplus::Graphics& g, int width, int height, const Palette& p, UINT dpi) {
        const float thin = std::max(1.0f, unit(dpi));
        Gdiplus::GraphicsPath path;
        add_round_rect(path, thin * 0.5f, thin * 0.5f, width - thin, height - thin, static_cast<float>(px(8, dpi)));
        Gdiplus::Pen border(plus(p.border), thin);
        g.DrawPath(&border, &path);
    }

    static void draw_surface_fill(HDC mem, int width, int height, COLORREF color) {
        HBRUSH brush = CreateSolidBrush(color);
        RECT rect{0, 0, width, height};
        FillRect(mem, &rect, brush);
        DeleteObject(brush);
    }

    void draw_info_button(const DRAWITEMSTRUCT& dis) {
        const auto palette = make_palette();
        const UINT dpi = dpi_for_window(dis.hwndItem ? GetParent(dis.hwndItem) : nullptr);
        HDC dc = dis.hDC;
        const RECT rc = dis.rcItem;
        HBRUSH bg = CreateSolidBrush(palette.surface);
        FillRect(dc, &rc, bg);
        DeleteObject(bg);
        const bool active = button_hover_ || button_pressed_;
        gdiplus();
        const float side = static_cast<float>(std::max<LONG>(1, rc.right - rc.left));
        const float left = static_cast<float>(rc.left);
        const float top = static_cast<float>(rc.top);
        const float scale = unit(dpi);
        const float cx = left + side * 0.5f;
        const float cy = top + side * 0.5f;
        {
            Gdiplus::Graphics g(dc);
            g.SetSmoothingMode(Gdiplus::SmoothingModeAntiAlias);
            g.SetPixelOffsetMode(Gdiplus::PixelOffsetModeHalf);
            if (active) {
                const COLORREF fill = button_pressed_ ? palette.chip_press : palette.chip_hover;
                Gdiplus::SolidBrush brush(plus(fill));
                g.FillEllipse(&brush, left, top, side - 1.0f, side - 1.0f);
            }
            const COLORREF glyph = button_pressed_ ? palette.chip_press_icon
                : (button_hover_ ? palette.chip_hover_icon : palette.icon);
            Gdiplus::Pen ring(plus(glyph), 1.35f * scale);
            const float radius = 6.3f * scale;
            g.DrawEllipse(&ring, cx - radius, cy - radius, radius * 2, radius * 2);
            Gdiplus::SolidBrush dot(plus(glyph));
            const float dot_r = 1.05f * scale;
            g.FillEllipse(&dot, cx - dot_r, cy - 3.1f * scale - dot_r, dot_r * 2, dot_r * 2);
            Gdiplus::Pen stem(plus(glyph), 1.55f * scale);
            stem.SetStartCap(Gdiplus::LineCapRound);
            stem.SetEndCap(Gdiplus::LineCapRound);
            g.DrawLine(&stem, cx, cy - 0.85f * scale, cx, cy + 4.15f * scale);
        }
        if (dis.itemState & ODS_SELECTED) { /* ownerdraw hover/press already painted */ }
    }

    void paint_box(HWND hwnd) {
        PAINTSTRUCT ps{};
        HDC dc = BeginPaint(hwnd, &ps);
        RECT client{}; GetClientRect(hwnd, &client);
        const int width = client.right - client.left;
        const int height = client.bottom - client.top;
        if (!dc || width <= 0 || height <= 0) { if (dc) EndPaint(hwnd, &ps); return; }
        const UINT dpi = box_dpi_ ? box_dpi_ : dpi_for_window(hwnd);
        const auto palette = make_palette();
        const auto more = candidate_more_line(rows_, expanded_);
        const std::wstring mode = mode_line(mode_);
        FontSet fonts(dpi);
        HBITMAP bitmap = nullptr; HGDIOBJ old = nullptr;
        HDC mem = create_buffer(dc, width, height, bitmap, old);
        if (!mem) { EndPaint(hwnd, &ps); return; }
        draw_surface_fill(mem, width, height, palette.surface);
        const BoxLayout layout = compute_box_layout(mem, fonts, dpi, mode, shown_, rows_, more, stop_, width);
        const float thin = std::max(1.0f, unit(dpi));
        const int rows_top = layout.pad_top + layout.header_h + layout.header_gap;
        gdiplus();
        {
            Gdiplus::Graphics g(mem);
            g.SetSmoothingMode(Gdiplus::SmoothingModeAntiAlias);
            g.SetPixelOffsetMode(Gdiplus::PixelOffsetModeHalf);
            Gdiplus::GraphicsPath border_path;
            add_round_rect(border_path, thin * 0.5f, thin * 0.5f, width - thin, height - thin, static_cast<float>(px(8, dpi)));
            Gdiplus::Pen border(plus(palette.border), thin);
            g.DrawPath(&border, &border_path);
            for (std::size_t row = 0; row < rows_.count; ++row) {
                const std::size_t index = rows_.first + row;
                const int y = rows_top + static_cast<int>(row) * (layout.row_h + layout.row_gap);
                const bool is_selected = index == selected_index_;
                if (is_selected) {
                    Gdiplus::GraphicsPath pill;
                    add_round_rect(pill, static_cast<float>(layout.pad_x), static_cast<float>(y),
                        static_cast<float>(width - 2 * layout.pad_x), static_cast<float>(layout.row_h),
                        static_cast<float>(layout.row_radius));
                    Gdiplus::SolidBrush fill(plus(palette.accent));
                    g.FillPath(&fill, &pill);
                    if (palette.high_contrast) {
                        Gdiplus::Pen outline(plus(palette.text), thin);
                        g.DrawPath(&outline, &pill);
                    }
                }
            }
            if (layout.has_footer) {
                const int after_rows = rows_top + static_cast<int>(rows_.count) * layout.row_h +
                    (rows_.count > 1 ? static_cast<int>(rows_.count - 1) * layout.row_gap : 0);
                const float y = static_cast<float>(after_rows + layout.footer_gap) + thin * 0.5f;
                Gdiplus::Pen rule(plus(palette.divider), thin);
                g.DrawLine(&rule, static_cast<float>(layout.pad_x), y, static_cast<float>(width - layout.pad_x), y);
            }
        }
        const int mode_x = layout.pad_x + px(4, dpi);
        const int mode_top = layout.pad_top;
        RECT mode_rect{mode_x, mode_top, width - px(8, dpi) - px(kInfoButtonSide, dpi) - px(6, dpi), mode_top + layout.header_h};
        draw_text(mem, fonts.mode, palette.secondary, mode_rect, mode, DT_LEFT | DT_VCENTER | DT_SINGLELINE | DT_END_ELLIPSIS);
        for (std::size_t row = 0; row < rows_.count; ++row) {
            const std::size_t index = rows_.first + row;
            const std::wstring text = wide(shown_[index]);
            const bool selected = index == selected_index_;
            const int y = rows_top + static_cast<int>(row) * (layout.row_h + layout.row_gap);
            RECT row_rect{layout.pad_x + layout.row_pad_x, y,
                width - layout.pad_x - layout.row_pad_x, y + layout.row_h};
            draw_text(mem, word_font(fonts, text, selected),
                selected ? palette.accent_text : palette.text, row_rect, text,
                DT_LEFT | DT_VCENTER | DT_SINGLELINE | DT_END_ELLIPSIS);
        }
        if (layout.has_footer) {
            const int after_rows = rows_top + static_cast<int>(rows_.count) * layout.row_h +
                (rows_.count > 1 ? static_cast<int>(rows_.count - 1) * layout.row_gap : 0);
            const int footer_top = after_rows + layout.footer_gap + layout.footer_rule + layout.footer_pad;
            const int x0 = layout.pad_x + px(8, dpi);
            std::wstring rest = more;
            int x = x0;
            if (rest.rfind(L"⌄ ", 0) == 0) {
                rest = rest.substr(2);
                RECT chev_rect{x0, footer_top, x0 + text_width(mem, fonts.symbol, L"⌄") + px(5, dpi), footer_top + layout.footer_line};
                draw_text(mem, fonts.symbol, palette.secondary, chev_rect, L"⌄", DT_LEFT | DT_VCENTER | DT_SINGLELINE);
                x = x0 + text_width(mem, fonts.symbol, L"⌄") + px(5, dpi);
            }
            RECT footer_rect{x, footer_top, width - layout.pad_x - px(8, dpi), footer_top + layout.footer_line};
            draw_text(mem, fonts.footer, palette.secondary, footer_rect, rest, DT_LEFT | DT_VCENTER | DT_SINGLELINE | DT_END_ELLIPSIS);
        }
        BitBlt(dc, 0, 0, width, height, mem, 0, 0, SRCCOPY);
        destroy_buffer(dc, mem, bitmap, old, width, height);
        EndPaint(hwnd, &ps);
    }

    void paint_hint(HWND hwnd) {
        PAINTSTRUCT ps{};
        HDC dc = BeginPaint(hwnd, &ps);
        RECT client{}; GetClientRect(hwnd, &client);
        const int width = client.right - client.left;
        const int height = client.bottom - client.top;
        if (!dc || width <= 0 || height <= 0) { if (dc) EndPaint(hwnd, &ps); return; }
        const UINT dpi = hint_dpi_ ? hint_dpi_ : dpi_for_window(hwnd);
        const auto palette = make_palette();
        const auto rows = shortcut_hints(stop_);
        const std::wstring mode = mode_name(mode_);
        FontSet fonts(dpi);
        HBITMAP bitmap = nullptr; HGDIOBJ old = nullptr;
        HDC mem = create_buffer(dc, width, height, bitmap, old);
        if (!mem) { EndPaint(hwnd, &ps); return; }
        draw_surface_fill(mem, width, height, palette.surface);
        const HintLayout layout = compute_hint_layout(mem, fonts, dpi, mode, rows, width);
        const float thin = std::max(1.0f, unit(dpi));
        gdiplus();
        {
            Gdiplus::Graphics g(mem);
            g.SetSmoothingMode(Gdiplus::SmoothingModeAntiAlias);
            g.SetPixelOffsetMode(Gdiplus::PixelOffsetModeHalf);
            draw_panel_surface(g, width, height, palette, dpi);
            int y = layout.pad_y + layout.header_h + layout.header_gap;
            for (const auto& row : rows) {
                int x = layout.pad_x;
                const int key_top = y + (layout.row_h - layout.key_h) / 2;
                for (const auto& key : row.keys) {
                    const bool arrow = is_arrow(key);
                    const int key_width = text_width(mem, arrow ? fonts.symbol : fonts.keycap, key) +
                        (arrow ? px(6, dpi) : layout.key_pad_x) * 2;
                    Gdiplus::GraphicsPath cap;
                    add_round_rect(cap, static_cast<float>(x), static_cast<float>(key_top),
                        static_cast<float>(key_width), static_cast<float>(layout.key_h),
                        static_cast<float>(layout.key_radius));
                    Gdiplus::SolidBrush fill(plus(palette.key_bg));
                    g.FillPath(&fill, &cap);
                    Gdiplus::Pen border(plus(palette.key_border), thin);
                    g.DrawPath(&border, &cap);
                    x += key_width + layout.key_gap;
                }
                y += layout.row_h + layout.row_gap;
            }
        }
        const int text_x = layout.pad_x + layout.key_column + layout.col_gap;
        RECT title_rect{layout.pad_x, layout.pad_y, width - layout.pad_x, layout.pad_y + layout.header_h};
        draw_text(mem, fonts.panel_title, palette.text, title_rect, kShortcutPanelTitle, DT_LEFT | DT_VCENTER | DT_SINGLELINE | DT_END_ELLIPSIS);
        RECT mode_rect{layout.pad_x, layout.pad_y, width - layout.pad_x, layout.pad_y + layout.header_h};
        draw_text(mem, fonts.panel_mode, palette.secondary, mode_rect, mode, DT_RIGHT | DT_VCENTER | DT_SINGLELINE | DT_END_ELLIPSIS);
        int y = layout.pad_y + layout.header_h + layout.header_gap;
        for (const auto& row : rows) {
            int x = layout.pad_x;
            const int key_top = y + (layout.row_h - layout.key_h) / 2;
            for (const auto& key : row.keys) {
                const bool arrow = is_arrow(key);
                const int key_width = text_width(mem, arrow ? fonts.symbol : fonts.keycap, key) +
                    (arrow ? px(6, dpi) : layout.key_pad_x) * 2;
                RECT key_rect{x, key_top, x + key_width, key_top + layout.key_h};
                draw_text(mem, arrow ? fonts.symbol : fonts.keycap, palette.text, key_rect, key,
                    DT_CENTER | DT_VCENTER | DT_SINGLELINE);
                x += key_width + layout.key_gap;
            }
            RECT text_rect{text_x, y, width - layout.pad_x, y + layout.row_h};
            draw_text(mem, fonts.hint, palette.text, text_rect, row.text,
                DT_LEFT | DT_VCENTER | DT_SINGLELINE | DT_END_ELLIPSIS);
            y += layout.row_h + layout.row_gap;
        }
        BitBlt(dc, 0, 0, width, height, mem, 0, 0, SRCCOPY);
        destroy_buffer(dc, mem, bitmap, old, width, height);
        EndPaint(hwnd, &ps);
    }

    static LRESULT CALLBACK panel_proc(HWND hwnd, UINT message, WPARAM first, LPARAM second) {
        auto* self = reinterpret_cast<CandidateWindow*>(GetWindowLongPtrW(hwnd, GWLP_USERDATA));
        if (message == WM_TIMER && first == kHintTimerId) {
            KillTimer(hwnd, kHintTimerId);
            ShowWindow(hwnd, SW_HIDE);
            if (self) self->hint_visible_ = false;
            return 0;
        }
        if (message == WM_PAINT && self) { self->paint_hint(hwnd); return 0; }
        if (message == WM_ERASEBKGND) return 1;
        if (message == WM_MOUSEACTIVATE) return MA_NOACTIVATE;
        if (message == WM_NCDESTROY) SetWindowLongPtrW(hwnd, GWLP_USERDATA, 0);
        return DefWindowProcW(hwnd, message, first, second);
    }

    static LRESULT CALLBACK button_proc(HWND hwnd, UINT message, WPARAM first, LPARAM second) {
        auto* self = reinterpret_cast<CandidateWindow*>(GetWindowLongPtrW(hwnd, GWLP_USERDATA));
        if (!self) return DefWindowProcW(hwnd, message, first, second);
        switch (message) {
        case WM_ERASEBKGND:
            return 1;
        case WM_SETCURSOR:
            SetCursor(LoadCursorW(nullptr, MAKEINTRESOURCEW(32649))); // IDC_HAND
            return TRUE;
        case BM_CLICK:
            self->toggle_hint();
            return 0;
        case WM_MOUSEACTIVATE:
            return MA_NOACTIVATE;
        case WM_LBUTTONDOWN:
        case WM_LBUTTONDBLCLK:
            self->button_pressed_ = true;
            self->button_hover_ = true;
            SetCapture(hwnd);
            InvalidateRect(hwnd, nullptr, FALSE);
            return 0;
        case WM_MOUSEMOVE:
            if (!self->button_hover_) {
                self->button_hover_ = true;
                TRACKMOUSEEVENT track{sizeof(track), TME_LEAVE, hwnd, 0};
                TrackMouseEvent(&track);
                InvalidateRect(hwnd, nullptr, FALSE);
            }
            return 0;
        case WM_MOUSELEAVE:
            self->button_hover_ = false;
            self->button_pressed_ = false;
            InvalidateRect(hwnd, nullptr, FALSE);
            return 0;
        case WM_LBUTTONUP: {
            const bool clicked = self->button_pressed_ && cursor_in_window(hwnd);
            self->button_pressed_ = false;
            if (GetCapture() == hwnd) ReleaseCapture();
            InvalidateRect(hwnd, nullptr, FALSE);
            if (clicked) self->toggle_hint();
            return 0;
        }
        case WM_CAPTURECHANGED:
            self->button_pressed_ = false;
            InvalidateRect(hwnd, nullptr, FALSE);
            return 0;
        case WM_NCDESTROY:
            SetWindowLongPtrW(hwnd, GWLP_USERDATA, 0);
            break;
        default:
            break;
        }
        if (self->button_original_) return CallWindowProcW(self->button_original_, hwnd, message, first, second);
        return DefWindowProcW(hwnd, message, first, second);
    }

    static LRESULT CALLBACK candidate_proc(HWND hwnd, UINT message, WPARAM first, LPARAM second) {
        auto* self = reinterpret_cast<CandidateWindow*>(GetWindowLongPtrW(hwnd, GWLP_USERDATA));
        if (!self) return DefWindowProcW(hwnd, message, first, second);
        if (message == WM_PAINT) { self->paint_box(hwnd); return 0; }
        if (message == WM_ERASEBKGND) return 1;
        if (message == WM_MOUSEACTIVATE) return MA_NOACTIVATE;
        if (message == WM_COMMAND && HIWORD(first) == BN_CLICKED && LOWORD(first) == kInfoButtonId) {
            self->toggle_hint();
            return 0;
        }
        if (message == WM_DRAWITEM && first == kInfoButtonId && second) {
            self->draw_info_button(*reinterpret_cast<const DRAWITEMSTRUCT*>(second));
            return TRUE;
        }
        if (message == WM_NCDESTROY) SetWindowLongPtrW(hwnd, GWLP_USERDATA, 0);
        return DefWindowProcW(hwnd, message, first, second);
    }

    bool have_caret_ = false;
    ITfContext* caret_context_ = nullptr;
    RECT last_caret_{};
    HWND window_ = nullptr;
    HWND button_ = nullptr;
    HWND panel_ = nullptr;
    WNDPROC button_original_ = nullptr;
    bool notice_ = false;
    bool hint_visible_ = false;
    bool button_hover_ = false;
    bool button_pressed_ = false;
    int mode_ = 0;
    bool stop_ = false;
    UINT box_dpi_ = 96;
    UINT hint_dpi_ = 96;
    std::vector<std::u16string> shown_;
    bool expanded_ = false;
    CandidateRows rows_;
    // Selected index in `shown_`, maintained by arrange() and used while painting.
    std::size_t selected_index_ = 0;
};
}
