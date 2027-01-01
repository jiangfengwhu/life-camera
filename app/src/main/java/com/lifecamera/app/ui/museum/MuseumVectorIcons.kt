package com.lifecamera.app.ui.museum

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * 全站定制 1.5dp 纤细圆角线性矢量图标集合（20dp 视觉框，零 Compose Canvas，零 Unicode 字符）：
 * 统一用于详情页顶栏、单层暖奶白悬浮底栏、正面有声黑胶诱饵与选片台轻盈胶囊。
 */
object MuseumVectorIcons {

    private val InkStroke = SolidColor(Color(0xFF3A342C))

    private inline fun thinIcon(
        name: String,
        block: ImageVector.Builder.() -> Unit,
    ): ImageVector = ImageVector.Builder(
        name = name,
        defaultWidth = 20.dp,
        defaultHeight = 20.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply(block).build()

    /** 返回（纤细圆角左箭头）。 */
    val Back: ImageVector by lazy {
        thinIcon("MuseumBack") {
            path(
                stroke = InkStroke,
                strokeLineWidth = 1.65f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(15.2f, 5.5f)
                lineTo(8.7f, 12f)
                lineTo(15.2f, 18.5f)
            }
        }
    }

    /** 完成勾选（纤细圆角对勾）。 */
    val Check: ImageVector by lazy {
        thinIcon("MuseumCheck") {
            path(
                stroke = InkStroke,
                strokeLineWidth = 1.7f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(5.5f, 12.6f)
                lineTo(10.0f, 17.0f)
                lineTo(18.8f, 7.6f)
            }
        }
    }

    /** 涂鸦手账（纤细钢笔/画笔笔尖）。 */
    val Doodle: ImageVector by lazy {
        thinIcon("MuseumDoodle") {
            path(
                stroke = InkStroke,
                strokeLineWidth = 1.55f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(15.6f, 4.9f)
                lineTo(19.1f, 8.4f)
                lineTo(9.2f, 18.3f)
                lineTo(4.8f, 19.2f)
                lineTo(5.7f, 14.8f)
                close()
                moveTo(13.2f, 7.3f)
                lineTo(16.7f, 10.8f)
            }
        }
    }

    /** 翻转正反面（双弧形旋转翻面箭头）。 */
    val FlipCard: ImageVector by lazy {
        thinIcon("MuseumFlipCard") {
            path(
                stroke = InkStroke,
                strokeLineWidth = 1.55f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                // 上弧右向翻转
                moveTo(5.2f, 9.8f)
                curveTo(6.4f, 6.4f, 9.4f, 4.8f, 12.8f, 5.2f)
                curveTo(15.6f, 5.5f, 17.8f, 7.3f, 18.7f, 9.8f)
                moveTo(16.1f, 9.3f)
                lineTo(18.9f, 10.1f)
                lineTo(19.4f, 7.2f)
                // 下弧左向回翻
                moveTo(18.8f, 14.2f)
                curveTo(17.6f, 17.6f, 14.6f, 19.2f, 11.2f, 18.8f)
                curveTo(8.4f, 18.5f, 6.2f, 16.7f, 5.3f, 14.2f)
                moveTo(7.9f, 14.7f)
                lineTo(5.1f, 13.9f)
                lineTo(4.6f, 16.8f)
            }
        }
    }

    /** 相框材质（精致拍立得/艺术画框图标）。 */
    val FrameMaterial: ImageVector by lazy {
        thinIcon("MuseumFrameMaterial") {
            path(
                stroke = InkStroke,
                strokeLineWidth = 1.55f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                // 外画框轮廓
                moveTo(6.0f, 3.8f)
                lineTo(18.0f, 3.8f)
                curveTo(19.1f, 3.8f, 20.0f, 4.7f, 20.0f, 5.8f)
                lineTo(20.0f, 18.2f)
                curveTo(20.0f, 19.3f, 19.1f, 20.2f, 18.0f, 20.2f)
                lineTo(6.0f, 20.2f)
                curveTo(4.9f, 20.2f, 4.0f, 19.3f, 4.0f, 18.2f)
                lineTo(4.0f, 5.8f)
                curveTo(4.0f, 4.7f, 4.9f, 3.8f, 6.0f, 3.8f)
                close()
                // 内相片窗框（保留拍立得下巴留白比例）
                moveTo(7.2f, 6.8f)
                lineTo(16.8f, 6.8f)
                lineTo(16.8f, 15.2f)
                lineTo(7.2f, 15.2f)
                close()
            }
        }
    }

    /** 保存下载（精致托盘 + 下箭头）。 */
    val SaveDownload: ImageVector by lazy {
        thinIcon("MuseumSaveDownload") {
            path(
                stroke = InkStroke,
                strokeLineWidth = 1.55f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(12.0f, 4.6f)
                lineTo(12.0f, 14.8f)
                moveTo(8.3f, 11.4f)
                lineTo(12.0f, 15.1f)
                lineTo(15.7f, 11.4f)
                moveTo(5.2f, 15.6f)
                lineTo(5.2f, 17.6f)
                curveTo(5.2f, 18.7f, 6.1f, 19.5f, 7.2f, 19.5f)
                lineTo(16.8f, 19.5f)
                curveTo(17.9f, 19.5f, 18.8f, 18.7f, 18.8f, 17.6f)
                lineTo(18.8f, 15.6f)
            }
        }
    }

    /** 分享（精致外发箭头 + 托盘）。 */
    val Share: ImageVector by lazy {
        thinIcon("MuseumShare") {
            path(
                stroke = InkStroke,
                strokeLineWidth = 1.55f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(12.0f, 14.6f)
                lineTo(12.0f, 4.8f)
                moveTo(8.3f, 8.2f)
                lineTo(12.0f, 4.5f)
                lineTo(15.7f, 8.2f)
                moveTo(5.2f, 14.6f)
                lineTo(5.2f, 17.6f)
                curveTo(5.2f, 18.7f, 6.1f, 19.5f, 7.2f, 19.5f)
                lineTo(16.8f, 19.5f)
                curveTo(17.9f, 19.5f, 18.8f, 18.7f, 18.8f, 17.6f)
                lineTo(18.8f, 14.6f)
            }
        }
    }

    /** 删除（纤细极简垃圾桶，搭配低饱和赤陶红 #B85242 使用）。 */
    val Delete: ImageVector by lazy {
        thinIcon("MuseumDelete") {
            path(
                stroke = InkStroke,
                strokeLineWidth = 1.55f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(4.8f, 7.2f)
                lineTo(19.2f, 7.2f)
                moveTo(9.4f, 7.2f)
                lineTo(9.8f, 4.9f)
                curveTo(9.9f, 4.3f, 10.4f, 4.0f, 11.0f, 4.0f)
                lineTo(13.0f, 4.0f)
                curveTo(13.6f, 4.0f, 14.1f, 4.3f, 14.2f, 4.9f)
                lineTo(14.6f, 7.2f)
                moveTo(6.8f, 7.2f)
                lineTo(7.6f, 18.2f)
                curveTo(7.7f, 19.2f, 8.5f, 19.8f, 9.5f, 19.8f)
                lineTo(14.5f, 19.8f)
                curveTo(15.5f, 19.8f, 16.3f, 19.2f, 16.4f, 18.2f)
                lineTo(17.2f, 7.2f)
                moveTo(10.3f, 10.8f)
                lineTo(10.5f, 16.2f)
                moveTo(13.7f, 10.8f)
                lineTo(13.5f, 16.2f)
            }
        }
    }

    /** 迷你黑胶/声波小印记（详情页正面拍立得宽下巴右下角有声诱饵）。 */
    val MiniVinyl: ImageVector by lazy {
        thinIcon("MuseumMiniVinyl") {
            path(
                stroke = InkStroke,
                strokeLineWidth = 1.45f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                // 外黑胶圆盘
                moveTo(20.0f, 12.0f)
                arcTo(8.0f, 8.0f, 0f, isMoreThanHalf = true, isPositiveArc = true, 4.0f, 12.0f)
                arcTo(8.0f, 8.0f, 0f, isMoreThanHalf = true, isPositiveArc = true, 20.0f, 12.0f)
                // 唱片沟槽弧线
                moveTo(8.4f, 8.4f)
                arcTo(5.1f, 5.1f, 0f, isMoreThanHalf = false, isPositiveArc = true, 12.0f, 6.9f)
                moveTo(15.6f, 15.6f)
                arcTo(5.1f, 5.1f, 0f, isMoreThanHalf = false, isPositiveArc = true, 12.0f, 17.1f)
            }
            // 中心唱片贴标小圆点
            path(
                fill = InkStroke,
                pathFillType = PathFillType.NonZero,
            ) {
                moveTo(14.0f, 12.0f)
                arcTo(2.0f, 2.0f, 0f, isMoreThanHalf = true, isPositiveArc = true, 10.0f, 12.0f)
                arcTo(2.0f, 2.0f, 0f, isMoreThanHalf = true, isPositiveArc = true, 14.0f, 12.0f)
            }
        }
    }

    /** 标准实心圆角右向播放三角形图标（3D 拟态卡带「播放」物理按键）。 */
    val PlayTriangle: ImageVector by lazy {
        thinIcon("MuseumPlayTriangle") {
            path(
                fill = InkStroke,
                pathFillType = PathFillType.NonZero,
            ) {
                moveTo(8.2f, 7.0f)
                quadTo(8.2f, 5.6f, 9.41f, 6.3f)
                lineTo(18.07f, 11.3f)
                quadTo(19.28f, 12.0f, 18.07f, 12.7f)
                lineTo(9.41f, 17.7f)
                quadTo(8.2f, 18.4f, 8.2f, 17.0f)
                close()
            }
        }
    }

    /** 向下小尖角（选片台相册下拉筛选）。 */
    val ChevronDown: ImageVector by lazy {
        thinIcon("MuseumChevronDown") {
            path(
                stroke = InkStroke,
                strokeLineWidth = 1.6f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(7.0f, 9.6f)
                lineTo(12.0f, 14.6f)
                lineTo(17.0f, 9.6f)
            }
        }
    }

    /** 向上小尖角（选片台相册收起筛选）。 */
    val ChevronUp: ImageVector by lazy {
        thinIcon("MuseumChevronUp") {
            path(
                stroke = InkStroke,
                strokeLineWidth = 1.6f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(7.0f, 14.4f)
                lineTo(12.0f, 9.4f)
                lineTo(17.0f, 14.4f)
            }
        }
    }

    /** 2×2 活页相册网格（首页右上角切换键，与详情页统一 1.5dp 纤细线性风格）。 */
    val AlbumGrid2x2: ImageVector by lazy {
        thinIcon("MuseumAlbumGrid2x2") {
            path(
                stroke = InkStroke,
                strokeLineWidth = 1.55f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                // 左上格
                moveTo(5.2f, 4.4f)
                lineTo(9.4f, 4.4f)
                curveTo(10.1f, 4.4f, 10.6f, 4.9f, 10.6f, 5.6f)
                lineTo(10.6f, 9.4f)
                curveTo(10.6f, 10.1f, 10.1f, 10.6f, 9.4f, 10.6f)
                lineTo(5.6f, 10.6f)
                curveTo(4.9f, 10.6f, 4.4f, 10.1f, 4.4f, 9.4f)
                lineTo(4.4f, 5.6f)
                curveTo(4.4f, 4.9f, 4.9f, 4.4f, 5.2f, 4.4f)
                close()
                // 右上格
                moveTo(14.6f, 4.4f)
                lineTo(18.4f, 4.4f)
                curveTo(19.1f, 4.4f, 19.6f, 4.9f, 19.6f, 5.6f)
                lineTo(19.6f, 9.4f)
                curveTo(19.6f, 10.1f, 19.1f, 10.6f, 18.4f, 10.6f)
                lineTo(14.6f, 10.6f)
                curveTo(13.9f, 10.6f, 13.4f, 10.1f, 13.4f, 9.4f)
                lineTo(13.4f, 5.6f)
                curveTo(13.4f, 4.9f, 13.9f, 4.4f, 14.6f, 4.4f)
                close()
                // 左下格
                moveTo(5.6f, 13.4f)
                lineTo(9.4f, 13.4f)
                curveTo(10.1f, 13.4f, 10.6f, 13.9f, 10.6f, 14.6f)
                lineTo(10.6f, 18.4f)
                curveTo(10.6f, 19.1f, 10.1f, 19.6f, 9.4f, 19.6f)
                lineTo(5.6f, 19.6f)
                curveTo(4.9f, 19.6f, 4.4f, 19.1f, 4.4f, 18.4f)
                lineTo(4.4f, 14.6f)
                curveTo(4.4f, 13.9f, 4.9f, 13.4f, 5.6f, 13.4f)
                close()
                // 右下格
                moveTo(14.6f, 13.4f)
                lineTo(18.4f, 13.4f)
                curveTo(19.1f, 13.4f, 19.6f, 13.9f, 19.6f, 14.6f)
                lineTo(19.6f, 18.4f)
                curveTo(19.6f, 19.1f, 19.1f, 19.6f, 18.4f, 19.6f)
                lineTo(14.6f, 19.6f)
                curveTo(13.9f, 19.6f, 13.4f, 19.1f, 13.4f, 18.4f)
                lineTo(13.4f, 14.6f)
                curveTo(13.4f, 13.9f, 13.9f, 13.4f, 14.6f, 13.4f)
                close()
            }
        }
    }

    /** 单张拍立得画卡（4×4 切回单卡，与详情页统一 1.5dp 纤细线性风格）。 */
    val SinglePolaroid: ImageVector by lazy {
        thinIcon("MuseumSinglePolaroid") {
            path(
                stroke = InkStroke,
                strokeLineWidth = 1.55f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(6.6f, 3.8f)
                lineTo(17.4f, 3.8f)
                curveTo(18.4f, 3.8f, 19.2f, 4.6f, 19.2f, 5.6f)
                lineTo(19.2f, 18.4f)
                curveTo(19.2f, 19.4f, 18.4f, 20.2f, 17.4f, 20.2f)
                lineTo(6.6f, 20.2f)
                curveTo(5.6f, 20.2f, 4.8f, 19.4f, 4.8f, 18.4f)
                lineTo(4.8f, 5.6f)
                curveTo(4.8f, 4.6f, 5.6f, 3.8f, 6.6f, 3.8f)
                close()
                // 内相片窗（保留拍立得下巴留白）
                moveTo(7.6f, 6.6f)
                lineTo(16.4f, 6.6f)
                lineTo(16.4f, 14.6f)
                lineTo(7.6f, 14.6f)
                close()
            }
        }
    }

    /** 调色板图标（Popsa 底部左圆钮：切换 3D 精装画册装帧主题）。 */
    val Palette: ImageVector by lazy {
        thinIcon("MuseumPalette") {
            path(
                stroke = InkStroke,
                strokeLineWidth = 1.5f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(12.0f, 3.6f)
                curveTo(7.1f, 3.6f, 3.6f, 7.2f, 3.6f, 12.0f)
                curveTo(3.6f, 16.6f, 7.2f, 20.4f, 11.8f, 20.4f)
                curveTo(13.4f, 20.4f, 14.6f, 19.4f, 14.6f, 18.0f)
                curveTo(14.6f, 17.3f, 14.3f, 16.7f, 14.0f, 16.2f)
                curveTo(13.7f, 15.7f, 14.0f, 15.0f, 14.7f, 15.0f)
                lineTo(16.6f, 15.0f)
                curveTo(19.0f, 15.0f, 20.4f, 13.4f, 20.4f, 11.2f)
                curveTo(20.4f, 6.8f, 16.7f, 3.6f, 12.0f, 3.6f)
                close()
            }
            // 调色点
            path(fill = InkStroke, pathFillType = PathFillType.NonZero) {
                moveTo(8.7f, 10.6f)
                arcTo(1.05f, 1.05f, 0f, true, true, 6.6f, 10.6f)
                arcTo(1.05f, 1.05f, 0f, true, true, 8.7f, 10.6f)
                moveTo(11.3f, 7.8f)
                arcTo(1.05f, 1.05f, 0f, true, true, 9.2f, 7.8f)
                arcTo(1.05f, 1.05f, 0f, true, true, 11.3f, 7.8f)
                moveTo(15.2f, 8.4f)
                arcTo(1.05f, 1.05f, 0f, true, true, 13.1f, 8.4f)
                arcTo(1.05f, 1.05f, 0f, true, true, 15.2f, 8.4f)
                moveTo(17.2f, 11.3f)
                arcTo(1.05f, 1.05f, 0f, true, true, 15.1f, 11.3f)
                arcTo(1.05f, 1.05f, 0f, true, true, 17.2f, 11.3f)
            }
        }
    }

    /** 立体精装叠书图标（Popsa 底部右圆钮：打开选片抽屉/快速切换画册章节）。 */
    val BookStack: ImageVector by lazy {
        thinIcon("MuseumBookStack") {
            path(
                stroke = InkStroke,
                strokeLineWidth = 1.5f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                // 顶面菱形封面
                moveTo(12.0f, 4.4f)
                lineTo(19.6f, 8.6f)
                lineTo(12.0f, 13.0f)
                lineTo(4.4f, 8.6f)
                close()
                // 中层书页厚度线
                moveTo(4.4f, 11.8f)
                lineTo(12.0f, 16.2f)
                lineTo(19.6f, 11.8f)
                // 底层精装封底线
                moveTo(4.4f, 14.8f)
                lineTo(12.0f, 19.2f)
                lineTo(19.6f, 14.8f)
            }
        }
    }

    /** 精巧小相机图标（Fomz 详情页背面顶栏与底部翻回正面按钮）。 */
    val MiniCamera: ImageVector by lazy {
        thinIcon("MuseumMiniCamera") {
            path(
                stroke = InkStroke,
                strokeLineWidth = 1.55f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(4.2f, 8.2f)
                lineTo(7.4f, 8.2f)
                lineTo(8.9f, 5.8f)
                lineTo(15.1f, 5.8f)
                lineTo(16.6f, 8.2f)
                lineTo(19.8f, 8.2f)
                curveTo(20.6f, 8.2f, 21.2f, 8.8f, 21.2f, 9.6f)
                lineTo(21.2f, 17.6f)
                curveTo(21.2f, 18.4f, 20.6f, 19.0f, 19.8f, 19.0f)
                lineTo(4.2f, 19.0f)
                curveTo(3.4f, 19.0f, 2.8f, 18.4f, 2.8f, 17.6f)
                lineTo(2.8f, 9.6f)
                curveTo(2.8f, 8.8f, 3.4f, 8.2f, 4.2f, 8.2f)
                close()
                // 居中镜头圆环
                moveTo(15.4f, 13.4f)
                arcTo(3.4f, 3.4f, 0f, true, true, 8.6f, 13.4f)
                arcTo(3.4f, 3.4f, 0f, true, true, 15.4f, 13.4f)
            }
        }
    }

    /** 圆圈更多菜单图标（Fomz 背面卡内右上角 •••）。 */
    val MoreCircle: ImageVector by lazy {
        thinIcon("MuseumMoreCircle") {
            path(
                stroke = InkStroke,
                strokeLineWidth = 1.55f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(20.2f, 12.0f)
                arcTo(8.2f, 8.2f, 0f, true, true, 3.8f, 12.0f)
                arcTo(8.2f, 8.2f, 0f, true, true, 20.2f, 12.0f)
            }
            path(fill = InkStroke, pathFillType = PathFillType.NonZero) {
                moveTo(9.1f, 12.0f)
                arcTo(1.0f, 1.0f, 0f, true, true, 7.1f, 12.0f)
                arcTo(1.0f, 1.0f, 0f, true, true, 9.1f, 12.0f)
                moveTo(13.0f, 12.0f)
                arcTo(1.0f, 1.0f, 0f, true, true, 11.0f, 12.0f)
                arcTo(1.0f, 1.0f, 0f, true, true, 13.0f, 12.0f)
                moveTo(16.9f, 12.0f)
                arcTo(1.0f, 1.0f, 0f, true, true, 14.9f, 12.0f)
                arcTo(1.0f, 1.0f, 0f, true, true, 16.9f, 12.0f)
            }
        }
    }

    /** 留声/语音条图标（Fomz 背面卡内底部第 1 枚：展开/收起迷你 TP-7 留声微件）。 */
    val VoiceBars: ImageVector by lazy {
        thinIcon("MuseumVoiceBars") {
            path(
                stroke = InkStroke,
                strokeLineWidth = 1.55f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                // 上排圆点 + 声波线
                moveTo(9.0f, 8.4f)
                arcTo(2.1f, 2.1f, 0f, true, true, 4.8f, 8.4f)
                arcTo(2.1f, 2.1f, 0f, true, true, 9.0f, 8.4f)
                moveTo(12.2f, 8.4f)
                lineTo(19.2f, 8.4f)
                // 下排圆点 + 声波线
                moveTo(9.0f, 15.6f)
                arcTo(2.1f, 2.1f, 0f, true, true, 4.8f, 15.6f)
                arcTo(2.1f, 2.1f, 0f, true, true, 9.0f, 15.6f)
                moveTo(12.2f, 15.6f)
                lineTo(19.2f, 15.6f)
            }
        }
    }

    /** 相纸/主题风格图标（Fomz 背面卡内底部第 3 枚：风格切换圆环笔尖）。 */
    val StyleCompass: ImageVector by lazy {
        thinIcon("MuseumStyleCompass") {
            path(
                stroke = InkStroke,
                strokeLineWidth = 1.55f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(20.2f, 12.0f)
                arcTo(8.2f, 8.2f, 0f, true, true, 3.8f, 12.0f)
                arcTo(8.2f, 8.2f, 0f, true, true, 20.2f, 12.0f)
                moveTo(12.0f, 7.2f)
                lineTo(14.8f, 15.8f)
                moveTo(12.0f, 7.2f)
                lineTo(9.2f, 15.8f)
                moveTo(10.1f, 13.4f)
                lineTo(13.9f, 13.4f)
            }
        }
    }

    /** 编辑文字图标（Fomz 背面卡内底部第 4 枚：方框 + 书写笔，聚焦输入法写信）。 */
    val EditSquare: ImageVector by lazy {
        thinIcon("MuseumEditSquare") {
            path(
                stroke = InkStroke,
                strokeLineWidth = 1.55f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(11.4f, 5.2f)
                lineTo(6.4f, 5.2f)
                curveTo(5.3f, 5.2f, 4.4f, 6.1f, 4.4f, 7.2f)
                lineTo(4.4f, 17.6f)
                curveTo(4.4f, 18.7f, 5.3f, 19.6f, 6.4f, 19.6f)
                lineTo(16.8f, 19.6f)
                curveTo(17.9f, 19.6f, 18.8f, 18.7f, 18.8f, 17.6f)
                lineTo(18.8f, 12.6f)
                moveTo(17.8f, 4.8f)
                lineTo(19.2f, 6.2f)
                lineTo(11.4f, 14.0f)
                lineTo(9.2f, 14.8f)
                lineTo(10.0f, 12.6f)
                close()
            }
        }
    }

    /** 关闭（纤细圆角交叉线，用于晒图预览浮层右上角收起）。 */
    val Close: ImageVector by lazy {
        thinIcon("MuseumClose") {
            path(
                stroke = InkStroke,
                strokeLineWidth = 1.65f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(6.5f, 6.5f)
                lineTo(17.5f, 17.5f)
                moveTo(17.5f, 6.5f)
                lineTo(6.5f, 17.5f)
            }
        }
    }
}
