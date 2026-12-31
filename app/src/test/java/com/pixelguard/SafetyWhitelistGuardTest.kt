package com.pixelguard

import com.pixelguard.core.domain.SafetyWhitelistGuard
import com.pixelguard.core.model.WhitelistLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SafetyWhitelistGuardTest {

    private val guard = SafetyWhitelistGuard(
        selfPackageName = "com.pixelguard",
        dynamicSystemCritical = setOf("com.google.android.inputmethod.latin", "com.google.android.dialer")
    )

    @Test
    fun systemLockedPackagesCannotBeOverriddenOrKilled() {
        val critical = listOf(
            "com.pixelguard",
            "com.android.systemui",
            "moe.shizuku.privileged.api",
            "com.google.android.gms",
            "com.google.android.inputmethod.latin"
        )
        for (pkg in critical) {
            val level = guard.resolveWhitelistLevel(pkg, userOverride = "UNPROTECTED")
            assertEquals(WhitelistLevel.L0_SYSTEM_LOCKED, level)
            assertFalse("Must never allow force-stopping $pkg", guard.canForceStop(pkg, level, null))
        }
    }

    @Test
    fun recommendedAppsDefaultToL1AndAllowUserOverride() {
        assertEquals(
            WhitelistLevel.L1_RECOMMENDED,
            guard.resolveWhitelistLevel("jp.naver.line.android", null)
        )
        assertEquals(
            WhitelistLevel.L1_RECOMMENDED,
            guard.resolveWhitelistLevel("com.cathaybk.mymobibank.android", null)
        )
        // User explicitly removing L1 protection
        val removed = guard.resolveWhitelistLevel("jp.naver.line.android", "UNPROTECTED")
        assertEquals(WhitelistLevel.NONE, removed)
        assertTrue(guard.canForceStop("jp.naver.line.android", removed, null))
    }

    @Test
    fun foregroundPackageIsNeverKilledEvenIfNotWhitelisted() {
        val level = guard.resolveWhitelistLevel("com.instagram.android", null)
        assertEquals(WhitelistLevel.NONE, level)
        assertFalse(
            guard.canForceStop(
                packageName = "com.instagram.android",
                whitelistLevel = level,
                topForegroundPackage = "com.instagram.android"
            )
        )
    }

    @Test
    fun hyperOsAndSamsungCriticalPackagesAreSystemLocked() {
        val oemCritical = listOf(
            "com.miui.securitycenter",
            "com.mi.android.globallauncher",
            "com.xiaomi.xmsf",
            "com.miui.powerkeeper",
            "com.sec.android.app.launcher"
        )
        for (pkg in oemCritical) {
            val level = guard.resolveWhitelistLevel(pkg, userOverride = "UNPROTECTED")
            assertEquals("Expected L0 lock for $pkg", WhitelistLevel.L0_SYSTEM_LOCKED, level)
            assertFalse(guard.canForceStop(pkg, level, null))
        }
        assertEquals(WhitelistLevel.L1_RECOMMENDED, guard.resolveWhitelistLevel("com.miui.clock", null))
    }
}
