package com.cryptogrid.browser

enum class LayoutMode(val id: String, val visibleCount: Int, val label: String) {
    SINGLE("single", 1, "1 Full"),
    SPLIT_VERTICAL("split_v", 2, "2 Top/Bottom"),
    SPLIT_HORIZONTAL("split_h", 2, "2 Side/Side"),
    TRIPLE_TOP_MAIN("triple", 3, "3 Split"),
    GRID_2X2("grid_4", 4, "4 Grid (2×2)");

    companion object {
        fun fromId(id: String?): LayoutMode {
            return entries.firstOrNull { it.id == id } ?: GRID_2X2
        }
    }
}
