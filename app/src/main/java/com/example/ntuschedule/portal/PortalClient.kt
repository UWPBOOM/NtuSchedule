package com.example.ntuschedule.portal

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.net.http.SslError
import android.os.SystemClock
import android.webkit.*
import com.example.ntuschedule.AcademicTerm
import com.example.ntuschedule.BuildConfig
import com.example.ntuschedule.CampusQuery
import com.example.ntuschedule.CourseParser
import com.example.ntuschedule.unscheduled
import kotlinx.coroutines.*
import kotlin.coroutines.resume
import org.json.JSONObject

enum class Stage { OPENING, VERIFY, QUERY, MANUAL, ERROR }
data class PortalStatus(
    val stage: Stage = Stage.OPENING,
    val hint: String = "正在连接南通大学",
    val host: String = PortalPolicy.HOST,
    val canRead: Boolean = false
)

/** One WebView and one cookie session for the whole login → MFA → timetable flow. */
class PortalClient(
    private val term: AcademicTerm,
    vault: LoginVault,
    private val status: (PortalStatus) -> Unit,
    private val onPayload: (String, Boolean) -> Unit
) : WebViewClient() {
    private val onAuthentication = vault.onAuthentication
    private val fill = SchoolAutofill(vault)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var task: Job? = null
    private var generation = 0
    private var closed = false
    private var opened = false
    private var lastAutoPage: String? = null
    private var lastAutoAt = 0L
    private var current = PortalStatus()
    private var campus: CampusQuery? = null
    private var campusVisits = 0
    private var renewed = false
    private val purpose get() = campus?.title ?: "课表"

    internal fun forCampus(request: CampusQuery?) = apply { campus = request }

    @SuppressLint("SetJavaScriptEnabled")
    fun attach(view: WebView, desktop: Boolean = false) {
        if (closed) return
        view.isSaveEnabled = false
        view.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            setSupportMultipleWindows(false)
            javaScriptCanOpenWindowsAutomatically = false
            if (desktop) userAgentString = PortalPolicy.desktopUserAgent(userAgentString)
            setSupportZoom(true)
            useWideViewPort = true
            loadWithOverviewMode = true
            builtInZoomControls = true
            displayZoomControls = false
        }
        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(view, false)
        }
        view.webChromeClient = object : WebChromeClient() {
            override fun onConsoleMessage(consoleMessage: ConsoleMessage?) = true
        }
        view.webViewClient = this
        view.loadUrl(PortalPolicy.ENTRY)
    }

    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
        if (!request.isForMainFrame) return false
        val page = PortalPolicy.navigation(request.url.toString(), request.method)
        if (page == null) {
            update(Stage.MANUAL, "此链接无法在应用内打开，请使用学校页面提供的其他验证方式。")
            return true
        }
        if (page.upgrade) view.loadUrl(page.url)
        return page.upgrade
    }

    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
        if (request.isForMainFrame && PortalPolicy.navigation(request.url.toString(), request.method)?.upgrade != false) {
            return WebResourceResponse("text/plain", "utf-8", 403, "Blocked", emptyMap(), null)
        }
        return null
    }

    override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
        if (closed) return
        reset()
        val page = PortalPolicy.navigation(url)
        if (page == null || page.upgrade) {
            view.stopLoading()
            return fail("无法确认学校网址，已停止访问。")
        }
        current = PortalStatus(host = page.host, canRead = page.academic)
        if (page.host != PortalPolicy.HOST || (page.academic && page.path.contains("login", true))) {
            onAuthentication()
            update(Stage.VERIFY, "请在学校页面登录并完成验证，随后将自动查询$purpose。")
        } else update(Stage.OPENING, "正在打开教务系统")
    }

    override fun onPageFinished(view: WebView, url: String?) {
        if (closed || url == null || view.url?.substringBefore('#') != url.substringBefore('#')) return
        val page = PortalPolicy.navigation(url) ?: return
        if (page.upgrade) return
        val request = campus
        when {
            request != null && page.academic && page.path == request.path -> {
                if (current.stage == Stage.OPENING) queryCampus(view, request)
            }
            request != null && page.home -> {
                // A fresh SSO login may land back on the homepage after we already
                // opened the query. Restore the original selection, but never loop.
                if (campusVisits >= 2) return fail("未能进入$purpose，请重新登录或检查访问权限。")
                campusVisits++
                view.loadUrl(request.url)
            }
            request != null && page.academic && !page.path.contains("login", true) ->
                fail("未能进入$purpose，请重新连接或稍后再试。")
            page.schedule -> if (current.stage == Stage.OPENING) {
                // Some school versions navigate the entire frame on 查询. Do not click
                // the query button again immediately on the resulting document.
                val now = SystemClock.elapsedRealtime()
                val returned = lastAutoPage == page.path && now - lastAutoAt < 20_000
                lastAutoAt = now
                lastAutoPage = page.path
                query(view, manual = false, afterSubmit = returned)
            }
            page.home && !opened -> openTimetable(view)
            page.academic && !page.path.contains("login", true) ->
                update(Stage.MANUAL, "显示个人课表后，点击「读取本页」。")
            else -> {
                // No countdown and no auto-submit on any authentication or verification screen.
                update(Stage.VERIFY, "请在学校页面完成登录和验证，随后将自动查询$purpose。")
                if (PortalPolicy.isPasswordLogin(url)) fill.fill(view) {
                    update(Stage.VERIFY, "已填入账号，请点「登录」。验证后自动查询$purpose。")
                }
            }
        }
    }

    private fun renewCampusSession(view: WebView) {
        if (closed) return
        if (renewed) return fail("教务登录已失效，请重新连接并完成登录。")
        renewed = true
        onAuthentication()
        reset()
        update(Stage.OPENING, "教务登录已失效，正在打开学校认证页")
        view.loadUrl(PortalPolicy.ENTRY)
    }

    private fun queryCampus(view: WebView, request: CampusQuery) {
        reset()
        val token = generation
        fun valid() = !closed && token == generation && PortalPolicy.navigation(view.url)?.let {
            it.academic && it.path == request.path
        } == true
        update(Stage.QUERY, "正在查询$purpose")
        task = scope.launch {
            try {
                val script = withContext(Dispatchers.IO) {
                    view.context.assets.open("campus.js").bufferedReader().use { it.readText() }
                }
                val expression = """
                    (function () {
                        try { return $script(${request.params()}); }
                        catch (_) {
                            const phase = (window.__ntuCampusQuery || {}).phase;
                            return {failure: Number.isInteger(phase) ? phase : -1};
                        }
                    })()
                """.trimIndent()
                val started = SystemClock.elapsedRealtime()
                var misses = 0
                while (valid()) {
                    val result = view.evaluate(expression)
                    if (!valid()) return@launch
                    if (result == null) {
                        if (++misses < 3) {
                            delay(350)
                            continue
                        }
                        fail("教务页面没有响应，请检查网络或切换网页模式后重试。")
                        return@launch
                    }
                    misses = 0
                    if (result.optBoolean("loginRequired")) {
                        renewCampusSession(view)
                        return@launch
                    }
                    if (result.has("failure")) {
                        val step = when (result.optInt("failure")) {
                            0, 1 -> "选择学期"
                            2, 3 -> "设置查询条件"
                            4 -> "读取分页结果"
                            else -> "加载表格"
                        }
                        fail("教务页面在「$step」时出错，请稍后重试。")
                        return@launch
                    }
                    if (result.has("error")) {
                        fail(result.getString("error"))
                        return@launch
                    }
                    if (result.has("rows")) {
                        if (BuildConfig.DEBUG) android.util.Log.d("CampusCheck",
                            "$purpose rows=${result.getJSONArray("rows").length()} elapsedMs=${SystemClock.elapsedRealtime() - started}")
                        val payload = JSONObject().put("year", term.year).put("semester", term.semester)
                            .put("updated", System.currentTimeMillis()).put("rows", result.getJSONArray("rows"))
                        onPayload(payload.toString(), false)
                        return@launch
                    }
                    if (SystemClock.elapsedRealtime() - started > 90_000L) {
                        fail("等待教务系统超时，未保存不完整的结果。请重新查询。")
                        return@launch
                    }
                    update(Stage.QUERY, result.optString("hint"))
                    delay(300)
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                if (valid()) fail("无法读取$purpose，请稍后重试。")
            }
        }
    }

    fun openTimetable(view: WebView) {
        if (closed || PortalPolicy.navigation(view.url)?.academic != true) return
        reset()
        opened = true
        lastAutoPage = null
        view.loadUrl(PortalPolicy.TIMETABLE)
    }

    fun query(view: WebView, manual: Boolean = true, afterSubmit: Boolean = false) {
        if (closed || PortalPolicy.navigation(view.url)?.academic != true) return
        reset()
        val token = generation
        val pageUrl = view.url?.substringBefore('#')
        val started = SystemClock.elapsedRealtime()
        update(Stage.QUERY, if (manual) "正在读取网页里的课程" else "正在查询 ${term.yearLabel} 学年${term.semesterLabel}")
        fun valid() = !closed && generation == token && pageUrl == view.url?.substringBefore('#')
        fun deliver(payload: String, fromPage: Boolean) {
            update(Stage.MANUAL, "请核对识别结果，或调整网页后重新读取。")
            onPayload(payload, fromPage)
        }
        task = scope.launch {
            fun asset(name: String) = view.context.assets.open(name).bufferedReader().use { it.readText() }
            val reader = withContext(Dispatchers.IO) { asset("read-page.js") }
            if (!valid()) return@launch
            // Reading what the user can already see is independent of the query
            // form, the selected app term, and the availability of the JSON API.
            val snapshot = if (manual) view.evaluate("$reader(window)") else null
            if (!valid()) return@launch
            val visible = snapshot?.optString("payload").orEmpty()
            if (snapshot?.optBoolean("grid") == true) {
                val parsed = withContext(Dispatchers.Default) {
                    runCatching { CourseParser.parse(visible) }.getOrNull()
                }
                if (!valid()) return@launch
                if (parsed?.courses?.any { !it.unscheduled } == true) {
                    deliver(visible, true)
                    return@launch
                }
            }
            val script = withContext(Dispatchers.IO) { asset("schedule.js") }
            val query = "$script('${term.year}', '${term.semester}', $manual, $token, $afterSubmit, $reader)"
            val timeout = if (manual) 11_000L else 16_000L
            while (valid()) {
                val result = view.evaluate(query)
                if (!valid()) return@launch
                val details = snapshot ?: result
                val counts = if (details?.has("docs") == true)
                    "（${details.optInt("docs")} 页，${details.optInt("cells")} 格，${details.optInt("blocked")} 个内嵌页不可读）"
                else ""
                val error = when (result?.optString("state")) {
                    "ready" -> {
                        deliver(result.getString("payload"), manual && result.has("docs"))
                        return@launch
                    }
                    "mismatch" -> if (manual) "未找到当前课表$counts。请确认网页已显示完整表格。"
                        else "未匹配到所选学期。可在网页选择学年和学期，查询后点「读取本页」。"
                    "large" -> "课表内容过大，请只打开个人课表后重试。"
                    "selecting", "loading", "querying" -> {
                        if (SystemClock.elapsedRealtime() - started < timeout) {
                            delay(250)
                            continue
                        }
                        "未等到新课表。网页显示完整后，请点「读取本页」。"
                    }
                    "empty", "manual" -> "未找到课程$counts。请在网页查询后再读取。"
                    "auth" -> "请完成学校验证后再读取课表。"
                    else -> "网页查询脚本未返回结果$counts。请在课表显示后点「读取本页」。"
                }
                if (visible.isNotBlank()) deliver(visible, true)
                else update(Stage.MANUAL, error)
                return@launch
            }
        }
    }

    private suspend fun WebView.evaluate(expression: String): JSONObject? = suspendCancellableCoroutine { reply ->
        evaluateJavascript(expression) { raw ->
            if (reply.isActive) reply.resume(runCatching { JSONObject(raw) }.getOrNull())
        }
    }

    override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
        if (request.isForMainFrame) fail("无法连接学校网站，请检查网络后重试。")
    }

    override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
        if (campus != null && response.statusCode == 401 && current.stage != Stage.VERIFY &&
            PortalPolicy.navigation(request.url.toString())?.academic == true &&
            (request.isForMainFrame || (current.stage == Stage.QUERY &&
                request.url.path?.substringBeforeLast('/') == campus?.path?.substringBeforeLast('/')))) {
            return renewCampusSession(view)
        }
        if (request.isForMainFrame) fail("学校网站暂时无法处理请求（${response.statusCode}）。")
    }

    override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
        handler.cancel()
        if (error.url == view.url) fail("学校网站证书验证失败，已停止连接。")
    }

    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
        fail("网页进程已关闭，请重试。")
        return true
    }

    private fun update(stage: Stage, hint: String) {
        if (closed) return
        current = current.copy(stage = stage, hint = hint)
        status(current)
    }

    private fun fail(hint: String) {
        update(Stage.ERROR, hint)
        dispose()
    }

    private fun reset() {
        generation++
        task?.cancel()
        fill.reset()
    }

    fun dispose() {
        if (closed) return
        closed = true
        reset()
        fill.dispose()
        scope.cancel()
    }
}
