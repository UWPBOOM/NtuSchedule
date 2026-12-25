package com.example.ntuschedule.portal

import java.net.URI
import java.net.URLDecoder
import java.util.Locale

object PortalPolicy {
    const val LOGIN_ORIGIN = "https://authserver.ntu.edu.cn"
    const val HOST = "tdjw.ntu.edu.cn"
    const val ENTRY = "https://tdjw.ntu.edu.cn/sso/jziotlogin"
    const val TIMETABLE = "https://tdjw.ntu.edu.cn/jwglxt/kbcx/xskbcx_cxXskbcxIndex.html?gnmkdm=N253508&layout=default"
    private val hosts = setOf(HOST, "authserver.ntu.edu.cn", "cas.ntu.edu.cn")
    private val qrHosts = setOf("open.weixin.qq.com", "open.work.weixin.qq.com")

    fun desktopUserAgent(mobile: String): String = mobile
        .replace(Regex("""\(Linux;[^)]*Android[^)]*\)"""), "(X11; Linux x86_64)")
        .replace(" Mobile ", " ")
        .replace(" Version/4.0 ", " ")

    data class Page(val host: String, val path: String, val url: String, val upgrade: Boolean) {
        val academic get() = !upgrade && host == HOST && path.startsWith("/jwglxt/")
        val schedule get() = academic && path.startsWith("/jwglxt/kbcx/")
        val home get() = academic && (path.startsWith("/jwglxt/xtgl/index_") ||
            path == "/jwglxt/index.html" || path == "/jwglxt/xtgl/index.html")
    }

    fun navigation(raw: String?, method: String = "GET"): Page? {
        if (raw == null) return null
        val uri = runCatching { URI(raw) }.getOrNull() ?: return null
        val host = uri.host?.lowercase(Locale.ROOT) ?: return null
        val tls = uri.scheme.equals("https", true)
        val path = uri.path.orEmpty()
        if (uri.rawUserInfo != null || path.split('/').any { it == "." || it == ".." } || '\\' in path) return null
        val qr = tls && host in qrHosts && path.startsWith("/connect/")
        if (host !in hosts && !qr) return null
        if (!tls && (!uri.scheme.equals("http", true) || method != "GET")) return null
        val port = if (tls) 443 else 80
        if (!uri.rawAuthority.equals(host, true) && !uri.rawAuthority.equals("$host:$port", true)) return null
        val url = if (tls) raw else buildString {
            append("https://").append(host).append(uri.rawPath)
            uri.rawQuery?.let { append('?').append(it) }
            uri.rawFragment?.let { append('#').append(it) }
        }
        return Page(host, path, url, !tls)
    }

    fun isPasswordLogin(raw: String?): Boolean {
        val page = navigation(raw) ?: return false
        if (page.upgrade || page.host != "authserver.ntu.edu.cn") return false
        val uri = URI(page.url)
        if (uri.rawPath != "/authserver/login" || uri.rawFragment != null) return false
        val query = uri.rawQuery ?: return false
        if (!query.startsWith("service=") || '&' in query) return false
        return URLDecoder.decode(query.removePrefix("service="), "UTF-8") == ENTRY
    }
}
