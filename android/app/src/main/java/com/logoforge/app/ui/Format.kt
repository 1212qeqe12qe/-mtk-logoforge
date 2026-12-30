package com.logoforge.app.ui

import java.util.Locale

fun fmtBytes(v: Int): String = when {
    v >= 1024 * 1024 -> String.format(Locale.US, "%.2f MB", v / 1048576.0)
    v >= 1024 -> String.format(Locale.US, "%.1f KB", v / 1024.0)
    else -> "$v B"
}

fun fmtHex(v: Int): String = "0x" + Integer.toHexString(v).uppercase(Locale.US)

fun fmtDim(w: Int, h: Int): String = "$w × $h"

fun budgetLabel(kb: Int): String = when {
    kb >= 1024 -> String.format(Locale.US, "%.0f MB", kb / 1024f)
    else -> "$kb KB"
}
