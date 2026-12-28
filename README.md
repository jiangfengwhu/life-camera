# 岁印 · VESTIGE (`life-camera`)

全屏沉浸式 120Hz 拟物手工相册 × Google `gemini-decision-2` 多模态人生体验收集应用（原生 Android / iOS）。

## 核心体验
- **零 Header、零底部导航栏**：打开即是一整张冷压重磅棉纸手工相册页，满屏仅呈现一条珍藏记忆，上下滑动如翻动实体精装相册。
- **自然点缀的 3 枚物理微图标**：
  - 右上顶边 **暗红丝绒书签**：展开封底「无界暗绒印谱」（仅计已印刻枚数，绝不暴露总数与空槽位）。
  - 右下留白 **蚀刻机械光圈**：进入暗房拍摄/选片与相纸手记。
  - 左下书脊 **盲压星标**：打开 Google `gemini-decision-2` API Key 配置、连通性测试与云控星谱调试台。
- **100 种云控人生体验**：内置 100 款覆盖童年、远行、山河景点、烟火味觉、天象奇观、成长里程碑、爱与艺术的云控体验清单（`assets/config/moments_manifest.json`）及 16 套 512×512 程序化雕塑 2D Albedo + Sobel 切线空间 Normal Map 徽章母版。

## 技术方案
1. **Flutter + 原生 GLSL + `flutter_shaders`**：
   - `shaders/album_paper.frag`：棉纸纤维、精装锁线书脊阴影、窗光与印章压痕凹槽
   - `shaders/badge_pbr.frag`：2D 徽章图 + 切线空间 Normal Map + GGX/Fresnel/Thin-Film 薄膜干涉实时 PBR 光照
   - `shaders/atmosphere_veil.frag` / `shaders/rarity_ceremony.frag`：暗房光雾与四阶稀有度觉醒冲击波
2. **`motor 2.0` + `flutter_animate`**：120Hz 连续动量弹簧物理倾角、仪式砸印与暗绒星盘惯性漫游。
3. **`rive 0.15`**：标准状态机契约（`assets/rive/README.md`）与同构矢量渲染层。
4. **Google `gemini-decision-2`（Decisions API `v1beta`）**：单次前向推理（0 输出 Token）以 `noul` + `choice` 同步评估照片与文字对全部 100 种人生体验的共振概率；未填写密钥或离线时自动切换本地语义兜底。

## 安装到 USB 连接的安卓手机

```bash
# 方式一：直接通过 Flutter 调试安装
flutter pub get
flutter run --release

# 方式二：直接安装已编译好的 Release APK
flutter build apk --release
adb install -r build/app/outputs/flutter-apk/app-release.apk
```

## 配置 Google Gemini Decision 2 API Key
为保证密钥安全，代码中**不包含任何硬编码 API Key**：
1. 安装打开 App 后，轻点相册左下角书脊边的微缩星标图标（或在暗房界面点击右上角「填写 API KEY」）。
2. 在「Decision 2 密钥」页签粘贴你的 Google Gemini API Key，点击「保存至本机」与「测试连通性」即可实时直连 `gemini-decision-2`。
