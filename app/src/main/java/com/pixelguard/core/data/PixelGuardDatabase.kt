package com.pixelguard.core.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.pixelguard.core.model.AuditLogEntry
import com.pixelguard.core.model.AuditSource
import com.pixelguard.core.model.AutomationRule
import com.pixelguard.core.model.KillMode
import com.pixelguard.core.model.PowerSamplePoint
import com.pixelguard.core.model.StandbyBucket
import com.pixelguard.core.model.TriggerType
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "app_policies")
data class AppPolicyEntity(
    @PrimaryKey val packageName: String,
    val userWhitelistOverride: String? = null, // "WHITELISTED", "UNPROTECTED", or null (use default)
    val bgRestricted: Boolean = false,
    val wakeLockRestricted: Boolean = false,
    val isDeepLocked: Boolean = false,
    val targetBucket: String = StandbyBucket.WORKING_SET.name,
    val originalBgRestricted: Boolean? = null,
    val originalBucket: String? = null,
    val modifiedByPixelGuard: Boolean = false,
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "automation_rules")
data class AutomationRuleEntity(
    @PrimaryKey val id: String,
    val name: String,
    val enabled: Boolean,
    val triggerType: String,
    val batteryThresholdPercent: Int,
    val thermalThresholdC: Float,
    val scheduleStartHour: Int,
    val scheduleStartMinute: Int,
    val scheduleEndHour: Int,
    val scheduleEndMinute: Int,
    val killMode: String,
    val applyRestrictedBucket: Boolean,
    val restrictBackgroundOps: Boolean,
    val enableSystemPowerSaver: Boolean,
    val lock60HzRefreshRate: Boolean,
    val cooldownMinutes: Int,
    val lastTriggeredAtMs: Long,
    val isActiveNow: Boolean
) {
    fun toDomain(): AutomationRule = AutomationRule(
        id = id,
        name = name,
        enabled = enabled,
        triggerType = runCatching { TriggerType.valueOf(triggerType) }.getOrDefault(TriggerType.BATTERY_LOW),
        batteryThresholdPercent = batteryThresholdPercent,
        thermalThresholdC = thermalThresholdC,
        scheduleStartHour = scheduleStartHour,
        scheduleStartMinute = scheduleStartMinute,
        scheduleEndHour = scheduleEndHour,
        scheduleEndMinute = scheduleEndMinute,
        killMode = runCatching { KillMode.valueOf(killMode) }.getOrDefault(KillMode.SMART),
        applyRestrictedBucket = applyRestrictedBucket,
        restrictBackgroundOps = restrictBackgroundOps,
        enableSystemPowerSaver = enableSystemPowerSaver,
        lock60HzRefreshRate = lock60HzRefreshRate,
        cooldownMinutes = cooldownMinutes,
        lastTriggeredAtMs = lastTriggeredAtMs,
        isActiveNow = isActiveNow
    )

    companion object {
        fun fromDomain(rule: AutomationRule): AutomationRuleEntity = AutomationRuleEntity(
            id = rule.id,
            name = rule.name,
            enabled = rule.enabled,
            triggerType = rule.triggerType.name,
            batteryThresholdPercent = rule.batteryThresholdPercent,
            thermalThresholdC = rule.thermalThresholdC,
            scheduleStartHour = rule.scheduleStartHour,
            scheduleStartMinute = rule.scheduleStartMinute,
            scheduleEndHour = rule.scheduleEndHour,
            scheduleEndMinute = rule.scheduleEndMinute,
            killMode = rule.killMode.name,
            applyRestrictedBucket = rule.applyRestrictedBucket,
            restrictBackgroundOps = rule.restrictBackgroundOps,
            enableSystemPowerSaver = rule.enableSystemPowerSaver,
            lock60HzRefreshRate = rule.lock60HzRefreshRate,
            cooldownMinutes = rule.cooldownMinutes,
            lastTriggeredAtMs = rule.lastTriggeredAtMs,
            isActiveNow = rule.isActiveNow
        )
    }
}

@Entity(tableName = "power_snapshots")
data class PowerSnapshotEntity(
    @PrimaryKey val timestampMs: Long,
    val batteryLevel: Int,
    val dischargeMa: Int,
    val temperatureC: Float,
    val activeBgCount: Int,
    val voltageMv: Int = 3900,
    val topDrainerPkg: String = "",
    val topDrainerName: String = "",
    val topDrainerScore: Int = 0
) {
    fun toSamplePoint(): PowerSamplePoint = PowerSamplePoint(
        timestampMs = timestampMs,
        dischargeMa = dischargeMa,
        temperatureC = temperatureC,
        activeBgCount = activeBgCount,
        batteryLevel = batteryLevel,
        voltageMv = voltageMv,
        topDrainerPkg = topDrainerPkg,
        topDrainerName = topDrainerName,
        topDrainerScore = topDrainerScore
    )
}

