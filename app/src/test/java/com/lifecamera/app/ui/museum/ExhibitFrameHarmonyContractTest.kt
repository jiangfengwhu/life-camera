package com.lifecamera.app.ui.museum

import com.lifecamera.app.data.PhotoRarity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.max
import kotlin.math.min

class ExhibitFrameHarmonyContractTest {

    private val contract = ExhibitFrameHarmonyContract

    @Test
    fun computeArchivalMatTintAppliesSubtleWarmAndCoolShiftWithStrictSub4PercentChroma() {
        val warmSunset = 0xFFD96428.toInt()
        val coolArchitecture = 0xFF1F4E8C.toInt()
        val neonGreen = 0xFF00FF44.toInt()
        val vintageGold = 0xFFCFA658.toInt()

        val warmMat = contract.computeArchivalMatTint(warmSunset)
        val coolMat = contract.computeArchivalMatTint(coolArchitecture)
        val neonMat = contract.computeArchivalMatTint(neonGreen)
        val goldMat = contract.computeArchivalMatTint(vintageGold)

        for ((label, tint) in listOf(
            "暖调日落" to warmMat,
            "冷调建筑" to coolMat,
            "高饱和荧光绿" to neonMat,
            "复古暖金" to goldMat,
        )) {
            assertFalse("$label 不应触发边界回退", tint.isFallbackIvory)
            assertTrue(
                "$label 无酸卡纸 OKLab 色度必须严格 < 4% (actual=${tint.retainedChroma})",
                tint.retainedChroma < 0.04f && tint.retainedChroma <= contract.MAX_MAT_OKLAB_CHROMA + 0.002f,
            )
            assertTrue(
                "$label 无酸卡纸在 OLED #010102 上必须满足高对比度守卫 (actual=${tint.oledContrastRatio})",
                tint.oledContrastRatio >= contract.MIN_MAT_OLED_CONTRAST_RATIO,
            )
            // 45° 斜切纸芯受光高光色应比卡纸表面略亮或持平，保持通透折角感
            val matL = AmbientAuraInterpolationContract.argbToOklab(tint.matSurfaceArgb).l
            val bevelL = AmbientAuraInterpolationContract.argbToOklab(tint.bevelCoreHighlightArgb).l
            assertTrue("$label 斜切纸芯受光高光应亮于或等于卡纸表面", bevelL >= matL - 0.002f)
            assertTrue("$label 推荐棉纸暖度应在合法范围", tint.recommendedPaperWarmth in 0f..0.35f)
        }

        // 暖调照片卡纸应在 OKLab b 轴（黄-蓝）显著比冷调照片更暖
        val warmLab = AmbientAuraInterpolationContract.argbToOklab(warmMat.matSurfaceArgb)
        val coolLab = AmbientAuraInterpolationContract.argbToOklab(coolMat.matSurfaceArgb)
        assertTrue(
            "暖调照片卡纸 OKLab b 轴应大于冷调照片卡纸 (${warmLab.b} vs ${coolLab.b})",
            warmLab.b > coolLab.b,
        )
        assertTrue(
            "暖调照片推荐棉纸暖度应高于冷调照片",
            warmMat.recommendedPaperWarmth > coolMat.recommendedPaperWarmth,
        )
    }

