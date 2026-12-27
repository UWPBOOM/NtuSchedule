package com.example.ntuschedule

import android.content.ContextWrapper
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.ntuschedule.ui.theme.NtuScheduleTheme
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class UpdateSettingsTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val source = mutableStateOf(UpdateSource.GH_PROXY)
    private val requests = mutableListOf<UpdateSource>()
    private val opened = mutableListOf<Intent>()
    private val browser by lazy {
        object : ContextWrapper(compose.activity) {
            override fun startActivity(intent: Intent) {
                opened.add(intent)
            }
        }
    }

    private fun show(reduceMotion: Boolean = false, check: suspend () -> ReleaseVersion): StateRestorationTester {
        val restore = StateRestorationTester(compose)
        restore.setContent {
            NtuScheduleTheme(0) {
                Surface {
                    Page("关于", {}) {
                        UpdateRows(source.value, { source.value = it }, { browser.openInBrowser(it) }, reduceMotion) {
                            requests.add(it)
                            ReleaseInfo(check(), "• 改进课表更新")
                        }
                    }
                }
            }
        }
        return restore
    }

    private fun topOf(text: String) = compose.onNodeWithText(text).fetchSemanticsNode().positionInRoot.y

    private fun withPausedClock(block: MainTestClock.() -> Unit) {
        compose.mainClock.autoAdvance = false
        try {
            compose.mainClock.block()
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    @Test fun defaultMirrorPassesOnlyTheOfficialApkPathToTheExternalBrowser() {
        val installed = ReleaseVersion.parse(BuildConfig.VERSION_NAME)
        val newer = installed.copy(patch = installed.patch + 1)
        show { newer }
        compose.onNodeWithText("检查更新").performClick()
        compose.onNodeWithText("更新日志").assertIsDisplayed()
        compose.onNodeWithText("• 改进课表更新").assertIsDisplayed()
        compose.onNodeWithText("前往更新").performClick()
        compose.runOnIdle {
            val intent = opened.single()
            assertEquals(Intent.ACTION_VIEW, intent.action)
            assertEquals("https://gh-proxy.com/https://github.com/UWPBOOM/NtuSchedule/releases/download/v$newer/NTU-Schedule-$newer.apk",
                intent.dataString)
            assertEquals(Intent.ACTION_VIEW, intent.selector?.action)
            assertTrue(intent.selector!!.hasCategory(Intent.CATEGORY_BROWSABLE))
            assertNull(intent.component)
            assertNull(intent.`package`)
            assertNull(intent.type)
        }
    }

    @Test fun selectionAndRestorationAreOfflineAndOpeningTheBrowserIsExplicit() {
        val restore = show { ReleaseVersion(20, 0, 10) }
        compose.onNodeWithText("镜像 · gh-proxy.com").assertIsDisplayed()
        compose.onNodeWithText("更新来源").performClick()
        compose.onNodeWithText("ghproxy.net").performScrollTo().performClick()
        restore.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("镜像 · ghproxy.net").assertIsDisplayed()
        compose.runOnIdle { assertTrue(requests.isEmpty()) }

        compose.onNodeWithText("检查更新").performClick()
        compose.onNodeWithText("发现新版本 20.0.10").assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(listOf(UpdateSource.GH_PROXY_NET), requests)
            assertTrue(opened.isEmpty())
        }
        compose.onNodeWithText("前往更新").performClick()
        compose.runOnIdle {
            val intent = opened.single()
            assertEquals(Intent.ACTION_VIEW, intent.action)
            assertTrue(intent.hasCategory(Intent.CATEGORY_BROWSABLE))
            assertEquals("https://", intent.selector?.dataString)
            assertEquals("https://ghproxy.net/https://github.com/UWPBOOM/NtuSchedule/releases/download/v20.0.10/NTU-Schedule-20.0.10.apk",
                intent.dataString)
        }
    }

    @Test fun offlineRetryAndOfficialFallbackAreManualAndCannotDowngrade() {
        show {
            if (requests.size == 1) throw IOException()
            ReleaseVersion(1, 0, 0)
        }
        compose.onNodeWithText("检查更新").performClick()
        compose.onNodeWithText("检查更新失败").assertIsDisplayed()
        compose.runOnIdle { assertEquals(listOf(UpdateSource.GH_PROXY), requests) }
        compose.onNodeWithText("重新检查").performClick()
        compose.onNodeWithText("当前版本较新").assertIsDisplayed()
        compose.onNodeWithText("前往更新").assertDoesNotExist()
        compose.onNodeWithText("切换来源").performClick()
        compose.onNodeWithText("github.com").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(2, requests.size) }
        compose.onNodeWithText("检查更新").performClick()
        compose.onNodeWithText("GitHub 官方发布页").performClick()
        compose.runOnIdle {
            assertEquals(UpdateSource.GITHUB, requests.last())
            assertEquals("https://github.com/UWPBOOM/NtuSchedule/releases/latest", opened.single().dataString)
        }
    }

    @Test fun cancellingDiscardsThePendingResultAndNeverOpensAnything() {
        val pending = CompletableDeferred<ReleaseVersion>()
        show { pending.await() }
        compose.onNodeWithText("检查更新").performClick()
        compose.onNodeWithText("正在检查更新").assertIsDisplayed()
        compose.onNodeWithText("取消").performClick()
        pending.complete(ReleaseVersion(20, 0, 10))
        compose.onNodeWithText("前往更新").assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(1, requests.size)
            assertTrue(opened.isEmpty())
        }
    }

    @Test fun quickCancelStopsTheCheckWhileTheSheetIsStillSlidingDown() {
        val pending = CompletableDeferred<ReleaseVersion>()
        val stopped = CompletableDeferred<Unit>()
        show {
            try {
                pending.await()
            } finally {
                stopped.complete(Unit)
            }
        }
        withPausedClock {
            compose.onNodeWithText("检查更新").performClick()
            // isDisplayed() also matches a sliver behind the system navigation bar.
            // Tap on the first fully reachable frame, while the sheet is still entering.
            val visibleBottom = compose.runOnUiThread {
                val frame = android.graphics.Rect()
                compose.activity.window.decorView.getWindowVisibleDisplayFrame(frame)
                frame.bottom
            }
            val button = compose.onNodeWithText("取消")
            advanceTimeUntil(timeoutMillis = 1200) {
                button.isDisplayed() && button.fetchSemanticsNode().boundsInRoot.bottom <= visibleBottom
            }
            button.performClick()
            advanceTimeBy(48)
            assertTrue(stopped.isCompleted)
            val early = topOf("正在检查更新")
            pending.complete(ReleaseVersion(20, 0, 10))
            advanceTimeBy(64)
            assertTrue(topOf("正在检查更新") > early)
            compose.onNodeWithText("前往更新").assertDoesNotExist()
        }
        compose.onNodeWithText("正在检查更新").assertDoesNotExist()
        compose.onNodeWithText("前往更新").assertDoesNotExist()
        compose.runOnIdle { assertTrue(opened.isEmpty()) }
    }

    @Test fun selectedSourceIsSavedBeforeThePickerSlidesAway() {
        show { error("Selecting a source must stay offline") }
        compose.onNodeWithText("更新来源").performClick()
        compose.onNodeWithText("ghproxy.net").performScrollTo().assertIsDisplayed()
        val start = topOf("gh-proxy.com")
        withPausedClock {
            compose.onNodeWithText("ghproxy.net").performClick()
            advanceTimeBy(96)
            assertEquals(UpdateSource.GH_PROXY_NET, source.value)
            assertTrue(topOf("gh-proxy.com") > start)
        }
        compose.onNodeWithText("ghproxy.net").assertDoesNotExist()
        compose.onNodeWithText("镜像 · ghproxy.net").assertIsDisplayed()
        compose.runOnIdle { assertTrue(requests.isEmpty()) }
    }

    @Test fun slowCheckAnimatesTheResultAndSheetHeightInPlace() {
        val pending = CompletableDeferred<ReleaseVersion>()
        show { pending.await() }
        compose.onNodeWithText("检查更新").performClick()
        compose.onNodeWithText("正在检查更新").assertIsDisplayed()
        val start = topOf("正在检查更新")
        withPausedClock {
            advanceTimeBy(1200)
            pending.complete(ReleaseVersion.parse(BuildConfig.VERSION_NAME))
            advanceTimeBy(80)
            compose.onNodeWithText("正在检查更新").assertExists()
            compose.onNodeWithText("未发现新版本").assertExists()
            advanceTimeBy(48)
            val middle = topOf("未发现新版本")
            advanceTimeBy(400)
            val end = topOf("未发现新版本")
            assertTrue("Sheet positions: $start, $middle, $end", middle > start && middle < end)
        }
        compose.onNodeWithText("正在检查更新").assertDoesNotExist()
        compose.onNodeWithText("未发现新版本").assertIsDisplayed()
        compose.runOnIdle { assertEquals(1, requests.size) }
    }

    @Test fun failureRetryAndSwitchSourceShareOneSheetWithoutAdditionalChecks() {
        val pending = CompletableDeferred<ReleaseVersion>()
        show {
            if (requests.size == 1) throw IOException()
            pending.await()
        }
        compose.onNodeWithText("检查更新").performClick()
        compose.onNodeWithText("检查更新失败").assertIsDisplayed()
        withPausedClock {
            compose.onNodeWithText("重新检查").performClick()
            advanceTimeBy(64)
            compose.onNodeWithText("检查更新失败").assertExists()
            compose.onNodeWithText("正在检查更新").assertExists()
            advanceTimeBy(360)
            pending.complete(ReleaseVersion(20, 0, 10))
            advanceTimeBy(64)
            compose.onNodeWithText("正在检查更新").assertExists()
            compose.onNodeWithText("发现新版本 20.0.10").assertExists()
            advanceTimeBy(360)
            compose.onNodeWithText("切换来源").performClick()
            advanceTimeBy(64)
            compose.onNodeWithText("发现新版本 20.0.10").assertExists()
            compose.onNodeWithText("gh-proxy.com").assertExists()
        }
        compose.onNodeWithText("ghproxy.net").performScrollTo().performClick()
        compose.onNodeWithText("镜像 · ghproxy.net").assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(2, requests.size)
            assertTrue(opened.isEmpty())
        }
    }

    @Test fun restoringThePickerWhileItIsClosingDoesNotReopenIt() {
        val restore = show(reduceMotion = true) { error("Restoring the picker must stay offline") }
        compose.onNodeWithText("更新来源").performClick()
        compose.onNodeWithText("ghproxy.net").assertExists()
        restore.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("ghproxy.net").performScrollTo().assertIsDisplayed()
        withPausedClock {
            compose.onNodeWithText("ghproxy.net").performClick()
            advanceTimeBy(48)
            compose.onNodeWithText("ghproxy.net").assertExists()
            restore.emulateSavedInstanceStateRestore()
        }
        compose.onNodeWithText("ghproxy.net").assertDoesNotExist()
        compose.onNodeWithText("镜像 · ghproxy.net").assertIsDisplayed()
        compose.runOnIdle { assertTrue(requests.isEmpty()) }
    }
}
