# 无印相机（`life-camera`）百轮阶跃提升架构总览

本文档为「无印相机」百轮阶跃提升计划（第 1–100 轮 · 十大里程碑）的收官架构沉淀，梳理应用的核心技术栈、五大体验场景、十大里程碑契约体系与全仓质量守卫红线，供后续迭代与回归验收长期参考。

---

## 一、核心技术栈与工程基线

- **平台与语言**：纯原生 Android，Kotlin + Jetpack Compose + Material 3，JVM Target 21。
- **SDK 与包基线**：`minSdk = 33`（Android 13+，原生支持 AGSL `RuntimeShader` 与 `RenderEffect`）、`compileSdk = 35`、`targetSdk = 35`，包名 `com.lifecamera.app`，官方品牌名「无印相机」（无 Logo）。
- **核心引擎与依赖**：
  - **渲染与着色器**：Android 13+ AGSL `RuntimeShader` + 离线预烘焙微水泥纹理缓存（`MicroCementWallTextureCache`）+ Compose 3D `graphicsLayer` 透视与物理弹簧动效（`Animatable` / `spring`）。
  - **相机管线**：CameraX（`camera-core` / `camera-camera2` / `camera-lifecycle` / `camera-view`）驱动 Pico/Pro 双形态取景、前后双摄同框与分时双拍。
  - **拟物状态机**：Rive Android（`LifeCameraApplication` 轻量初始化 + `RiveMechanicalView` 优雅降级至 AGSL/Canvas）。
  - **图像与持久化**：Coil 分层内存/磁盘缓存（关闭默认 `crossfade`）、`androidx.exifinterface` 光学元数据净护、`kotlinx.serialization` 原子 JSON 存储、MediaStore `IS_PENDING` 原子导出至 `Pictures/无印相机`。
  - **发布加固**：Release 构建开启 R8 全量混淆与资源压缩（`isMinifyEnabled = true`、`isShrinkResources = true`），覆盖 Serialization、CameraX、Rive JNI、Coil 与 `PaperJournalDocument` 保活规则。

---

## 二、五大核心体验场景

1. **首页 3D 微水泥画廊（`MuseumGalleryScreen` / `MuseumArtworkFrame`）**
   - 100% 零可见 UI 文字的纯粹美术馆展墙（仅保留完整中文 TalkBack 无障碍语义与自定义快捷操作）。
   - 深炭灰微水泥粗粝展墙采用后台离线预烘焙 + 2 项有界 LRU 纹理缓存，配合 3600K 顶光射灯、OKLab 照片主色环境光协调、多画幅无酸卡纸 45° 内槽阴影与无裁切三级物理墙面投影。
   - 3D 扑克卡组翻页、陀螺仪微倾角反射光、动态滑动窗指示点、一键回溯最新展品；底部上滑直入相机、顶部下拉直入暗房底片库。

2. **Pico / Pro 双形态与前后双摄相机（`DualFormCameraHost` / `PicoCamPortableOverlay` / `NotBoringCameraScreen` / `DualCameraViewfinderOverlay`）**
   - **Pico 随身形态**：零 `PICO · 35MM` 铭牌，精炼拟物机加工控台，支持快速画幅切换、闪光灯、双摄开关与上拉展开专业形态。
   - **Pro 专业形态**：黑曜石内框取景器、胶片 LUT 高光滚降与暗部保底、曝光/对焦微步进、长按 AE/AF 光学锁定、隐形重力水平仪、胶片拨盘惯性阻尼；下拉手势严格直退回首页画廊（`CLOSE_TO_GALLERY`）。
   - **前后双摄同框**：支持 PiP 悬浮光学镜框（磁吸防遮挡）与 50/50 CNC 金属隔断分屏，配备模式切换稳定窗与两段式超时自愈；CameraX 采用 `320ms` 延迟释放与 `ON_PAUSE`/`ON_STOP` 瞬时强释守卫，快门坚持光学镜间微暗仪式、严禁白屏闪光。

3. **RGB 像素针瀑布显影（`MuseumArtworkFrame` / `PhotoDissolveRebuildShader` / `PixelNeedleDevelopChoreographyContract`）**
   - 拍摄返回首页后，直接在 3D 画框内窗对真实照片挂接 2D 离散光纤像素针瀑布 AGSL `RenderEffect`，100% 原图像素采样并原位结晶。
   - 通过 `.clipToBounds()` + `.clip(innerApertureShape)` + `clip = true` 与安全内缩守卫，硬件级锁死在画框内窗孔径内，首尾静止态自动切换 `renderEffect = null` 零开销直出。

4. **全屏整图 + iOS Paper 物理手账创作编辑页（`MuseumExhibitDetailScreen` / `PaperJournalCanvasOverlay` / `PaperToolTray` / `PaperJournalExporter`）**
   - 彻底取代旧版杂志风排版，通过共享元素平滑展开至全屏整图微水泥画布。
   - 内置 5 支物理画具（钢笔、马克笔、铅笔、水彩、离屏橡皮擦）、二次贝塞尔速度书法笔锋、OKLab 照片自适应 9 色墨水盘、跟手单帧触控预测、长篇渲染预算、贴纸/和纸胶带/可拖拽文字便签与双指 Rewind 撤销重做。
   - 原子防抖落盘（`.tmp` -> `fsync` -> 原子重命名）+ 32 项有界 LRU 内存缓存 + 脏草稿防驱逐保护，并与首页 3D 画框内窗无损实时同步；支持高清离线合成导出至 `Pictures/无印相机`。