    @Test
    fun computeArchivalMatTintDefendsAgainstTransparentPureBlackPureWhiteLowSatAndNonFiniteInputs() {
        val boundaryColors = listOf<Int?>(
            null,
            0x00000000, // 全透明
            0x05FF6600, // 近透明
            0xFF000000.toInt(), // 纯黑
            0xFF020202.toInt(), // 极暗近黑
            0xFFFFFFFF.toInt(), // 纯白
            0xFFFCFCFC.toInt(), // 极亮近白
            0xFF808080.toInt(), // 低饱和中性灰
        )

        for (color in boundaryColors) {
            val result = contract.computeArchivalMatTint(color)
            assertTrue("边界输入 $color 必须安全回退至标准典藏暖象牙卡纸色", result.isFallbackIvory)
            assertEquals(contract.STANDARD_IVORY_MAT_ARGB, result.matSurfaceArgb)
            assertEquals(contract.STANDARD_IVORY_BEVEL_HIGHLIGHT_ARGB, result.bevelCoreHighlightArgb)
            assertEquals(contract.STANDARD_BEVEL_SHADOW_ARGB, result.bevelCoreShadowArgb)
            assertTrue(result.oledContrastRatio >= contract.MIN_MAT_OLED_CONTRAST_RATIO)
        }

        // 非有限或非正 tintStrength 必须安全回退
        val sampleWarm = 0xFFD96428.toInt()
        for (badStrength in listOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, 0f, -0.5f)) {
            val result = contract.computeArchivalMatTint(sampleWarm, tintStrength = badStrength)
            assertTrue("非有限/非正强度 $badStrength 必须安全回退", result.isFallbackIvory)
            assertEquals(contract.STANDARD_IVORY_MAT_ARGB, result.matSurfaceArgb)
        }
    }

    @Test
    fun recommendFrameMaterialForPhotoIsDeterministicAcrossWarmCoolVintageAndBoundaryPhotos() {
        // 1. 暖调人文 / 日落 → 黑胡桃木（WALNUT / CREAM_OAK）
        val warmSunset = 0xFFD45A2A.toInt()
        val warmRec1 = contract.recommendFrameMaterialForPhoto(warmSunset)
        val warmRec2 = contract.recommendFrameMaterialForPhoto(warmSunset)
        assertEquals("同一照片多次推荐必须完全确定一致", warmRec1, warmRec2)
        assertEquals(MuseumFrameStyle.WALNUT, warmRec1.recommendedStyle)
        assertEquals(ExhibitMatTheme.CREAM_OAK, warmRec1.recommendedTheme)
        assertEquals(PhotoColorTone.WARM_HUMANIST, warmRec1.harmonyTone)

        // 2. 冷调建筑 / 夜景 → 阳极黑曜石（MATTE_EBONY / PURE_MINIMAL）
        val coolNight = 0xFF1D3E6E.toInt()
        val coolRec = contract.recommendFrameMaterialForPhoto(coolNight)
        assertEquals(MuseumFrameStyle.MATTE_EBONY, coolRec.recommendedStyle)
        assertEquals(ExhibitMatTheme.PURE_MINIMAL, coolRec.recommendedTheme)
        assertEquals(PhotoColorTone.COOL_ARCHITECTURAL, coolRec.harmonyTone)

        // 3. 复古暖金 / 胶片 → 拉丝青铜（BRUSHED_BRONZE / MINT_SALT）
        val vintageFilmGold = 0xFFCFA856.toInt()
        val bronzeRec = contract.recommendFrameMaterialForPhoto(vintageFilmGold)
        assertEquals(MuseumFrameStyle.BRUSHED_BRONZE, bronzeRec.recommendedStyle)
        assertEquals(ExhibitMatTheme.MINT_SALT, bronzeRec.recommendedTheme)
        assertEquals(PhotoColorTone.VINTAGE_BRONZE_FILM, bronzeRec.harmonyTone)

        // 4. 极暗夜景纯黑 → 阳极黑曜石；透明 / null / 纯白 → 确定性典藏中性回退
        val darkRec = contract.recommendFrameMaterialForPhoto(0xFF010102.toInt())
        assertEquals(MuseumFrameStyle.MATTE_EBONY, darkRec.recommendedStyle)

        val nullRec = contract.recommendFrameMaterialForPhoto(null)
        val transparentRec = contract.recommendFrameMaterialForPhoto(0x00FF8800)
        val whiteRec = contract.recommendFrameMaterialForPhoto(0xFFFFFFFF.toInt())
        assertEquals(MuseumFrameStyle.WALNUT, nullRec.recommendedStyle)
        assertEquals(nullRec, transparentRec)
        assertEquals(MuseumFrameStyle.WALNUT, whiteRec.recommendedStyle)
        assertEquals(PhotoColorTone.NEUTRAL_ARCHIVAL, whiteRec.harmonyTone)
    }

    @Test
    fun computeEditorialAccentHarmonyGuardsOledContrastAndEliminatesNeonGlare() {
        // 1. 极端荧光输入也必须被柔化为克制矿物色阶，绝不刺眼
        val neonPrimary = 0xFF00FF66.toInt()
        val neonSecondary = 0xFFFF00CC.toInt()
        val brightAura = 0xFFFFFFFF.toInt()
        val neonHarmony = contract.computeEditorialAccentHarmony(
            rarityPrimaryArgb = neonPrimary,
            raritySecondaryArgb = neonSecondary,
            ambientAuraArgb = brightAura,
            rarityTierIndex = 6,
        )
        assertTrue(
            "柔化后竖色标顶部 HSV 饱和度不得产生荧光刺眼感",
            hsvSaturation(neonHarmony.rarityBarTopArgb) <= contract.MAX_EDITORIAL_ACCENT_SATURATION + 0.04f,
        )
        assertTrue(
            "柔化后竖色标底部 HSV 饱和度不得产生荧光刺眼感",
            hsvSaturation(neonHarmony.rarityBarBottomArgb) <= contract.MAX_EDITORIAL_ACCENT_SATURATION + 0.04f,
        )
        assertTrue(
            "OLED 深空氛围光透明度必须严控在克制区间",
            neonHarmony.ambientGlowAlpha in contract.MIN_EDITORIAL_AMBIENT_ALPHA..contract.MAX_EDITORIAL_AMBIENT_ALPHA,
        )
        assertTrue(
            "OLED 竖色标对比度应保持清晰可辨 (>= 3.0)",
            neonHarmony.rarityBarContrastOnOled >= 3.0f,
        )

        // 2. 全 7 级 PhotoRarity 与典型冷暖氛围光搭配均满足 OLED 对比度与防荧光守卫
        val sampleAuras = listOf(null, 0xFF4A2F1C.toInt(), 0xFF1A2D48.toInt(), 0xFF3E3524.toInt())
        for (rarity in PhotoRarity.entries) {
            val primaryArgb = composeColorToArgb(rarity.primaryColor)
            val secondaryArgb = composeColorToArgb(rarity.secondaryColor)
            for (aura in sampleAuras) {
                val harmony = contract.computeEditorialAccentHarmony(
                    rarityPrimaryArgb = primaryArgb,
                    raritySecondaryArgb = secondaryArgb,
                    ambientAuraArgb = aura,
                    rarityTierIndex = rarity.tierIndex,
                )
                assertTrue(
                    "${rarity.englishCode} 竖色标在 OLED 底纸上必须具备清晰层次 (contrast=${harmony.rarityBarContrastOnOled})",
                    harmony.rarityBarContrastOnOled >= 3.0f,
                )
                assertTrue(
                    "${rarity.englishCode} 氛围光透明度必须处于安全区间",
                    harmony.ambientGlowAlpha in contract.MIN_EDITORIAL_AMBIENT_ALPHA..contract.MAX_EDITORIAL_AMBIENT_ALPHA,
                )
            }
        }
    }

    @Test
    fun staticRedlineAuditVerifiesWiringPreservesShadersAndEnforcesGlobalZeroRedlines() {
        val projectRoot = locateProjectRoot()
        val mainSrcDir = File(projectRoot, "app/src/main/java")
        assertTrue("主源码目录应存在", mainSrcDir.exists() && mainSrcDir.isDirectory)

        val allKotlinFiles = mainSrcDir.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .toList()
        assertTrue("应扫描到全部主源码 Kotlin 文件", allKotlinFiles.size >= 40)

        val forbiddenFadeTokens = listOf("fadeIn(", "fadeOut(", "Crossfade(")
        val forbiddenSettingsTokens = listOf("SettingsScreen", "CameraSettingsSheet", "openCameraSettings(")
        val forbiddenFirstTimeTokens = listOf("第一次", "初次", "首次")

        for (file in allKotlinFiles) {
            val relPath = file.relativeTo(projectRoot).path
            val src = file.readText()

            // 1. 零 fadeIn / fadeOut / Crossfade
            for (token in forbiddenFadeTokens) {
                assertFalse("$relPath 严禁出现禁用过渡原语 $token", src.contains(token))
            }
            // 2. 零设置页入口
            for (token in forbiddenSettingsTokens) {
                assertFalse("$relPath 严禁出现设置页入口 $token", src.contains(token))
            }
            // 3. 零百分制分母
            assertFalse("$relPath 严禁出现百分制分母 /100", src.contains("/100"))
            // 4. 零「第一次/初次/首次」用户可见字符串（排除 PhotoRatingEngine 内置过滤器列表）
            if (!relPath.endsWith("PhotoRatingEngine.kt")) {
                for (literal in extractKotlinStringLiterals(src)) {
                    for (word in forbiddenFirstTimeTokens) {
                        assertFalse(
                            "$relPath 字符串字面量严禁包含禁用词「$word」: $literal",
                            literal.contains(word),
                        )
                    }
                }
            }
        }

        // 5. 验证 MuseumArtworkFrame 接入微色温卡纸契约，同时完整保留第 53 轮双重硬件裁切与第 58 轮物理光耦合
        val frameSrc = File(mainSrcDir, "com/lifecamera/app/ui/museum/MuseumArtworkFrame.kt").readText()
        assertTrue(
            "MuseumArtworkFrame 必须接入 ExhibitFrameHarmonyContract.computeArchivalMatTint",
            frameSrc.contains("ExhibitFrameHarmonyContract.computeArchivalMatTint("),
        )
        assertTrue(
            "MuseumArtworkFrame 必须提供向后兼容可选参数 photoAmbientArgb: Int? = null",
            frameSrc.contains("photoAmbientArgb: Int? = null"),
        )
        assertTrue("MuseumArtworkFrame 必须保留第 53 轮 .clipToBounds() 硬件裁切", frameSrc.contains(".clipToBounds()"))
        assertTrue("MuseumArtworkFrame 必须保留第 53 轮 clip = true", frameSrc.contains("clip = true"))
        assertTrue("MuseumArtworkFrame 必须保留第 53 轮 shape = RectangleShape", frameSrc.contains("shape = RectangleShape"))
        assertTrue(
            "MuseumArtworkFrame 必须保留第 58 轮陀螺仪×翻页物理光耦合",
            frameSrc.contains("MuseumLightingPhysicsContract.computeCoupledLightVector("),
        )
        assertTrue(
            "MuseumArtworkFrame 必须保留 drawWithCache 零分配 45° 斜切纸芯",
            frameSrc.contains(".drawWithCache"),
        )

        // 6. 验证 MuseumExhibitDetailScreen 接入 3.dp 暖金推荐微点与稀有度竖色标环境光协调，且不破坏材质持久化逻辑
        val detailSrc = File(mainSrcDir, "com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt").readText()
        assertTrue(
            "MuseumExhibitDetailScreen 必须接入 recommendFrameMaterialForPhoto",
            detailSrc.contains("ExhibitFrameHarmonyContract.recommendFrameMaterialForPhoto("),
        )
        assertTrue(
            "MuseumExhibitDetailScreen 必须接入 computeEditorialAccentHarmony",
            detailSrc.contains("ExhibitFrameHarmonyContract.computeEditorialAccentHarmony("),
        )
        assertTrue(
            "MuseumExhibitDetailScreen 必须在无容器 3 色票旁呈现 3.dp 推荐微点",
            detailSrc.contains(".size(3.dp)") && detailSrc.contains("RECOMMENDED_SWATCH_DOT_ARGB"),
        )
        assertTrue(
            "MuseumExhibitDetailScreen 必须保留 switchMatTheme 持久化逻辑",
            detailSrc.contains("fun switchMatTheme(") && detailSrc.contains("matTheme = nextTheme.key"),
        )
    }

    private fun hsvSaturation(argb: Int): Float {
        val r = ((argb ushr 16) and 0xFF) / 255f
        val g = ((argb ushr 8) and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f
        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        return if (maxC > 0.001f) (maxC - minC) / maxC else 0f
    }

    private fun composeColorToArgb(color: androidx.compose.ui.graphics.Color): Int {
        val a = (color.alpha * 255f).toInt().coerceIn(0, 255)
        val r = (color.red * 255f).toInt().coerceIn(0, 255)
        val g = (color.green * 255f).toInt().coerceIn(0, 255)
        val b = (color.blue * 255f).toInt().coerceIn(0, 255)
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }

    private fun locateProjectRoot(): File {
        val direct = File("app/src/main/java")
        if (direct.exists()) return File(".")
        val parent = File("../app/src/main/java")
        if (parent.exists()) return File("..")
        error("无法定位项目根目录 (cwd=${File(".").absolutePath})")
    }

    private fun extractKotlinStringLiterals(src: String): List<String> {
        val literals = mutableListOf<String>()
        var i = 0
        val n = src.length
        while (i < n) {
            // 跳过单行注释
            if (src[i] == '/' && i + 1 < n && src[i + 1] == '/') {
                i += 2
                while (i < n && src[i] != '\n') i++
                continue
            }
            // 跳过块注释
            if (src[i] == '/' && i + 1 < n && src[i + 1] == '*') {
                i += 2
                while (i + 1 < n && !(src[i] == '*' && src[i + 1] == '/')) i++
                i += 2
                continue
            }
            // 处理三引号原始字符串
            if (src[i] == '"' && i + 2 < n && src[i + 1] == '"' && src[i + 2] == '"') {
                val start = i + 3
                i += 3
                while (i + 2 < n && !(src[i] == '"' && src[i + 1] == '"' && src[i + 2] == '"')) {
                    i++
                }
                literals.add(src.substring(start, i.coerceAtMost(n)))
                i += 3
                continue
            }
            // 处理普通双引号字符串
            if (src[i] == '"') {
                val start = i + 1
                i++
                while (i < n && src[i] != '"') {
                    if (src[i] == '\\' && i + 1 < n) {
                        i += 2
                    } else {
                        i++
                    }
                }
                literals.add(src.substring(start, i.coerceAtMost(n)))
                i++
                continue
            }
            i++
        }
        return literals
    }
}
