package com.pixelguard.core.domain

import com.pixelguard.core.data.AppPolicyDao
import com.pixelguard.core.data.AppPolicyEntity
import com.pixelguard.core.model.ExecTrack
import com.pixelguard.core.model.ManagedAppInfo
import com.pixelguard.core.model.PrivilegedCommandResult
import com.pixelguard.core.model.StandbyBucket
import com.pixelguard.core.model.WhitelistLevel
import com.pixelguard.core.shizuku.PrivilegedExecutor

/**
 * Root-cause power saver managing AppOps (`RUN_ANY_IN_BACKGROUND`, `WAKE_LOCK`),
 * Android App Standby Buckets, and Deep Force-Stop & Lock with lossless original-state
 * snapshots for single-app unlock or one-tap global restore.
 */
class BackgroundPolicyEngine(
    private val executor: PrivilegedExecutor,
    private val policyDao: AppPolicyDao,
    private val safetyGuard: SafetyWhitelistGuard
) {

    companion object {
        val HIGH_DRAIN_CATEGORIES = setOf("社群", "電商/外送", "影音")
    }

    suspend fun setBackgroundRestriction(packageName: String, restricted: Boolean): Pair<Boolean, String> {
        if (safetyGuard.isSystemLocked(packageName)) {
            return false to "L0 系統核心不可修改背景執行權限"
        }
        val existing = ensureSnapshot(packageName)
        val res = executor.setBackgroundRestricted(packageName, restricted)
        if (!res.success) {
            return false to (res.errorMessage ?: "無法套用 AppOps 背景限制")
        }
        policyDao.upsert(
            existing.copy(
                bgRestricted = restricted,
                isDeepLocked = if (!restricted) false else existing.isDeepLocked,
                modifiedByPixelGuard = true,
                updatedAtMs = System.currentTimeMillis()
            )
        )
        return true to "cmd appops set $packageName RUN_ANY_IN_BACKGROUND ${if (restricted) "ignore" else "allow"}"
    }

    suspend fun setWakeLockRestriction(packageName: String, restricted: Boolean): Pair<Boolean, String> {
        if (safetyGuard.isSystemLocked(packageName)) {
            return false to "L0 系統核心不可封鎖 WakeLock"
        }
        val existing = ensureSnapshot(packageName)
        val res = executor.setWakeLockRestricted(packageName, restricted)
        if (!res.success) {
            return false to (res.errorMessage ?: "無法設定 WakeLock 限制")
        }
        policyDao.upsert(
            existing.copy(
                wakeLockRestricted = restricted,
                isDeepLocked = if (!restricted) false else existing.isDeepLocked,
                modifiedByPixelGuard = true,
                updatedAtMs = System.currentTimeMillis()
            )
        )
        return true to "cmd appops set $packageName WAKE_LOCK ${if (restricted) "ignore" else "allow"}"
    }

    suspend fun setStandbyBucket(packageName: String, bucket: StandbyBucket): Pair<Boolean, String> {
        if (safetyGuard.isSystemLocked(packageName)) {
            return false to "L0 系統核心不可修改 Standby Bucket"
        }
        val existing = ensureSnapshot(packageName)
        val res = executor.setStandbyBucket(packageName, bucket)
        if (!res.success) {
            return false to (res.errorMessage ?: "無法設定 Standby Bucket")
        }
        policyDao.upsert(
            existing.copy(
                targetBucket = bucket.name,
                isDeepLocked = if (bucket != StandbyBucket.RESTRICTED) false else existing.isDeepLocked,
                modifiedByPixelGuard = true,
                updatedAtMs = System.currentTimeMillis()
            )
        )
        return true to "am set-standby-bucket $packageName ${bucket.cliName}"
    }

    /**
     * Atomically snapshots original policy, locks background AppOps + WAKE_LOCK + RESTRICTED bucket,
     * and issues `force-stop` so the app stays terminated until manually opened.
     */
    suspend fun forceStopAndLock(packageName: String): PrivilegedCommandResult {
        if (safetyGuard.isSystemLocked(packageName)) {
            return PrivilegedCommandResult(false, ExecTrack.SKIPPED, errorMessage = "L0 系統核心不可鎖定")
        }
        val existing = ensureSnapshot(packageName)
        val res = executor.forceStopAndLockPackage(packageName)
        if (res.success) {
            policyDao.upsert(
                existing.copy(
                    bgRestricted = true,
                    wakeLockRestricted = true,
                    isDeepLocked = true,
                    targetBucket = StandbyBucket.RESTRICTED.name,
                    modifiedByPixelGuard = true,
                    updatedAtMs = System.currentTimeMillis()
                )
            )
        }
        return res
    }

    /**
     * Unlocks a single locked package and restores its original AppOps & Standby Bucket snapshot.
     */
    suspend fun unlockPackage(packageName: String): Pair<Boolean, String> {
        val entry = policyDao.getByPackage(packageName)
        val origBg = entry?.originalBgRestricted ?: false
        val origBucket = entry?.originalBucket
            ?.let { runCatching { StandbyBucket.valueOf(it) }.getOrNull() }
            ?: StandbyBucket.WORKING_SET

        val bgRes = executor.setBackgroundRestricted(packageName, origBg)
        val wlRes = executor.setWakeLockRestricted(packageName, false)
        val bucketRes = executor.setStandbyBucket(packageName, origBucket)

        if (!bgRes.success && !wlRes.success && !bucketRes.success) {
            return false to (bgRes.errorMessage ?: "解鎖失敗，請確認 Shizuku 連線")
        }

        if (entry != null) {
            policyDao.upsert(
                entry.copy(
                    bgRestricted = origBg,
                    wakeLockRestricted = false,
                    isDeepLocked = false,
                    targetBucket = origBucket.name,
                    modifiedByPixelGuard = false,
                    updatedAtMs = System.currentTimeMillis()
                )
            )
        }
        return true to "已解鎖並還原 $packageName 至 ${origBucket.labelEn}"
    }

    /**
     * Unlocks every package currently marked as deep-locked.
     */
    suspend fun unlockAllLocked(): Int {
        val locked = policyDao.getAllLocked()
        var unlocked = 0
        for (entry in locked) {
            if (unlockPackage(entry.packageName).first) {
                unlocked++
            }
        }
        return unlocked
    }

    suspend fun toggleUserWhitelist(packageName: String, currentLevel: WhitelistLevel): Pair<Boolean, String> {
        if (safetyGuard.isSystemLocked(packageName)) {
            return false to "L0 系統核心鎖死保護，無法變更"
        }
        val existing = policyDao.getByPackage(packageName) ?: AppPolicyEntity(packageName = packageName)
        val nextOverride = if (currentLevel == WhitelistLevel.NONE) "WHITELISTED" else "UNPROTECTED"
        policyDao.upsert(
            existing.copy(
                userWhitelistOverride = nextOverride,
                updatedAtMs = System.currentTimeMillis()
            )
        )
        val msg = if (nextOverride == "WHITELISTED") "已加入 L2 自訂白名單" else "已移出白名單保護"
        return true to msg
    }

    suspend fun applyRecommendedRestrictions(apps: List<ManagedAppInfo>): Int {
        var applied = 0
        for (app in apps) {
            if (app.whitelistLevel != WhitelistLevel.NONE) continue
            if (app.category !in HIGH_DRAIN_CATEGORIES && app.drainScore < 45) continue

            val bucket = if (app.drainScore >= 60) StandbyBucket.RESTRICTED else StandbyBucket.RARE
            val bgRes = setBackgroundRestriction(app.packageName, true)
            val bucketRes = setStandbyBucket(app.packageName, bucket)
            if (bgRes.first || bucketRes.first) {
                applied++
            }
        }
        return applied
    }

    /**
     * Restores every AppOps and Standby Bucket modified by PixelGuard back to its recorded original state.
     */
    suspend fun restoreAllDefaults(): Int {
        val modified = policyDao.getAllModified()
        var restored = 0
        for (entry in modified) {
            val origBg = entry.originalBgRestricted ?: false
            val origBucket = entry.originalBucket
                ?.let { runCatching { StandbyBucket.valueOf(it) }.getOrNull() }
                ?: StandbyBucket.WORKING_SET

            val bgOk = executor.setBackgroundRestricted(entry.packageName, origBg).success
            val wlOk = if (entry.wakeLockRestricted || entry.isDeepLocked) {
                executor.setWakeLockRestricted(entry.packageName, false).success
            } else {
                false
            }
            val bucketOk = executor.setStandbyBucket(entry.packageName, origBucket).success

            if (bgOk || wlOk || bucketOk) {
                policyDao.upsert(
                    entry.copy(
                        bgRestricted = origBg,
                        wakeLockRestricted = false,
                        isDeepLocked = false,
                        targetBucket = origBucket.name,
                        modifiedByPixelGuard = false,
                        updatedAtMs = System.currentTimeMillis()
                    )
                )
                restored++
            }
        }
        return restored
    }

    private suspend fun ensureSnapshot(packageName: String): AppPolicyEntity {
        val existing = policyDao.getByPackage(packageName)
        if (existing != null && existing.originalBgRestricted != null && existing.originalBucket != null) {
            return existing
        }
        val origBg = existing?.originalBgRestricted
            ?: executor.getBackgroundRestricted(packageName)
            ?: false
        val origBucket = existing?.originalBucket
            ?: (executor.getStandbyBucket(packageName) ?: StandbyBucket.WORKING_SET).name
        val snapshot = (existing ?: AppPolicyEntity(packageName = packageName)).copy(
            originalBgRestricted = origBg,
            originalBucket = origBucket
        )
        policyDao.upsert(snapshot)
        return snapshot
    }
}
