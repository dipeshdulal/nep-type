#pragma once
#include "windows_support.h"
#include "candidate_help.h"
#include "candidate_rows.h"
#include "input_mode.h"
#include <algorithm>
#include <memory>
#include <mutex>
#include <string>
#include <vector>

namespace neptype::tsf {
// No activation, hooks, clipboard access or typed-text logging. Standard child
// controls expose the choices and the info button to Windows accessibility clients.
// The suggestion box itself stays a STATIC window so existing tests and callers
// find it by class and title; it is subclassed only for its own child controls.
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
        const auto monitor = MonitorFromRect(&caret, MONITOR_DEFAULTTONEAREST);
        MONITORINFO info{}; info.cbSize = sizeof(info); GetMonitorInfoW(monitor, &info);
        const int width = std::min<int>(480, info.rcWork.right - info.rcWork.left);
        const int more_height = more.empty() ? 0 : 22;
        const int height = 30 + static_cast<int>(rows_.count) * 24 + more_height + 6;
        const int x = std::max(info.rcWork.left, std::min(caret.left, info.rcWork.right - width));
        const int y = caret.bottom + height < info.rcWork.bottom ? caret.bottom + 3 : std::max(info.rcWork.top, caret.top - height);
        window_ = CreateWindowExW(WS_EX_TOOLWINDOW | WS_EX_NOACTIVATE | WS_EX_TOPMOST,
            L"NepTypeCandidateBox", L"NepType keyboard choices", WS_POPUP | WS_BORDER,
            x, y, width, height, nullptr, nullptr, module, nullptr);
        if (!window_) return;
        SetWindowLongPtrW(window_, GWLP_USERDATA, reinterpret_cast<LONG_PTR>(this));
        auto label = [&](const std::wstring& caption, int x, int y, int w, int row_height) {
            auto text = CreateWindowExW(0, L"STATIC", caption.c_str(), WS_CHILD | WS_VISIBLE | SS_LEFT | SS_ENDELLIPSIS | SS_NOPREFIX,
                x, y, w, row_height, window_, nullptr, module, nullptr);
            SendMessageW(text, WM_SETFONT, reinterpret_cast<WPARAM>(GetStockObject(DEFAULT_GUI_FONT)), FALSE);
        };
        const int button_x = std::max(8, width - 8 - kButtonSide);
        label(mode_line(mode), 8, 6, std::max(20, button_x - 4 - 8), 22);
        button_ = CreateWindowExW(0, L"BUTTON", L"Shortcut hints",
            WS_CHILD | WS_VISIBLE | BS_OWNERDRAW,
            button_x, 4, kButtonSide, kButtonSide, window_,
            reinterpret_cast<HMENU>(static_cast<INT_PTR>(kInfoButtonId)), module, nullptr);
        if (button_) {
            button_original_ = reinterpret_cast<WNDPROC>(SetWindowLongPtrW(
                button_, GWLP_WNDPROC, reinterpret_cast<LONG_PTR>(&CandidateWindow::button_proc)));
            SetWindowLongPtrW(button_, GWLP_USERDATA, reinterpret_cast<LONG_PTR>(this));
        }
        for (std::size_t row = 0; row < rows_.count; ++row) {
            const std::size_t i = rows_.first + row;
            std::wstring caption = i == selected ? L"▶ " : L"   ";
            caption += L"Ctrl+" + std::to_wstring(row + 1) + L"  ";
            caption.append(reinterpret_cast<const wchar_t*>(choices[i].data()), choices[i].size());
            label(caption, 8, 30 + static_cast<int>(row) * 24, width - 16, 24);
        }
        const int below = 30 + static_cast<int>(rows_.count) * 24;
        if (!more.empty()) label(more, 8, below, width - 16, 22);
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
    static constexpr int kButtonSide = 22;
    static constexpr int kHintHPad = 14;
    static constexpr int kHintVPad = 12;
    static constexpr int kHintHeaderHeight = 18;
    static constexpr int kHintHeaderGap = 8;
    static constexpr int kHintRowHeight = 24;
    static constexpr int kHintRowSpacing = 4;
    static constexpr int kHintColumnGap = 14;
    static constexpr int kHintKeyHeight = 20;
    static constexpr int kHintKeyGap = 4;
    static constexpr int kHintKeyPad = 12;

    struct HintMetrics { int width = 0, height = 0, key_column = 0; };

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

