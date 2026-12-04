package com.rtcomm.app.ui.theme

import androidx.compose.ui.unit.dp

/**
 * 全局间距刻度。所有内边距 / 间隔从这里取值，避免各页随意写数值导致风格漂移。
 * 语义：xs 紧凑、sm 行内、md 卡片内、lg 屏幕边距、xl 分组间距。
 */
object Space {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 24.dp
    val xxl = 32.dp

    /** 弹窗/底部弹层的标准内边距：左右内缩与上下收尾（取代散落的 20/24dp）。 */
    val dialogHorizontal = 20.dp
    val dialogVertical = 24.dp
}

/**
 * 全局圆角刻度。语义：
 * - [chip] 小徽章 / 代码块 / 内嵌小标签；
 * - [thumb] 缩略图 / 头像小图；
 * - [small] 小控件 / 输入区内元素；
 * - [medium] 列表卡片 / 一般容器；
 * - [large] 大卡片 / 资料卡；
 * - [extra] 对话框 / 主输入框；
 * - [sheet] 底部弹层顶角；
 * - [sheetTop] 底部弹层顶端圆角（Material3 `ModalBottomSheet` 使用，只保留上两角）。
 *
 * [MaterialShapes]（见 [RtcommShapes]）直接由本刻度派生，二者不会再次漂移。
 */
object Corner {
    val chip = 6.dp
    val thumb = 10.dp
    val small = 12.dp
    val medium = 16.dp
    val large = 20.dp
    val extra = 24.dp
    val sheet = 22.dp
    val sheetTop = androidx.compose.foundation.shape.RoundedCornerShape(
        topStart = sheet,
        topEnd = sheet,
    )
}

/**
 * 全局层级（阴影）刻度。集中此前散落在各处的 `tonalElevation = 1/4/6.dp` 与
 * `shadowElevation = 8.dp`，保证「同一层级同一阴影」。
 *
 * - [flat]     卡片贴在内容面上，不抬升（会话卡片等）；
 * - [raised]   分组容器 / 列表卡片；
 * - [overlay]  浮动元素（FAB、悬浮条）；
 * - [dialog]   对话框与底部弹层容器；
 * - [window]   浮在内容之上、需要明显投影的横幅 / 覆盖层。
 */
object Elevation {
    val flat = 0.dp
    val raised = 1.dp
    val overlay = 4.dp
    val dialog = 6.dp
    val window = 8.dp
}

/**
 * 全局透明度刻度。集中语义化各处散落的 alpha 魔数，保证「同一语义同一透明度」。
 * - scrim* 蒙层由浅到深；divider 分割线；disabled 禁用/次要；hairline 极淡描边/底纹。
 */
object Alpha {
    const val hairline = 0.10f
    const val scrimSoft = 0.28f
    const val disabled = 0.40f
    const val divider = 0.45f
    const val scrimMedium = 0.50f
    const val scrimStrong = 0.85f
    const val scrimFull = 0.96f
}
