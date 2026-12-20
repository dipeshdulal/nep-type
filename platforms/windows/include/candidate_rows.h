#pragma once
#include <cstddef>
#include <string>

namespace neptype {
// Which suggestions the Windows candidate window lists. Collapsed it shows 4 rows
// and a "⌄ N more" line; PgDn expands it to 9 rows. Rows page so the selected
// suggestion is always on screen. Ctrl+1..9 choose the visible rows in order.
struct CandidateRows {
    std::size_t first = 0;   // index of the first visible suggestion
    std::size_t count = 0;   // visible rows
    std::size_t hidden = 0;  // suggestions not on screen
};

constexpr std::size_t kCollapsedRows = 4;
constexpr std::size_t kExpandedRows = 9;

inline CandidateRows candidate_rows(std::size_t total, std::size_t selected, bool expanded) {
    const std::size_t page = expanded ? kExpandedRows : kCollapsedRows;
    CandidateRows rows;
    if (total == 0) return rows;
    if (selected >= total) selected = 0;
    rows.first = (selected / page) * page;
    rows.count = total - rows.first < page ? total - rows.first : page;
    rows.hidden = total - rows.count;
    return rows;
}

// The line under the rows: how to see more, or how to go back to fewer.
inline std::wstring candidate_more_line(const CandidateRows& rows, bool expanded) {
    if (expanded) return rows.hidden ? L"PgUp: fewer  ·  ↓: " + std::to_wstring(rows.hidden) + L" more" : L"PgUp: fewer";
    return rows.hidden ? L"⌄ " + std::to_wstring(rows.hidden) + L" more · PgDn: show all" : L"";
}

// The suggestion index Ctrl+N (0-based n) picks, or `total` when that row is empty.
inline std::size_t candidate_for_row(const CandidateRows& rows, std::size_t total, std::size_t n) {
    return n < rows.count ? rows.first + n : total;
}
}
