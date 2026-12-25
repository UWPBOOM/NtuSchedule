package com.example.ntuschedule

import com.example.ntuschedule.portal.PortalPolicy
import org.junit.Assert.*
import org.junit.Test

class PortalPolicyTest {
    private val service = "https%3A%2F%2Ftdjw.ntu.edu.cn%2Fsso%2Fjziotlogin"
    private val login = "https://authserver.ntu.edu.cn/authserver/login?service=$service"

    @Test fun desktopModeKeepsInstalledEngineVersion() {
        val ua = PortalPolicy.desktopUserAgent("Mozilla/5.0 (Linux; Android 16; wv) AppleWebKit/537.36 Version/4.0 Chrome/131.0 Mobile Safari/537.36")
        assertTrue(ua.contains("Chrome/131.0"))
        assertFalse(ua.contains("Android") || ua.contains("Mobile") || ua.contains("Version/4.0"))
    }

    @Test fun onlyFillOfficialUniversityService() {
        assertTrue(PortalPolicy.isPasswordLogin(login))
        assertFalse(PortalPolicy.isPasswordLogin("$login&x=1"))
        assertFalse(PortalPolicy.isPasswordLogin(login.replace("tdjw", "pay")))
        assertFalse(PortalPolicy.isPasswordLogin(login.replace("https:", "http:")))
        assertFalse(PortalPolicy.isPasswordLogin(login.replace("login?", "mfa?")))
    }

    @Test fun loginAndMfaMayNeverBeTreatedAsCoursePages() {
        assertFalse(PortalPolicy.navigation(login)!!.schedule)
        val mfa = "https://authserver.ntu.edu.cn/authserver/mfa?service=" + PortalPolicy.TIMETABLE
        assertFalse(PortalPolicy.navigation(mfa)!!.academic)
        assertTrue(PortalPolicy.navigation(PortalPolicy.TIMETABLE)!!.schedule)
        assertTrue(PortalPolicy.navigation("https://tdjw.ntu.edu.cn/jwglxt/xtgl/index_initMenu.html")!!.home)
    }

    @Test fun onlyUpgradeUniversityGetAndRejectUnknownDestinations() {
        assertEquals(PortalPolicy.ENTRY, PortalPolicy.navigation(PortalPolicy.ENTRY.replace("https:", "http:"))?.url)
        assertNull(PortalPolicy.navigation("http://tdjw.ntu.edu.cn/", "POST"))
        assertNull(PortalPolicy.navigation("https://tdjw.ntu.edu.cn.example.org/"))
        assertNull(PortalPolicy.navigation("https://foo@tdjw.ntu.edu.cn/"))
        assertNull(PortalPolicy.navigation("file:///tmp/test"))
        assertNull(PortalPolicy.navigation("https://tdjw.ntu.edu.cn:8443/"))
    }
}
