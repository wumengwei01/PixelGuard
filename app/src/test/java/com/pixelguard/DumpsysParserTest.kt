package com.pixelguard

import com.pixelguard.core.model.ProcessState
import com.pixelguard.core.shizuku.DumpsysParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DumpsysParserTest {

    @Test
    fun combineParsesRunningFrozenServicesAlarmsAndWakeLocks() {
        val processes = """
            Proc # 0: fg-service F/ /FGS ProcessRecord{a1b2c3 4120:com.instagram.android/u0a214}
              cached=false frozen=false curProcState=4
            Proc # 5: cch-empty cch+15 B/ /CAC ProcessRecord{d4e5f6 5301:com.google.android.apps.maps/u0a180}
              cached=true frozen=true curProcState=18
            Proc # 6: cch B/ /CAC ProcessRecord{778899 5422:com.shopee.tw/u0a230}
              cached=true frozen=false curProcState=17
        """.trimIndent()

        val services = """
            * ServiceRecord{11aa22 u0 com.shopee.tw/.push.KeepAliveService}
            * ServiceRecord{33bb44 u0 com.instagram.android/.sync.BgService}
        """.trimIndent()

        val alarms = """
            u0a214:com.instagram.android +12s340ms running, 64 wakeups:
            u0a230:com.shopee.tw +8s110ms running, 52 wakeups:
        """.trimIndent()

        val power = """
            PARTIAL_WAKE_LOCK 'IGUploadLock' ACQ=-1m12s (uid=10214 pid=4120 pkg=com.instagram.android)
        """.trimIndent()

        val result = DumpsysParser.combine(processes, services, alarms, power)

        val ig = result["com.instagram.android"]!!
        assertEquals(ProcessState.RUNNING_BACKGROUND, ig.processState)
        assertTrue(ig.hasPartialWakeLock)
        assertEquals(64, ig.alarmWakeups)
        assertFalse(ig.isFrozen)

        val maps = result["com.google.android.apps.maps"]!!
        assertEquals(ProcessState.CACHED_FROZEN, maps.processState)
        assertTrue(maps.isFrozen)
        assertEquals(0, maps.runningServicesCount)

        // Shopee has an active ServiceRecord despite cached proc line -> treated as RUNNING_BACKGROUND
        val shopee = result["com.shopee.tw"]!!
        assertEquals(ProcessState.RUNNING_BACKGROUND, shopee.processState)
        assertEquals(1, shopee.runningServicesCount)
        assertEquals(52, shopee.alarmWakeups)
    }

    @Test
    fun parseTopResumedPackageExtractsCurrentForegroundPackage() {
        val activities = """
            topResumedActivity=ActivityRecord{9a8b7c u0 com.google.android.youtube/.HomeActivity t124}
        """.trimIndent()
        assertEquals("com.google.android.youtube", DumpsysParser.parseTopResumedPackage(activities))
    }
}
