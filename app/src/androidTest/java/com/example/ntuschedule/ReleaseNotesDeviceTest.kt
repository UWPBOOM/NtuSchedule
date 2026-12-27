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
        compose.onNodeWithText("课表更新\n• 支持撤销").assertIsDisplayed()
        compose.onNodeWithText("example.invalid", substring = true).assertDoesNotExist()
        compose.runOnIdle { assertTrue(opened.isEmpty()) }
        compose.onNodeWithText("前往更新").performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(1, requests)
            assertEquals(listOf(source.apkUrl(next)), opened)
        }
    }
}
