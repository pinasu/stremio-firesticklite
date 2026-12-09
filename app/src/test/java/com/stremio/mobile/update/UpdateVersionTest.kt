package com.stremio.mobile.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateVersionTest {
    @Test
    fun extractsVersionFromFireTvTag() {
        assertEquals("1.2.3", UpdateVersion.extract("firetv-v1.2.3"))
        assertEquals("0.1.42", UpdateVersion.extract("v0.1.42"))
        assertEquals("10.20.30", UpdateVersion.extract("10.20.30"))
    }

    @Test
    fun extractReturnsNullWithoutThreeComponents() {
        assertNull(UpdateVersion.extract("firetv-v1.2"))
        assertNull(UpdateVersion.extract("nightly"))
    }

    @Test
    fun fireTvTagNewerThanInstalledVersionIsAnUpdate() {
        assertTrue(UpdateVersion.isNewer("firetv-v1.2.3", "1.2.2"))
        assertTrue(UpdateVersion.isNewer("firetv-v0.1.10", "0.1.9"))
        assertTrue(UpdateVersion.isNewer("firetv-v2.0.0", "1.99.99"))
    }

    @Test
    fun sameOrOlderVersionIsNotAnUpdate() {
        assertFalse(UpdateVersion.isNewer("firetv-v1.2.3", "1.2.3"))
        assertFalse(UpdateVersion.isNewer("firetv-v1.2.3", "1.3.0"))
        assertFalse(UpdateVersion.isNewer("firetv-v1.2", "0.0.1"))
    }

    @Test
    fun unparsableInstalledVersionIsOlder() {
        assertTrue(UpdateVersion.isNewer("firetv-v0.0.1", "dev"))
        assertEquals(0, UpdateVersion.compare("x", "y"))
    }
}

class UpdateChecksumTest {
    private val hash = "a".repeat(64)
    private val apk = "StremioMobile-v1.2.3-armeabi-v7a-release.apk"

    @Test
    fun findsHashForApkInSha256sumOutput() {
        assertEquals(hash, UpdateChecksum.find("$hash  $apk\n", apk))
        assertEquals(hash, UpdateChecksum.find("$hash *$apk", apk))
        assertEquals(hash, UpdateChecksum.find("${hash.uppercase()}  $apk", apk))
    }

    @Test
    fun missingOrInvalidLineReturnsNull() {
        assertNull(UpdateChecksum.find("", apk))
        assertNull(UpdateChecksum.find("$hash  other.apk", apk))
        assertNull(UpdateChecksum.find("$hash  prefix-$apk", apk))
        assertNull(UpdateChecksum.find("abc  $apk", apk))
    }
}
