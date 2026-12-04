package com.rtcomm.app.ui.update

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.rtcomm.app.ui.common.AppTopBar
import com.rtcomm.app.ui.common.DepthBackdrop
import com.rtcomm.app.ui.common.DepthGlassPanel
import com.rtcomm.app.ui.common.LiftSpec
import com.rtcomm.app.ui.common.LocalLightDirection
import com.rtcomm.app.ui.common.depthSurface
import com.rtcomm.app.ui.common.rememberLift
import com.rtcomm.app.ui.common.rememberPressLift
import com.rtcomm.app.ui.common.rememberReducedMotion
import com.rtcomm.app.ui.theme.Corner
import com.rtcomm.app.ui.theme.Space

/**
 * 历史更新内容：版本倒序，按「新增 / 优化 / 修复」分类。
 *
 * 视觉采用伪 3D 纵深语言（见 [com.rtcomm.app.ui.common.Depth]）：
 *  - 最新版本作为「当前层」半抬升、最亮；更早的版本两侧逐级内收、投影逐级变实，
 *    像一叠从桌面上叠起来的卡，一眼能看出时间先后；
 *  - 滚动时各层差速位移（视差），滚动本身就是深度线索；
 *  - 点卡片展开/收起，展开时该卡抬高一格（投影变远、略放大）。
 * 默认只展开最新一版，避免一进页面就是一屏密密麻麻的条目。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChangelogScreen(onBack: () -> Unit) {
    val reduced = rememberReducedMotion()
    val listState = rememberLazyListState()
    val versions = Changelog.versions
    var expanded by remember { mutableStateOf(versions.firstOrNull()?.versionCode) }

    Scaffold(topBar = { AppTopBar("历史更新内容", onBack = onBack) }) { pad ->
        Box(Modifier.fillMaxSize().padding(pad)) {
            // 纵深底板：给整叠卡片一个「桌面」。
            DepthBackdrop(Modifier.fillMaxSize())
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 40.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(items = versions, key = { it.versionCode }) { v ->
                    ChangelogCard(
                        version = v,
                        index = versions.indexOf(v),
                        listState = listState,
                        expanded = expanded == v.versionCode,
                        reduced = reduced,
                        onToggle = {
                            expanded = if (expanded == v.versionCode) null else v.versionCode
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun ChangelogCard(
    version: ChangelogVersion,
    index: Int,
    listState: LazyListState,
    expanded: Boolean,
    reduced: Boolean,
    onToggle: () -> Unit,
) {
    val isCurrent = index == 0
    // 越新的版本越「近」：逐级内收 3dp，模拟向后退的层叠。
    val depthTier = index.coerceAtMost(4)
    val press = rememberPressLift(LiftSpec.Card)
    // 展开或当前版本时半抬升；按下再叠加一格。
    val lift = rememberLift(lifted = expanded || isCurrent, spec = LiftSpec.Card)
    val totalLift = (lift * 0.55f + press.lift() * 0.6f).coerceIn(0f, 1f)
    val scheme = MaterialTheme.colorScheme
    val light = LocalLightDirection.current

    // 卷轴视差：卡片在列表中的位置决定位移量（靠下的层移动更快 = 更近）。
    // 只在绘制期读，不触发重组。
    val parallax: Modifier = if (reduced) {
        Modifier
    } else {
        Modifier.graphicsLayer {
            val info = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == version.versionCode }
            val center = info?.let { it.offset + it.size / 2f } ?: (size.height)
            val viewportH = listState.layoutInfo.viewportSize.height.coerceAtLeast(1)
            // -1（屏幕上方）…+1（屏幕下方）
            val rel = ((center - viewportH / 2f) / (viewportH / 2f)).coerceIn(-1f, 1f)
            val tier = depthTier / 4f
            translationY = rel * 6f.dp.toPx() * (1f - tier * 0.5f)
            val s = 1f - tier * 0.012f
            scaleX = s
            scaleY = s
            alpha = 1f - tier * 0.06f
        }
    }

    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = (depthTier * 3).dp)
            .then(parallax),
    ) {
        // 层叠厚度：在卡片下方再垫一层略窄的同色圆角块，露出的边缘就是「下面还压着几张」。
        if (depthTier > 0) {
            Box(
                Modifier
                    .matchParentSize()
                    .offset(y = (depthTier * 2).dp)
                    .padding(horizontal = (depthTier * 2).dp)
                    .drawBehind {
                        drawRoundRect(
                            color = scheme.onSurface.copy(alpha = 0.045f),
                            cornerRadius = CornerRadius(Corner.large.toPx(), Corner.large.toPx()),
                        )
                    },
            )
        }

        DepthGlassPanel(
            modifier = Modifier
                .fillMaxWidth()
                .then(press.modifier)
                .clickable(onClick = onToggle),
            lift = totalLift,
            corner = Corner.large,
            tintAlpha = if (isCurrent) 0.74f else 0.56f,
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(start = Space.lg, end = Space.lg, top = 14.dp, bottom = 12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    VersionBadge(badge = version.versionName.substringAfterLast('.'), isCurrent = isCurrent)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(
                                "版本 ${version.versionName}",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "(${version.versionCode})",
                                style = MaterialTheme.typography.labelSmall,
                                color = scheme.onSurfaceVariant,
                            )
                        }
                        Text(
                            version.date,
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                    // 折叠箭头：展开时弹簧回弹式翻转成朝上（180°）。
                    val arrow by animateFloatAsState(
                        targetValue = if (expanded) 180f else 0f,
                        animationSpec = if (reduced) {
                            spring(stiffness = 1e6f)
                        } else {
                            spring(dampingRatio = 0.6f, stiffness = 700f)
                        },
                        label = "changelogArrow",
                    )
                    Icon(
                        imageVector = Icons.Filled.KeyboardArrowDown,
                        contentDescription = if (expanded) "收起" else "展开",
                        modifier = Modifier.size(20.dp).rotate(arrow),
                        tint = scheme.onSurfaceVariant,
                    )
                }

                val previewCount = 2
                val visibleItems = if (expanded) {
                    listOf(Changelog.NEW, Changelog.IMPROVE, Changelog.FIX).flatMap { cat ->
                        version.items.filter { it.category == cat }
                    }
                } else {
                    version.items.take(previewCount)
                }
                Spacer(Modifier.height(Space.sm))
                Column(
                    Modifier.animateContentSize(
                        animationSpec = if (reduced) {
                            spring(stiffness = 1e6f)
                        } else {
                            spring(dampingRatio = 0.85f, stiffness = 320f)
                        },
                    ),
                ) {
                    visibleItems.forEach { item ->
                        Row(Modifier.padding(vertical = 2.dp), verticalAlignment = Alignment.Top) {
                            CategoryTag(item.category)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                item.text,
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurface,
                                modifier = Modifier.padding(top = 1.dp),
                            )
                        }
                    }
                }
                if (!expanded && version.items.size > previewCount) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "还有 ${version.items.size - previewCount} 条，点击展开",
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.primary,
                    )
                }
            }
        }
    }
}

/** 版本徽章：带左上受光渐变的立体小牌，当前版本用品牌色。 */
@Composable
private fun VersionBadge(badge: String, isCurrent: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val bg = if (isCurrent) scheme.primary else scheme.surfaceVariant
    val fg = if (isCurrent) scheme.onPrimary else scheme.onSurfaceVariant
    val dark = scheme.background.luminance() < 0.5f
    val light = LocalLightDirection.current
    Box(
        Modifier
            .size(44.dp)
            .depthSurface(
                lift = if (isCurrent) 0.35f else 0f,
                corner = Corner.small,
                light = light,
                ambient = scheme.onSurface,
            )
            .background(bg, RoundedCornerShape(Corner.small))
            .drawBehind {
                // 圆角金属牌：左上高光 → 右下暗部，比纯色块更有体积感。
                val hi = Color.White.copy(alpha = if (dark) 0.22f else 0.5f)
                val lo = Color.Black.copy(alpha = if (dark) 0.20f else 0.08f)
                drawRoundRect(
                    brush = Brush.linearGradient(
                        colors = listOf(hi, Color.Transparent, lo),
                        start = Offset.Zero,
                        end = Offset(size.width, size.height),
                    ),
                    cornerRadius = CornerRadius(Corner.small.toPx(), Corner.small.toPx()),
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            badge,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = fg,
        )
    }
}

@Composable
private fun CategoryTag(category: String) {
    val (container, content) = when (category) {
        Changelog.NEW -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        Changelog.IMPROVE -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
        else -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
    }
    Surface(color = container, shape = RoundedCornerShape(Corner.chip)) {
        Text(
            category,
            style = MaterialTheme.typography.labelSmall,
            color = content,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}
