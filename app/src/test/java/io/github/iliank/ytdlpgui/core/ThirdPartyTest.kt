// Copyright (C) 2026 ilian
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.iliank.ytdlpgui.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ThirdPartyTest {
    private val assets = File("src/main/assets")

    @Test
    fun everyBundledLicenseHasItsText() {
        Licenses.ALL.filter { it.bundled }.forEach { l ->
            val f = File(assets, l.asset!!)
            assertTrue("missing ${f.path}", f.isFile && f.length() > 300)
        }
        val shipped = File(assets, "licenses").list()!!.map { it.removeSuffix(".txt") }.toSet()
        assertEquals("license texts nobody refers to", Licenses.ALL.filter { it.bundled }.map { it.id }.toSet(), shipped)
    }

    @Test
    fun everyComponentNamesItsLicenseAndSource() {
        val all = THIRD_PARTY.flatMap { it.items }
        assertEquals("duplicate entries", all.size, all.map { it.name }.toSet().size)
        all.forEach { c ->
            assertTrue("${c.name}: source must be a web link", c.source.startsWith("http"))
            assertTrue("${c.name}: no license", c.licenses.isNotEmpty() || c.terms == "public domain")
            c.licenses.forEach { assertTrue("${c.name}: ${it.id} not in Licenses.ALL", it in Licenses.ALL) }
        }
        // Copyleft texts must travel with the binaries.
        all.flatMap { it.licenses }.filter { it.id.contains("GPL") || it.id.startsWith("MPL") }.forEach { assertTrue(it.bundled) }
    }
}