5. **暗房底片库（`DarkroomContactSheetDrawer` / `DarkroomFastScrubberContract`）**
   - 模拟实体接触印相检片台与 2400K 安全灯微辉，支持零 I/O 手账墨点标记、长按光学放大镜检片、右侧物理日期快速滑条瞬时月份定位、大库预取与触觉防抖、系统相册批量导入与安全删除。

---

## 三、十大里程碑契约体系

采用「纯 Kotlin 不可变契约对象 + 完整 JVM 单元测试 + 生产代码零重组接入」的工程范式，十个里程碑核心演进如下：

| 里程碑 | 轮次 | 核心主题与代表契约 |
| --- | --- | --- |
| 里程碑 1–3 | 第 1–30 轮 | 原生工程底座、CameraX 取景、基础 AGSL 材质着色器与 3D 画廊雏形 |
| 里程碑 4–5 | 第 31–50 轮 | 双形态相机交互、前后双摄同框、多比例画框几何（`MuseumFrameGeometryContract`）与相机偏好持久化 |
| 里程碑 6 | 第 51–60 轮 | 热管理与省电降载（`ThermalAndBatteryCraftContract`）、暗房快速日期滑条、像素针瀑布显影重写与 Pro 光学操控 |
| 里程碑 7 | 第 61–70 轮 | 深炭灰微水泥展墙与顶光射灯（彻底移除星空顶）、全应用更名「无印相机」、首页画廊 100% 零文字 |
| 里程碑 8 | 第 71–80 轮 | 3D 画框三级物理投影、双摄/Pro/Pico 机加工微工艺、全屏 iOS Paper 手账创作页推倒重做与里程碑 8 红线审计 |
| 里程碑 9 | 第 81–90 轮 | 预烘焙微水泥纹理缓存、移除 `PICO · 35MM`、手账贴纸/导出/Rewind/画框联动与防抖自愈、CameraX 320ms 延迟释放、暗房预取与里程碑 9 红线审计 |
| **里程碑 10** | **第 91–100 轮** | **9 大全域体验与工程收官契约 + 第 100 轮终极全仓审计与架构沉淀（见下表）** |

### 第 91–99 轮 9 项核心收官契约闭环

1. `GalleryAmbientOpticsCohesionContract`：全链路 OKLab 环境光与画框材质光学协调，绘制期零重组接入展墙与画框。
2. `PaperCanvasTouchLatencyAndRenderBudgetContract`：手账高刷触控单帧低延迟预测（`PaperTouchPredictionSpec`）与 150+ 笔迹长篇渲染预算（`PaperCanvasRenderBudgetSpec`）。
3. `PixelNeedleDevelopChoreographyContract`：RGB 像素针显影瀑布编排、安全孔径内缩与热降级零掉帧预算。
4. `ProFilmLutToneMappingAndExposureGuardContract`：Pro 胶片高光滚降与暗部保底、曝光/对焦微步进及热降级预算。
5. `DualCameraSeamlessHandoffAndCompositeContract`：双摄 PiP 磁吸防遮挡、模式切换稳定窗与两段式超时自愈。
6. `AppColdStartAndMemoryPressureContract`：冷启动零主线程阻塞与前后台分级内存压力全域自愈计划（联动 Coil、氛围色、手账 LRU 与微水泥墙面缓存）。
7. `AppWideAccessibilityAndGestureSemanticsContract`：全应用中文 TalkBack 语义（`AppAccessibilityLabelSpec`）、画廊自定义快捷操作与系统减弱动效适配（`ReducedMotionAdaptationSpec`）。
8. `UnifiedTactileAndAcousticChoreographyContract`：全链路触觉与机械声景全域协调、系统静音礼貌与热降级限流。
9. `MediaStoreExifAndMigrationIntegrityContract`：照片 EXIF 光学元数据净护、`Pictures/无印相机` MediaStore 原子发布状态机与跨版本数据迁移自愈。

---

## 四、全仓质量守卫红线与验证体系

由 `Milestone8RedlineAuditTest`、`Milestone9RedlineAuditTest` 与收官终极守卫 `Milestone10FinalGraduationAuditTest` 共同固化以下不可逾越红线：

- **品牌与文案纯净**：`app_name` 严格为「无印相机」（无 Logo），`app/src/main` 零「人生相机」残留，用户可见字符串零内部轮次编号（如 `/100`）。
- **视觉与交互纯净**：首页画廊 100% 零可见 UI 文字；全仓零 `PICO · 35MM`、零星空顶调用、零旧版杂志详情页布局、零设置界面、零白屏快门闪光、零内置示例照片；Pro 下拉手势唯一目标 `CLOSE_TO_GALLERY`。
- **动效与 AGSL 安全**：`app/src/main/java` 全量严禁 `fadeIn(`、`fadeOut(`、`Crossfade(`；所有 AGSL 着色器严禁 `dFdx`、`dFdy`、`fwidth`。
- **契约接线与数据安全**：第 91–99 轮 9 项核心契约全部存在且在生产代码中真实调用；MediaStore 导出严格锁定 `Pictures/无印相机`；`MicroCementWallTextureCache` 与 `PaperJournalStorage` 均接入低内存/脏草稿保护；像素针显影硬件级裁切在画框内窗孔径内。

### 标准本地构建与验收命令

```bash
./gradlew :app:testDebugUnitTest
./gradlew :app:lintVitalRelease
./gradlew :app:assembleRelease
```
