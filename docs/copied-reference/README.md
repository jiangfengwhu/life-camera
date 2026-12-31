# 像诉（life-camera）真实成品 App 1:1 抄袭/对标参考库

本目录为 **「像诉（life-camera）」** 4 大非相机核心界面（**首页**、**4×4 相册设计**、**系统相册选取**、**详情页正面 + 翻面写信与留声机**；**相机模块保持不动**）的**真实成品 App 1:1 抄袭/对标参考库**。

> **素材真实性声明**：本目录收录的全部 **29 张高清截图** 均直接下载自 Apple App Store 官方 CDN（`1206×2622` ～ `1290×2796` 原生高清分辨率），全部 **3 段实录视频** 均来自 [60fps.design](https://60fps.design/) 真实 60fps 真机录屏，另新增 **18 条已验证 YouTube 真实成品 App 演示与深度拆解视频**（含 4 格实拍关键帧预览条，直达入口：[👉 `./youtube/README.md`](./youtube/README.md)），**零 AI 生成假图、零二次重绘**，可直接作为高保真视觉与交互施工蓝本。

---

## 总览对照表（模块 × 主抄成品 App × 抄袭要点）

| 模块 | 目录 | 主抄成品 App | App Store 官方链接 | 具体抄袭要点（配色 / 材质 / 留白比例 / 交互动效） |
| --- | --- | --- | --- | --- |
| **1. 首页**<br>单张展品展示 + 奶白/亮色韩系时尚桌面质感 | [`./01-home/`](./01-home/) | **Fomz**<br>**Tezza**<br>**Chic Cam**<br>**(Not Boring) Vibes / Weather**<br>**Polaroid** | [Fomz](https://apps.apple.com/us/app/fomz-vintage-analog-camera/id1615744942) · [Tezza](https://apps.apple.com/us/app/tezza-aesthetic-photo-editor/id1393061654)<br>[Chic Cam](https://apps.apple.com/us/app/chic-stylish-camera/id1462999056) · [Vibes](https://apps.apple.com/us/app/not-boring-vibes/id1661440185)<br>[Weather](https://apps.apple.com/us/app/not-boring-weather/id1531063436) · [Polaroid](https://apps.apple.com/us/app/polaroid/id1421833880) | • **配色与基底**：奶白/燕麦白桌面底色（高明度低饱和暖白，拒绝惨白刺眼）与极净杂志级负空间；<br>• **材质与立体感**：厚实相纸白边、微妙微倾叠卡、自然桌面漫反射软阴影与 (Not Boring) 轻盈 3D 触感控件；<br>• **留白比例**：单张主照片稳居视觉黄金中心，画面四周保留慷慨呼吸留白，底部零冗杂按钮；<br>• **交互动效**：3D 物理弹簧叠卡滑切与轻盈微倾视差。 |
| **2. 4×4 相册设计**<br>每页 16 张翻页实体相册 | [`./02-album-4x4/`](./02-album-4x4/) | **Popsa**<br>**instax UP!**<br>**Tezza**<br>**Cosmos** | [Popsa](https://apps.apple.com/us/app/popsa-print-your-photos/id936799728) · [instax UP!](https://apps.apple.com/us/app/instax-up-scan-instax-photos/id1664064756)<br>[Tezza](https://apps.apple.com/us/app/tezza-aesthetic-photo-editor/id1393061654) · [Cosmos](https://apps.apple.com/us/app/cosmos-search-discover/id1577975475) | • **配色与材质**：精装实体画册纸张微纹理、柔和书脊中缝折痕阴影、相纸微边与亚麻/木纹/奶白背景；<br>• **网格与留白**：4×4（每页 16 格）紧凑匀称格栅秩序，格子间保留克制细缝与页边护边距，兼顾「一眼总览」与「实体翻书感」；<br>• **交互动效**：3D 实体书页卷边翻页、翻页过程纸面高光与中缝投影联动、底部极简悬浮导航胶囊。 |
| **3. 系统相册选取**<br>顶部下拉选片台 / 照片导入选取 | [`./03-photo-picker/`](./03-photo-picker/) | **Darkroom**<br>**Popsa**<br>**Slidebox** | [Darkroom](https://apps.apple.com/us/app/darkroom-photo-video-editor/id953286746) · [Popsa](https://apps.apple.com/us/app/popsa-print-your-photos/id936799728)<br>[Slidebox](https://apps.apple.com/us/app/slidebox-photo-cleaner-app/id984305203) | • **配色与层级**：干净高对比亮白/浅灰选片台顶栏、清晰高饱和选中描边与右下角序号/勾选徽标；<br>• **网格与效率**：4 列高密度直出相机胶卷网格，顶部极简「清空 / 已选张数 / 完成」三段式布局；<br>• **交互动效**：干脆利落的多选反馈、相册桶快速切换与无割裂底部/顶部弹层收放。 |
| **4. 详情页**<br>正面纯图 + 3D 翻面写信 + 微型留声机 | [`./04-detail-and-voice/`](./04-detail-and-voice/) | **Fomz**<br>**Retro**<br>**MD Vinyl**<br>**Vinyls** | [Fomz](https://apps.apple.com/us/app/fomz-vintage-analog-camera/id1615744942) · [Retro](https://apps.apple.com/us/app/retro-photos-with-friends/id6443709020)<br>[MD Vinyl](https://apps.apple.com/us/app/md-vinyl-music-app/id1606306441) · [Vinyls](https://apps.apple.com/us/app/vinyls-record-player/id1556054655) | • **正面与翻面**：正面纯净拍立得/明信片全幅展陈；3D Y 轴翻面后呈现相纸背面信纸区域，支持手写风/编辑体写故事与右下角 `DATE / FILM` 复古落款；<br>• **微型留声机**：亮色/奶白底座搭配精工金属唱臂、黑胶唱片径向拉丝反光与真实落针旋转动画；<br>• **留白与材质**：纸张纤维微质感、柔和卡纸厚度投影与克制单色功能微标。 |
| **5. 60fps 交互动效实录**<br>真机物理手势与拟物反馈 | [`./videos/`](./videos/) | **Vinyls**<br>**Roll Camera**<br>**Biscuit Camera** | [60fps.design](https://60fps.design/) | 60fps 真机实录参考：黑胶唱臂落针与转盘惯性、3D 实体盒盖与胶卷装填阻尼、画框形态与色彩动态呼应。 |
| **6. YouTube 演示与深度拆解视频库**<br>18 条实拍演示 + 4 格关键帧预览条 | [`./youtube/README.md`](./youtube/README.md) | **Fomz · Tezza · (Not Boring)**<br>**instax UP! · Popsa · Cosmos**<br>**Darkroom · Slidebox**<br>**Retro · MD Vinyl · Vinyls · TP-7** | [查看全部 18 条视频](./youtube/README.md) | 覆盖全部 4 大非相机模块的真实成品 App 完整操作演示与逐帧设计拆解，GitHub 页内直接看 4 格实拍画面，点击即跳转 YouTube 播放。 |

---

## 模块 1：首页（`01-home/`）— 单张展品展示 + 奶白/亮色韩系时尚桌面质感

本模块聚焦首页单张展品的视觉中心感、奶白/亮色韩系杂志排版呼吸感，以及轻盈立体的 3D 拟物材质表现。

<table>
  <tr>
    <td align="center" valign="top" width="33%">
      <img src="./01-home/fomz_01_polaroid_stack.jpg" width="240" alt="Fomz 拍立得叠卡展示" /><br />
      <strong>Fomz</strong>（<code>fomz_01_polaroid_stack.jpg</code>）<br />
      <sub>抄袭要点：错落微倾的拍立得照片叠卡层次、自然柔和投影与圆角相纸裁切比例。</sub>
    </td>
    <td align="center" valign="top" width="33%">
      <img src="./01-home/fomz_05_polaroid_single.jpg" width="240" alt="Fomz 单张拍立得展示" /><br />
      <strong>Fomz</strong>（<code>fomz_05_polaroid_single.jpg</code>）<br />
      <sub>抄袭要点：单张相片居中聚焦展陈、精致胶片边框与极克制胶片信息印记。</sub>
    </td>
    <td align="center" valign="top" width="33%">
      <img src="./01-home/tezza_03_cream_editorial.jpg" width="240" alt="Tezza 奶白杂志排印" /><br />
      <strong>Tezza</strong>（<code>tezza_03_cream_editorial.jpg</code>）<br />
      <sub>抄袭要点：低饱和奶白/燕麦白背景、韩系/欧美时尚杂志级衬线字体与高呼吸感留白。</sub>
    </td>
  </tr>
  <tr>
    <td align="center" valign="top" width="33%">
      <img src="./01-home/tezza_04_cream_card.jpg" width="240" alt="Tezza 奶白画框卡片" /><br />
      <strong>Tezza</strong>（<code>tezza_04_cream_card.jpg</code>）<br />
      <sub>抄袭要点：奶白画布上的极净圆角卡片与温润低反差色调统一感。</sub>
    </td>
    <td align="center" valign="top" width="33%">
      <img src="./01-home/chiccam_01_minimal_white.jpg" width="240" alt="Chic Cam 极简纯白展示" /><br />
      <strong>Chic Cam</strong>（<code>chiccam_01_minimal_white.jpg</code>）<br />
      <sub>抄袭要点：极简亮白界面秩序、细腻边界阴影与清透现代的年轻摄影调性。</sub>
    </td>
    <td align="center" valign="top" width="33%">
      <img src="./01-home/chiccam_07_gallery_style.jpg" width="240" alt="Chic Cam 画廊展陈风格" /><br />
      <strong>Chic Cam</strong>（<code>chiccam_07_gallery_style.jpg</code>）<br />
      <sub>抄袭要点：亮色展厅画框比例、画面视觉绝对优先与轻量化辅助装饰。</sub>
    </td>
  </tr>
  <tr>
    <td align="center" valign="top" width="33%">
      <img src="./01-home/notboring_vibes_07_tactile.png" width="240" alt="Not Boring Vibes 3D 拟物触感" /><br />
      <strong>(Not Boring) Vibes</strong>（<code>notboring_vibes_07_tactile.png</code>）<br />
      <sub>抄袭要点：极具把玩欲望的 3D 立体材质球面反光、自然微阴影与物理按压反馈。</sub>
    </td>
    <td align="center" valign="top" width="33%">
      <img src="./01-home/notboring_weather_06_light3d.jpg" width="240" alt="Not Boring Weather 亮色 3D 质感" /><br />
      <strong>(Not Boring) Weather</strong>（<code>notboring_weather_06_light3d.jpg</code>）<br />
      <sub>抄袭要点：亮色高明度空间下的柔和 3D 漫反射光照与轻盈空气感。</sub>
    </td>
    <td align="center" valign="top" width="33%">
      <img src="./01-home/polaroid_04_classic_frame.jpg" width="240" alt="Polaroid 经典拍立得画框" /><br />
      <strong>Polaroid</strong>（<code>polaroid_04_classic_frame.jpg</code>）<br />
      <sub>抄袭要点：经典宝丽来上窄下宽不对称相纸白边黄金比例与内框微陷阴影。</sub>
    </td>
  </tr>
</table>

---

## 模块 2：4×4 相册设计（`02-album-4x4/`）— 每页 16 张翻页实体相册

本模块聚焦「每页 16 张（4×4）实体翻页相册」的页面排版秩序、书脊折痕与 3D 翻页动效、相纸陈列质感以及底部悬浮交互条。

<table>
  <tr>
    <td align="center" valign="top" width="33%">
      <img src="./02-album-4x4/tezza_06_cream_grid.jpg" width="240" alt="Tezza 奶白画册网格" /><br />
      <strong>Tezza</strong>（<code>tezza_06_cream_grid.jpg</code>）<br />
      <sub>抄袭要点：奶白画布下的规整照片网格、克制网格缝隙与整体色调和谐度。</sub>
    </td>
    <td align="center" valign="top" width="33%">
      <img src="./02-album-4x4/popsa_01_photobook_spread.jpg" width="240" alt="Popsa 精装相册跨页" /><br />
      <strong>Popsa</strong>（<code>popsa_01_photobook_spread.jpg</code>）<br />
      <sub>抄袭要点：实体精装相册摊开视角、书页白边护距与真实中缝折痕阴影。</sub>
    </td>
    <td align="center" valign="top" width="33%">
      <img src="./02-album-4x4/popsa_03_page_grid.jpg" width="240" alt="Popsa 多页总览网格" /><br />
      <strong>Popsa</strong>（<code>popsa_03_page_grid.jpg</code>）<br />
      <sub>抄袭要点：相册分页秩序、每页规整图格排布与清晰的页码呼吸感。</sub>
    </td>
  </tr>
  <tr>
    <td align="center" valign="top" width="33%">
      <img src="./02-album-4x4/popsa_07_3d_page_turn.jpg" width="240" alt="Popsa 3D 实体翻页" /><br />
      <strong>Popsa</strong>（<code>popsa_07_3d_page_turn.jpg</code>）<br />
      <sub>抄袭要点：交互式 3D 书页弯曲翻页效果、翻起纸页的柔光梯度与底部圆钮控件。</sub>
    </td>
    <td align="center" valign="top" width="33%">
      <img src="./02-album-4x4/instaxup_01_album_grid.png" width="240" alt="instax UP! 相纸网格" /><br />
      <strong>instax UP!</strong>（<code>instaxup_01_album_grid.png</code>）<br />
      <sub>抄袭要点：高密度拍立得相纸 4 列陈列感，单张缩略图仍保留清晰白边辨识度。</sub>
    </td>
    <td align="center" valign="top" width="33%">
      <img src="./02-album-4x4/instaxup_04_tactile_collection.png" width="240" alt="instax UP! 拟物相册收藏" /><br />
      <strong>instax UP!</strong>（<code>instaxup_04_tactile_collection.png</code>）<br />
      <sub>抄袭要点：实体相纸收集成就感、桌面散落/归档视图切换与轻微立体厚度。</sub>
    </td>
  </tr>
  <tr>
    <td align="center" valign="top" width="33%">
      <img src="./02-album-4x4/instaxup_05_textured_bg_grid.png" width="240" alt="instax UP! 纹理背景相册" /><br />
      <strong>instax UP!</strong>（<code>instaxup_05_textured_bg_grid.png</code>）<br />
      <sub>抄袭要点：细腻底纹纸面/桌面材质与相纸白边之间的柔和层次对比。</sub>
    </td>
    <td align="center" valign="top" width="33%">
      <img src="./02-album-4x4/cosmos_02_curated_grid.jpg" width="240" alt="Cosmos 策展级网格" /><br />
      <strong>Cosmos</strong>（<code>cosmos_02_curated_grid.jpg</code>）<br />
      <sub>抄袭要点：极简零干扰策展级视觉网格，无多余文字标题遮挡照片主体。</sub>
    </td>
    <td align="center" valign="top" width="33%">
      <img src="./02-album-4x4/cosmos_07_floating_bar.jpg" width="240" alt="Cosmos 悬浮操作栏" /><br />
      <strong>Cosmos</strong>（<code>cosmos_07_floating_bar.jpg</code>）<br />
      <sub>抄袭要点：轻盈半透明悬浮胶囊操作条与高留白页面底部的收束比例。</sub>
    </td>
  </tr>
</table>

---

## 模块 3：系统相册选取（`03-photo-picker/`）— 顶部下拉选片台 / 照片导入选取

本模块聚焦从系统相册快速批量挑片导入的选片台布局、选中态高对比框选反馈与紧凑高效的 4 列缩略图节奏。

<table>
  <tr>
    <td align="center" valign="top" width="33%">
      <img src="./03-photo-picker/darkroom_06_batch_picker.jpg" width="240" alt="Darkroom 批量选片台" /><br />
      <strong>Darkroom</strong>（<code>darkroom_06_batch_picker.jpg</code>）<br />
      <sub>抄袭要点：顶部极简「Clear / 5 photos / Done」三段栏 + 4 列紧凑方格 + 醒目实色选中边框。</sub>
    </td>
    <td align="center" valign="top" width="33%">
      <img src="./03-photo-picker/popsa_05_album_picker.jpg" width="240" alt="Popsa 相册分桶选片" /><br />
      <strong>Popsa</strong>（<code>popsa_05_album_picker.jpg</code>）<br />
      <sub>抄袭要点：清晰直观的本地相册分桶列表、一键勾选反馈与底部确认流转节奏。</sub>
    </td>
    <td align="center" valign="top" width="33%">
      <img src="./03-photo-picker/slidebox_02_camera_roll_grid.png" width="240" alt="Slidebox 相机胶卷网格" /><br />
      <strong>Slidebox</strong>（<code>slidebox_02_camera_roll_grid.png</code>）<br />
      <sub>抄袭要点：极净亮白相机胶卷网格、零干扰快速滑选与清晰的顶部相册切换入口。</sub>
    </td>
  </tr>
</table>

---

## 模块 4：详情页（`04-detail-and-voice/`）— 正面纯图 + 3D 翻面写信 + 微型留声机

本模块聚焦展品详情页的双面实体体验：正面纯净全幅赏析、3D 翻面后在相纸背面信纸书写回忆与日期落款，以及极具触感与仪式感的微型黑胶留声机语音播放控件。

<table>
  <tr>
    <td align="center" valign="top" width="33%">
      <img src="./04-detail-and-voice/fomz_08_photo_back_letter.jpg" width="240" alt="Fomz 照片背面写信" /><br />
      <strong>Fomz</strong>（<code>fomz_08_photo_back_letter.jpg</code>）<br />
      <sub>抄袭要点：1:1 必抄参考！相纸翻面后的暖白信纸质感、精致正文排印、右下角 <code>DATE / FILM</code> 复古等宽落款与底部极简四图标工具栏。</sub>
    </td>
    <td align="center" valign="top" width="33%">
      <img src="./04-detail-and-voice/retro_03_postcard_message.jpg" width="240" alt="Retro 明信片寄语" /><br />
      <strong>Retro</strong>（<code>retro_03_postcard_message.jpg</code>）<br />
      <sub>抄袭要点：实体明信片式图文寄语排布、温暖生活化的短文案留白与轻盈卡片阴影。</sub>
    </td>
    <td align="center" valign="top" width="33%">
      <img src="./04-detail-and-voice/retro_04_polaroid_detail.jpg" width="240" alt="Retro 拍立得详情视图" /><br />
      <strong>Retro</strong>（<code>retro_04_polaroid_detail.jpg</code>）<br />
      <sub>抄袭要点：拍立得正面纯图详情展陈、利落日期印章与克制的底部操作区。</sub>
    </td>
  </tr>
  <tr>
    <td align="center" valign="top" width="33%">
      <img src="./04-detail-and-voice/mdvinyl_02_turntable_detail.jpg" width="240" alt="MD Vinyl 留声机唱盘细节" /><br />
      <strong>MD Vinyl</strong>（<code>mdvinyl_02_turntable_detail.jpg</code>）<br />
      <sub>抄袭要点：拉丝金属唱臂机械转轴细节、黑胶沟槽径向各向异性反光与中心封面圆标比例。</sub>
    </td>
    <td align="center" valign="top" width="33%">
      <img src="./04-detail-and-voice/mdvinyl_03_tactile_player.jpg" width="240" alt="MD Vinyl 触感播放器" /><br />
      <strong>MD Vinyl</strong>（<code>mdvinyl_03_tactile_player.jpg</code>）<br />
      <sub>抄袭要点：拟物黑胶播放台与极简控制按钮的材质层次、克制微投影与单手操作布局。</sub>
    </td>
    <td align="center" valign="top" width="33%">
      <img src="./04-detail-and-voice/mdvinyl_07_light_vinyl.jpg" width="240" alt="MD Vinyl 亮色黑胶质感" /><br />
      <strong>MD Vinyl</strong>（<code>mdvinyl_07_light_vinyl.jpg</code>）<br />
      <sub>抄袭要点：亮色/奶白桌面风格下的黑胶留声机配色融合，完美契合像诉亮色桌面氛围。</sub>
    </td>
  </tr>
  <tr>
    <td align="center" valign="top" width="33%">
      <img src="./04-detail-and-voice/vinyls_01_record_player.jpg" width="240" alt="Vinyls 留声机整体布局" /><br />
      <strong>Vinyls</strong>（<code>vinyls_01_record_player.jpg</code>）<br />
      <sub>抄袭要点：经典圆盘唱机与唱针落位构图、清晰视觉主次与精致微拟物表面材质。</sub>
    </td>
    <td align="center" valign="top" width="33%">
      <img src="./04-detail-and-voice/vinyls_04_light_platter.jpg" width="240" alt="Vinyls 亮色唱盘底座" /><br />
      <strong>Vinyls</strong>（<code>vinyls_04_light_platter.jpg</code>）<br />
      <sub>抄袭要点：浅色/奶白哑光底座与金属唱臂的高级对比度，适合作为照片背面微型留声机组件。</sub>
    </td>
    <td align="center" valign="top" width="33%">
      &nbsp;
    </td>
  </tr>
</table>

---

## 交互动效与真机演示视频专区（YouTube 精选 + `videos/` 60fps 实录）

> **🎬 完整 YouTube 视频参考库（18 条已验证演示与深度拆解）**：[**点击进入 `./youtube/README.md` 查看全部 18 条视频与逐条拆解要点 →**](./youtube/README.md)
>
> 下方先摘要精选覆盖 4 大非相机模块的 **6 条最具代表性 YouTube 视频**（点击任意 4 格预览条即可直接跳转 YouTube 原视频观看），随后附带 `videos/` 目录内可直接离线播放的 60fps.design MP4 真机实录。

### YouTube 精选速览（4 大模块 × 6 条代表视频）

- **模块 1 · 首页｜Fomz 拍立得边框与实拍交互**（`0:55` · [YouTube 直链](https://www.youtube.com/watch?v=WSz484o3D-c)）
  [![Fomz LIVEPHOTO IN ANDROID USING FOMZ TUTORIAL](./youtube/strips/01_fomz_polaroid_WSz484o3D-c.jpg)](https://www.youtube.com/watch?v=WSz484o3D-c)

- **模块 1 · 首页｜(Not Boring) 3D 拟物光影、材质与阻尼深度拆解**（`34:03` · [YouTube 直链](https://www.youtube.com/watch?v=GWR2qwnHYdE)）
  [![(Not Boring): Simple Apps, Masterful Craft | App Breakdown #8](./youtube/strips/01_notboring_breakdown_GWR2qwnHYdE.jpg)](https://www.youtube.com/watch?v=GWR2qwnHYdE)

- **模块 2 · 4×4 相册｜富士官方 instax UP! 拍立得归档与多质感底板网格**（`0:40` · [YouTube 直链](https://www.youtube.com/watch?v=DN2yt8aWgyw)）
  [![How to use the instax UP! App](./youtube/strips/02_instaxup_official_DN2yt8aWgyw.jpg)](https://www.youtube.com/watch?v=DN2yt8aWgyw)

- **模块 2 · 4×4 相册｜Popsa 官方实体相册书翻页预览与编辑体验**（`1:01` · [YouTube 直链](https://www.youtube.com/watch?v=XL_cVB1IZVM)）
  [![Popsa App Walkthrough](./youtube/strips/02_popsa_walkthrough_XL_cVB1IZVM.jpg)](https://www.youtube.com/watch?v=XL_cVB1IZVM)

- **模块 3 · 系统相册选取｜Darkroom 官方亮色批量选片与相册流操作**（`6:18` · [YouTube 直链](https://www.youtube.com/watch?v=paU4jozDopM)）
  [![Darkroom Photo Editing Workflow](./youtube/strips/03_darkroom_workflow_paU4jozDopM.jpg)](https://www.youtube.com/watch?v=paU4jozDopM)

- **模块 4 · 详情页与微型留声机｜MD Vinyl 现代拟物黑胶/唱臂/触感深度拆解**（`16:59` · [YouTube 直链](https://www.youtube.com/watch?v=fVenYkUbuDE)）
  [![MD Vinyl: A Lesson in Skeuomorphism and Intentional Design | App Breakdown #29](./youtube/strips/04_mdvinyl_breakdown_fVenYkUbuDE.jpg)](https://www.youtube.com/watch?v=fVenYkUbuDE)

---

### 60fps.design 本地离线实录（`videos/`）

本专区收录 3 段来自 [60fps.design](https://60fps.design/) 的原生 60fps 真机交互实录视频（`2160×2160`，`60.0fps`），用于在研发阶段逐帧拆解弹簧阻尼、唱臂落针与实体触感反馈。

| 视频文件（本地相对路径直链） | 出处 App | 规格（分辨率 / 帧率 / 时长） | 60fps.design 来源 | 核心动效拆解要点 |
| --- | --- | --- | --- | --- |
| [`./videos/vinyls_turntable_interaction.mp4`](./videos/vinyls_turntable_interaction.mp4) | **Vinyls** | `2160×2160` · `60fps` · `9.3s` | [60fps.design — Vinyls](https://60fps.design/apps/vinyls) | 唱臂平稳摆入黑胶外圈落针、唱片由静止加速至匀速旋转、暂停时唱臂回位与惯性减速曲线。 |
| [`./videos/roll_camera_3d_tactile.mp4`](./videos/roll_camera_3d_tactile.mp4) | **Roll Camera** | `2160×2160` · `60fps` · `20.8s` | [60fps.design — Roll Camera](https://60fps.design/apps/roll-camera) | 3D 实体物件掀开、装入与回弹的高阻尼物理弹簧曲线，适合参考相册翻页与卡片翻面阻尼。 |
| [`./videos/biscuit_camera_motion.mp4`](./videos/biscuit_camera_motion.mp4) | **Biscuit Camera** | `2160×2160` · `60fps` · `12.9s` | [60fps.design — Biscuit Camera](https://60fps.design/apps/biscuit-camera) | 轻盈亮色画框切换、照片卡片弹性进出场与色彩呼应过渡，适合参考首页单张展品交互节奏。 |
