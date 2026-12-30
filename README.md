# 无印相机 (`life-camera`)

纯原生 Android 应用（Kotlin + Jetpack Compose + CameraX + Android 13+ AGSL `RuntimeShader` + Rive Android）。

## 架构特点
- **原生 SDK 要求**：`minSdk = 33`（Android 13+）、`compileSdk = 35`、`targetSdk = 35`，包名 `com.lifecamera.app`。
- **Rive 状态机运行期与优雅回退 (`LifeCameraApp` / `RiveMechanicalView`)**：
  - 在 `LifeCameraApp` 中初始化 `Rive.init(applicationContext)` 并配置 `androidx.startup:startup-runtime` 与 R8/ProGuard 规则保护。
  - `ui/components/RiveMechanicalView.kt` 封装 `AndroidView` + `RiveAnimationView`、生命周期感知与状态机输入（Boolean/Number/Trigger），支持加载 `res/raw/*.riv` 资产并在未提供 `.riv` 时无缝回退至 AGSL/Canvas 物理渲染。
- **AGSL 实时材质与光影体系 (`shaders/`)**：
  - `WalnutDeskShader`：程序化胡桃木纹理 + 左上角钨丝台灯光晕衰减 + 微颗粒
  - `BrushedMetalShader`：各向异性拉丝枪灰钛金 / 曜石精钢 / 古董黄铜扫光
  - `MedallionShader`：1:1 圆形金属徽章 PBR 浮雕高光、菲涅尔边缘反光与全息微箔折射
  - `DarkroomDevelopShader`：银盐胶片颗粒、光学暗角与暗房红光药液浸入显影波纹
- **连续可逆 3D 拟物动画**：全部采用 `Animatable` + `spring()` + `graphicsLayer` 3D 透视变换，配合 `SoundPool` 机械微音效、`VibrationEffect` 触觉反馈与 `SensorManager` 陀螺仪光影。
- **内嵌 CameraX 实时取景**：支持顶部 3D 钛金变焦滚轮、右下琥珀曝光滚轮、点击对焦、前后镜头切换、8 叶片光圈快门与系统相册选图（无镜头/无权限时优雅降级为暗房磨砂空镜态）。

## 本地构建与测试

```bash
./gradlew testDebugUnitTest assembleRelease
```

构建产物位于 `app/build/outputs/apk/release/app-release.apk`（已配置 debug 签名，可直接安装至真机或模拟器）。

## 创意与交互参考

- 标杆应用与动效视频链接索引见 [`docs/creative-references.md`](docs/creative-references.md)（按相机、图片、文字、物理交互与转场分类维护）。

