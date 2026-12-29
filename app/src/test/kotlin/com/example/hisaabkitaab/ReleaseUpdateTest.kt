package com.example.hisaabkitaab

import com.example.hisaabkitaab.platform.update.ReleaseUpdate
import org.junit.Assert.*
import org.junit.Test

class ReleaseUpdateTest {
    private val manifest = """
        {"version":"0.7.5","versionCode":15,"minimumSupportedVersionCode":0,
         "minSdk":26,"size":1024,"sha256":"${"a".repeat(64)}"}
    """.trimIndent()

    @Test fun patchOffersAnUpdateOnlyToAnOlderCompatibleInstall() {
        val update = ReleaseUpdate.parse(manifest)
        assertTrue(update.isAvailable(14L, 26))
        assertFalse(update.isAvailable(15L, 36))
        assertFalse(update.isAvailable(16L, 36))
        assertFalse(update.isAvailable(14L, 25))
        assertFalse(update.isRequired(14L, "0.7.4"))
        assertEquals("https://github.com/Ravyn-Labs/Hisaab-Kitaab/releases/download/v0.7.5/HisaabKitaab.apk", update.apkUrl)
    }

    @Test fun aNewMajorVersionOrMinimumVersionMakesAnUpdateRequired() {
        val update = ReleaseUpdate.parse(manifest)
        assertTrue(update.copy(version = "1.0.1").isRequired(14L, "0.7.4"))
        assertFalse(update.copy(version = "1.0.1").isRequired(14L, "1.0.0"))
        assertTrue(update.copy(minimumSupportedVersionCode = 14L).isRequired(13L, "0.7.3"))
        assertFalse(update.copy(minimumSupportedVersionCode = 14L).isRequired(14L, "0.7.4"))
    }

    @Test fun rejectsPrereleasesAndInvalidPackageMetadata() {
        listOf(
            manifest.replace("0.7.5", "0.7.5-beta"),
            manifest.replace("0.7.5", "../0.7.5"),
            manifest.replace("\"minimumSupportedVersionCode\":0", "\"minimumSupportedVersionCode\":16"),
            manifest.replace("\"size\":1024", "\"size\":134217729"),
            manifest.replace("\"minSdk\":26", "\"minSdk\":0"),
            manifest.replace("a".repeat(64), "not-a-checksum"),
        ).forEach { invalid -> assertTrue(runCatching { ReleaseUpdate.parse(invalid) }.isFailure) }
    }
}