    static ATOM ensure_box_class() {
        static std::once_flag once;
        static ATOM atom = 0;
        std::call_once(once, [] {
            WNDCLASSEXW wc{};
            wc.cbSize = sizeof(wc);
            wc.lpfnWndProc = &CandidateWindow::candidate_proc;
            wc.hInstance = module;
            wc.hCursor = LoadCursorW(nullptr, IDC_ARROW);
            wc.hbrBackground = GetSysColorBrush(COLOR_BTNFACE);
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
            wc.lpfnWndProc = &CandidateWindow::panel_proc;
            wc.hInstance = module;
            wc.hCursor = LoadCursorW(nullptr, IDC_ARROW);
            wc.lpszClassName = L"NepTypeShortcutPanel";
            atom = RegisterClassExW(&wc);
        });
        return atom;
    }

    static HFONT ui_font(int weight, int height_delta = 0) {
        NONCLIENTMETRICSW metrics{};
        metrics.cbSize = sizeof(metrics);
        if (!SystemParametersInfoW(SPI_GETNONCLIENTMETRICS, sizeof(metrics), &metrics, 0)) return nullptr;
        metrics.lfMessageFont.lfWeight = weight;
        metrics.lfMessageFont.lfHeight += height_delta;
        metrics.lfMessageFont.lfQuality = CLEARTYPE_QUALITY;
        return CreateFontIndirectW(&metrics.lfMessageFont);
    }

    static int text_width(HDC dc, HFONT font, const std::wstring& text) {
        if (!dc || !font || text.empty()) return 0;
        const HGDIOBJ old = SelectObject(dc, font);
        SIZE size{};
        GetTextExtentPoint32W(dc, text.c_str(), static_cast<int>(text.size()), &size);
        SelectObject(dc, old);
        return size.cx;
    }

    static HintMetrics measure_hint(HDC dc, const std::wstring& mode, const std::vector<ShortcutHint>& rows) {
        HintMetrics out;
        HFONT header = ui_font(FW_SEMIBOLD);
        HFONT body = ui_font(FW_NORMAL);
        HFONT key = ui_font(FW_SEMIBOLD, -1);
        if (!header) header = body;
        if (!body) body = header;
        if (!key) key = body;
        int body_width = 0;
        int key_column = 0;
        for (const auto& row : rows) {
            body_width = std::max(body_width, text_width(dc, body, row.text) + 10);
            int keys_width = 0;
            for (std::size_t i = 0; i < row.keys.size(); ++i) {
                if (i) keys_width += kHintKeyGap;
                keys_width += text_width(dc, key, row.keys[i]) + kHintKeyPad;
            }
            key_column = std::max(key_column, keys_width);
        }
        const int header_width = text_width(dc, header, kShortcutPanelTitle);
        const int mode_width = text_width(dc, body, mode);
        const int header_row_width = header_width + (mode.empty() ? 0 : kHintColumnGap + mode_width);
        const int content_width = std::max(key_column + kHintColumnGap + body_width, header_row_width);
        const int rows_height = static_cast<int>(rows.size()) * kHintRowHeight +
            std::max(0, static_cast<int>(rows.size()) - 1) * kHintRowSpacing;
        out.width = content_width + 2 * kHintHPad;
        out.height = 2 * kHintVPad + kHintHeaderHeight + (rows.empty() ? 0 : kHintHeaderGap) + rows_height;
        out.key_column = key_column;
        if (key != body && key != header) DeleteObject(key);
        if (header != body) DeleteObject(header);
        DeleteObject(body);
        return out;
    }

