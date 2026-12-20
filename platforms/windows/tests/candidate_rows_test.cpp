#include "candidate_rows.h"
#include <cstdio>
#include <cstdlib>

using namespace neptype;
static int failures = 0;
static void expect(bool ok, const char* name) { if (!ok) { std::printf("FAIL %s\n", name); ++failures; } }

int main() {
    auto r = candidate_rows(3, 0, false);
    expect(r.first == 0 && r.count == 3 && r.hidden == 0, "few suggestions all shown");
    expect(candidate_more_line(r, false).empty(), "no chevron when nothing is hidden");
    r = candidate_rows(7, 0, false);
    expect(r.first == 0 && r.count == 4 && r.hidden == 3, "collapsed shows four");
    expect(candidate_more_line(r, false) == L"⌄ 3 more · PgDn: show all", "chevron line counts hidden");
    r = candidate_rows(7, 5, false);
    expect(r.first == 4 && r.count == 3, "selection beyond four pages forward");
    expect(candidate_for_row(r, 7, 0) == 4 && candidate_for_row(r, 7, 3) == 7, "Ctrl+N picks visible rows only");
    r = candidate_rows(7, 6, true);
    expect(r.first == 0 && r.count == 7 && r.hidden == 0, "expanded shows all seven");
    expect(candidate_more_line(r, true) == L"PgUp: fewer", "expanded line");
    r = candidate_rows(12, 10, true);
    expect(r.first == 9 && r.count == 3 && r.hidden == 9, "expanded pages by nine");
    r = candidate_rows(0, 0, true);
    expect(r.count == 0 && r.hidden == 0, "empty");
    r = candidate_rows(5, 9, false);
    expect(r.first == 0, "out-of-range selection falls back to first");
    if (failures) return EXIT_FAILURE;
    std::printf("candidate rows: all checks passed\n");
    return EXIT_SUCCESS;
}
