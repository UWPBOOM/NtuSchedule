package com.example.ntuschedule

import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.datastore.preferences.core.emptyPreferences
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.ntuschedule.ui.theme.NtuScheduleTheme
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HomeActionsTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun start() {
        val app = compose.activity.application as ScheduleApp
        val data = ScheduleData(listOf(ScheduleProfile(name = "空课表")), emptyList(), emptyPreferences())
        compose.setContent {
            NtuScheduleTheme(0) {
                CompositionLocalProvider(LocalRepo provides app.repo, LocalSchedule provides data) {
                    Surface { ScheduleNavigation(rememberNavController()) }
                }
            }
        }
    }

    @Test fun drawerClosesBeforeNavigationAndRestoresTheSelectedWeek() {
        start()
        compose.onNodeWithText("体验示例课表").performScrollTo().performClick()
        compose.onNodeWithText("周表").performClick()
        compose.onNodeWithContentDescription("选择周次").performClick()
        compose.onNodeWithText("第5周").performScrollTo().performClick()
        compose.onNodeWithContentDescription("打开侧栏").performClick()
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithText("第 5 周", substring = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("打开侧栏").performClick()
        compose.onNodeWithText("宿舍电量").assertIsDisplayed().performClick()
        compose.onNodeWithContentDescription("查询记录").assertIsDisplayed()
        compose.onNodeWithContentDescription("设置").assertDoesNotExist()
        compose.onNodeWithContentDescription("返回课表").performClick()
        compose.onNodeWithText("第 5 周", substring = true).assertIsDisplayed()
        compose.onNodeWithText("宿舍电量").assertIsNotDisplayed()
        compose.onNodeWithContentDescription("分享与导出").performClick()
        compose.onNodeWithText("分享当前安装包").assertIsDisplayed()
        compose.onNodeWithText("导出课表 JSON").assertIsDisplayed()
        compose.onNodeWithText("示例课表 · 17 条课程记录").assertIsDisplayed()
    }

    @Test fun shareGrantsOnlyReadAccessToAnExactCopyOfTheInstalledApk() {
        val app = compose.activity.application
        val send = runBlocking { installerIntent(app) }
        assertEquals(Intent.ACTION_SEND, send.action)
        assertEquals("application/vnd.android.package-archive", send.type)
        assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION, send.flags)
        assertEquals(setOf(Intent.EXTRA_STREAM), send.extras!!.keySet())
        val clip = requireNotNull(send.clipData)
        assertEquals(1, clip.itemCount)
        val uri = clip.getItemAt(0).uri
        assertEquals("content", uri.scheme)
        assertEquals(app.packageName + ".apk", uri.authority)
        assertEquals(uri, androidx.core.content.IntentCompat.getParcelableExtra(send, Intent.EXTRA_STREAM, android.net.Uri::class.java))
        fun digest(stream: InputStream) = stream.use {
            val hash = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val n = it.read(buffer)
                if (n < 0) break
                hash.update(buffer, 0, n)
            }
            hash.digest()
        }
        assertArrayEquals(digest(File(app.applicationInfo.sourceDir).inputStream()),
            digest(requireNotNull(app.contentResolver.openInputStream(uri))))
    }
}
