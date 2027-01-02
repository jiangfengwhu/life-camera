package com.lifecamera.app.data

import android.content.SharedPreferences
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class CameraPreferenceContractTest {

    private val contract = CameraPreferenceContract

    @Test
    fun sanitizeCameraPreferencesPreservesValidValuesAndNormalizesCaseAndWhitespace() {
        val raw = CameraPreferenceSnapshot(
            preferredCameraModeName = "  pro  ",
            proFilmStockId = " fuji ",
            proCompositionGridEnabled = true,
            dualCameraLayoutName = "  split_vertical ",
            dualPipCornerName = " bottom_start ",
            preferredFrameMaterialName = " brushed_bronze ",
        )

        val sanitized = contract.sanitizeCameraPreferences(
            raw = raw,
            validFilmIds = contract.DEFAULT_VALID_FILM_IDS,
            validLayoutNames = contract.DEFAULT_VALID_LAYOUT_NAMES,
            validCornerNames = contract.DEFAULT_VALID_CORNER_NAMES,
            validFrameNames = contract.DEFAULT_VALID_FRAME_NAMES,
        )

        assertEquals(CameraPreferenceContract.CAMERA_MODE_PRO, sanitized.preferredCameraModeName)
        assertEquals("FUJI", sanitized.proFilmStockId)
        assertTrue(sanitized.proCompositionGridEnabled)
        assertEquals("SPLIT_VERTICAL", sanitized.dualCameraLayoutName)
        assertEquals("BOTTOM_START", sanitized.dualPipCornerName)
        assertEquals(MemoryRecord.FRAME_STYLE_BRUSHED_BRONZE, sanitized.preferredFrameMaterialName)

        // 校验包含特殊字符的银盐黑白 ID（B&W）大小写归一
        val bwSanitized = contract.sanitizeCameraPreferences(
            raw = CameraPreferenceSnapshot(proFilmStockId = "  b&w  "),
        )
        assertEquals("B&W", bwSanitized.proFilmStockId)
    }

    @Test
    fun sanitizeCameraPreferencesFallsBackSafelyForEmptyCorruptedOrLegacyUnknownEnums() {
        val corrupted = CameraPreferenceSnapshot(
            preferredCameraModeName = "   ",
            proFilmStockId = "LEGACY_KODACHROME_1998",
            proCompositionGridEnabled = false,
            dualCameraLayoutName = "HEXAGON_PIP\u0000",
            dualPipCornerName = "CENTER_FLOATING",
            preferredFrameMaterialName = "GOLD_LEAF_DEPRECATED",
        )

        val sanitized = contract.sanitizeCameraPreferences(
            raw = corrupted,
            validFilmIds = contract.DEFAULT_VALID_FILM_IDS,
            validLayoutNames = contract.DEFAULT_VALID_LAYOUT_NAMES,
            validCornerNames = contract.DEFAULT_VALID_CORNER_NAMES,
            validFrameNames = contract.DEFAULT_VALID_FRAME_NAMES,
        )

        assertEquals(CameraPreferenceContract.DEFAULT_CAMERA_MODE_NAME, sanitized.preferredCameraModeName)
        assertEquals(CameraPreferenceContract.DEFAULT_PRO_FILM_STOCK_ID, sanitized.proFilmStockId)
        assertFalse(sanitized.proCompositionGridEnabled)
        assertEquals(CameraPreferenceContract.DEFAULT_DUAL_CAMERA_LAYOUT_NAME, sanitized.dualCameraLayoutName)
        assertEquals(CameraPreferenceContract.DEFAULT_DUAL_PIP_CORNER_NAME, sanitized.dualPipCornerName)
        assertEquals(CameraPreferenceContract.DEFAULT_FRAME_MATERIAL_NAME, sanitized.preferredFrameMaterialName)
    }

    @Test
    fun hasMeaningfulPreferenceChangeDetectsIdempotentNoOpsAndSingleFieldMutations() {
        val base = CameraPreferenceSnapshot(
            preferredCameraModeName = "PRO",
            proFilmStockId = "WES",
            proCompositionGridEnabled = true,
            dualCameraLayoutName = "CIRCLE",
            dualPipCornerName = "BOTTOM_END",
            preferredFrameMaterialName = MemoryRecord.FRAME_STYLE_MATTE_EBONY,
        )

        // 完全一致返回 false
        assertFalse(contract.hasMeaningfulPreferenceChange(base, base.copy()))

        // 仅大小写或空白差异规范化后一致，返回 false（避免冗余落盘）
        val whitespaceEquivalent = CameraPreferenceSnapshot(
            preferredCameraModeName = " pro ",
            proFilmStockId = " wes ",
            proCompositionGridEnabled = true,
            dualCameraLayoutName = " circle ",
            dualPipCornerName = " bottom_end ",
            preferredFrameMaterialName = " matte_ebony ",
        )
        assertFalse(contract.hasMeaningfulPreferenceChange(base, whitespaceEquivalent))

        // 非法值回退后仍等于默认基线时返回 false
        val defaultBase = CameraPreferenceSnapshot()
        val corruptedToDefault = CameraPreferenceSnapshot(
            preferredCameraModeName = "INVALID_MODE",
            proFilmStockId = "UNKNOWN_FILM",
            proCompositionGridEnabled = false,
            dualCameraLayoutName = "UNKNOWN_LAYOUT",
            dualPipCornerName = "UNKNOWN_CORNER",
            preferredFrameMaterialName = "UNKNOWN_FRAME",
        )
        assertFalse(contract.hasMeaningfulPreferenceChange(defaultBase, corruptedToDefault))

        // 任一字段实质变化均必须返回 true
        assertTrue(contract.hasMeaningfulPreferenceChange(base, base.copy(preferredCameraModeName = "PICO")))
        assertTrue(contract.hasMeaningfulPreferenceChange(base, base.copy(proFilmStockId = "FUJI")))
        assertTrue(contract.hasMeaningfulPreferenceChange(base, base.copy(proCompositionGridEnabled = false)))
        assertTrue(contract.hasMeaningfulPreferenceChange(base, base.copy(dualCameraLayoutName = "CAPSULE")))
        assertTrue(contract.hasMeaningfulPreferenceChange(base, base.copy(dualPipCornerName = "TOP_START")))
        assertTrue(
            contract.hasMeaningfulPreferenceChange(
                base,
                base.copy(preferredFrameMaterialName = MemoryRecord.FRAME_STYLE_WALNUT),
            ),
        )
    }

    @Test
    fun resolveNextSessionInitialStateRestoresPreferencesAndResetsTransientEvAndManualFocus() {
        val saved = CameraPreferenceSnapshot(
            preferredCameraModeName = "PRO",
            proFilmStockId = "B&W",
            proCompositionGridEnabled = true,
            dualCameraLayoutName = "SPLIT_HORIZONTAL",
            dualPipCornerName = "BOTTOM_START",
            preferredFrameMaterialName = MemoryRecord.FRAME_STYLE_BRUSHED_BRONZE,
        )

        val initialState = contract.resolveNextSessionInitialState(saved)

        // 持久拨盘偏好完整保留
        assertEquals("PRO", initialState.preferredCameraModeName)
        assertEquals("B&W", initialState.proFilmStockId)
        assertTrue(initialState.proCompositionGridEnabled)
        assertEquals("SPLIT_HORIZONTAL", initialState.dualCameraLayoutName)
        assertEquals("BOTTOM_START", initialState.dualPipCornerName)
        assertEquals(MemoryRecord.FRAME_STYLE_BRUSHED_BRONZE, initialState.preferredFrameMaterialName)

        // 瞬时 EV 强制归 0.0 EV、手动对焦强制回归 AF
        assertEquals(0.0f, initialState.initialExposureEv, 0.0001f)
        assertEquals(0, initialState.initialExposureIndex)
        assertFalse(initialState.initialManualFocusEnabled)
        assertEquals(0.5f, initialState.initialManualFocusNormalized, 0.0001f)
    }

    @Test
    fun flashModeTriStateCycleSanitizationAndSharedPreferencesPersistence() {
        // 1. 三态循环顺序：OFF -> AUTO -> ON -> OFF
        assertEquals(CameraFlashMode.AUTO, contract.cycleFlashMode(CameraFlashMode.OFF))
        assertEquals(CameraFlashMode.ON, contract.cycleFlashMode(CameraFlashMode.AUTO))
        assertEquals(CameraFlashMode.OFF, contract.cycleFlashMode(CameraFlashMode.ON))

        // 2. 大小写、空白与遗留布尔字符串解析及异常值兜底
        assertEquals(CameraFlashMode.AUTO, contract.parseFlashMode("  auto  "))
        assertEquals(CameraFlashMode.ON, contract.parseFlashMode("true"))
        assertEquals(CameraFlashMode.OFF, contract.parseFlashMode("false"))
        assertEquals(CameraFlashMode.OFF, contract.parseFlashMode("CORRUPTED\u0000"))
        assertEquals(CameraFlashMode.AUTO, contract.parseFlashMode("", defaultMode = CameraFlashMode.AUTO))

        // 3. SharedPreferences 读写持久化与遗留布尔键同步
        val prefs = InMemoryPrefs()
        assertFalse(contract.hasPersistedFlashMode(prefs))
        assertEquals(CameraFlashMode.OFF, contract.readFlashMode(prefs))
        assertFalse(contract.readLegacyFlashEnabled(prefs))

        assertTrue(contract.writeFlashMode(prefs, CameraFlashMode.AUTO))
        assertTrue(contract.hasPersistedFlashMode(prefs))
        assertEquals(CameraFlashMode.AUTO, contract.readFlashMode(prefs))
        assertTrue(contract.readLegacyFlashEnabled(prefs))

        assertTrue(contract.writeFlashMode(prefs, CameraFlashMode.ON))
        assertEquals(CameraFlashMode.ON, contract.readFlashMode(prefs))
        assertTrue(contract.readLegacyFlashEnabled(prefs))

        assertTrue(contract.writeLegacyFlashEnabled(prefs, false))
        assertEquals(CameraFlashMode.OFF, contract.readFlashMode(prefs))
        assertFalse(contract.readLegacyFlashEnabled(prefs))

        // 4. 仅存在旧版布尔键（无三态字符串键）时无缝向下兼容升级
        val legacyPrefs = InMemoryPrefs()
        legacyPrefs.edit().putBoolean(CameraPreferenceContract.KEY_LEGACY_FLASH_ENABLED, true).apply()
        assertEquals(CameraFlashMode.ON, contract.readFlashMode(legacyPrefs))
        legacyPrefs.edit().putBoolean(CameraPreferenceContract.KEY_LEGACY_FLASH_ENABLED, false).apply()
        assertEquals(CameraFlashMode.OFF, contract.readFlashMode(legacyPrefs))

        // 5. CameraPreferenceSnapshot 清洗、变更判重与冷启动初始态透传
        val base = CameraPreferenceSnapshot(flashModeName = "OFF")
        assertFalse(contract.hasMeaningfulPreferenceChange(base, base.copy(flashModeName = "  off ")))
        assertTrue(contract.hasMeaningfulPreferenceChange(base, base.copy(flashModeName = "AUTO")))
        val initialAuto = contract.resolveNextSessionInitialState(CameraPreferenceSnapshot(flashModeName = " auto "))
        assertEquals("AUTO", initialAuto.flashModeName)
    }

    @Test
    fun legacyPersistedStoreJsonWithoutCameraPreferencesDeserializesBackwardCompatibly() {
        val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

        // 1. 旧版 memories.json 仅含 soundEnabled / hapticsEnabled / gyroEnabled
        val legacyJson = """
            {
              "memories": [
                {
                  "id": "legacy_001",
                  "photoPath": "/tmp/legacy_001.jpg",
                  "note": "秋日银杏",
                  "location": "上海",
                  "timestampMillis": 1735300000000
                }
              ],
              "settings": {
                "soundEnabled": false,
                "hapticsEnabled": true,
                "gyroEnabled": false
              }
            }
        """.trimIndent()

        val decoded = json.decodeFromString<PersistedStore>(legacyJson)
        assertEquals(1, decoded.memories.size)
        assertEquals("legacy_001", decoded.memories.first().id)
        assertFalse(decoded.settings.soundEnabled)
        assertTrue(decoded.settings.hapticsEnabled)
        assertFalse(decoded.settings.gyroEnabled)

        // 新增相机偏好字段全部安全回退至出厂默认值
        assertEquals(CameraPreferenceContract.DEFAULT_CAMERA_MODE_NAME, decoded.settings.preferredCameraModeName)
        assertEquals(CameraPreferenceContract.DEFAULT_PRO_FILM_STOCK_ID, decoded.settings.proFilmStockId)
        assertEquals(
            CameraPreferenceContract.DEFAULT_PRO_COMPOSITION_GRID_ENABLED,
            decoded.settings.proCompositionGridEnabled,
        )
        assertEquals(CameraPreferenceContract.DEFAULT_DUAL_CAMERA_LAYOUT_NAME, decoded.settings.dualCameraLayoutName)
        assertEquals(CameraPreferenceContract.DEFAULT_DUAL_PIP_CORNER_NAME, decoded.settings.dualPipCornerName)
        assertEquals(CameraPreferenceContract.DEFAULT_FRAME_MATERIAL_NAME, decoded.settings.preferredFrameMaterialName)

        // 2. 极简旧版 JSON 甚至缺失整个 settings 对象也能零报错加载
        val minimalLegacyJson = """{"memories":[]}"""
        val decodedMinimal = json.decodeFromString<PersistedStore>(minimalLegacyJson)
        assertEquals(CameraPreferenceSnapshot(), decodedMinimal.settings.toCameraPreferenceSnapshot())
    }

    @Test
    fun memoryRepositoryPersistsAndReloadsCameraPreferencesAtomicallyWithoutBreakingO1Index() {
        val tempDir = Files.createTempDirectory("camera_pref_repo_test").toFile()
        try {
            val photoFile = File(tempDir, "shot_1.jpg").apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }
            val primaryFile = File(tempDir, "memories_index.json")
            val backupFile = File(tempDir, "memories_index.json.bak")

            // 预写入一份旧版 JSON（不含任何新偏好字段）模拟老用户升级
            val legacyJson = """
                {
                  "memories": [
                    {
                      "id": "mem_1",
                      "photoPath": "${photoFile.absolutePath.replace("\\", "\\\\")}",
                      "note": "老展品",
                      "location": "",
                      "timestampMillis": 1735300000000
                    }
                  ],
                  "settings": {
                    "soundEnabled": true,
                    "hapticsEnabled": true,
                    "gyroEnabled": true
                  }
                }
            """.trimIndent()
            primaryFile.writeText(legacyJson, Charsets.UTF_8)

            val repo = MemoryRepository(
                prefs = InMemoryPrefs(),
                photosDir = tempDir,
                storeFile = primaryFile,
                backupFile = backupFile,
                pruneInvalidRecordsOnLoad = true,
            )

            val loaded = repo.load()
            assertEquals(1, loaded.memories.size)
            assertEquals(0, repo.findIndexById("mem_1"))
            assertEquals(CameraPreferenceSnapshot(), repo.getCameraPreferences())

            // 更新全量拨盘偏好并验证原子持久化与 O(1) 索引保持有效
            repo.updateCameraPreferences { current ->
                current.copy(
                    preferredCameraModeName = "PRO",
                    proFilmStockId = "FUJI",
                    proCompositionGridEnabled = true,
                    dualCameraLayoutName = "CAPSULE",
                    dualPipCornerName = "BOTTOM_START",
                    preferredFrameMaterialName = MemoryRecord.FRAME_STYLE_MATTE_EBONY,
                )
            }
            assertEquals(0, repo.findIndexById("mem_1"))
            assertTrue("原子写入后应同步保留 .bak 备份", backupFile.exists() && backupFile.length() > 0L)

            val primaryContentAfterWrite = primaryFile.readText(Charsets.UTF_8)

            // 幂等无实质变更调用不得触发多余落盘
            val storeBeforeNoOp = repo.storeFlow.value
            val storeAfterNoOp = repo.updateCameraPreferences { current ->
                current.copy(
                    preferredCameraModeName = " pro ",
                    proFilmStockId = " fuji ",
                )
            }
            assertEquals(storeBeforeNoOp, storeAfterNoOp)
            assertEquals(primaryContentAfterWrite, primaryFile.readText(Charsets.UTF_8))

            // 模拟应用冷启动：全新 MemoryRepository 实例重载偏好完全一致
            val reloadedRepo = MemoryRepository(
                prefs = InMemoryPrefs(),
                photosDir = tempDir,
                storeFile = primaryFile,
                backupFile = backupFile,
                pruneInvalidRecordsOnLoad = true,
            )
            reloadedRepo.load()
            val reloadedPrefs = reloadedRepo.getCameraPreferences()
            assertEquals("PRO", reloadedPrefs.preferredCameraModeName)
            assertEquals("FUJI", reloadedPrefs.proFilmStockId)
            assertTrue(reloadedPrefs.proCompositionGridEnabled)
            assertEquals("CAPSULE", reloadedPrefs.dualCameraLayoutName)
            assertEquals("BOTTOM_START", reloadedPrefs.dualPipCornerName)
            assertEquals(MemoryRecord.FRAME_STYLE_MATTE_EBONY, reloadedPrefs.preferredFrameMaterialName)
            assertEquals(0, reloadedRepo.findIndexById("mem_1"))
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun staticSourceAuditVerifiesWiringAndZeroSettingsUiIntrusion() {
        val contractFile = resolveSourceFile("app/src/main/java/com/lifecamera/app/data/CameraPreferenceContract.kt")
        val memoryRepoFile = resolveSourceFile("app/src/main/java/com/lifecamera/app/data/MemoryRepository.kt")
        val mainActivityFile = resolveSourceFile("app/src/main/java/com/lifecamera/app/MainActivity.kt")
        val cameraHostFile = resolveSourceFile("app/src/main/java/com/lifecamera/app/ui/camera/DualFormCameraHost.kt")
        val sessionFile = resolveSourceFile("app/src/main/java/com/lifecamera/app/ui/camera/CameraHardwareSession.kt")

        assertNotNull(contractFile)
        val contractSrc = contractFile.readText()
        val memoryRepoSrc = memoryRepoFile.readText()
        val mainActivitySrc = mainActivityFile.readText()
        val cameraHostSrc = cameraHostFile.readText()
        val sessionSrc = sessionFile.readText()

        // 1. 确认核心契约、仓库、MainActivity、DualFormCameraHost、CameraHardwareSession 均已接入
        assertTrue(
            "MemoryRepository 必须提供 updateCameraPreferences 并接入 CameraPreferenceContract",
            memoryRepoSrc.contains("fun updateCameraPreferences(") &&
                memoryRepoSrc.contains("CameraPreferenceContract.sanitizeCameraPreferences(") &&
                memoryRepoSrc.contains("CameraPreferenceContract.hasMeaningfulPreferenceChange("),
        )
        assertTrue(
            "MainActivity 必须冷启动恢复并静默同步 CameraPreferenceContract",
            mainActivitySrc.contains("CameraPreferenceContract.resolveNextSessionInitialState(") &&
                mainActivitySrc.contains("CameraPreferenceContract.sanitizeCameraPreferences(") &&
                mainActivitySrc.contains("CameraPreferenceContract.hasMeaningfulPreferenceChange(") &&
                mainActivitySrc.contains("applyInitialPreferenceState(") &&
                mainActivitySrc.contains("resetTransientSessionControls("),
        )
        assertTrue(
            "DualFormCameraHost 必须接入 CameraPreferenceContract 与静默偏好回调",
            cameraHostSrc.contains("CameraPreferenceContract.sanitizeCameraPreferences(") &&
                cameraHostSrc.contains("onCameraPreferenceChanged"),
        )
        assertTrue(
            "CameraHardwareSession 必须实现 applyInitialPreferenceState 与 resetTransientSessionControls",
            sessionSrc.contains("fun applyInitialPreferenceState(") &&
                sessionSrc.contains("fun resetTransientSessionControls("),
        )

        // 2. 零设置页/设置按钮侵入红线审计
        val uiDir = resolveSourceFile("app/src/main/java/com/lifecamera/app/ui")
        val settingsScreenFiles = uiDir.walkTopDown()
            .filter { it.isFile && it.name.contains("Settings", ignoreCase = true) }
            .toList()
        assertTrue(
            "严禁新增任何 Settings 页面文件，发现：${settingsScreenFiles.map { it.name }}",
            settingsScreenFiles.isEmpty(),
        )
        for ((name, src) in listOf(
            "MainActivity.kt" to mainActivitySrc,
            "DualFormCameraHost.kt" to cameraHostSrc,
        )) {
            assertFalse("$name 不得新增 SettingsScreen", src.contains("SettingsScreen"))
            assertFalse("$name 不得新增 SettingsDialog", src.contains("SettingsDialog"))
            assertFalse("$name 不得新增 SettingsSheet", src.contains("SettingsSheet"))
            assertFalse("$name 不得新增 SettingsButton", src.contains("SettingsButton"))
        }

        // 3. 严禁引入 fadeIn / fadeOut / Crossfade
        for ((name, src) in listOf(
            "CameraPreferenceContract.kt" to contractSrc,
            "MemoryRepository.kt" to memoryRepoSrc,
            "MainActivity.kt" to mainActivitySrc,
            "DualFormCameraHost.kt" to cameraHostSrc,
        )) {
            assertFalse("$name 严禁 fadeIn(", src.contains("fadeIn("))
            assertFalse("$name 严禁 fadeOut(", src.contains("fadeOut("))
            assertFalse("$name 严禁 Crossfade(", src.contains("Crossfade("))
        }
    }

    private fun resolveSourceFile(relativePathFromRoot: String): File {
        val direct = File(relativePathFromRoot)
        if (direct.exists()) return direct
        val fromAppModule = File(relativePathFromRoot.removePrefix("app/"))
        if (fromAppModule.exists()) return fromAppModule
        val fromParent = File("..", relativePathFromRoot)
        if (fromParent.exists()) return fromParent
        error("无法定位源码文件: $relativePathFromRoot")
    }

    private class InMemoryPrefs : SharedPreferences {
        private val map = LinkedHashMap<String, Any?>()

        override fun getAll(): MutableMap<String, *> = LinkedHashMap(map)
        override fun getString(key: String?, defValue: String?): String? = map[key] as? String ?: defValue
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? = defValues
        override fun getInt(key: String?, defValue: Int): Int = map[key] as? Int ?: defValue
        override fun getLong(key: String?, defValue: Long): Long = map[key] as? Long ?: defValue
        override fun getFloat(key: String?, defValue: Float): Float = map[key] as? Float ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean = map[key] as? Boolean ?: defValue
        override fun contains(key: String?): Boolean = map.containsKey(key)
        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            private val pending = LinkedHashMap<String, Any?>()
            private var clearAll = false
            override fun putString(key: String?, value: String?): SharedPreferences.Editor {
                if (key != null) pending[key] = value
                return this
            }
            override fun putStringSet(key: String?, values: MutableSet<String>?): SharedPreferences.Editor = this
            override fun putInt(key: String?, value: Int): SharedPreferences.Editor {
                if (key != null) pending[key] = value
                return this
            }
            override fun putLong(key: String?, value: Long): SharedPreferences.Editor {
                if (key != null) pending[key] = value
                return this
            }
            override fun putFloat(key: String?, value: Float): SharedPreferences.Editor {
                if (key != null) pending[key] = value
                return this
            }
            override fun putBoolean(key: String?, value: Boolean): SharedPreferences.Editor {
                if (key != null) pending[key] = value
                return this
            }
            override fun remove(key: String?): SharedPreferences.Editor {
                if (key != null) pending[key] = null
                return this
            }
            override fun clear(): SharedPreferences.Editor {
                clearAll = true
                return this
            }
            override fun commit(): Boolean {
                apply()
                return true
            }
            override fun apply() {
                if (clearAll) map.clear()
                for ((k, v) in pending) {
                    if (v == null) map.remove(k) else map[k] = v
                }
            }
        }
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
    }
}
