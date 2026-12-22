package com.ward.expensetracker.core.localization

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Validates complete resource parity between the English base resources and the
 * Arabic localization resources.
 *
 * Enforces:
 * 1. Exact string and plural key parity (no missing, no extra keys).
 * 2. Zero duplicate keys within either resource file.
 * 3. Exact placeholder signature parity (argument index, type, and count), safely ignoring '%%'.
 * 4. Android plural quantity validation and locale-appropriate plural form coverage.
 */
class StringResourceParityTest {

    data class Placeholder(
        val index: Int,
        val type: Char,
        val raw: String
    )

    data class ParsedResources(
        val strings: Map<String, String>,
        val duplicateStrings: List<String>,
        val plurals: Map<String, Map<String, String>>,
        val duplicatePlurals: List<String>
    )

    companion object {
        private val VALID_PLURAL_QUANTITIES = setOf("zero", "one", "two", "few", "many", "other")
        private val PLACEHOLDER_REGEX = Regex("%(?:(\\d+)\\$)?([-#+ 0,(<]*)?(\\d+)?(?:\\.(\\d+))?([a-zA-Z%])")

        private fun resolveResourceFile(relativePath: String): File {
            val candidatePaths = listOf(
                File(relativePath),
                File("app", relativePath),
                File("../app", relativePath)
            )
            return candidatePaths.firstOrNull { it.isFile && it.exists() }
                ?: error("Could not locate resource file: $relativePath across candidate paths: $candidatePaths")
        }

        private fun parseXmlResources(file: File): ParsedResources {
            val factory = DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = false
                isValidating = false
            }
            val builder = factory.newDocumentBuilder()
            val document = builder.parse(file)
            val root = document.documentElement
            assertEquals(
                "Root element of ${file.name} must be <resources>",
                "resources",
                root.nodeName
            )

            val strings = mutableMapOf<String, String>()
            val duplicateStrings = mutableListOf<String>()
            val plurals = mutableMapOf<String, Map<String, String>>()
            val duplicatePlurals = mutableListOf<String>()

            val children = root.childNodes
            for (i in 0 until children.length) {
                val node = children.item(i)
                if (node.nodeType != Node.ELEMENT_NODE) continue
                val element = node as Element

                when (element.nodeName) {
                    "string" -> {
                        val name = element.getAttribute("name")
                        assertTrue("String element must have a non-empty 'name' attribute in ${file.name}", name.isNotBlank())
                        val value = element.textContent
                        if (strings.containsKey(name)) {
                            duplicateStrings.add(name)
                        } else {
                            strings[name] = value
                        }
                    }

                    "plurals" -> {
                        val name = element.getAttribute("name")
                        assertTrue("Plural element must have a non-empty 'name' attribute in ${file.name}", name.isNotBlank())
                        val items = mutableMapOf<String, String>()
                        val itemNodes = element.getElementsByTagName("item")
                        for (j in 0 until itemNodes.length) {
                            val itemElem = itemNodes.item(j) as Element
                            val quantity = itemElem.getAttribute("quantity")
                            assertTrue(
                                "Invalid quantity '$quantity' in plural '$name' in ${file.name}",
                                quantity in VALID_PLURAL_QUANTITIES
                            )
                            items[quantity] = itemElem.textContent
                        }
                        if (plurals.containsKey(name)) {
                            duplicatePlurals.add(name)
                        } else {
                            plurals[name] = items
                        }
                    }
                }
            }

            return ParsedResources(
                strings = strings,
                duplicateStrings = duplicateStrings,
                plurals = plurals,
                duplicatePlurals = duplicatePlurals
            )
        }

