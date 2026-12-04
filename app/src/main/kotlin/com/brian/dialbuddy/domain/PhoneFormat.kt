package com.brian.dialbuddy.domain

/** National format for a 10-digit number. A leading +1 or 1 is not part of those digits. */
fun formatShownNumber(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return trimmed
    val digits = trimmed.filter { it.isDigit() }
    val national = when {
        digits.length == 10 -> digits
        digits.length == 11 && digits.startsWith('1') -> digits.substring(1)
        else -> return trimmed
    }
    return "(${national.substring(0, 3)}) ${national.substring(3, 6)}-${national.substring(6)}"
}