@Entity(tableName = "action_audits")
data class ActionAuditEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestampMs: Long,
    val source: String,
    val summary: String,
    val commandPreview: String,
    val success: Boolean
) {
    fun toDomain(): AuditLogEntry = AuditLogEntry(
        id = id,
        timestampMs = timestampMs,
        source = runCatching { AuditSource.valueOf(source) }.getOrDefault(AuditSource.SYSTEM),
        summary = summary,
        commandPreview = commandPreview,
        success = success
    )
}

@Dao
interface AppPolicyDao {
    @Query("SELECT * FROM app_policies")
    fun observeAll(): Flow<List<AppPolicyEntity>>

    @Query("SELECT * FROM app_policies")
    suspend fun getAll(): List<AppPolicyEntity>

    @Query("SELECT * FROM app_policies WHERE packageName = :pkg LIMIT 1")
    suspend fun getByPackage(pkg: String): AppPolicyEntity?

    @Query("SELECT * FROM app_policies WHERE modifiedByPixelGuard = 1")
    suspend fun getAllModified(): List<AppPolicyEntity>

    @Query("SELECT * FROM app_policies WHERE isDeepLocked = 1")
    suspend fun getAllLocked(): List<AppPolicyEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: AppPolicyEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<AppPolicyEntity>)
}

@Dao
interface AutomationRuleDao {
    @Query("SELECT * FROM automation_rules ORDER BY id ASC")
    fun observeAll(): Flow<List<AutomationRuleEntity>>

    @Query("SELECT * FROM automation_rules ORDER BY id ASC")
    suspend fun getAll(): List<AutomationRuleEntity>

    @Query("SELECT * FROM automation_rules WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): AutomationRuleEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(rule: AutomationRuleEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertDefaults(rules: List<AutomationRuleEntity>)

    @Query("DELETE FROM automation_rules WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface PowerSnapshotDao {
    @Query("SELECT * FROM power_snapshots ORDER BY timestampMs DESC LIMIT :limit")
    fun observeRecent(limit: Int = 24): Flow<List<PowerSnapshotEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(snapshot: PowerSnapshotEntity)

    @Query("DELETE FROM power_snapshots WHERE timestampMs < :cutoffMs")
    suspend fun pruneOlderThan(cutoffMs: Long)
}

@Dao
interface ActionAuditDao {
    @Query("SELECT * FROM action_audits ORDER BY timestampMs DESC LIMIT :limit")
    fun observeRecent(limit: Int = 60): Flow<List<ActionAuditEntity>>

    @Insert
    suspend fun insert(entry: ActionAuditEntity)

    @Query(
        "DELETE FROM action_audits WHERE id NOT IN " +
            "(SELECT id FROM action_audits ORDER BY timestampMs DESC LIMIT :keepCount)"
    )
    suspend fun pruneKeepingLatest(keepCount: Int = 300)

    @Query("DELETE FROM action_audits")
    suspend fun clearAll()
}

@Database(
    entities = [
        AppPolicyEntity::class,
        AutomationRuleEntity::class,
        PowerSnapshotEntity::class,
        ActionAuditEntity::class
    ],
    version = 3,
    exportSchema = false
)
abstract class PixelGuardDatabase : RoomDatabase() {
    abstract fun appPolicyDao(): AppPolicyDao
    abstract fun automationRuleDao(): AutomationRuleDao
    abstract fun powerSnapshotDao(): PowerSnapshotDao
    abstract fun actionAuditDao(): ActionAuditDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE app_policies ADD COLUMN isDeepLocked INTEGER NOT NULL DEFAULT 0"
                )
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE power_snapshots ADD COLUMN voltageMv INTEGER NOT NULL DEFAULT 3900")
                db.execSQL("ALTER TABLE power_snapshots ADD COLUMN topDrainerPkg TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE power_snapshots ADD COLUMN topDrainerName TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE power_snapshots ADD COLUMN topDrainerScore INTEGER NOT NULL DEFAULT 0")
            }
        }

        fun build(context: Context): PixelGuardDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                PixelGuardDatabase::class.java,
                "pixelguard.db"
            )
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                .fallbackToDestructiveMigrationOnDowngrade()
                .build()
    }
}
