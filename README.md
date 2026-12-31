# PixelGuard — 免 Root 背景程式管控、省電、記憶體清理與 OTA 更新引擎（Shizuku）

專為 **Google Pixel（Tensor）**、**Xiaomi / POCO（HyperOS，如 POCO F7 Pro）**、**Samsung One UI** 及通用機型（**Android 5.0 / API 21 ～ Android 16+**）設計的原生 Kotlin + Jetpack Compose（Material You）背景管控與省電工具。

## 核心功能亮點
1. **雙模式背景終止與深度強制停止並鎖定**
   - **智慧模式**：優先終止背景活躍耗電 App，預設保留系統 Cached Apps Freezer 良性快取。
   - **深度強制停止並鎖定**：先鎖定 `RUN_ANY_IN_BACKGROUND`、`RUN_IN_BACKGROUND`、`WAKE_LOCK` 並將待機分組設為 `RESTRICTED`，最後再執行 `force-stop`，避免被系統或推播框架立刻喚醒；支援單一 App 解鎖與一鍵全數還原原廠設定。
2. **RAM / zRAM 記憶體清理引擎**
   - 即時讀取 `/proc/meminfo`（總記憶體、可用記憶體與 zRAM 使用率）。
   - 提供「標準清理（`am send-trim-memory COMPLETE` + `am kill-all`）」與「深度釋放」，並誠實回報清理前後實際釋放的 MB 數。
3. **三級安全白名單（多機型適配）**
   - `L0 系統鎖死`：涵蓋 Pixel / AOSP、Xiaomi / POCO HyperOS（`com.miui.securitycenter`、`com.mi.android.globallauncher`、`com.xiaomi.xmsf`、`com.miui.powerkeeper` 等）與 Samsung One UI 核心元件。
   - `L1 智慧預護`：LINE、時鐘、Google 錢包、銀行與驗證器等。
   - `L2 使用者自訂白名單` + 前景 App 防誤殺保護。
4. **主動情境自動化與快速設定磁貼**
   - 內建「低電量強力省電（可聯動系統省電與 60Hz 更新率）」、「夜間極致待機」、「充電自動放行」、「溫控降負載」規則與自訂規則編輯器。
   - 提供下拉通知欄「一鍵省電清理」Quick Settings Tile。
5. **OTA 線上推送更新（v1.0.5+）**
   - 支援 **GitHub Releases API**、自訂 `ota/latest.json` 與 Google Drive 連結。
   - 每 6 小時透過 WorkManager 背景自動檢查新版本並發送推播通知；App 內建更新橫幅、「設定」分頁下載進度條、**SHA-256 完整性校驗**與 `FileProvider` 一鍵呼叫安裝器。

## 建置與測試
```bash
# 執行全部 JVM 單元測試
./gradlew testDebugUnitTest

# 編譯 Debug APK
./gradlew assembleDebug
```

## 實機安裝與 Shizuku 啟用步驟
1. 從 [Releases](https://github.com/wumengwei01/PixelGuard/releases) 下載最新 `PixelGuard-v*.apk` 並安裝（同簽章可直接覆蓋升級）。
2. 安裝官方 **Shizuku** 並於系統開發人員選項中開啟「無線偵錯」完成配對啟動。
   - **Xiaomi / POCO（HyperOS）使用者**：請額外於「開發人員選項」開啟「**USB 偵錯（安全設定）**」與「**停用權限監控**」。
3. 開啟 **PixelGuard** 授權 Shizuku 即可使用完整功能；後續新版本可直接在 App「設定」分頁一鍵 OTA 線上更新。
