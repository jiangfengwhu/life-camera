# YouTube 真实成品 App 演示与深度拆解视频参考库

本目录为 **「像诉（life-camera）」** 4 大非相机核心模块（**首页**、**4×4 相册设计**、**系统相册选取**、**详情页正面 + 翻面写信与留声机**；**相机模块保持不动**）精选并收录的 **18 条已验证 YouTube 真实成品 App 演示与逐帧设计拆解视频**。

> **为什么采用「YouTube 直链 + 横向 4 格关键帧实拍条」方案？**
> 由于自动化服务器环境受 YouTube 反爬与人机校验限制，无法直接拉取完整视频流文件；因此本库通过官方缩略图接口抓取每条视频的高清封面（`maxresdefault.jpg` / `hqdefault.jpg`）与 3 张视频内实拍关键帧（`1.jpg`、`2.jpg`、`3.jpg`），合成为 **1200×210px 横向 4 格预览条**（`./strips/`）。在 GitHub 页面中无需跳转即可一眼看清每条视频的真实 App 画面，**点击任意预览条图片即可直接跳转至对应 YouTube 原视频观看**。
>
> 如需在本地直接离线逐帧拉进度条播放 60fps 实录 MP4，请同步查看 [`../videos/`](../videos/) 目录中来自 [60fps.design](https://60fps.design/) 的原生 60fps 真机录屏文件（`Vinyls`、`Roll Camera`、`Biscuit Camera`），返回总索引请见 [`../README.md`](../README.md)。

---

## 总览速查表（18 条精选 YouTube 视频）

| # | 模块 | 所属 App / 主题 | 视频标题（点击直达 YouTube） | 时长 | 频道 | 核心抄袭 / 观察要点 |
| :-: | --- | --- | --- | :-: | --- | --- |
| 1 | 1. 首页 | **Fomz** | [LIVEPHOTO IN ANDROID USING FOMZ TUTORIAL](https://www.youtube.com/watch?v=WSz484o3D-c) | `0:55` | ISANG K | Android 端拍立得相纸白边比例、实拍交互与成片动效 |
| 2 | 1. 首页 | **Fomz** | [Fomz Retro Camera, Film Camera Walkthrough](https://www.youtube.com/watch?v=SpT3WtjcFAU) | `3:52` | i am Poets | 完整演示拍立得主视图、相纸边框切换与复古胶片视觉节奏 |
| 3 | 1. 首页 | **Tezza 官方** | [How To Make a PERFECT IG Post with Tezza App](https://www.youtube.com/watch?v=755NI01twXc) | `0:30` | Tezza App | 暖奶白杂志风画布底色、卡片排版留白与克制编辑体节奏 |
| 4 | 1. 首页 | **(Not Boring) 官方** | [(Not Boring) Habits App](https://www.youtube.com/watch?v=oj2y4IG93Ic) | `1:05` | Not Boring Software | Apple Design Award 级 3D 拟物材质、物理弹簧阻尼与微震反馈 |
| 5 | 1. 首页 | **(Not Boring) 深度拆解** | [(Not Boring): Simple Apps, Masterful Craft \| App Breakdown #8](https://www.youtube.com/watch?v=GWR2qwnHYdE) | `34:03` | App Breakdown | 逐帧剖析 3D 拟物光影、表面材质质感与阻尼手感参数 |
| 6 | 1. 首页 | **韩系美学实测** | [before you buy a vintage cam…try these apps first](https://www.youtube.com/watch?v=aabSoXtus4w) | `7:47` | Sangah Choi 최상아 | 韩系博主实测多款热门胶片/拍立得 App 的亮色审美与色彩倾向 |
| 7 | 2. 4×4 相册 | **富士官方 instax UP!** | [How to use the instax UP! App](https://www.youtube.com/watch?v=DN2yt8aWgyw) | `0:40` | FUJIFILM Belgium | 拍立得实体相纸归档、多质感桌面底板切换与网格相册实操 |
| 8 | 2. 4×4 相册 | **Popsa 官方** | [Popsa Layout](https://www.youtube.com/watch?v=6G7zrbjSaqM) | `0:19` | Popsa | 实体相册书多图网格自动排布与顺滑重排过渡动画 |
| 9 | 2. 4×4 相册 | **Popsa 官方** | [Popsa App Walkthrough](https://www.youtube.com/watch?v=XL_cVB1IZVM) | `1:01` | Popsa | 完整实体相册书翻页预览、分页网格秩序与轻量化编辑体验 |
| 10 | 2. 4×4 相册 | **Cosmos 深度拆解** | [Cosmos: 3D Visual Onboarding, Adaptive Search & Layered Animations \| App Breakdown #30](https://www.youtube.com/watch?v=TCdxUcO9LpQ) | `23:05` | App Breakdown | Apple 精选视觉收藏网格、分层过渡动效与克制悬浮胶囊导航 |
| 11 | 3. 系统相册选取 | **Darkroom 官方** | [Darkroom Photo Editing Workflow](https://www.youtube.com/watch?v=paU4jozDopM) | `6:18` | Darkroom | Apple Design Award 级批量选片流、相册分桶与极速导入操作 |
| 12 | 3. 系统相册选取 | **Slidebox** | [FASTEST Way to DELETE Phone Photos: Swipe Up with Slidebox](https://www.youtube.com/watch?v=s4y10HrQvhQ) | `5:32` | Pixologie - The Photo Estate Company | 4 列高密度相册网格、单手手势快速筛片与零延迟反馈 |
| 13 | 4. 详情页与留声机 | **Retro** | [Retro: Photos with Friends App Review](https://www.youtube.com/watch?v=lVBI57qbVw8) | `0:59` | Simple Flow | 拍立得日记详情展示、明信片式图文卡片与温暖生活化氛围 |
| 14 | 4. 详情页与留声机 | **Retro** | [RETRO APP - how to use](https://www.youtube.com/watch?v=gUN_lQTM-sI) | `2:32` | How to use apps? | 照片详情视图、明信片留言与时间轴回忆归档完整操作流 |
| 15 | 4. 详情页与留声机 | **MD Vinyl 深度拆解** | [MD Vinyl: A Lesson in Skeuomorphism and Intentional Design \| App Breakdown #29](https://www.youtube.com/watch?v=fVenYkUbuDE) | `16:59` | App Breakdown | 现代拟物黑胶唱盘、拉丝金属唱臂落针与触感留声机逐帧拆解 |
| 16 | 4. 详情页与留声机 | **Vinyls** | [Vinyls - Record Playing Music App With A Spinning Record](https://www.youtube.com/watch?v=TDaSWCZBs9U) | `3:30` | CosmicRa1n | 亮色/浅底旋转黑胶留声机质感、唱臂触控交互与惯性起停实录 |
| 17 | 4. 详情页与留声机 | **Teenage Engineering TP-7** | [Teenage Engineering TP-7: The Art of Subtraction](https://www.youtube.com/watch?v=0KQNiN7KFAY) | `1:48` | futuristUX | 喷砂铝微型留声机物理转盘、克制工业按键与微距材质光影 |
| 18 | 4. 详情页与留声机 | **Teenage Engineering TP-7** | [The Ferrari of Digital Tape Recorders \| TP-7 Review](https://www.youtube.com/watch?v=4QZUBNPBfSs) | `3:11` | Gizmodo | 真实握持比例、电动转盘阻尼手感与录音/回放物理交互特写 |

---

## 模块 1：首页（单张展品展示 + 奶白/亮色韩系时尚桌面质感与 3D 拟物触感）

> 对应静态截图库：[`../01-home/`](../01-home/)。本模块重点观察**单张主照片的居中视觉占比、奶白/燕麦白画布氛围、厚实拍立得白边比例，以及 (Not Boring) 级别的 3D 拟物光影与弹簧阻尼手感**。

### 1. Fomz — `LIVEPHOTO IN ANDROID USING FOMZ TUTORIAL`
[![LIVEPHOTO IN ANDROID USING FOMZ TUTORIAL](./strips/01_fomz_polaroid_WSz484o3D-c.jpg)](https://www.youtube.com/watch?v=WSz484o3D-c)
- **所属 App**：Fomz ｜ **时长**：`0:55`（11.7 万播放） ｜ **频道**：ISANG K
- **YouTube 直链**：<https://www.youtube.com/watch?v=WSz484o3D-c>
- **重点抄袭 / 观察**：Android 真机上的拍立得相纸边框渲染效果、单张展品居中呈现比例，以及相纸动态预览时的帧率与边框投影克制度。

### 2. Fomz — `Fomz Retro Camera, Film Camera Walkthrough`
[![Fomz Retro Camera, Film Camera Walkthrough](./strips/01_fomz_walkthrough_SpT3WtjcFAU.jpg)](https://www.youtube.com/watch?v=SpT3WtjcFAU)
- **所属 App**：Fomz ｜ **时长**：`3:52`（1.6 万播放） ｜ **频道**：i am Poets
- **YouTube 直链**：<https://www.youtube.com/watch?v=SpT3WtjcFAU>
- **重点抄袭 / 观察**：完整浏览 Fomz 的成片相纸展示流与复古胶片主题切换方式，观察界面顶部/底部控件如何保持极简不抢主图风头。

### 3. Tezza 官方 — `How To Make a PERFECT IG Post with Tezza App`
[![How To Make a PERFECT IG Post with Tezza App](./strips/01_tezza_official_755NI01twXc.jpg)](https://www.youtube.com/watch?v=755NI01twXc)
- **所属 App**：Tezza ｜ **时长**：`0:30`（3.2 万播放） ｜ **频道**：Tezza App
- **YouTube 直链**：<https://www.youtube.com/watch?v=755NI01twXc>
- **重点抄袭 / 观察**：高明度低饱和的暖奶白/燕麦白背景配色、杂志级衬线排版留白比例，以及卡片切入时的轻盈呼吸感节奏。

### 4. (Not Boring) 官方 — `(Not Boring) Habits App`
[![(Not Boring) Habits App](./strips/01_notboring_habits_oj2y4IG93Ic.jpg)](https://www.youtube.com/watch?v=oj2y4IG93Ic)
- **所属 App**：(Not Boring) Habits ｜ **时长**：`1:05` ｜ **频道**：Not Boring Software
- **YouTube 直链**：<https://www.youtube.com/watch?v=oj2y4IG93Ic>
- **重点抄袭 / 观察**：Apple Design Award 标杆级 3D 拟物微交互——重点看立体按钮按压形变、柔和漫反射高光与干脆克制的物理弹簧回弹曲线。

### 5. (Not Boring) 深度设计拆解 — `(Not Boring): Simple Apps, Masterful Craft | App Breakdown #8`
[![(Not Boring): Simple Apps, Masterful Craft | App Breakdown #8](./strips/01_notboring_breakdown_GWR2qwnHYdE.jpg)](https://www.youtube.com/watch?v=GWR2qwnHYdE)
- **所属 App**：(Not Boring) 全系列 ｜ **时长**：`34:03` ｜ **频道**：App Breakdown
- **YouTube 直链**：<https://www.youtube.com/watch?v=GWR2qwnHYdE>
- **重点抄袭 / 观察**：长视频逐帧拆解「极简界面 + 顶级 3D 拟物工艺」的设计方法论：重点抄袭其材质光泽层次、环境光阴影衰减、手势跟手阻尼与声画微反馈配合。

### 6. 韩系美学实测（Sangah Choi 최상아）— `before you buy a vintage cam…try these apps first`
[![before you buy a vintage cam…try these apps first](./strips/01_korean_film_apps_aabSoXtus4w.jpg)](https://www.youtube.com/watch?v=aabSoXtus4w)
- **所属 App**：多款韩系热门胶片/拍立得 App 横评 ｜ **时长**：`7:47`（6.8 万播放） ｜ **频道**：Sangah Choi 최상아
- **YouTube 直链**：<https://www.youtube.com/watch?v=aabSoXtus4w>
- **重点抄袭 / 观察**：把握当下年轻韩系审美对「不刺眼、柔和清透、有生活时尚杂志感」的界面调色与相纸陈列偏好，避免做成廉价厚重旧拟物。

---

## 模块 2：相册设计（4×4 每页 16 张翻页实体相册 / 收藏夹与网格节奏）

> 对应静态截图库：[`../02-album-4x4/`](../02-album-4x4/)。本模块重点观察**每页 16 格（4×4）的网格呼吸感、实体相册书脊中缝阴影与 3D 翻页动效、拍立得相纸底纹质感以及底部悬浮操作胶囊**。

### 7. 富士官方 instax UP! — `How to use the instax UP! App`
[![How to use the instax UP! App](./strips/02_instaxup_official_DN2yt8aWgyw.jpg)](https://www.youtube.com/watch?v=DN2yt8aWgyw)
- **所属 App**：instax UP! ｜ **时长**：`0:40`（4.2 万播放） ｜ **频道**：FUJIFILM Belgium
- **YouTube 直链**：<https://www.youtube.com/watch?v=DN2yt8aWgyw>
- **重点抄袭 / 观察**：实体拍立得相纸归档后的陈列感、多质感桌面底板（织物/木纹/纯色纸面）与白色相纸边缘的柔和投影对比，以及网格/拼贴视图顺滑切换。

### 8. Popsa 官方 — `Popsa Layout`
[![Popsa Layout](./strips/02_popsa_layout_6G7zrbjSaqM.jpg)](https://www.youtube.com/watch?v=6G7zrbjSaqM)
- **所属 App**：Popsa ｜ **时长**：`0:19` ｜ **频道**：Popsa
- **YouTube 直链**：<https://www.youtube.com/watch?v=6G7zrbjSaqM>
- **重点抄袭 / 观察**：极短但信息密度极高——重点抄袭相册书页内多图网格自动切换时的位移插值与留白边距比例，保证 16 张同屏依然规整克制。

### 9. Popsa 官方 — `Popsa App Walkthrough`
[![Popsa App Walkthrough](./strips/02_popsa_walkthrough_XL_cVB1IZVM.jpg)](https://www.youtube.com/watch?v=XL_cVB1IZVM)
- **所属 App**：Popsa ｜ **时长**：`1:01` ｜ **频道**：Popsa
- **YouTube 直链**：<https://www.youtube.com/watch?v=XL_cVB1IZVM>
- **重点抄袭 / 观察**：完整实体相册书的选片入册、分页预览与翻页交互节奏，重点参考书页外护边、页码标识位置与无割裂的编辑入口。

### 10. Cosmos 深度设计拆解 — `Cosmos: 3D Visual Onboarding, Adaptive Search & Layered Animations | App Breakdown #30`
[![Cosmos: 3D Visual Onboarding, Adaptive Search & Layered Animations | App Breakdown #30](./strips/02_cosmos_breakdown_TCdxUcO9LpQ.jpg)](https://www.youtube.com/watch?v=TCdxUcO9LpQ)
- **所属 App**：Cosmos ｜ **时长**：`23:05` ｜ **频道**：App Breakdown
- **YouTube 直链**：<https://www.youtube.com/watch?v=TCdxUcO9LpQ>
- **重点抄袭 / 观察**：Apple 精选策展级视觉收藏 App 的逐帧动效拆解——重点抄袭无多余文字遮挡的纯净视觉网格、分层共享元素转场以及底部半透明悬浮导航胶囊的收放阻尼。

---

## 模块 3：系统相册选取（顶部下拉选片台 / 照片批量导入与高效整理）

> 对应静态截图库：[`../03-photo-picker/`](../03-photo-picker/)。本模块重点观察**顶部极简三段式工具栏（清空 / 已选张数 / 完成）、4 列高密度直出胶卷网格、高对比多选边框反馈与单手顺滑筛片手势**。

### 11. Darkroom 官方 — `Darkroom Photo Editing Workflow`
[![Darkroom Photo Editing Workflow](./strips/03_darkroom_workflow_paU4jozDopM.jpg)](https://www.youtube.com/watch?v=paU4jozDopM)
- **所属 App**：Darkroom ｜ **时长**：`6:18`（1.5 万播放） ｜ **频道**：Darkroom
- **YouTube 直链**：<https://www.youtube.com/watch?v=paU4jozDopM>
- **重点抄袭 / 观察**：Apple Design Award 级相册流操作体验——重点观察相册列表与网格间的无缝切换、批量选中态视觉反馈，以及顶部下拉/收起选片台时的层级过渡。

### 12. Slidebox — `FASTEST Way to DELETE Phone Photos: Swipe Up with Slidebox`
[![FASTEST Way to DELETE Phone Photos: Swipe Up with Slidebox](./strips/03_slidebox_demo_s4y10HrQvhQ.jpg)](https://www.youtube.com/watch?v=s4y10HrQvhQ)
- **所属 App**：Slidebox ｜ **时长**：`5:32` ｜ **频道**：Pixologie - The Photo Estate Company
- **YouTube 直链**：<https://www.youtube.com/watch?v=s4y10HrQvhQ>
- **重点抄袭 / 观察**：亮白背景下 4 列相机胶卷网格的视觉清爽度、相册桶快速定位方式，以及单手高频选片/归档时利落零延迟的手势响应。

---

## 模块 4：详情页（正面纯图 + 3D 翻面背面信纸写故事 + 微型留声机 / 硬件交互）

> 对应静态截图库：[`../04-detail-and-voice/`](../04-detail-and-voice/)。本模块重点观察**正面纯净拍立得展陈、3D 翻面背面明信片/信纸写故事排版，以及现代拟物黑胶唱盘、拉丝金属唱臂落针与 Teenage Engineering 喷砂铝微型留声机物理转盘手感**。

### 13. Retro — `Retro: Photos with Friends App Review`
[![Retro: Photos with Friends App Review](./strips/04_retro_review_lVBI57qbVw8.jpg)](https://www.youtube.com/watch?v=lVBI57qbVw8)
- **所属 App**：Retro ｜ **时长**：`0:59` ｜ **频道**：Simple Flow
- **YouTube 直链**：<https://www.youtube.com/watch?v=lVBI57qbVw8>
- **重点抄袭 / 观察**：拍立得日记详情页的正面留白比例、日期印章落款位置，以及明信片卡片翻阅时的温润生活感。

### 14. Retro — `RETRO APP - how to use`
[![RETRO APP - how to use](./strips/04_retro_walkthrough_gUN_lQTM-sI.jpg)](https://www.youtube.com/watch?v=gUN_lQTM-sI)
- **所属 App**：Retro ｜ **时长**：`2:32`（8.3 千播放） ｜ **频道**：How to use apps?
- **YouTube 直链**：<https://www.youtube.com/watch?v=gUN_lQTM-sI>
- **重点抄袭 / 观察**：照片详情页与明信片留言的完整交互路径，重点观察正文输入区的纸面留白、克制的功能微标排布与退出返回过渡。

### 15. MD Vinyl 深度设计拆解 — `MD Vinyl: A Lesson in Skeuomorphism and Intentional Design | App Breakdown #29`
[![MD Vinyl: A Lesson in Skeuomorphism and Intentional Design | App Breakdown #29](./strips/04_mdvinyl_breakdown_fVenYkUbuDE.jpg)](https://www.youtube.com/watch?v=fVenYkUbuDE)
- **所属 App**：MD Vinyl ｜ **时长**：`16:59` ｜ **频道**：App Breakdown
- **YouTube 直链**：<https://www.youtube.com/watch?v=fVenYkUbuDE>
- **重点抄袭 / 观察**：**详情页背面微型留声机必看拆解！** 逐帧剖析现代拟物黑胶唱盘的沟槽径向高光、拉丝金属唱臂机械转轴结构、手动拖放唱针落位阻尼，以及如何在亮色/简约界面中做到「精致拟物而不显油腻」。

### 16. Vinyls — `Vinyls - Record Playing Music App With A Spinning Record`
[![Vinyls - Record Playing Music App With A Spinning Record](./strips/04_vinyls_demo_TDaSWCZBs9U.jpg)](https://www.youtube.com/watch?v=TDaSWCZBs9U)
- **所属 App**：Vinyls ｜ **时长**：`3:30`（1.2 万播放） ｜ **频道**：CosmicRa1n
- **YouTube 直链**：<https://www.youtube.com/watch?v=TDaSWCZBs9U>
- **重点抄袭 / 观察**：亮色/哑光浅底唱盘与深色黑胶唱片的高级明暗对比、点击/拖动唱臂时的流畅起停加速度曲线，可与 [`../videos/vinyls_turntable_interaction.mp4`](../videos/vinyls_turntable_interaction.mp4) 的 60fps 实录对照研究。

### 17. Teenage Engineering TP-7 — `Teenage Engineering TP-7: The Art of Subtraction`
[![Teenage Engineering TP-7: The Art of Subtraction](./strips/04_tp7_design_0KQNiN7KFAY.jpg)](https://www.youtube.com/watch?v=0KQNiN7KFAY)
- **所属 App**：Teenage Engineering TP-7（实体硬件工业设计标杆） ｜ **时长**：`1:48`（8.4 千播放） ｜ **频道**：futuristUX
- **YouTube 直链**：<https://www.youtube.com/watch?v=0KQNiN7KFAY>
- **重点抄袭 / 观察**：喷砂阳极氧化铝机身材质、极简几何做减法的物理转盘比例、微小红点录音指示灯与克制机械按键布局——极适合作为像诉照片背面「微型语音留声机」的工业材质参考。

### 18. Teenage Engineering TP-7（Gizmodo）— `The Ferrari of Digital Tape Recorders | TP-7 Review`
[![The Ferrari of Digital Tape Recorders | TP-7 Review](./strips/04_tp7_review_4QZUBNPBfSs.jpg)](https://www.youtube.com/watch?v=4QZUBNPBfSs)
- **所属 App**：Teenage Engineering TP-7（实体硬件评测） ｜ **时长**：`3:11`（9.5 万播放） ｜ **频道**：Gizmodo
- **YouTube 直链**：<https://www.youtube.com/watch?v=4QZUBNPBfSs>
- **重点抄袭 / 观察**：真实单手握持尺度、手指轻按转盘暂停/搓盘倒带的物理阻尼反馈，以及侧边拨杆与极简小屏状态显示的交互仪式感。
