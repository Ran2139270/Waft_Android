package com.rtcomm.app.ui.update

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.rtcomm.app.ui.common.AppTopBar
import com.rtcomm.app.ui.common.DepthPerspective
import com.rtcomm.app.ui.common.depthPerspective
import com.rtcomm.app.ui.common.fractionOf
import com.rtcomm.app.ui.common.rememberReducedMotion
import com.rtcomm.app.ui.theme.Space

/**
 * 历史更新内容：版本倒序，按「新增 / 优化 / 修复」分类。
 *
 * ## 样式
 * 保持原版卡片结构（[Card] + 版本头 + 分类分组）：**每个分类只出现一次标签**，
 * 分类下的条目统一用「· 」前缀罗列——不是每条都重复挂标签。
 *
 * ## 纵深
 * 仅叠加一层 [depthPerspective]：卡片按其在视口中的位置产生轻微 3D 倾角，
 * 越靠视口边缘越向后倒，滚动时倾角连续变化。
 * **不改变卡片本身的视觉语言**（仍是原版 Card、原版字号与间距、原版分组标签），
 * 只增加深度感。减少动态效果时退化为平面，其余完全一致。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChangelogScreen(onBack: () -> Unit) {
    val reduced = rememberReducedMotion()
    val listState = rememberLazyListState()

    Scaffold(
        topBar = {
            AppTopBar("历史更新内容", onBack = onBack)
        },
    ) { pad ->
        LazyColumn(
            Modifier.fillMaxSize().padding(pad),
            state = listState,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(Changelog.versions, key = { it.versionCode }) { v ->
                // animateItem() 只有 LazyItemScope 里可用，必须在 items lambda 内调用。
                VersionCard(
                    version = v,
                    listState = listState,
                    reduced = reduced,
                    itemModifier = Modifier.animateItem(),
                )
            }
        }
    }
}

@Composable
private fun VersionCard(
    version: ChangelogVersion,
    listState: LazyListState,
    reduced: Boolean,
    itemModifier: Modifier,
) {
    // 纵深排布：读取发生在绘制期，滚动时不触发组合。
    val perspective = Modifier.depthPerspective(
        fraction = {
            val info = listState.layoutInfo
            info.fractionOf(version.versionCode, info.viewportStartOffset, info.viewportSize.height)
        },
        spec = DepthPerspective.Standard,
        reducedMotion = reduced,
    )

    Card(itemModifier.fillMaxWidth().then(perspective)) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "v${version.versionName}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    "(${version.versionCode})",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(Space.sm))
                Text(
                    version.date,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(Space.sm))
            // 按分类分组展示：每个分类只出一个标签，条目统一用「· 」罗列。
            listOf(Changelog.NEW, Changelog.IMPROVE, Changelog.FIX).forEach { cat ->
                val entries = version.items.filter { it.category == cat }
                if (entries.isEmpty()) return@forEach
                Spacer(Modifier.height(Space.xs))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CategoryTag(cat)
                    Spacer(Modifier.width(6.dp))
                    Column {
                        entries.forEach { item ->
                            Row(Modifier.padding(vertical = 2.dp)) {
                                Text("· ", color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(item.text, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryTag(category: String) {
    val (container, content) = when (category) {
        Changelog.NEW -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        Changelog.IMPROVE -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
        else -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
    }
    Surface(color = container, shape = MaterialTheme.shapes.small) {
        Text(
            category,
            style = MaterialTheme.typography.labelSmall,
            color = content,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}
