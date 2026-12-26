package com.example.ntuschedule

import android.annotation.SuppressLint
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.ui.unit.dp
import com.example.ntuschedule.portal.PortalViewport
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.viewinterop.AndroidView
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.ntuschedule.portal.PortalPolicy
import com.example.ntuschedule.portal.PortalClient
import com.example.ntuschedule.portal.PortalStatus
import com.example.ntuschedule.portal.Stage
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Offline fixtures. Network loads are blocked before a document receives a base URL. */
@RunWith(AndroidJUnit4::class)
class PortalWebViewTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private lateinit var web: WebView
    private val script by lazy { compose.activity.assets.open("schedule.js").bufferedReader().use { it.readText() } }
    private val reader by lazy { compose.activity.assets.open("read-page.js").bufferedReader().use { it.readText() } }
    private val selectors = """
        <select id="xnm"><option value="2025">2025</option><option value="2026">2026</option></select>
        <select id="xqm"><option value="3">春</option><option value="12">秋</option></select>
        <table><tr><td id="1-1"><div class="timetable_con"><b class="title">旧学期</b>
        <p><i title="节/周"></i>(1-2节)1-17周</p></div></td></tr></table>
    """
    @SuppressLint("SetJavaScriptEnabled")
    private fun load(body: String, url: String = PortalPolicy.TIMETABLE) {
        val loaded = CountDownLatch(1)
        compose.setContent {
            Column(Modifier.fillMaxSize()) {
                Spacer(Modifier.height(70.dp))
                AndroidView(modifier = Modifier.fillMaxWidth().weight(1f), factory = { context ->
                    PortalViewport(context).apply {
                        web = browser
                        web.settings.blockNetworkLoads = true
                        web.settings.javaScriptEnabled = true
                        web.settings.useWideViewPort = true
                        web.settings.loadWithOverviewMode = true
                        web.webViewClient = object : WebViewClient() {
                            override fun onPageFinished(view: WebView, url: String) { loaded.countDown() }
                        }
                        whenReady {
                            it.loadDataWithBaseURL(url, "<!doctype html><meta charset=utf-8>$body", "text/html", "utf-8", url)
                        }
                    }
                }, onRelease = { it.release() })
            }
        }
        assertTrue(loaded.await(15, TimeUnit.SECONDS))
    }
    @Test fun fullHeightMfaKeepsCenteredControlsVisible() {
        load("""
            <style>body{margin:0;overflow:hidden;position:relative}
            main{position:absolute;top:0;width:100%;height:100vh;display:flex;align-items:center}
            section{height:320px;width:630px}</style>
            <main><section><button>学校验证</button></section></main>
        """, "https://authserver.ntu.edu.cn/authserver/mfa")
        assertEquals("true", js("""(function(){
            const p=document.querySelector('section').getBoundingClientRect();
            return innerHeight>320 && p.top>=0 && p.bottom<=innerHeight+1;
        })()"""))
    }

    @Test fun percentageHeightMobileMfaCanReceiveTaps() {
        load("""
            <meta name="viewport" content="width=device-width,initial-scale=1">
            <style>html,body{height:100%;margin:0}header{height:44px}
            main{height:calc(100% - 44px);overflow:auto}button{height:48px;width:100%}</style>
            <header>多因子认证</header><main><button>选择验证方式</button></main>
        """, "https://authserver.ntu.edu.cn/authserver/mfa")
        assertEquals("true", js("""document.querySelector('main').clientHeight > 80 &&
            document.elementFromPoint(24,68).tagName === 'BUTTON'"""))
    }

    private fun js(input: String): String {
        val latch = CountDownLatch(1)
        val result = AtomicReference<String>()
        compose.runOnUiThread { web.evaluateJavascript(input) { result.set(it); latch.countDown() } }
        assertTrue(latch.await(6, TimeUnit.SECONDS))
        return result.get()
    }
    private fun query(manual: Boolean = false) = JSONObject(js("$script('2026','12',$manual,1,false,$reader)"))

    private fun campusResult(request: CampusQuery): JSONObject {
        val source = compose.activity.assets.open("campus.js").bufferedReader().use { it.readText() }
        repeat(50) {
            val result = JSONObject(js("$source(${request.params()})"))
            if (!result.has("hint")) return result
            Thread.sleep(160)
        }
        error("Campus query did not finish")
    }

    private val campusGrid = """
        <table id="tabGrid"><tbody><tr class="jqgrow"><td>旧数据</td></tr></tbody></table>
        <input class="ui-pg-input" value="1"><span id="sp_1_pager">1</span>
        <button id="search_go">查询</button>
    """

    @Test fun roomSearchCollectsEveryPageAndChecksSelections() {
        val request = CampusQuery(AcademicTerm(2026,3), RoomFilter(17,1,2,3,"啬园校区","多媒体教室"))
        load("""
            <select id="dm_cx"><option>2026-2027-2</option><option value="2026-3">2026-2027-1</option></select>
            <select id="xqh_id"><option>启秀校区</option><option>啬园校区</option></select>
            <select id="cdlb_id"><option>全部</option><option>多媒体教室</option></select>
            <input id="cdmc" value="jx">
            <table><thead id="selectTR_ZC"><tr><th class="selectTH">17</th></tr></thead></table>
            <table><thead id="selectTR_XQJ"><tr><th class="selectTH">1</th></tr></thead></table>
            <table><tr id="selectTR_JC"><th class="selectTH">1</th><th class="selectTH">2</th>
            <th class="selectTH">3</th><th class="selectTH">4</th></tr></table>
            $campusGrid<button id="next_pager">下一页</button>
            <script>
                for (const th of document.querySelectorAll('th')) th.onclick = () => {
                    for (const e of th.parentElement.children) e.classList.add('ui-selected')
                };
                function show(page,name) {
                    document.querySelector('.ui-pg-input').value=page;
                    sp_1_pager.textContent=2;
                    tabGrid.innerHTML='<tr class="jqgrow"><td aria-describedby="tabGrid_cdmc">'+name+
                        '</td><td aria-describedby="tabGrid_xqmc">啬园校区</td></tr>';
                }
                search_go.onclick = () => {
                    const periods = Array.from(document.querySelectorAll('#selectTR_JC .ui-selected')).map(e=>e.innerText);
                    if (periods.join() === '2,3' && !cdmc.value && dm_cx.value==='2026-3')
                        setTimeout(()=>show(1,'JX01-101'),120);
                };
                next_pager.onclick = () => setTimeout(()=>show(2,'JX03-109'),120);
            </script>
        """,request.url)
        val rooms = CampusRoom.read(campusResult(request).toString())
        assertEquals(2, rooms.size)
        assertEquals("JX03-109", rooms.single { it.matches("jx03109") }.name)
    }

    @Test fun legacySelectHelpersAndChangingPageSizeDoNotLoseRooms() {
        val request = CampusQuery(AcademicTerm(2026,3), RoomFilter(12,4,3,3,"启秀校区","全部"))
        load("""
            <select id="dm_cx"><option value="2026-3">2026-2027-1</option></select>
            <select id="xqh_id"><option>啬园校区</option><option>启秀校区</option></select>
            <select id="cdlb_id" multiple><option>全部</option><option selected>普通教室</option></select>
            <table><thead id="selectTR_ZC"><tr><th class="selectTH">12</th></tr></thead></table>
            <table><thead id="selectTR_XQJ"><tr><th class="selectTH">4</th></tr></thead></table>
            <table><tr id="selectTR_JC"><th class="selectTH">3</th></tr></table>
            $campusGrid<button id="next_pager">下一页</button>
            <select class="ui-pg-selbox" id="size"><option>15</option><option>100</option></select>
            <script>
                Array.from = function(list) { return [String(list)]; };
                function page(number, count, prefix) {
                    document.querySelector('.ui-pg-input').value = number;
                    sp_1_pager.textContent = size.value==='100' ? 2 : 7;
                    var html = '';
                    for (var i=0; i<count; i++) html += '<tr class="jqgrow"><td aria-describedby="tabGrid_cdmc">'+
                        prefix+i+'</td><td aria-describedby="tabGrid_xqmc">启秀校区</td></tr>';
                    tabGrid.innerHTML=html;
                }
                search_go.onclick = () => page(1,15,'old');
                document.getElementById('size').onchange = () => setTimeout(()=>page(1,100,'SY-'),120);
                next_pager.onclick = () => setTimeout(()=>page(2,2,'报告厅'),120);
            </script>
        """,request.url)
        val rooms = CampusRoom.read(campusResult(request).toString())
        assertEquals(102, rooms.size)
        assertEquals(100, rooms.count { it.matches("sy") })
        assertEquals(2, rooms.count { it.matches("报告") })
        assertFalse(rooms.any { it.matches("old") })
    }

    private val examForm = """
        <select id="cx_xnm"><option>2026-2027</option></select>
        <select id="cx_xqm"><option value="12">2</option><option value="3">1</option></select>
        $campusGrid
    """

    @Test fun examReadingUsesNamedColumnsAndDiscardsUnrelatedCells() {
        val request = CampusQuery(AcademicTerm(2026,3))
        load("""
            $examForm
            <script>
            Array.from = function(options) { return [String(options)]; };
            search_go.onclick=()=>{ if(cx_xqm.value==='3') tabGrid.innerHTML=
                '<tr class="jqgrow"><td aria-describedby="tabGrid_kcmc">材料力学</td>'+
                '<td aria-describedby="tabGrid_xnmc">2026-2027</td><td aria-describedby="tabGrid_xqmmc">1</td>'+
                '<td aria-describedby="tabGrid_kssj">2026-12-25(10:30-12:30)</td>'+
                '<td aria-describedby="tabGrid_other">private</td><td aria-describedby="tabGrid_zwh">07</td></tr>'; };
            </script>
        """,request.url)
        val result = campusResult(request)
        assertFalse(result.toString().contains("private"))
        assertEquals("07", result.getJSONArray("rows").getJSONObject(0).getString("zwh"))
    }

    @Test fun emptyExamQueryNeverReturnsOldRows() {
        val request = CampusQuery(AcademicTerm(2026,3))
        load("""$examForm<script>search_go.onclick=()=>{ tabGrid.innerHTML='<tr><td>没有符合条件记录!</td></tr>'; }</script>""", request.url)
        assertEquals(0, campusResult(request).getJSONArray("rows").length())
    }

    @Test fun campusReaderRejectsOtherPages() {
        load(examForm, PortalPolicy.TIMETABLE)
        assertTrue(campusResult(CampusQuery(AcademicTerm(2026,3))).has("error"))
    }

    @Test fun campusClientFromHomeReadsExamInsteadOfTimetable() {
        val app = compose.activity.application as ScheduleApp
        val request = CampusQuery(AcademicTerm(2026,3))
        val state = AtomicReference(PortalStatus())
        val payload = AtomicReference<String?>(null)
        val home = "https://tdjw.ntu.edu.cn/jwglxt/xtgl/index_initMenu.html"
        val client = PortalClient(request.term, app.repo.vault, state::set) { data, _ ->
            payload.set(data)
        }.forCampus(request)
        compose.setContent {
            AndroidView(modifier = Modifier.fillMaxSize(), factory = { context ->
                val offline = object : WebViewClient() {
                    override fun onPageStarted(view: WebView, url: String?, icon: Bitmap?) =
                        client.onPageStarted(view, url, icon)
                    override fun onPageFinished(view: WebView, url: String?) = client.onPageFinished(view, url)
                    override fun shouldInterceptRequest(view: WebView, resource: WebResourceRequest): WebResourceResponse {
                        val html = when (resource.url.toString()) {
                            home -> "<p>教务首页</p>"
                            request.url -> """$examForm<script>
                                search_go.onclick=()=>{tabGrid.innerHTML='<tr class="jqgrow">'+
                                '<td aria-describedby="tabGrid_kcmc">工程力学</td>'+
                                '<td aria-describedby="tabGrid_xnmc">2026-2027</td>'+
                                '<td aria-describedby="tabGrid_xqmmc">1</td>'+
                                '<td aria-describedby="tabGrid_kssj">2026-12-27(08:00-10:00)</td></tr>'};
                                </script>"""
                            else -> ""
                        }
                        return WebResourceResponse("text/html", "UTF-8", html.byteInputStream())
                    }
                }
                object : WebView(context) {
                    override fun loadUrl(url: String) {
                        webViewClient = offline
                        super.loadUrl(if (url == PortalPolicy.ENTRY) home else url)
                    }
                }.apply {
                    settings.blockNetworkLoads = true
                    client.attach(this)
                }
            }, onRelease = { client.dispose(); it.destroy() })
        }
        compose.waitUntil(15000) { payload.get() != null || state.get().stage == Stage.ERROR }
        val exams = ExamList.read(payload.get())
        assertEquals(state.get().hint, request.term, exams?.term)
        assertEquals("工程力学", exams?.items?.single()?.course)
    }

    @SuppressLint("SetJavaScriptEnabled")
    @Test fun staysOnSecondFactorUntilUserReturnsToAcademicHomeThenOpensOneTimetable() {
        val app = compose.activity.application as ScheduleApp
        val state = AtomicReference(PortalStatus())
        val payload = AtomicReference("")
        val opened = mutableListOf<String>()
        lateinit var client: PortalClient
        compose.setContent {
            AndroidView(modifier = Modifier.fillMaxSize(), factory = { context ->
                val secondFactor = "https://authserver.ntu.edu.cn/authserver/mfa"
                // Serve every request locally. loadDataWithBaseURL may report a data: URI on
                // page start, which is deliberately disallowed by the production client.
                val fixture = object : WebViewClient() {
                    override fun onPageStarted(view: WebView, url: String?, icon: Bitmap?) =
                        client.onPageStarted(view, url, icon)
                    override fun onPageFinished(view: WebView, url: String?) = client.onPageFinished(view, url)
                    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse {
                        client.shouldInterceptRequest(view, request)?.let { return it }
                        val html = when (request.url.toString()) {
                            secondFactor -> "<p>校方确认</p><input name='verificationCode'>"
                            "https://tdjw.ntu.edu.cn/jwglxt/xtgl/index_initMenu.html" -> "<p>教务首页</p>"
                            PortalPolicy.TIMETABLE -> selectors + """
                                <script>
                                    window.fetch = async (path, options) => ({ok:true, json:async () =>
                                        path.includes('cxXsgrkb') ? {kbList:[
                                            {kcmc:'课程 A',xqj:2,jcs:'3-4',zcd:'1-12周'}
                                        ]} : []});
                                </script>
                            """
                            else -> ""
                        }
                        return WebResourceResponse("text/html", "UTF-8", html.byteInputStream())
                    }
                }
                val fake = object : WebView(context) {
                    override fun loadUrl(url: String) {
                        opened += url
                        webViewClient = fixture
                        super.loadUrl(if (url == PortalPolicy.ENTRY) secondFactor else url)
                    }
                }
                web = fake
                fake.settings.blockNetworkLoads = true
                client = PortalClient(AcademicTerm(2026, 12), app.repo.vault, { state.set(it) }, { html, _ -> payload.set(html) })
                client.attach(fake)
                fake
            }, onRelease = { client.dispose(); it.destroy() })
        }
        compose.waitUntil(10000) { state.get().stage != Stage.OPENING }
        assertEquals(state.get().hint, Stage.VERIFY, state.get().stage)
        assertEquals("authserver.ntu.edu.cn", state.get().host)
        assertFalse(state.get().canRead)
        assertEquals("", payload.get())
        compose.runOnUiThread {
            client.query(web)
            client.openTimetable(web)
            assertEquals(listOf(PortalPolicy.ENTRY), opened)
            val home = "https://tdjw.ntu.edu.cn/jwglxt/xtgl/index_initMenu.html"
            web.loadUrl(home)
        }
        compose.waitUntil(15000) { payload.get().isNotEmpty() }
        assertEquals("课程 A", CourseParser.parse(payload.get()).courses.single().title)
        assertEquals(3, opened.size)
        assertEquals(PortalPolicy.TIMETABLE, opened.last())
    }

    @Test fun readPageButtonIgnoresMenuAndFindsFrameEvenWhenFormIsInParent() {
        load("""
            <select id="xnm"><option value="2020">2020</option></select>
            <select id="xqm"><option value="opaque">网页学期</option></select>
            <button id="search_go" onclick="window.queried = true">查询</button>
            <span>其它课程：</span><span>课程设计◆老师/19周/机房;</span>
            <iframe srcdoc='<table><tr><td id="5-3" rowspan="2">
               <div class="timetable_con"><u class="title" onclick="private()">编译原理</u>
               <p><i title="节/周"></i>(3-4节)1-15周(单)</p><p><i title="教师"></i>陈老师</p>
               <p><i title="地点"></i>教学楼305</p><input value="private"></div>
               <div class="timetable_con"><span class="title">计算机网络</span>
               <p><i title="节/周"></i>(3-4节)2-16周(双)</p></div>
            </td></tr></table>'></iframe>
            <script>window.fetch = () => { window.requested = true; };</script>
        """, "https://tdjw.ntu.edu.cn/jwglxt/xtgl/index_initMenu.html")
        compose.waitUntil(5000) { js("!!frames[0].document.querySelector('.title')") == "true" }
        val app = compose.activity.application as ScheduleApp
        val payload = AtomicReference("")
        val state = AtomicReference(PortalStatus())
        val client = PortalClient(AcademicTerm(2026, 12), app.repo.vault, { state.set(it) }) { html, page ->
            if (page) payload.set(html)
        }
        compose.runOnUiThread { client.query(web) }
        compose.waitUntil(5000) { state.get().stage == Stage.MANUAL }
        compose.runOnUiThread { client.dispose() }
        assertEquals("true", js("!window.queried && !window.requested && xnm.value === '2020'"))
        assertFalse(payload.get().contains("private"))
        val data = CourseParser.parse(payload.get())
        assertEquals(state.get().hint, listOf("编译原理", "计算机网络", "课程设计"), data.courses.map { it.title })
        assertTrue(data.canReplace)
        assertEquals("教学楼305", data.courses.first().room)
        assertEquals("陈老师", data.courses.first().teacher)
    }

    @Test fun alreadySelectedYearStillInitializesSemesterAndHiddenInput() {
        load("""
            <select id="xnm" onchange="window.years++;xqm.value='3'">
                <option value="2026" selected>2026-2027</option></select>
            <input type="hidden" id="xqm" value="3" onchange="window.terms++">
            <button id="search_go" onclick="window.submitted=xnm.value+'-'+xqm.value;
                document.querySelector('iframe').srcdoc=document.querySelector('template').innerHTML">查询</button>
            <iframe></iframe>
            <template><table><tr><td id="5-1"><div class="timetable_con"><u class="title">高数</u>
                <p><i title="节/周"></i>(1-2节)1-16周</p></div></td></tr></table></template>
            <script>window.fetch=undefined;window.years=window.terms=0;Array.prototype.find=function(){return null}</script>
        """)
        val response = finishQuery(false)
        assertEquals("true", js("years === 1 && terms === 1 && submitted === '2026-12'"))
        assertEquals("高数", CourseParser.parse(response.getString("payload")).courses.single().name)
    }

    @Test fun missingMenuOptionDoesNotProveTheTermIsUnavailable() {
        load("""
            <select id="xnm"><option value="2024">2024</option><option value="2025">2025</option></select>
            <select id="xqm"><option value="3">一</option><option value="16">三</option></select>
            <button id="search_go" onclick="window.wrong=true">查询</button>
            <script>window.fetch=async(url,opts)=>({ok:true,json:async()=>
                url.includes('cxXsgrkb') && opts.body.startsWith('xnm=2026&xqm=12') ?
                {kbList:[{kcmc:'选修课',xqj:4,jcs:'7-8',zcd:'1-8周',xnm:2026,xqm:12}]} : []});</script>
        """)
        val result = finishQuery(false)
        assertEquals("ready",result.getString("state"))
        assertEquals("true", js("!window.wrong"))
        assertEquals("选修课", CourseParser.parse(result.getString("payload")).courses.single().title)
    }

    @Test fun waitsForFreshTableAndOmitsUnrelatedFields() {
        load(selectors + """
            <button id="search_go" onclick="window.queried = (window.queried || 0) + 1">查询</button>
            <input type="text" value="unrelated">
        """)
        js("window.fetch = undefined")
        assertEquals("selecting", query().getString("state"))
        assertEquals("selecting", query().getString("state"))
        assertEquals("querying", query().getString("state"))
        assertEquals("querying", query().getString("state"))
        assertEquals("1", js("window.queried"))
        assertEquals("true", js("xnm.value === '2026' && xqm.value === '12'"))
        js("""document.querySelector('.title').innerHTML = '新学期<input value="private">'""")
        var result = query()
        compose.waitUntil(6000) {
            result = query()
            result.getString("state") == "ready"
        }
        val html = result.getString("payload")
        assertFalse(html.contains("private") || html.contains("unrelated") || html.contains("旧学期"))
        assertEquals("新学期", CourseParser.parseHtml(html).single().title)
    }

    @Test fun sameGridRedrawnCountsAsFreshButFooterAloneDoesNot() {
        load(selectors.replace("旧学期","高数") + """
            <span>其他课程：</span><span id="other"></span>
            <button id="search_go" onclick="document.getElementById('other').textContent='课程设计◆李/19周/机房;'">查询</button>
        """)
        js("window.fetch=undefined; xnm.value='2026'; xqm.value='12'")
        repeat(3) { query() }
        assertEquals("querying",query().getString("state"))
        js("const cell = document.getElementById('1-1'); cell.innerHTML = cell.innerHTML")
        val result = finishQuery(false)
        assertEquals(listOf("高数", "课程设计"), CourseParser.parse(result.getString("payload")).courses.map { it.title })
    }

    @Test fun userCanRetryButCannotAccidentallyImportTheWrongTerm() {
        load(selectors)
        assertEquals("mismatch", query(true).getString("state"))
        js("window.fetch=undefined; xnm.value='2026'; xqm.value='12'")
        assertEquals("ready", query(true).getString("state"))
    }

    @Test fun personalResponseUsesChosenTermAndOnlyReturnsCourseFields() {
        load(selectors)
        js("""
            window.calls = [];
            window.fetch = async (path, options) => {
                window.calls.push(options.body);
                const row = {kcmc:'大学物理',xqj:2,jcs:'3-4',zcd:'1-12周',xm:'王老师',cdmc:'A101',unrelated:'hidden'};
                return {ok:true, json:async () => path.includes('cxXsgrkb') ?
                    {datas:{kbList:[row]}} : {data:[{zs:2,zrq:'2026-09-07'},{zs:1,zrq:'2026-08-31'}]}};
            }
        """)
        var result = query()
        compose.waitUntil(6000) {
            result = query()
            result.getString("state") == "ready"
        }
        assertEquals("true", js("calls.length === 2 && calls.every(b => b.startsWith('xnm=2026&xqm=12'))"))
        val response = result.getString("payload")
        assertFalse(response.contains("hidden"))
        val schedule = CourseParser.parse(response)
        assertEquals("大学物理", schedule.courses.single().name)
        assertEquals("2026-08-31", schedule.firstMonday.toString())
    }

    private fun finishQuery(manual: Boolean): JSONObject {
        var response = query(manual)
        compose.waitUntil(12000) {
            if (response.optString("state") in setOf("loading","querying","selecting")) {
                response = query(manual)
                false
            } else true
        }
        return response
    }

    @Test fun manualReadUsesPersonalRecordsEvenIfOnlyTheFooterIsRendered() {
        load("""
            <select name="xnm"><option value="2026">2026-2027</option></select>
            <select name="xqm"><option value="12">第二学期</option></select>
            <span>其它课程：</span><span>课程设计◆李老师/19周/机房;</span>
            <script>
            window.fetch = async (url, opts) => {
                if (url.includes("cxXsgrkb")) {
                    window.termBody = opts.body;
                    return {ok:true,json:async()=>({kbList:[
                        {kcmc:"大学物理",xqj:"1",jcs:"1-2",zcd:"1-16周",xm:"张老师"},
                        {kcmc:"线性代数",xqj:"3",jcs:"3-5",zcd:"1-15周(单)"}
                    ]})};
                }
                return {ok:true,json:async()=>[]};
            };
            </script>
        """)
        val result = finishQuery(true)
        assertEquals("ready", result.getString("state"))
        assertEquals("true", js("termBody.startsWith('xnm=2026&xqm=12')"))
        val parsed = CourseParser.parse(result.getString("payload"))
        assertEquals(3, parsed.courses.size)
        assertEquals(2, parsed.courses.count { !it.unscheduled })
        assertEquals("课程设计", parsed.courses.last().name)
    }

    @Test fun automaticTermSelectionRefreshesDependentOptionsAndVisiblePicker() {
        load("""
            <select name="xnm" onchange="updateSemesters()">
                <option value="2025">2025-2026</option><option value="2026">2026-2027</option>
            </select>
            <select name="xqm"><option value="3">第一学期</option></select>
            <button id="search_go" onclick="window.submitted = [document.querySelector('[name=xnm]').value,document.querySelector('[name=xqm]').value].join('-')">查询</button>
            <script>
            function updateSemesters() {
                const s = document.querySelector('[name=xqm]');
                s.innerHTML = '';
                setTimeout(() => { s.add(new Option('第一学期','3'));s.add(new Option('第二学期','12')); }, 100);
            }
            window.jQuery = el => ({trigger: function(event) {
                if (event === 'chosen:updated') window[el.name+'Display'] = el.value;
                return this;
            }, data: () => false});
            window.fetch = async (url,opts) => ({ok:true,json:async()=>url.includes('cxXsgrkb') ?
                {data:{kbList:[{kcmc:'新学期',xqj:'3',jcs:'(3-4节)',zcd:'第2-16周(双)'}]}} : []});
            </script>
        """)
        val result = finishQuery(false)
        assertEquals("ready", result.getString("state"))
        assertEquals("true", js("xnmDisplay === '2026' && xqmDisplay === '12' && submitted === '2026-12'"))
        assertEquals("新学期", CourseParser.parse(result.getString("payload")).courses.single().name)
    }

    @Test fun manualGridFallbackReadsUnlabelledCourseAndPracticeButNothingElse() {
        load("""
            <table id="kbgrid_table_0"><tr><td class="td_wrap" id="2-3" rowspan="3">
                <div class="timetable_con text-left"><span class="title">算法</span>
                    <p><font>节/周</font><font>(3-5节)1-15周(单)</font></p>
                    <p>逸夫楼 102</p><p>王老师</p><input type="hidden" value="private"></div>
            </td></tr></table>
            <span>其它课程：</span><span>课程设计◆李老师/19周/机房;</span>
            <script>window.fetch = async()=>({ok:false});</script>
        """)
        val response = finishQuery(true)
        assertEquals("ready",response.getString("state"))
        val payload = response.getString("payload")
        assertFalse(payload.contains("private"))
        val parsed = CourseParser.parse(payload)
        assertTrue(parsed.canReplace)
        assertEquals(listOf("算法","课程设计"), parsed.courses.map { it.title })
        assertEquals(3, parsed.courses.first().startPeriod)
    }

    @Test fun autoQueryWithoutSelectsStillUsesRequestedTermAndMenuFallback() {
        load("""
            <p>学生个人课表</p>
            <script>
            window.fetch=async(url,opts)=>{
                if (url.includes('cxXsgrkb') && url.includes('N253508')) {
                    window.body = opts.body;
                    return {ok:true,json:async()=>({rows:[{kcmc:'数学',xqj:2,xnm:2026,xqm:12,jcs:'1-2',zcd:'1-12周'}]})};
                }
                return {ok:false};
            };
            </script>
        """)
        val r = finishQuery(false)
        assertEquals("ready", r.getString("state"))
        assertEquals("true", js("body.startsWith('xnm=2026&xqm=12')"))
        assertEquals("数学", CourseParser.parse(r.getString("payload")).courses.single().name)
    }

    @Test fun wrongTermResponseNeverFallsThroughToFooter() {
        load("""
            <span>其它课程：</span><span>课程设计◆李老师/19周/机房;</span>
            <script>window.fetch=async()=>({ok:true,json:async()=>({kbList:[
                {kcmc:'去年的课',xqj:1,xnm:'2025',xqm:'12',jcs:'1-2',zcd:'1-12周'}]})});</script>
        """)
        assertEquals("mismatch",finishQuery(true).getString("state"))
    }

    @Test fun authAndMfaNeverReturnCourseHtml() {
        load(selectors, "https://authserver.ntu.edu.cn/authserver/mfa")
        assertEquals("auth", query().getString("state"))
        assertEquals("auth", query(true).getString("state"))
        assertEquals("auth", JSONObject(js("$reader(window)")).getString("state"))
        assertEquals("true", js("xnm.value === '2025' && xqm.value === '3'"))
    }

    @Test fun smsAndPasswordFormsHaveSeparateFields() {
        val login = "https://authserver.ntu.edu.cn/authserver/login?service=https%3A%2F%2Ftdjw.ntu.edu.cn%2Fsso%2Fjziotlogin"
        load("""
            <form id="loginFromId" method="post" action="/authserver/login">
              <input type="text" id="username" name="username"><input id="sms">
            </form>
            <form id="loginFromId" method="post" action="/authserver/login">
              <input type="text" id="username" name="username">
              <input type="password" id="password" name="userPassword">
            </form>
        """, login)
        val fill = compose.activity.assets.open("login-fill.js").bufferedReader().use { it.readText() }
        assertEquals("true", js("$fill('fixture')"))
        js("""
            const channel = new MessageChannel();
            channel.port1.onmessage = event => {
                if (event.data === 'ready') channel.port1.postMessage(JSON.stringify(['dummy', 'fixture-value']));
                if (event.data === 'filled') window.done = true;
            };
            window.postMessage('fixture', location.origin, [channel.port2])
        """)
        compose.waitUntil(5000) { js("window.done === true") == "true" }
        assertEquals("true", js("document.forms[0].username.value === '' && document.getElementById('sms').value === ''"))
        assertEquals("true", js("document.forms[1].username.value === 'dummy' && document.forms[1].userPassword.value === 'fixture-value'"))
    }
}
