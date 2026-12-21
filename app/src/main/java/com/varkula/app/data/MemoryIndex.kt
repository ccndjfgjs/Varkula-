package com.varkula.app.data

/**
 * Разбор поискового запроса и выражение для FTS4.
 * Чистые функции без Android — проверяются JVM-тестами.
 */

/** Слова запроса: нижний регистр, только буквы и цифры, длина от 2, без повторов. */
fun memoryQueryWords(query: String): List<String> =
    Regex("[\\p{L}\\p{N}]+")
        .findAll(query.lowercase())
        .map { it.value }
        .filter { it.length >= 2 }
        .distinct()
        .toList()

/**
 * FTS4 MATCH-выражение: каждое слово как префикс `слово*`, через OR.
 * FTS4 не понимает `"слово"*`; кириллица не сворачивается — текст и слова хранятся в нижнем регистре.
 */
fun memoryMatchExpression(words: List<String>): String =
    words.joinToString(" OR ") { "$it*" }