    void show_hint() {
        if (!window_) return;
        const auto rows = shortcut_hints(stop_);
        const std::wstring mode = mode_name(mode_);
        HDC screen = GetDC(nullptr);
        const HintMetrics metrics = measure_hint(screen, mode, rows);
        ReleaseDC(nullptr, screen);
        RECT box{}; GetWindowRect(window_, &box);
        MONITORINFO monitor{}; monitor.cbSize = sizeof(monitor);
        GetMonitorInfoW(MonitorFromWindow(window_, MONITOR_DEFAULTTONEAREST), &monitor);
        const int work_width = static_cast<int>(monitor.rcWork.right - monitor.rcWork.left);
        const int work_height = static_cast<int>(monitor.rcWork.bottom - monitor.rcWork.top);
        const int width = std::max(60, std::min(metrics.width, work_width - 12));
        const int height = std::max(40, std::min(metrics.height, work_height - 12));
        int x = std::max<int>(static_cast<int>(monitor.rcWork.left) + 6, std::min<int>(static_cast<int>(box.left), static_cast<int>(monitor.rcWork.right) - width - 6));
        int y = static_cast<int>(box.bottom) + 8;
        if (y + height > static_cast<int>(monitor.rcWork.bottom) - 6) y = static_cast<int>(box.top) - height - 8;
        y = std::max<int>(static_cast<int>(monitor.rcWork.top) + 6, std::min<int>(y, static_cast<int>(monitor.rcWork.bottom) - height - 6));
        if (!panel_) {
            if (!ensure_panel_class()) return;
            panel_ = CreateWindowExW(WS_EX_TOOLWINDOW | WS_EX_NOACTIVATE | WS_EX_TOPMOST,
                L"NepTypeShortcutPanel", kShortcutPanelTitle, WS_POPUP | WS_BORDER,
                x, y, width, height, window_, nullptr, module, nullptr);
            if (!panel_) return;
            SetWindowLongPtrW(panel_, GWLP_USERDATA, reinterpret_cast<LONG_PTR>(this));
        }
        SetWindowPos(panel_, HWND_TOPMOST, x, y, width, height, SWP_NOACTIVATE | SWP_SHOWWINDOW);
        SetTimer(panel_, kHintTimerId, kHintTimeoutMs, nullptr);
        hint_visible_ = true;
        InvalidateRect(panel_, nullptr, TRUE);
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

    void draw_info_button(const DRAWITEMSTRUCT& dis) {
        HDC dc = dis.hDC;
        const RECT rc = dis.rcItem;
        HBRUSH background = reinterpret_cast<HBRUSH>(SendMessageW(GetParent(dis.hwndItem), WM_CTLCOLORSTATIC,
            reinterpret_cast<WPARAM>(dc), reinterpret_cast<LPARAM>(dis.hwndItem)));
        if (!background) background = GetSysColorBrush(COLOR_WINDOW);
        FillRect(dc, &rc, background);
        const bool active = button_hover_ || button_pressed_;
        const COLORREF glyph = GetSysColor(active ? COLOR_WINDOWTEXT : COLOR_GRAYTEXT);
        if (active) {
            const COLORREF face = GetSysColor(button_pressed_ ? COLOR_BTNSHADOW : COLOR_BTNFACE);
            const HBRUSH fill = CreateSolidBrush(face);
            const HPEN border = CreatePen(PS_SOLID, 1, GetSysColor(COLOR_BTNSHADOW));
            const HGDIOBJ old_brush = SelectObject(dc, fill);
            const HGDIOBJ old_pen = SelectObject(dc, border);
            Ellipse(dc, rc.left + 1, rc.top + 1, rc.right - 1, rc.bottom - 1);
            SelectObject(dc, old_pen); SelectObject(dc, old_brush);
            DeleteObject(border); DeleteObject(fill);
        }
        const HPEN ring = CreatePen(PS_SOLID, 1, active ? glyph : GetSysColor(COLOR_GRAYTEXT));
        const HGDIOBJ old_pen = SelectObject(dc, ring);
        const HGDIOBJ old_brush = SelectObject(dc, GetStockObject(NULL_BRUSH));
        Ellipse(dc, rc.left + 2, rc.top + 2, rc.right - 2, rc.bottom - 2);
        SelectObject(dc, old_brush); SelectObject(dc, old_pen);
        DeleteObject(ring);
        const int cx = (rc.left + rc.right) / 2;
        const int cy = (rc.top + rc.bottom) / 2;
        const HPEN stem = CreatePen(PS_SOLID, 2, glyph);
        const HGDIOBJ stem_old = SelectObject(dc, stem);
        MoveToEx(dc, cx, cy - 1, nullptr);
        LineTo(dc, cx, cy + 5);
        SelectObject(dc, stem_old);
        DeleteObject(stem);
        const HBRUSH dot = CreateSolidBrush(glyph);
        const HGDIOBJ dot_old = SelectObject(dc, dot);
        SelectObject(dc, GetStockObject(NULL_PEN));
        Ellipse(dc, cx - 1, cy - 6, cx + 2, cy - 3);
        SelectObject(dc, dot_old);
        DeleteObject(dot);
    }

    void paint_hint(HWND hwnd) {
        PAINTSTRUCT ps{};
        HDC dc = BeginPaint(hwnd, &ps);
        RECT client{}; GetClientRect(hwnd, &client);
        FillRect(dc, &client, GetSysColorBrush(COLOR_WINDOW));
        SetBkMode(dc, TRANSPARENT);
        const auto rows = shortcut_hints(stop_);
        const std::wstring mode = mode_name(mode_);
        HFONT header = ui_font(FW_SEMIBOLD);
        HFONT body = ui_font(FW_NORMAL);
        HFONT key = ui_font(FW_SEMIBOLD, -1);
        if (!header) header = body;
        if (!body) body = header;
        if (!key) key = body;
        const int mode_width = text_width(dc, body, mode);
        int y = kHintVPad;
        if (header) SelectObject(dc, header);
        SetTextColor(dc, GetSysColor(COLOR_WINDOWTEXT));
        RECT header_rect{kHintHPad, y, client.right - kHintHPad, y + kHintHeaderHeight};
        DrawTextW(dc, kShortcutPanelTitle, -1, &header_rect, DT_LEFT | DT_VCENTER | DT_SINGLELINE | DT_NOPREFIX);
        if (!mode.empty() && body) {
            SelectObject(dc, body);
            SetTextColor(dc, GetSysColor(COLOR_GRAYTEXT));
            RECT mode_rect{client.right - kHintHPad - mode_width, y, client.right - kHintHPad, y + kHintHeaderHeight};
            DrawTextW(dc, mode.c_str(), -1, &mode_rect, DT_RIGHT | DT_VCENTER | DT_SINGLELINE | DT_NOPREFIX);
        }
        const int key_column = [&] {
            int value = 0;
            for (const auto& row : rows) {
                int width = 0;
                for (std::size_t i = 0; i < row.keys.size(); ++i) {
                    if (i) width += kHintKeyGap;
                    width += text_width(dc, key, row.keys[i]) + kHintKeyPad;
                }
                value = std::max(value, width);
            }
            return value;
        }();
        y += kHintHeaderHeight + kHintHeaderGap;
        const HBRUSH key_brush = GetSysColorBrush(COLOR_BTNFACE);
        const HPEN key_pen = CreatePen(PS_SOLID, 1, GetSysColor(COLOR_BTNSHADOW));
        for (const auto& row : rows) {
            int x = kHintHPad;
            if (key) SelectObject(dc, key);
            SetTextColor(dc, GetSysColor(COLOR_WINDOWTEXT));
            for (std::size_t i = 0; i < row.keys.size(); ++i) {
                const int key_width = text_width(dc, key, row.keys[i]) + kHintKeyPad;
                const int key_top = y + (kHintRowHeight - kHintKeyHeight) / 2;
                RECT key_rect{x, key_top, x + key_width, key_top + kHintKeyHeight};
                const HGDIOBJ old_brush = SelectObject(dc, key_brush);
                const HGDIOBJ old_pen = SelectObject(dc, key_pen);
                RoundRect(dc, key_rect.left, key_rect.top, key_rect.right, key_rect.bottom, 6, 6);
                SelectObject(dc, old_pen); SelectObject(dc, old_brush);
                DrawTextW(dc, row.keys[i].c_str(), -1, &key_rect, DT_CENTER | DT_VCENTER | DT_SINGLELINE | DT_NOPREFIX);
                x += key_width + kHintKeyGap;
            }
            if (body) SelectObject(dc, body);
            SetTextColor(dc, GetSysColor(COLOR_WINDOWTEXT));
            RECT text_rect{kHintHPad + key_column + kHintColumnGap, y, client.right - kHintHPad, y + kHintRowHeight};
            DrawTextW(dc, row.text.c_str(), -1, &text_rect, DT_LEFT | DT_VCENTER | DT_SINGLELINE | DT_NOPREFIX | DT_END_ELLIPSIS);
            y += kHintRowHeight + kHintRowSpacing;
        }
        DeleteObject(key_pen);
        if (key != body && key != header) DeleteObject(key);
        if (header != body) DeleteObject(header);
        DeleteObject(body);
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
        if (message == WM_NCDESTROY) SetWindowLongPtrW(hwnd, GWLP_USERDATA, 0);
        return DefWindowProcW(hwnd, message, first, second);
    }

    static LRESULT CALLBACK button_proc(HWND hwnd, UINT message, WPARAM first, LPARAM second) {
        auto* self = reinterpret_cast<CandidateWindow*>(GetWindowLongPtrW(hwnd, GWLP_USERDATA));
        if (!self) return DefWindowProcW(hwnd, message, first, second);
        switch (message) {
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
        if (message == WM_CTLCOLORSTATIC) {
            SetBkColor(reinterpret_cast<HDC>(first), GetSysColor(COLOR_BTNFACE));
            SetTextColor(reinterpret_cast<HDC>(first), GetSysColor(COLOR_WINDOWTEXT));
            return reinterpret_cast<LRESULT>(GetSysColorBrush(COLOR_BTNFACE));
        }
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
    std::vector<std::u16string> shown_;
    bool expanded_ = false;
    CandidateRows rows_;
};
}