        fun extractPlaceholders(text: String): List<Placeholder> {
            var implicitIndex = 1
            return PLACEHOLDER_REGEX.findAll(text).mapNotNull { match ->
                val raw = match.value
                if (raw == "%%") return@mapNotNull null // Ignored escaped percent signs

                val explicitIndex = match.groupValues[1].toIntOrNull()
                val type = match.groupValues[5].first()
                val index = explicitIndex ?: implicitIndex++
                Placeholder(index = index, type = type, raw = raw)
            }.toList()
        }
    }

    private val englishFile: File by lazy { resolveResourceFile("src/main/res/values/strings.xml") }
    private val arabicFile: File by lazy { resolveResourceFile("src/main/res/values-ar/strings.xml") }

    private val englishResources: ParsedResources by lazy { parseXmlResources(englishFile) }
    private val arabicResources: ParsedResources by lazy { parseXmlResources(arabicFile) }

    @Test
    fun testResourceFilesExistAndParse() {
        assertTrue("English strings.xml should exist", englishFile.exists())
        assertTrue("Arabic strings.xml should exist", arabicFile.exists())
        assertTrue("English resources should contain strings", englishResources.strings.isNotEmpty())
        assertTrue("Arabic resources should contain strings", arabicResources.strings.isNotEmpty())
    }

    @Test
    fun testNoDuplicateResourceKeysInEitherFile() {
        if (englishResources.duplicateStrings.isNotEmpty() || englishResources.duplicatePlurals.isNotEmpty()) {
            fail("Duplicate keys found in English strings.xml: strings=${englishResources.duplicateStrings}, plurals=${englishResources.duplicatePlurals}")
        }
        if (arabicResources.duplicateStrings.isNotEmpty() || arabicResources.duplicatePlurals.isNotEmpty()) {
            fail("Duplicate keys found in Arabic strings.xml: strings=${arabicResources.duplicateStrings}, plurals=${arabicResources.duplicatePlurals}")
        }
    }

    @Test
    fun testExactStringKeyParity() {
        val englishKeys = englishResources.strings.keys
        val arabicKeys = arabicResources.strings.keys

        val missingInArabic = englishKeys - arabicKeys
        val extraInArabic = arabicKeys - englishKeys

        val errorMessage = buildString {
            if (missingInArabic.isNotEmpty()) {
                appendLine("Missing Arabic translations for string keys (${missingInArabic.size}): $missingInArabic")
            }
            if (extraInArabic.isNotEmpty()) {
                appendLine("Unexpected extra Arabic string keys (${extraInArabic.size}): $extraInArabic")
            }
        }

        assertTrue(errorMessage, missingInArabic.isEmpty() && extraInArabic.isEmpty())
        assertEquals("String resource count must match exactly between languages", englishKeys.size, arabicKeys.size)
    }

    @Test
    fun testExactPluralKeyParity() {
        val englishPluralKeys = englishResources.plurals.keys
        val arabicPluralKeys = arabicResources.plurals.keys

        val missingInArabic = englishPluralKeys - arabicPluralKeys
        val extraInArabic = arabicPluralKeys - englishPluralKeys

        val errorMessage = buildString {
            if (missingInArabic.isNotEmpty()) {
                appendLine("Missing Arabic plural keys (${missingInArabic.size}): $missingInArabic")
            }
            if (extraInArabic.isNotEmpty()) {
                appendLine("Unexpected extra Arabic plural keys (${extraInArabic.size}): $extraInArabic")
            }
        }

        assertTrue(errorMessage, missingInArabic.isEmpty() && extraInArabic.isEmpty())
        assertEquals("Plural resource count must match exactly between languages", englishPluralKeys.size, arabicPluralKeys.size)
    }

    @Test
    fun testStringFormatPlaceholderParity() {
        val failures = mutableListOf<String>()

        for ((key, enText) in englishResources.strings) {
            val arText = arabicResources.strings[key] ?: continue
            val enPlaceholders = extractPlaceholders(enText).sortedBy { it.index }
            val arPlaceholders = extractPlaceholders(arText).sortedBy { it.index }

            val enSignatures = enPlaceholders.map { "${it.index}:${it.type}" }
            val arSignatures = arPlaceholders.map { "${it.index}:${it.type}" }

            if (enSignatures != arSignatures) {
                failures.add(
                    "Key: '$key'\n" +
                    "  English text: \"$enText\" -> placeholders: $enSignatures\n" +
                    "  Arabic text:  \"$arText\" -> placeholders: $arSignatures"
                )
            }
        }

        if (failures.isNotEmpty()) {
            fail("Format placeholder parity failures in strings (${failures.size}):\n" + failures.joinToString("\n\n"))
        }
    }

    @Test
    fun testPluralPlaceholderAndQuantityIntegrity() {
        val failures = mutableListOf<String>()

        for ((key, enItems) in englishResources.plurals) {
            val arItems = arabicResources.plurals[key]
            if (arItems == null) {
                failures.add("Missing Arabic plural: '$key'")
                continue
            }

            // Arabic should define appropriate plural quantities for natural grammar
            val requiredArabicForms = setOf("one", "other")
            val missingForms = requiredArabicForms - arItems.keys
            if (missingForms.isNotEmpty()) {
                failures.add("Plural '$key' in Arabic is missing standard quantities: $missingForms")
            }

            // Extract expected placeholder signatures from the English plural
            val enSample = enItems["other"] ?: enItems.values.firstOrNull() ?: ""
            val expectedSignatures = extractPlaceholders(enSample).map { "${it.index}:${it.type}" }.toSet()

            for ((quantity, arText) in arItems) {
                val arPlaceholders = extractPlaceholders(arText)
                val arSignatures = arPlaceholders.map { "${it.index}:${it.type}" }

                // Any placeholder in an Arabic item must match one of the expected types for that argument
                for (sig in arSignatures) {
                    if (sig !in expectedSignatures) {
                        failures.add(
                            "Plural '$key' [quantity='$quantity'] has unexpected placeholder '$sig' in \"$arText\". Expected among: $expectedSignatures"
                        )
                    }
                }

                // For 'other', 'many', and 'few', format placeholders must be present if expected by the plural
                if (quantity in setOf("few", "many", "other") && expectedSignatures.isNotEmpty() && arSignatures.isEmpty()) {
                    failures.add(
                        "Plural '$key' [quantity='$quantity'] must include format argument in \"$arText\""
                    )
                }
            }
        }

        if (failures.isNotEmpty()) {
            fail("Plural parity failures (${failures.size}):\n" + failures.joinToString("\n\n"))
        }
    }

    @Test
    fun testEscapedPercentSignsDoNotCountAsPlaceholders() {
        val sample = "50%% discount for account %1\$s"
        val placeholders = extractPlaceholders(sample)
        assertEquals(1, placeholders.size)
        assertEquals(1, placeholders[0].index)
        assertEquals('s', placeholders[0].type)
    }
}
