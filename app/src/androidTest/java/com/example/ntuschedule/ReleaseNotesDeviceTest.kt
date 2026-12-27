package com.example.ntuschedule

import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.ntuschedule.ui.theme.NtuScheduleTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReleaseNotesDeviceTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val next = installedVersion.copy(patch = installedVersion.patch + 1)
    private val opened = mutableListOf<String>()
    private var dismissed = 0

    private fun prompt(source: UpdateSource, notes: String) {
        val notice = UpdateNotice(1, next, source, notes)
        compose.setContent {
            NtuScheduleTheme(0) {
                UpdatePrompt(notice, { dismissed++ }, { opened.add(it) })
            }
        }
    }

    @Test fun dailySheetReachesTheBottomAndShowsTheNewVersionAboveTheLog() {
        prompt(UpdateSource.GITHUB, "• 更新课表后可以撤销")
        compose.onNodeWithTag("update-sheet").assertIsDisplayed()
        val title = compose.onNodeWithText("发现新版本 $next").assertIsDisplayed().fetchSemanticsNode()
        val heading = compose.onNodeWithText("更新日志").assertIsDisplayed().fetchSemanticsNode()
        val download = compose.onNodeWithText("浏览器下载").assertIsDisplayed().fetchSemanticsNode()
        assertTrue(title.boundsInRoot.bottom <= heading.boundsInRoot.top)
        assertTrue(heading.boundsInRoot.bottom <= download.boundsInRoot.top)
        // The sheet itself has a translation layer. Measure the action inside it.
        val frame = compose.runOnUiThread {
            android.graphics.Rect().also { compose.activity.window.decorView.getWindowVisibleDisplayFrame(it) }
        }
        val gap = frame.bottom - (download.positionOnScreen.y + download.size.height)
        assertTrue("Bottom gap $gap, visible frame $frame, position ${download.positionOnScreen}",
            gap in 0f..(80f * compose.density.density))
    }

    @Test fun scrollingExpandedNotesKeepsBothActionsInPlace() {
        val notes = releaseNotes((1..60).joinToString("\n") { "- 改进第 $it 项" } + "\n- 最后一条")
        prompt(UpdateSource.GITHUB, notes)
        compose.onNodeWithText("展开日志").performScrollTo().performClick()
        compose.onNodeWithTag("update-sheet-scroll").assert(hasScrollAction())
        val cancel = compose.onNodeWithText("取消")
        val download = compose.onNodeWithText("浏览器下载")
        val cancelY = cancel.assertIsDisplayed().fetchSemanticsNode().positionInRoot.y
        val downloadY = download.assertIsDisplayed().fetchSemanticsNode().positionInRoot.y
        val last = compose.onNodeWithText("最后一条", substring = true)
        last.assertIsNotDisplayed()
        last.performScrollTo().assertIsDisplayed()
        assertEquals(cancelY, cancel.assertIsDisplayed().fetchSemanticsNode().positionInRoot.y, 1f)
        assertEquals(downloadY, download.assertIsDisplayed().fetchSemanticsNode().positionInRoot.y, 1f)
        download.performClick()
        compose.runOnIdle {
            assertEquals(1, dismissed)
            assertEquals(listOf(UpdateSource.GITHUB.apkUrl(next)), opened)
        }
    }

    @Test fun swipingDownDismissesTheDailySheetWithoutOpeningTheBrowser() {
        prompt(UpdateSource.GITHUB, "• 更新课表后可以撤销")
        compose.onNodeWithTag("update-sheet").assertIsDisplayed().performTouchInput {
            swipeDown(startY = height * .07f, endY = height * .90f, durationMillis = 350)
        }
        compose.onNodeWithTag("update-sheet").assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(1, dismissed)
            assertTrue(opened.isEmpty())
        }
    }

    @Test fun longDailyNotesExpandAndCollapseWithoutOpeningOrDismissing() {
        val notes = releaseNotes((1..12).joinToString("\n") { "- 优化课表显示 $it" } + "\n- 最后一条")
        prompt(UpdateSource.GITHUB, notes)
        compose.onNodeWithText("更新日志").assertIsDisplayed()
        compose.onNodeWithText("最后一条", substring = true).assertDoesNotExist()
        compose.onNodeWithText("展开日志").performScrollTo().performClick()
        compose.onNodeWithText("最后一条", substring = true).assertExists()
        compose.onNodeWithText("收起日志").performScrollTo().performClick()
        compose.onNodeWithText("最后一条", substring = true).assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(0, dismissed)
            assertTrue(opened.isEmpty())
        }
        compose.onNodeWithText("取消").performClick()
        compose.onNodeWithText("浏览器下载").assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(1, dismissed)
            assertTrue(opened.isEmpty())
        }
    }

    @Test fun emptyDailyNotesLinkToTheExactOfficialTagAndKeepTheMirrorDownloadAvailable() {
        val source = UpdateSource.GH_PROXY_NET
        prompt(source, "")
        compose.onNodeWithText("当前更新来源未提供日志。").assertExists()
        compose.onNodeWithText("在 GitHub 查看更新日志").performScrollTo().performClick()
        val tag = "https://github.com/UWPBOOM/NtuSchedule/releases/tag/v$next"
        compose.runOnIdle {
            assertEquals(listOf(tag), opened)
            assertEquals(0, dismissed)
        }
        compose.onNodeWithText("浏览器下载").performClick()
        compose.runOnIdle {
            assertEquals(listOf(tag, source.apkUrl(next)), opened)
            assertEquals(1, dismissed)
        }
    }

    @Test fun checkingManuallyDisplaysSanitizedNotesAndDoesNotOpenAnEmbeddedLink() {
        val source = UpdateSource.GH_PROXY_ORG
        val notes = releaseNotes("### 课表更新\n- 支持[撤销](https://example.invalid/other.apk)")
        var requests = 0
        compose.setContent {
            NtuScheduleTheme(0) {
                Surface {
                    Page("关于", {}) {
                        UpdateRows(source, {}, { opened.add(it) }) {
                            requests++
                            ReleaseInfo(next, notes)
                        }
                    }
                }
            }
        }
        compose.onNodeWithText("检查更新").performClick()
        compose.onNodeWithText("更新日志").assertIsDisplayed()
        compose.onNodeWithText("课表更新", substring = true).assertIsDisplayed()
        compose.onNodeWithText("支持撤销", substring = true).assertIsDisplayed()
        compose.onNodeWithText("example.invalid", substring = true).assertDoesNotExist()
        compose.runOnIdle { assertTrue(opened.isEmpty()) }
        compose.onNodeWithText("前往更新").assertIsDisplayed().performClick()
        compose.runOnIdle {
            assertEquals(1, requests)
            assertEquals(listOf(source.apkUrl(next)), opened)
        }
    }
}
