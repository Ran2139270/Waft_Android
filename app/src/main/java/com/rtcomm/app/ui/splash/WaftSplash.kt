package com.rtcomm.app.ui.splash

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rtcomm.app.R
import com.rtcomm.app.ui.common.rememberReducedMotion

/**
 * 开屏动画（0.6s 版本）。
 *
 * ## 设计意图
 * 开屏只有一个职责：**在启动装载期间给用户一个「应用在正常启动」的确定感**，
 * 而不是展示品牌。它绝不能成为等待的理由——所以：
 *  - 动画总长 600ms，主动画（logo 落位）在前 380ms 内完成，剩余时间是静态停留；
 *  - 装载完成就立即切走，**不人为凑时长**；装载很慢时动画停在终态，不会循环到让人烦；
 *  - 原有实现用了无限循环的呼吸光晕 + 进度条，慢启动时会一直闪，快启动时又显得"在等"。
 *
 * ## 动效
 * 1. logo 从 0.88 倍、下方 10dp 处浮起并淡入（320ms，进得快、落得稳）；
 * 2. 光晕在同一进度里从 0 扩到 1.15 倍后淡出——只出现一次，不循环；
 * 3. 「风驿」与副标题按 40ms 间隔依次淡入上移，形成轻微节奏；
 * 4. 减少动态效果时全部直接到位，只有一次淡入。
 *
 * 全程只读一个 Animatable 进度，除首次组合外不触发重组。
 */
private const val SPLASH_MS = 600
private const val LOGO_MS = 380

/** 进场缓动：起步快、落位柔和。 */
private val EnterEase = CubicBezierEasing(0.16f, 0.84f, 0.24f, 1f)

@Composable
fun WaftSplash(
    modifier: Modifier = Modifier,
    /** 是否显示副标题（启动很早期时可以不显示，避免闪一下文案）。 */
    showSubtitle: Boolean = true,
    /**
     * true = 直接渲染终态，不重播入场动画。
     * 用于「装载完成后把开屏叠在主内容上层淡出」：若这里从 0 重播，
     * 会看到 logo 先跳回起点再消失。
     */
    finished: Boolean = false,
) {
    val reduced = rememberReducedMotion()
    val progress = remember { Animatable(if (reduced || finished) 1f else 0f) }

    LaunchedEffect(reduced, finished) {
        if (reduced || finished) {
            progress.snapTo(1f)
        } else {
            progress.animateTo(1f, tween(SPLASH_MS, easing = EnterEase))
        }
    }

    Box(
        modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            // ── logo + 只出现一次的光晕 ──────────────────────────────
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(120.dp),
            ) {
                val primary = MaterialTheme.colorScheme.primary
                // 光晕：随进度扩散到 1.15 倍并淡出（只在 0..0.75 区间可见）
                Surface(
                    color = primary,
                    shape = CircleShape,
                    modifier = Modifier
                        .size(86.dp)
                        .graphicsLayer {
                            val p = progress.value
                            val spread = 0.85f + 0.30f * p
                            scaleX = spread
                            scaleY = spread
                            alpha = when {
                                reduced -> 0f
                                p < 0.55f -> 0.26f * (p / 0.55f)
                                else -> 0.26f * (1f - (p - 0.55f) / 0.45f).coerceIn(0f, 1f)
                            }
                        },
                ) {}
                // logo 牌：从下方 10dp、0.88 倍浮起
                Surface(
                    color = primary,
                    shape = CircleShape,
                    tonalElevation = 3.dp,
                    modifier = Modifier
                        .size(68.dp)
                        .graphicsLayer {
                            val p = progress.value
                            // logo 用前 63% 的进度（≈380ms）走完，之后静止
                            val lp = (p / 0.63f).coerceIn(0f, 1f)
                            val s = 0.88f + 0.12f * lp
                            scaleX = s
                            scaleY = s
                            translationY = (1f - lp) * 10.dp.toPx()
                            alpha = if (reduced) 1f else (0.35f + 0.65f * lp)
                        },
                ) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        androidx.compose.material3.Icon(
                            painter = painterResource(R.drawable.ic_waft),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(36.dp),
                        )
                    }
                }
            }

            // ── 品牌名：比 logo 晚 80ms 浮起，形成节奏 ──────────────
            Spacer(Modifier.height(22.dp))
            Text(
                "风驿",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.graphicsLayer {
                    val p = progress.value
                    // 文字比 logo 晚 80ms 起步（0.13 之后）
                    val tp = ((p - 0.13f) / 0.5f).coerceIn(0f, 1f)
                    alpha = if (reduced) 1f else tp
                    translationY = (1f - tp) * 8.dp.toPx()
                },
            )

            if (showSubtitle) {
                Spacer(Modifier.height(6.dp))
                Text(
                    "让消息随风而至",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.graphicsLayer {
                        val p = progress.value
                        val sp = ((p - 0.24f) / 0.5f).coerceIn(0f, 1f)
                        alpha = if (reduced) 1f else sp * 0.9f
                        translationY = (1f - sp) * 6.dp.toPx()
                    },
                )
            }
        }
    }
}
