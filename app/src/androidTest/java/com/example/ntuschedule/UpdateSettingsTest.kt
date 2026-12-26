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

    private fun show(check: suspend () -> ReleaseVersion): StateRestorationTester {
        val restore = StateRestorationTester(compose)
        restore.setContent {
            NtuScheduleTheme(0) {
                Surface {
                    Page("关于", {}) {
                        UpdateRows(source.value, { source.value = it }, { browser.openInBrowser(it) }) {
                            requests.add(it)
                            check()
                        }
                    }
                }
            }
        }
        return restore
    }

    @Test fun defaultMirrorPassesOnlyTheOfficialApkPathToTheExternalBrowser() {
        val installed = ReleaseVersion.parse(BuildConfig.VERSION_NAME)
        val newer = installed.copy(patch = installed.patch + 1)
        show { newer }
        compose.onNodeWithText("检查更新").performClick()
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
}
