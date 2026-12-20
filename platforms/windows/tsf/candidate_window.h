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
    ~CandidateWindow() { hide_impl(false); }
    void hide() { hide_impl(true); }
    void show(ITfContext* context, TfEditCookie cookie,
              const std::vector<std::u16string>& choices, std::size_t selected, int mode,
              bool stop = false) {
        if (choices.empty()) { hide_now(); return; }
        arrange(choices, selected);
        const std::wstring more = candidate_more_line(rows_, expanded_);
        RECT caret{};
        const auto placement = caret_rect(context, cookie, caret);
        if (placement == CaretResult::Clipped) { hide_now(); return; }
        if (placement == CaretResult::Unavailable) {
            // Chromium's TSF view can briefly report TF_E_NOLAYOUT while a key is
            // being composed. Keep the box at the last valid caret for this context
            // instead of making the suggestions flicker away.
            if (!have_caret_ || caret_context_ != context) { hide_now(); return; }
            caret = last_caret_;
        } else {
            last_caret_ = caret;
            caret_context_ = context;
            have_caret_ = true;
        }
        hide_now();
        if (!ensure_box_class()) return;
        mode_ = mode;
        stop_ = stop;
        box_dpi_ = dpi_for_window(GetForegroundWindow());
        const auto palette = make_palette();
        const auto monitor = MonitorFromRect(&caret, MONITOR_DEFAULTTONEAREST);
        MONITORINFO info{}; info.cbSize = sizeof(info); GetMonitorInfoW(monitor, &info);
        const int work_width = static_cast<int>(info.rcWork.right - info.rcWork.left);
        const int work_height = static_cast<int>(info.rcWork.bottom - info.rcWork.top);
        (void)work_height;
        const int max_window_width = std::max(px(180, box_dpi_), work_width - px(12, box_dpi_));
        const CompactLayout layout = measure_compact_box(box_dpi_, choices, rows_, selected_index_, stop_, more, max_window_width);
        const int width = std::max(1, layout.window_w);
        const int height = std::max(1, layout.window_h);
        const int x = std::max<int>(info.rcWork.left, std::min<int>(caret.left, info.rcWork.right - width));
        const int y = caret.bottom + px(3, box_dpi_) + height < info.rcWork.bottom
            ? caret.bottom + px(3, box_dpi_)
            : std::max<int>(info.rcWork.top, caret.top - height);
        window_ = CreateWindowExW(WS_EX_TOOLWINDOW | WS_EX_NOACTIVATE | WS_EX_TOPMOST,
            L"NepTypeCandidateBox", L"NepType keyboard choices", WS_POPUP,
            x, y, width, height, nullptr, nullptr, module, nullptr);
        if (!window_) return;
        SetWindowLongPtrW(window_, GWLP_USERDATA, reinterpret_cast<LONG_PTR>(this));
        style_compact_popup(window_, palette, box_dpi_, layout);
        const int button_side = layout.chip_size;
        const int button_w = layout.chip_cluster_w;
        button_ = CreateWindowExW(0, L"BUTTON", L"Shortcut hints",
            WS_CHILD | WS_VISIBLE | BS_OWNERDRAW,
            layout.chip_x, layout.chip_y, button_w, button_side, window_,
            reinterpret_cast<HMENU>(static_cast<INT_PTR>(kInfoButtonId)), module, nullptr);
        if (button_) {
            HRGN capsule = CreateRoundRectRgn(0, 0, button_w + 1, button_side + 1, button_side, button_side);
            if (capsule) SetWindowRgn(button_, capsule, TRUE);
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
        hide_now();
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
    // The compact single row matches the Mac keyboard: six choices are visible in the
    // collapsed strip (including the Roman original), and PgDn reveals up to nine.
    static CandidateRows compact_rows(std::size_t total, std::size_t selected, bool expanded) {
        (void)selected;
        const std::size_t page = expanded ? kExpandedRows : 6;
        CandidateRows rows;
        if (total == 0) return rows;
        rows.first = 0;
        rows.count = total < page ? total : page;
        rows.hidden = total - rows.count;
        return rows;
    }
    // Lays out the rows for these choices without drawing them, so Ctrl+N picks what the
    // window is about to show when a key comes before it.
    void arrange(const std::vector<std::u16string>& choices, std::size_t selected) {
        // A new word starts collapsed; PgDn expands it for that word.
        if (choices != shown_) { shown_ = choices; expanded_ = false; }
        // The compact strip mirrors Mac's nine-choice ceiling (six visible + hidden count);
        // Ctrl+1-9 only addresses nine anyway.
        const std::size_t total = std::min<std::size_t>(choices.size(), 9);
        selected_index_ = total == 0 || selected >= total ? 0 : selected;
        rows_ = compact_rows(total, selected_index_, expanded_);
    }
    // PgDn shows up to 9 choices for the current word; PgUp goes back to 6.
    void expand(bool expanded) { expanded_ = expanded; }
    // The suggestion Ctrl+N (0-based) picks in what is on screen, or `total` for an empty row.
    std::size_t choice_for_row(std::size_t total, std::size_t n) const { return candidate_for_row(rows_, total, n); }
    // How many suggestions the compact strip currently exposes for arrows and Ctrl+N.
    std::size_t visible_count() const { return rows_.count; }
private:
    static constexpr UINT_PTR kInfoButtonId = 1001;
    static constexpr UINT_PTR kHintTimerId = 1;
    static constexpr UINT_PTR kHintFadeTimerId = 2;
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
        COLORREF number, number_selected;
        bool high_contrast = false;
    };
    struct FontSet {
        HFONT mode = nullptr, word = nullptr, word_bold = nullptr;
        HFONT word_dev = nullptr, word_dev_bold = nullptr;
        HFONT footer = nullptr, panel_title = nullptr, panel_mode = nullptr;
        HFONT keycap = nullptr, hint = nullptr, symbol = nullptr, number = nullptr;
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
            number = make_font(ui_family(), 10, FW_NORMAL, dpi);
        }
        ~FontSet() {
            for (HFONT font : {mode, word, word_bold, word_dev, word_dev_bold, footer,
                               panel_title, panel_mode, keycap, hint, symbol, number}) {
                if (font) DeleteObject(font);
            }
        }
        FontSet(const FontSet&) = delete;
        FontSet& operator=(const FontSet&) = delete;
    };
    struct CompactItem {
        std::size_t index = 0;
        int number = 0;
        int x = 0, width = 0;
        int num_x = 0, num_width = 0, text_x = 0;
        bool roman = false;
    };
    struct CompactLayout {
        int window_w = 0, window_h = 0;
        int strip_w = 0, strip_h = 0;
        int pad_x = 0, pad_top = 0, pad_bottom = 0;
        int row_top = 0, row_h = 0;
        int item_h = 0, item_y = 0, item_gap = 0, item_pad_x = 0, item_radius = 0;
        int chip_x = 0, chip_y = 0, chip_size = 0, chip_gap = 0, chip_cluster_w = 0;
        bool has_divider = false;
        int divider_x = 0, divider_top = 0, divider_h = 0;
        bool show_chevron = false, chevron_up = false;
        int chevron_divider_x = 0, chevron_x = 0, chevron_w = 0;
        bool show_count = false;
        std::wstring count_text;
        int count_x = 0, count_w = 0;
        std::vector<CompactItem> items;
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
    static bool is_arrow(const std::wstring& key) { return key == L"↑" || key == L"↓" || key == L"←" || key == L"→"; }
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
            p.number = p.text;
            p.number_selected = p.accent_text;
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
            p.number = RGB(137, 139, 143);
            p.number_selected = RGB(200, 230, 253);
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
            p.number = RGB(160, 163, 168);
            p.number_selected = RGB(217, 232, 246);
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
    static void style_popup_dark(HWND hwnd, const Palette& palette) {
        using DwmSet = HRESULT(WINAPI*)(HWND, DWORD, LPCVOID, DWORD);
        static const DwmSet set_attribute = [] {
            HMODULE dwm = LoadLibraryW(L"dwmapi.dll");
            return dwm ? reinterpret_cast<DwmSet>(GetProcAddress(dwm, "DwmSetWindowAttribute")) : nullptr;
        }();
        if (!set_attribute) return;
        const BOOL dark_mode = (GetRValue(palette.surface) + GetGValue(palette.surface) + GetBValue(palette.surface)) / 3 < 128 ? TRUE : FALSE;
        set_attribute(hwnd, 20 /* DWMWA_USE_IMMERSIVE_DARK_MODE */, &dark_mode, sizeof(dark_mode));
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
        }
        style_popup_dark(hwnd, palette);
        if (!rounded) {
            const int radius = std::max(2, px(8, dpi));
            HRGN region = CreateRoundRectRgn(0, 0, width + 1, height + 1, radius * 2, radius * 2);
            if (region) SetWindowRgn(hwnd, region, TRUE);
        }
    }
    static void style_compact_popup(HWND hwnd, const Palette& palette, UINT dpi, const CompactLayout& layout) {
        style_popup_dark(hwnd, palette);
        const int radius = std::max(2, px(4, dpi));
        HRGN strip = CreateRoundRectRgn(0, 0, layout.strip_w + 1, layout.strip_h + 1, radius * 2, radius * 2);
        HRGN chip = CreateRoundRectRgn(layout.chip_x, layout.chip_y,
            layout.chip_x + layout.chip_cluster_w + 1, layout.chip_y + layout.chip_size + 1,
            layout.chip_size, layout.chip_size);
        if (!strip || !chip) {
            if (strip) DeleteObject(strip);
            if (chip) DeleteObject(chip);
            return;
        }
        HRGN both = CreateRectRgn(0, 0, 1, 1);
        if (both) {
            CombineRgn(both, strip, chip, RGN_OR);
            SetWindowRgn(hwnd, both, TRUE); // system owns `both`
        }
        DeleteObject(strip);
        DeleteObject(chip);
    }

    static CompactLayout compute_compact_layout(HDC dc, const FontSet& fonts, UINT dpi,
        const std::vector<std::u16string>& choices, const CandidateRows& rows,
        std::size_t selected, bool stop, const std::wstring& more, int max_window_width) {
        CompactLayout out{};
        out.pad_x = px(6, dpi);
        out.pad_top = px(2, dpi);
        out.pad_bottom = px(2, dpi);
        out.item_pad_x = px(7, dpi);
        out.item_radius = px(3, dpi);
        out.item_gap = px(2, dpi);
        out.chip_gap = px(6, dpi);
        out.chip_size = px(kInfoButtonSide, dpi);
        const int word_line = std::max({line_height(dc, fonts.word), line_height(dc, fonts.word_bold),
            line_height(dc, fonts.word_dev), line_height(dc, fonts.word_dev_bold)});
        out.row_h = std::max(px(28, dpi), word_line + px(8, dpi));
        out.item_h = std::max(px(24, dpi), word_line + px(4, dpi));
        out.row_top = out.pad_top;
        out.item_y = out.row_top + (out.row_h - out.item_h) / 2;

        struct Child { std::size_t index; int number; bool roman; };
        std::vector<Child> children;
        const bool has_roman = !stop && rows.count > 0 && rows.first == 0;
        if (has_roman) {
            children.push_back({0, 1, true});
            for (std::size_t r = 1; r < rows.count; ++r) children.push_back({rows.first + r, static_cast<int>(r) + 1, false});
        } else {
            for (std::size_t r = 0; r < rows.count; ++r) children.push_back({rows.first + r, static_cast<int>(r) + 1, false});
        }
        int x = out.pad_x;
        for (std::size_t i = 0; i < children.size(); ++i) {
            if (i > 0) {
                if (has_roman && i == 1) {
                    const int margin = px(2, dpi);
                    x += out.item_gap;
                    out.has_divider = true;
                    out.divider_x = x + margin;
                    out.divider_h = std::max(px(16, dpi), line_height(dc, fonts.word));
                    out.divider_top = out.row_top + (out.row_h - out.divider_h) / 2;
                    x += std::max(1, px(1, dpi)) + 2 * margin + out.item_gap;
                } else {
                    x += out.item_gap;
                }
            }
            const std::wstring text = wide(choices[children[i].index]);
            const bool roman = children[i].roman;
            HFONT normal = roman ? fonts.word : word_font(fonts, text, false);
            HFONT bold = roman ? fonts.word_bold : word_font(fonts, text, true);
            const std::wstring number_text = std::to_wstring(children[i].number);
            const int num_w = text_width(dc, fonts.number, number_text);
            const int num_gap = px(3, dpi);
            const int width = std::max(text_width(dc, normal, text), text_width(dc, bold, text))
                + num_w + num_gap + 2 * out.item_pad_x;
            CompactItem item;
            item.index = children[i].index;
            item.number = children[i].number;
            item.x = x;
            item.width = width;
            item.num_x = x + out.item_pad_x;
            item.num_width = num_w;
            item.text_x = item.num_x + num_w + num_gap;
            item.roman = roman;
            out.items.push_back(item);
            x += width;
        }
        // Right end of the strip carries the same stacked up/down chevrons as the Mac row.
        out.show_chevron = !stop && !more.empty();
        out.chevron_up = more.rfind(L"PgUp", 0) == 0;
        if (out.show_chevron) {
            const int before = px(2, dpi);
            out.chevron_divider_x = x + before;
            out.chevron_x = out.chevron_divider_x + std::max(1, px(1, dpi)) + px(2, dpi);
            out.chevron_w = px(18, dpi);
            x = out.chevron_x + out.chevron_w;
        }
        const int content_w = x + out.pad_x;
        // The compact "+N" count lives inside the info chip's capsule, beside the ⓘ glyph.
        out.show_count = !stop && rows.hidden > 0;
        if (out.show_count) {
            out.count_text = L"+" + std::to_wstring(rows.hidden);
            out.count_w = text_width(dc, fonts.footer, out.count_text);
        }
        const int icon_gap = std::max(0, (out.chip_size - px(13, dpi)) / 2);
        const int divider_w = std::max(1, px(1, dpi));
        const int count_extra = out.show_count ? px(8, dpi) + out.count_w + icon_gap + divider_w : 0;
        const int chip_cluster = out.chip_size + count_extra;
        const int desired = std::max(px(120, dpi), content_w);
        const int max_strip = std::max(px(80, dpi), max_window_width - out.chip_gap - chip_cluster);
        out.strip_w = std::min(desired, max_strip);
        out.strip_h = out.pad_top + out.row_h + out.pad_bottom;
        out.chip_x = out.strip_w + out.chip_gap;
        out.chip_y = out.pad_top + (out.row_h - out.chip_size) / 2;
        out.chip_cluster_w = chip_cluster;
        out.window_w = std::max(1, out.chip_x + out.chip_cluster_w);
        out.window_h = std::max(1, out.strip_h);
        return out;
    }
    static CompactLayout measure_compact_box(UINT dpi,
        const std::vector<std::u16string>& choices, const CandidateRows& rows,
        std::size_t selected, bool stop, const std::wstring& more, int max_window_width) {
        HDC dc = GetDC(nullptr);
        FontSet fonts(dpi);
        CompactLayout layout = compute_compact_layout(dc, fonts, dpi, choices, rows, selected, stop, more, max_window_width);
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

    void set_panel_alpha(HWND hwnd, int alpha) {
        hint_alpha_ = std::max(0, std::min(255, alpha));
        if (hwnd) SetLayeredWindowAttributes(hwnd, 0, static_cast<BYTE>(hint_alpha_), LWA_ALPHA);
    }
    void hide_now() { hide_impl(false); }
    void hide_impl(bool) {
        hide_hint(false);
        if (window_ && IsWindowVisible(window_)) ShowWindow(window_, SW_HIDE);
        if (panel_) {
            KillTimer(panel_, kHintFadeTimerId);
            DestroyWindow(panel_); panel_ = nullptr;
        }
        if (window_) { DestroyWindow(window_); window_ = nullptr; }
        button_ = nullptr; button_original_ = nullptr;
        button_pressed_ = false; button_hover_ = false;
        notice_ = false; hint_visible_ = false;
        hint_alpha_ = 255; hint_fading_out_ = false;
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
            panel_ = CreateWindowExW(WS_EX_TOOLWINDOW | WS_EX_NOACTIVATE | WS_EX_TOPMOST | WS_EX_LAYERED,
                L"NepTypeShortcutPanel", kShortcutPanelTitle, WS_POPUP,
                x, y, width, height, window_, nullptr, module, nullptr);
            if (!panel_) return;
            SetWindowLongPtrW(panel_, GWLP_USERDATA, reinterpret_cast<LONG_PTR>(this));
            style_popup(panel_, palette, hint_dpi_, width, height);
        }
        const bool was_visible = IsWindowVisible(panel_) != FALSE && !hint_fading_out_ && hint_alpha_ > 0;
        KillTimer(panel_, kHintFadeTimerId);
        hint_fading_out_ = false;
        SetWindowPos(panel_, HWND_TOPMOST, x, y, width, height, SWP_NOACTIVATE | (was_visible ? SWP_SHOWWINDOW : 0));
        SetTimer(panel_, kHintTimerId, kHintTimeoutMs, nullptr);
        hint_visible_ = true;
        InvalidateRect(panel_, nullptr, TRUE);
        if (!was_visible) {
            set_panel_alpha(panel_, 0);
            ShowWindow(panel_, SW_SHOWNOACTIVATE);
            UpdateWindow(panel_);
            SetTimer(panel_, kHintFadeTimerId, 15, nullptr);
        } else {
            set_panel_alpha(panel_, 255);
            UpdateWindow(panel_);
        }
    }
    void hide_hint(bool animate = true) {
        if (panel_) {
            KillTimer(panel_, kHintTimerId);
            if (IsWindowVisible(panel_)) {
                if (animate) {
                    hint_fading_out_ = true;
                    SetTimer(panel_, kHintFadeTimerId, 15, nullptr);
                } else {
                    KillTimer(panel_, kHintFadeTimerId);
                    hint_fading_out_ = false;
                    ShowWindow(panel_, SW_HIDE);
                    hint_alpha_ = 0;
                }
            }
        }
        hint_visible_ = false;
    }
    void toggle_hint() {
        if (hint_visible_ && panel_ && IsWindowVisible(panel_)) hide_hint(true);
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
        const bool active = button_hover_ || button_pressed_;
        HBRUSH bg = CreateSolidBrush(palette.surface);
        FillRect(dc, &rc, bg);
        DeleteObject(bg);
        const float width = static_cast<float>(std::max<LONG>(1, rc.right - rc.left));
        const float height = static_cast<float>(std::max<LONG>(1, rc.bottom - rc.top));
        const float left = static_cast<float>(rc.left);
        const float top = static_cast<float>(rc.top);
        const float scale = unit(dpi);
        const float thin = std::max(1.0f, scale) * (palette.high_contrast ? 1.5f : 1.0f);
        const float chip_side = static_cast<float>(px(kInfoButtonSide, dpi));
        const float cx = left + width - chip_side * 0.5f;
        const float cy = top + height * 0.5f;
        const bool show_count = !stop_ && rows_.hidden > 0;
        gdiplus();
        {
            Gdiplus::Graphics g(dc);
            g.SetSmoothingMode(Gdiplus::SmoothingModeAntiAlias);
            g.SetPixelOffsetMode(Gdiplus::PixelOffsetModeHalf);
            if (active) {
                const COLORREF fill = button_pressed_ ? palette.chip_press : palette.chip_hover;
                Gdiplus::SolidBrush brush(plus(fill));
                if (show_count) {
                    // Hover/pressed only over the info glyph's inner circle, never over +N.
                    const float radius = std::max(1.0f, chip_side * 0.5f - 2.0f * scale);
                    g.FillEllipse(&brush, cx - radius, cy - radius, radius * 2, radius * 2);
                } else {
                    g.FillEllipse(&brush, left + thin * 0.5f, top + thin * 0.5f, width - thin, height - thin);
                }
            }
            Gdiplus::GraphicsPath capsule;
            add_round_rect(capsule, left + thin * 0.5f, top + thin * 0.5f, width - thin, height - thin,
                std::max(0.0f, (height - thin) * 0.5f));
            Gdiplus::Pen border(plus(palette.border), thin);
            g.DrawPath(&border, &capsule);
            if (show_count) {
                const float divider_w = std::max(1.0f, static_cast<float>(px(1, dpi)));
                const float divider_x = left + width - chip_side - divider_w * 0.5f;
                Gdiplus::Pen divider(plus(palette.divider), std::max(1.0f, scale));
                g.DrawLine(&divider, divider_x, cy - 7.0f * scale, divider_x, cy + 7.0f * scale);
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
        if (show_count) {
            HFONT font = make_font(ui_family(), 12, FW_MEDIUM, dpi);
            if (font) {
                const std::wstring count_text = L"+" + std::to_wstring(rows_.hidden);
                const int gap = std::max(0, (px(kInfoButtonSide, dpi) - px(13, dpi)) / 2);
                const int divider_w = std::max(1, px(1, dpi));
                const LONG divider_left = static_cast<LONG>(left + width) - px(kInfoButtonSide, dpi) - divider_w;
                RECT count_rect{rc.left + px(8, dpi), rc.top, divider_left - gap, rc.bottom};
                draw_text(dc, font, palette.secondary, count_rect, count_text,
                    DT_LEFT | DT_VCENTER | DT_SINGLELINE);
                DeleteObject(font);
            }
        }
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
        FontSet fonts(dpi);
        HBITMAP bitmap = nullptr; HGDIOBJ old = nullptr;
        HDC mem = create_buffer(dc, width, height, bitmap, old);
        if (!mem) { EndPaint(hwnd, &ps); return; }
        draw_surface_fill(mem, width, height, palette.surface);
        const CompactLayout layout = compute_compact_layout(mem, fonts, dpi, shown_, rows_, selected_index_, stop_, more, width);
        const float thin = std::max(1.0f, unit(dpi));
        gdiplus();
        {
            Gdiplus::Graphics g(mem);
            g.SetSmoothingMode(Gdiplus::SmoothingModeAntiAlias);
            g.SetPixelOffsetMode(Gdiplus::PixelOffsetModeHalf);
            // Rounded strip surface.
            Gdiplus::GraphicsPath strip_path;
            add_round_rect(strip_path, thin * 0.5f, thin * 0.5f,
                static_cast<float>(layout.strip_w) - thin, static_cast<float>(layout.strip_h) - thin,
                static_cast<float>(px(4, dpi)));
            Gdiplus::SolidBrush surface_fill(plus(palette.surface));
            g.FillPath(&surface_fill, &strip_path);
            Gdiplus::Pen strip_border(plus(palette.border), thin * (palette.high_contrast ? 1.5f : 1.0f));
            g.DrawPath(&strip_border, &strip_path);
            // Selected candidate pill.
            for (const auto& item : layout.items) {
                if (item.index != selected_index_) continue;
                Gdiplus::GraphicsPath pill;
                add_round_rect(pill, static_cast<float>(item.x), static_cast<float>(layout.item_y),
                    static_cast<float>(item.width), static_cast<float>(layout.item_h),
                    static_cast<float>(layout.item_radius));
                Gdiplus::SolidBrush fill(plus(palette.accent));
                g.FillPath(&fill, &pill);
                if (palette.high_contrast) {
                    Gdiplus::Pen outline(plus(palette.text), thin);
                    g.DrawPath(&outline, &pill);
                }
            }
            if (layout.has_divider) {
                Gdiplus::Pen divider(plus(palette.divider), thin);
                g.DrawLine(&divider, static_cast<float>(layout.divider_x), static_cast<float>(layout.divider_top),
                    static_cast<float>(layout.divider_x), static_cast<float>(layout.divider_top + layout.divider_h));
            }
            if (layout.show_chevron) {
                Gdiplus::Pen divider(plus(palette.divider), thin);
                const int top = layout.row_top + (layout.row_h - layout.divider_h) / 2;
                g.DrawLine(&divider, static_cast<float>(layout.chevron_divider_x), static_cast<float>(top),
                    static_cast<float>(layout.chevron_divider_x), static_cast<float>(top + layout.divider_h));
                // Stacked up/down vector chevrons like the Mac candidate strip.
                const float scale = unit(dpi);
                const float cx = static_cast<float>(layout.chevron_x) + static_cast<float>(layout.chevron_w) * 0.5f;
                const float cy = static_cast<float>(layout.row_top) + static_cast<float>(layout.row_h) * 0.5f;
                const float half_w = 4.3f * scale;
                const float half_h = 2.1f * scale;
                const float spread = 5.0f * scale;
                const float active_width = 1.6f * scale;
                const float dim_width = 1.3f * scale;
                Gdiplus::Pen up(plus(layout.chevron_up ? palette.secondary : palette.divider), layout.chevron_up ? active_width : dim_width);
                Gdiplus::Pen down(plus(layout.chevron_up ? palette.divider : palette.secondary), layout.chevron_up ? dim_width : active_width);
                for (Gdiplus::Pen* pen : {&up, &down}) {
                    pen->SetStartCap(Gdiplus::LineCapRound);
                    pen->SetEndCap(Gdiplus::LineCapRound);
                    pen->SetLineJoin(Gdiplus::LineJoinRound);
                }
                g.DrawLine(&up, cx - half_w, cy - spread + half_h, cx, cy - spread - half_h);
                g.DrawLine(&up, cx, cy - spread - half_h, cx + half_w, cy - spread + half_h);
                g.DrawLine(&down, cx - half_w, cy + spread - half_h, cx, cy + spread + half_h);
                g.DrawLine(&down, cx, cy + spread + half_h, cx + half_w, cy + spread - half_h);
            }
        }
        for (const auto& item : layout.items) {
            const std::wstring text = wide(shown_[item.index]);
            const bool selected = item.index == selected_index_;
            HFONT font = item.roman ? (selected ? fonts.word_bold : fonts.word) : word_font(fonts, text, selected);
            const COLORREF color = selected ? palette.accent_text : (item.roman ? palette.secondary : palette.text);
            const COLORREF number_color = selected ? palette.number_selected : palette.number;
            RECT number_rect{item.num_x, layout.item_y, item.num_x + item.num_width, layout.item_y + layout.item_h};
            draw_text(mem, fonts.number, number_color, number_rect, std::to_wstring(item.number),
                DT_RIGHT | DT_VCENTER | DT_SINGLELINE);
            RECT item_rect{item.text_x, layout.item_y, item.x + item.width - layout.item_pad_x, layout.item_y + layout.item_h};
            draw_text(mem, font, color, item_rect, text, DT_LEFT | DT_VCENTER | DT_SINGLELINE | DT_END_ELLIPSIS);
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
            if (self) {
                self->hint_visible_ = false;
                if (IsWindowVisible(hwnd)) {
                    self->hint_fading_out_ = true;
                    SetTimer(hwnd, kHintFadeTimerId, 15, nullptr);
                }
            }
            return 0;
        }
        if (message == WM_TIMER && first == kHintFadeTimerId) {
            if (!self) { KillTimer(hwnd, kHintFadeTimerId); return 0; }
            const int step = 52;
            if (self->hint_fading_out_) {
                self->set_panel_alpha(hwnd, self->hint_alpha_ - step);
                if (self->hint_alpha_ <= 0) {
                    KillTimer(hwnd, kHintFadeTimerId);
                    ShowWindow(hwnd, SW_HIDE);
                    self->hint_fading_out_ = false;
                }
            } else {
                self->set_panel_alpha(hwnd, self->hint_alpha_ + step);
                if (self->hint_alpha_ >= 255) {
                    self->set_panel_alpha(hwnd, 255);
                    KillTimer(hwnd, kHintFadeTimerId);
                }
            }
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
    int hint_alpha_ = 255;
    bool hint_fading_out_ = false;
    std::vector<std::u16string> shown_;
    bool expanded_ = false;
    CandidateRows rows_;
    // Selected index in `shown_`, maintained by arrange() and used while painting.
    std::size_t selected_index_ = 0;
};
}
