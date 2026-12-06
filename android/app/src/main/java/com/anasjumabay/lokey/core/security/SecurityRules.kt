package com.anasjumabay.lokey.core.security

/** Общие правила формата для PIN «под принуждением». */
object SecurityRules {
    const val DURESS_PIN_LENGTH = 6

    /** Ровно 6 ASCII-цифр. */
    fun isDuressPINFormatValid(pin: String): Boolean =
        pin.length == DURESS_PIN_LENGTH && pin.all { it in '0'..'9' }
}
