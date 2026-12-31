package com.ras4ek.ras4code

import java.util.Locale

/** Russian for phones set to Russian (and close languages), English for everyone else. */
object Lang {
    private val russian = setOf("ru", "uk", "be", "kk")
    val ru: Boolean = Locale.getDefault().language in russian
}

fun tr(ru: String, en: String): String = if (Lang.ru) ru else en
