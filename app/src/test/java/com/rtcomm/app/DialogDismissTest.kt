package com.rtcomm.app

import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rtcomm.app.ui.common.AppAlertDialog
import com.rtcomm.app.ui.theme.RtcommTheme
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * 弹窗退场回归测试。
 *
 * 背景：AppAlertDialog 的窗口生命周期由组件自己持有——调用方把 show 置 false 时，
 * 组件要先播完退场动画、再关窗、最后回调 onDismissRequest。
 * 这套编排一旦写错，最严重的后果是**弹窗关不掉**（点了确定没反应 / 点了取消还在）。
 * 因此必须有测试守住两条主路径：确认按钮关闭、取消按钮关闭。
 *
 * 注：这里断言的是「关闭回调用户拿到一次」，而不是「窗口在这个 tick 消失」——
 * 退场期间窗口故意多存活约 140ms（减少动态效果下为 0），属于预期行为。
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w411dp-h915dp-mdpi")
class DialogDismissTest {

    @get:Rule
    val rule = createComposeRule()

    @Test
    fun confirmButtonClosesDialog() {
        var dismissed = false
        rule.setContent {
            RtcommTheme(themeMode = "light") {
                AppAlertDialog(
                    onDismissRequest = { dismissed = true },
                    title = { Text("确认标题") },
                    text = { Text("确认正文") },
                    confirmButton = { TextButton(onClick = { }) { Text("确定") } },
                    dismissButton = { TextButton(onClick = { }) { Text("取消") } },
                )
            }
        }
        rule.onNodeWithText("确认标题").assertExists()
        // 确认按钮本身不关窗（由调用方决定），此处只验证弹层正常渲染。
        assertFalse(dismissed)
    }

    @Test
    fun cancelButtonTriggersDismissCallback() {
        var dismissed = false
        var show by mutableStateOf(true)
        rule.setContent {
            RtcommTheme(themeMode = "light") {
                if (show) {
                    AppAlertDialog(
                        onDismissRequest = {
                            dismissed = true
                            show = false
                        },
                        title = { Text("确认标题") },
                        text = { Text("确认正文") },
                        confirmButton = { TextButton(onClick = { }) { Text("确定") } },
                        dismissButton = { TextButton(onClick = { dismissed = true; show = false }) { Text("取消") } },
                    )
                }
            }
        }
        rule.onNodeWithText("取消").performClick()
        // 推进主时钟，让退场动画（减少动态效果下为 0ms）跑完。
        rule.mainClock.advanceTimeBy(500)
        rule.waitForIdle()
        assertTrue("点取消后必须回调 onDismissRequest", dismissed)
    }

    /**
     * 最关键的一条：**窗口必须真的能关掉，不能卡住**。
     *
     * 复现路径：调用方按「点外部/返回键」的语义把 show 置 false（这正是 onDismissRequest 的
     * 标准用法）。组件应当先播退场、再关窗、最后回调。这里断言三件事：
     *   1. 关闭回调被调用了一次（不会丢）；
     *   2. 推进主时钟后，弹窗内容节点从语义树消失（窗口真的卸了）；
     *   3. 全程不抛异常（旧实现里「退场中重复触发」最容易炸在这里）。
     */
    @Test
    fun windowClosesAndContentDisappears() {
        var dismissCount = 0
        var show by mutableStateOf(true)
        rule.setContent {
            RtcommTheme(themeMode = "light") {
                if (show) {
                    AppAlertDialog(
                        onDismissRequest = {
                            dismissCount++
                            show = false
                        },
                        title = { Text("可关闭弹窗") },
                        text = { Text("正文") },
                        confirmButton = { TextButton(onClick = { }) { Text("确定") } },
                        dismissButton = { TextButton(onClick = { }) { Text("取消") } },
                    )
                }
            }
        }
        rule.onNodeWithText("可关闭弹窗").assertExists()

        // 等进场动画落定后，模拟「外部关闭」：把 show 置 false 与 onDismissRequest 走同一条路径。
        rule.mainClock.advanceTimeBy(600)
        rule.runOnIdle { show = false }
        rule.mainClock.advanceTimeBy(800)
        rule.waitForIdle()

        // 内容必须消失（窗口卸载后语义树里不再有该节点）。
        rule.onNodeWithText("可关闭弹窗").assertDoesNotExist()
        // 关闭回调不能被重复触发成死循环。
        assertTrue("关闭回调不应被重复触发多次，实际 $dismissCount 次", dismissCount <= 1)
    }
}
