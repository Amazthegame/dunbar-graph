package com.example.dunbargraph

import android.database.sqlite.SQLiteDatabase
import java.io.File

/**
 * Shared canary definitions and scanning utilities for automated privacy leak detection.
 * Reused across PrivacyLeakTest and ResearchExportTest.
 */
object CanaryScanner {

    // CANARIES: Fake personal data with unusual characters, various formats, emails, URIs, notes
    val canaries: List<String> = listOf(
        "Dr. Zoë François-Smith",
        "Jane Doe-O'Connor",
        "María Núñez",
        "+1 (555) 234-5678",
        "07123456789",
        "canary.test@dunbargraph.example",
        "content://contacts/lookup/canary_12345/42",
        "CONFIDENTIAL_MEETING_NOTES_ALPHA"
    )

    /**
     * Builds all search tokens: raw string, lowercase, reversed, and digits-only (for numbers).
     */
    fun buildCanaryTokens(): Set<String> {
        val tokens = mutableSetOf<String>()
        for (c in canaries) {
            tokens.add(c)
            tokens.add(c.lowercase())
            tokens.add(c.reversed())
            tokens.add(c.reversed().lowercase())
            val digitsOnly = c.filter { it.isDigit() }
            if (digitsOnly.length >= 7) {
                tokens.add(digitsOnly)
                tokens.add(digitsOnly.reversed())
            }
        }
        return tokens
    }

    /**
     * Deep scanner: scans a text payload for occurrences of any canary token.
     */
    fun scanText(text: String, tokens: Set<String>, location: String): List<String> {
        val leaks = mutableListOf<String>()
        val textLower = text.lowercase()
        for (token in tokens) {
            if (text.contains(token) || textLower.contains(token.lowercase())) {
                leaks.add("LEAK DETECTED at [$location]: found token '$token'")
            }
        }
        return leaks
    }

    /**
     * Scans raw file bytes for ASCII/UTF-8 byte sequences of any canary token.
     */
    fun scanFileBytes(file: File, tokens: Set<String>): List<String> {
        if (!file.exists() || !file.isFile) return emptyList()
        val bytes = file.readBytes()
        return scanBytes(bytes, tokens, "file [${file.name}]")
    }

    /**
     * Scans in-memory raw bytes for ASCII/UTF-8 byte sequences of any canary token.
     */
    fun scanBytes(bytes: ByteArray, tokens: Set<String>, location: String): List<String> {
        val leaks = mutableListOf<String>()
        val fileContentString = String(bytes, Charsets.ISO_8859_1) // Preserves 1:1 byte mapping
        val fileContentUtf8 = String(bytes, Charsets.UTF_8)

        for (token in tokens) {
            if (fileContentString.contains(token) || fileContentUtf8.contains(token)) {
                leaks.add("RAW BYTE LEAK DETECTED at [$location]: found token '$token'")
            }
        }
        return leaks
    }

    /**
     * Scans all rows and columns of all tables in an SQLite database using SELECT *.
     */
    fun scanDatabaseTables(dbFile: File, tokens: Set<String>): List<String> {
        if (!dbFile.exists()) return emptyList()
        val leaks = mutableListOf<String>()
        val db = SQLiteDatabase.openDatabase(dbFile.absolutePath, null, SQLiteDatabase.OPEN_READONLY)
        try {
            val tablesCursor = db.rawQuery(
                "SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%' AND name NOT LIKE 'android_%'",
                null
            )
            val tableNames = mutableListOf<String>()
            while (tablesCursor.moveToNext()) {
                tableNames.add(tablesCursor.getString(0))
            }
            tablesCursor.close()

            for (tableName in tableNames) {
                val cursor = db.rawQuery("SELECT * FROM `$tableName`", null)
                val columnCount = cursor.columnCount
                val columnNames = cursor.columnNames
                while (cursor.moveToNext()) {
                    for (i in 0 until columnCount) {
                        val colName = columnNames[i]
                        val valueStr = cursor.getString(i) ?: continue
                        for (token in tokens) {
                            if (valueStr.contains(token) || valueStr.lowercase().contains(token.lowercase())) {
                                leaks.add("TABLE LEAK in table [$tableName.$colName]: found token '$token' in value '$valueStr'")
                            }
                        }
                    }
                }
                cursor.close()
            }
        } finally {
            db.close()
        }
        return leaks
    }
}
