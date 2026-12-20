#pragma once
#include <cstddef>
#include <string>
#include <vector>

namespace neptype {
// One line of the shortcut info panel opened from the suggestion box.
struct ShortcutHint {
    std::vector<std::wstring> keys;
    std::wstring text;
    bool operator==(const ShortcutHint& other) const { return keys == other.keys && text == other.text; }
};

constexpr const wchar_t* kShortcutPanelTitle = L"Shortcut keys";

// The suggestion box shows only choices and the hidden-count line; the key help
// lives in this panel. `stop` is the special full-stop choice (। or .).
inline std::vector<ShortcutHint> shortcut_hints(bool stop) {
    if (stop) {
        return {
            ShortcutHint{{L"↑", L"↓"}, L"Choose । or ."},
            ShortcutHint{{L"Esc"}, L"Close"},
        };
    }
    return {
        ShortcutHint{{L"Space"}, L"Accept highlighted word"},
        ShortcutHint{{L"↑", L"↓"}, L"Choose suggestion"},
        ShortcutHint{{L"Ctrl+1–9"}, L"Pick suggestion directly"},
        ShortcutHint{{L"Esc"}, L"Keep Roman"},
        ShortcutHint{{L"Ctrl+Shift+Space"}, L"English on/off"},
    };
}

// Accessible description of the panel, also used by tests and Narrator.
inline std::wstring shortcut_hints_accessible(bool stop, const std::wstring& mode) {
    std::wstring text = kShortcutPanelTitle;
    if (!mode.empty()) text += L", " + mode;
    for (const auto& row : shortcut_hints(stop)) {
        text += L"; ";
        for (std::size_t i = 0; i < row.keys.size(); ++i) {
            if (i) text += L" ";
            text += row.keys[i];
        }
        text += L": " + row.text;
    }
    return text;
}
}
