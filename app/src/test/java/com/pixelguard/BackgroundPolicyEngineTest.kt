package com.pixelguard

import com.pixelguard.core.domain.BackgroundPolicyEngine
import com.pixelguard.core.domain.SafetyWhitelistGuard
import com.pixelguard.core.model.StandbyBucket
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackgroundPolicyEngineTest {

    @Test
    fun policyModificationsSnapshotOriginalsAndRestoreCleanly() = runTest {
        val fake = FakePrivilegedExecutor().apply {
            bgRestrictions["com.shopee.tw"] = false
            buckets["com.shopee.tw"] = StandbyBucket.FREQUENT
        }
        val dao = InMemoryAppPolicyDao()
        val guard = SafetyWhitelistGuard("com.pixelguard")
        val engine = BackgroundPolicyEngine(fake, dao, guard)

        // Apply strict power saving policy
        assertTrue(engine.setBackgroundRestriction("com.shopee.tw", true).first)
        assertTrue(engine.setStandbyBucket("com.shopee.tw", StandbyBucket.RESTRICTED).first)
        assertEquals(true, fake.bgRestrictions["com.shopee.tw"])
        assertEquals(StandbyBucket.RESTRICTED, fake.buckets["com.shopee.tw"])

        // Snapshot saved original values
        val stored = dao.getByPackage("com.shopee.tw")!!
        assertEquals(false, stored.originalBgRestricted)
        assertEquals(StandbyBucket.FREQUENT.name, stored.originalBucket)
        assertTrue(stored.modifiedByPixelGuard)

        // Restore all defaults
        val restoredCount = engine.restoreAllDefaults()
        assertEquals(1, restoredCount)
        assertEquals(false, fake.bgRestrictions["com.shopee.tw"])
        assertEquals(StandbyBucket.FREQUENT, fake.buckets["com.shopee.tw"])
        assertFalse(dao.getByPackage("com.shopee.tw")!!.modifiedByPixelGuard)
    }

    @Test
    fun forceStopAndLockAndUnlockRestoresOriginalState() = runTest {
        val fake = FakePrivilegedExecutor().apply {
            bgRestrictions["com.instagram.android"] = false
            buckets["com.instagram.android"] = StandbyBucket.ACTIVE
        }
        val dao = InMemoryAppPolicyDao()
        val guard = SafetyWhitelistGuard("com.pixelguard")
        val engine = BackgroundPolicyEngine(fake, dao, guard)

        val lockRes = engine.forceStopAndLock("com.instagram.android")
        assertTrue(lockRes.success)
        assertTrue(dao.getByPackage("com.instagram.android")!!.isDeepLocked)
        assertEquals(StandbyBucket.RESTRICTED, fake.buckets["com.instagram.android"])
        assertEquals(true, fake.bgRestrictions["com.instagram.android"])
        assertEquals(true, fake.wakeLockRestrictions["com.instagram.android"])

        val unlockedCount = engine.unlockAllLocked()
        assertEquals(1, unlockedCount)
        assertFalse(dao.getByPackage("com.instagram.android")!!.isDeepLocked)
        assertEquals(StandbyBucket.ACTIVE, fake.buckets["com.instagram.android"])
        assertEquals(false, fake.bgRestrictions["com.instagram.android"])
        assertEquals(false, fake.wakeLockRestrictions["com.instagram.android"])
    }

    @Test
    fun systemLockedPackageRejectsPolicyChangesAndLock() = runTest {
        val fake = FakePrivilegedExecutor()
        val dao = InMemoryAppPolicyDao()
        val guard = SafetyWhitelistGuard("com.pixelguard")
        val engine = BackgroundPolicyEngine(fake, dao, guard)

        val (ok, _) = engine.setBackgroundRestriction("moe.shizuku.privileged.api", true)
        assertFalse(ok)
        assertFalse(engine.forceStopAndLock("moe.shizuku.privileged.api").success)
        assertTrue(fake.bgRestrictions.isEmpty())
        assertTrue(fake.lockedPackages.isEmpty())
    }
}
