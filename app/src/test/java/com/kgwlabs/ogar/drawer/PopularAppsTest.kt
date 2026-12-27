package com.kgwlabs.ogar.drawer

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/** Checks grouping on a long list of popular apps, with the categories their authors declare. */
class PopularAppsTest {
    private data class Expected(val topic: String, val app: AppEntry)

    private fun read(text: String) = text.lines()
        .filter { it.isNotBlank() && !it.startsWith("#") }
        .map { line ->
            val (topic, label, packageName, category) = line.split('|')
            Expected(topic, AppEntry(packageName, "Main", label, systemCategory = category.toInt()))
        }

    @Test
    fun `popular apps go to the right folders`() {
        val all = read(checkNotNull(javaClass.getResource("/popular_apps.txt")).readText())
        val wrong = mutableListOf<String>()
        val missing = mutableListOf<String>()
        for ((topic, app) in all) {
            val found = findTopic(app)?.name ?: "LOOSE"
            when {
                found == topic -> Unit
                found == "LOOSE" -> missing += "${app.label} should be $topic"
                else -> wrong += "${app.label} is $found, should be $topic"
            }
        }
        val folders = suggestFolders(arrange(all.map { it.app }, Layout()))
        File("build/grouping.txt").writeText(
            "apps ${all.size}, wrong ${wrong.size}, left out ${missing.size}\n" + (wrong + missing).joinToString("\n") +
                "\n\n" + folders.joinToString("\n") { "${it.topic} ${it.apps.size}: " + it.apps.joinToString { app -> app.label } },
        )
        assertTrue("Wrong folders: $wrong", wrong.size <= all.size / 50)
        assertTrue("Left out: $missing", missing.size <= all.size / 10)
        assertTrue(folders.maxOf { it.apps.size } <= 20)
    }
}
