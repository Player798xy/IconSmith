package com.iconsmith.studio.data

enum class PackSlot(
    val index: Int,
    val packageName: String,
    val defaultLabel: String,
) {
    PRIMARY(0, "com.iconsmith.autopack", "IconSmith Auto Pack"),
    SLOT_2(1, "com.iconsmith.autopack.slot2", "IconSmith Pack 2"),
    SLOT_3(2, "com.iconsmith.autopack.slot3", "IconSmith Pack 3"),
    ;

    fun resolvedLabel(customLabels: Map<Int, String>): String =
        customLabels[index]?.trim()?.takeIf { it.isNotEmpty() } ?: defaultLabel

    companion object {
        fun fromIndex(index: Int): PackSlot =
            entries.firstOrNull { it.index == index } ?: PRIMARY
    }
}
