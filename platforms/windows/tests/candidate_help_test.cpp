#include "candidate_help.h"
#include <cstdio>
#include <cstdlib>

using namespace neptype;
static int failures = 0;
static void expect(bool ok, const char* name) { if (!ok) { std::printf("FAIL %s\n", name); ++failures; } }

int main() {
    const auto hints = shortcut_hints(false);
    expect(hints.size() == 5, "five suggestion shortcuts");
    expect(hints[0] == (ShortcutHint{{L"Space"}, L"Accept highlighted word"}), "space accepts highlighted word");
    expect(hints[1] == (ShortcutHint{{L"↑", L"↓"}, L"Choose suggestion"}), "arrows choose suggestion");
    expect(hints[2] == (ShortcutHint{{L"Ctrl+1–9"}, L"Pick suggestion directly"}), "Ctrl+1-9 picks directly");
    expect(hints[3] == (ShortcutHint{{L"Esc"}, L"Keep Roman"}), "escape keeps Roman");
    expect(hints[4] == (ShortcutHint{{L"Ctrl+Shift+Space"}, L"English on/off"}), "mode shortcut is in panel");
    bool has_english = false;
    for (const auto& row : hints) for (const auto& key : row.keys) has_english = has_english || key == L"Ctrl+Shift+Space";
    expect(has_english, "panel names Ctrl+Shift+Space");
    const auto stop = shortcut_hints(true);
    expect(stop.size() == 2, "two stop shortcuts");
    expect(stop[0] == (ShortcutHint{{L"↑", L"↓"}, L"Choose । or ."}), "stop arrows choose mark");
    expect(stop[1] == (ShortcutHint{{L"Esc"}, L"Close"}), "stop escape closes");
    expect(std::wstring(kShortcutPanelTitle) == L"Shortcut keys", "panel title");
    const auto accessible = shortcut_hints_accessible(false, L"Nepali + EN");
    expect(accessible.find(L"Shortcut keys, Nepali + EN") == 0, "accessible starts with title and mode");
    expect(accessible.find(L"Space: Accept highlighted word") != std::wstring::npos, "accessible names space");
    expect(accessible.find(L"Ctrl+1–9: Pick suggestion directly") != std::wstring::npos, "accessible names direct pick");
    expect(accessible.find(L"Ctrl+Shift+Space: English on/off") != std::wstring::npos, "accessible names mode shortcut");
    if (failures) return EXIT_FAILURE;
    std::printf("candidate help: all checks passed\n");
    return EXIT_SUCCESS;
}
