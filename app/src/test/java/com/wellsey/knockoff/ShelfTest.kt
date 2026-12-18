package com.wellsey.knockoff

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShelfTest {
    private fun asset(name: String) = Asset(name, "https://example.test/$name", 1, "")

    @Test fun readsEveryTagStyle() {
        assertEquals("0.1.42", Shelf.versionOf("v0.1.42"))
        assertEquals("1.0.7", Shelf.versionOf("android-v1.0.7"))
        assertEquals("1.0.7", Shelf.versionOf("android-1.0.7"))
        assertNull(Shelf.versionOf("android-latest"))
    }

    @Test fun comparesByNumberNotText() {
        assertTrue(Shelf.isNewer("0.1.10", "0.1.9"))
        assertFalse(Shelf.isNewer("0.1.9", "0.1.9"))
        assertFalse(Shelf.isNewer("1.2", "1.2.0"))
        assertFalse(Shelf.isNewer("0.1.9", "0.1.10"))
        assertTrue(Shelf.isNewer("1.0.0", "0.9.99"))
    }

    @Test fun picksTheRightFile() {
        assertEquals("Tinto-1.2.0.apk", Shelf.pickApk(listOf(asset("Tinto-Setup-1.2.0.exe"), asset("Tinto-1.2.0-test.apk"), asset("Tinto-1.2.0.apk")))?.name)
        assertEquals("a-arm64-v8a.apk", Shelf.pickApk(listOf(asset("a-x86_64.apk"), asset("a-universal.apk"), asset("a-arm64-v8a.apk")))?.name)
        assertNull(Shelf.pickApk(listOf(asset("Tinto-1.2.0-test.apk"), asset("latest.yml"))))
    }

    @Test fun findsPackageNames() {
        assertEquals("com.wellsey.rudder", Shelf.packageFrom("""        applicationId = "com.wellsey.rudder""""))
        assertEquals("com.a.b", Shelf.packageFrom("applicationId 'com.a.b'"))
        assertNull(Shelf.packageFrom("plugins { }"))
    }

    @Test fun tidiesNotesAndCommits() {
        assertEquals("", Shelf.cleanNotes("Built from abc1234. On your phone, tap Rudder.apk below to download and install."))
        assertEquals("Fixed the thing", Shelf.cleanNotes("Fixed the thing\nBuilt from abc1234."))
        assertEquals(listOf("Newest", "Oldest"), Shelf.changes(listOf("Oldest\n\nlong body", "Merge pull request #1", "Newest")))
    }

    @Test fun findsIconsInReadmes() {
        val base = "https://raw.test/x/HEAD/"
        assertEquals(base + "docs/icon.png", Shelf.iconFrom("""<img src="https://img.shields.io/badge.png"><img src="docs/icon.png" width="9">""", base))
        assertNull(Shelf.iconFrom("![shot](docs/home.png)", base))
    }

    @Test fun formatsSizes() {
        assertEquals("4.2 MB", Shelf.megabytes(4_210_000))
        assertEquals("48 MB", Shelf.megabytes(48_200_000))
    }
}
