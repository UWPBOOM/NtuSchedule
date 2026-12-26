package com.example.ntuschedule

import java.text.Normalizer
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

internal val campusZone: ZoneId = ZoneId.of("Asia/Shanghai")
internal val AcademicTerm.label get() = "$yearLabel · $semesterLabel"

internal data class Exam(
    val course: String, val time: String, val place: String, val campus: String,
    val seat: String, val note: String
) {
    private val interval = parseExamTime(time)
    val start = interval?.first
    val end = interval?.second
    fun finished(now: LocalDateTime) = end?.let { now >= it } ?: false
    fun countdown(now: LocalDateTime): String {
        val at = start ?: return "时间待确认"
        if (finished(now)) return "已结束"
        if (now >= at) return "考试中"
        val minutes = (Duration.between(now, at).seconds + 59) / 60
        return buildString {
            if (minutes >= 1440) append("${minutes / 1440} 天 ")
            if (minutes % 1440 >= 60) append("${minutes / 60 % 24} 小时 ")
            if (minutes % 60 > 0 || minutes == 0L) append("${minutes % 60} 分钟")
        }.trimEnd()
    }
}

private val examTime = Regex("""(\d{4})[-./年](\d{1,2})[-./月](\d{1,2})日?\s*[（(]?\s*(\d{1,2})[:：](\d{2})\s*[-~～至—–－]\s*(\d{1,2})[:：](\d{2})""")

internal fun parseExamTime(raw: String): Pair<LocalDateTime, LocalDateTime>? {
    val m = examTime.find(raw)?.groupValues ?: return null
    return runCatching {
        val date = LocalDate.of(m[1].toInt(), m[2].toInt(), m[3].toInt())
        val from = date.atTime(m[4].toInt(), m[5].toInt())
        val until = date.atTime(m[6].toInt(), m[7].toInt())
        require(until > from)
        from to until
    }.getOrNull()
}

internal data class ExamList(val term: AcademicTerm, val updated: Long, val items: List<Exam>) {
    fun next(now: LocalDateTime) = items.firstOrNull { it.start != null && !it.finished(now) }

    companion object {
        fun read(raw: String?): ExamList? = raw?.let {
            runCatching {
                val o = JSONObject(it)
                val exams = o.getJSONArray("rows").objects().map { row ->
                    Exam(row.getString("kcmc"), row.optString("kssj"), row.optString("cdmc"),
                        row.optString("cdxqmc"), row.optString("zwh"),
                        listOf(row.optString("ksbz"), row.optString("bzxx")).filter(String::isNotBlank)
                            .distinct().joinToString(" · "))
                }.sortedBy { exam -> exam.start ?: LocalDateTime.MAX }
                ExamList(AcademicTerm(o.getInt("year"), o.getInt("semester")), o.getLong("updated"), exams)
            }.getOrNull()
        }
    }
}

private fun JSONArray.objects() = List(length()) { getJSONObject(it) }

internal data class RoomFilter(
    val week: Int, val day: Int, val first: Int, val last: Int,
    val campus: String, val category: String
) {
    init {
        require(week in 1..MAX_WEEKS && day in 1..7 && first in 1..PERIODS && last in first..PERIODS)
    }
    val label get() = "$campus · 第 $week 周 · 周${"一二三四五六日"[day-1]} · " +
        if (first == last) "第 $first 节" else "第 $first–$last 节"
}

internal data class CampusQuery(val term: AcademicTerm, val rooms: RoomFilter? = null) {
    val path get() = if (rooms == null) "/jwglxt/kwgl/kscx_cxXsksxxIndex.html" else "/jwglxt/cdjy/cdjy_cxKxcdlb.html"
    val url get() = "https://tdjw.ntu.edu.cn$path?gnmkdm=${if (rooms == null) "N358105" else "N2155"}&layout=default"
    val title get() = if (rooms == null) "考试安排" else "空闲教室"
    fun params() = JSONObject().put("year", term.year).put("semester", term.semester).put("path", path).apply {
        rooms?.let {
            put("week", it.week).put("day", it.day).put("first", it.first).put("last", it.last)
            put("campus", it.campus).put("category", it.category)
        }
    }
}

private val zeros = Regex("""(?<!\d)0+(?=\d)""")
internal fun roomKey(text: String) = Normalizer.normalize(text, Normalizer.Form.NFKC)
    .lowercase(Locale.ROOT).filter { it.isLetterOrDigit() }

private val unavailable = Regex("后勤收走|已收回|已拆除|停止使用|停用|维修中|装修中|暂停使用|禁止使用")
private fun compactRoom(text: String) = roomKey(Normalizer.normalize(text, Normalizer.Form.NFKC).replace(zeros, ""))
    .replace("号楼", "").replace("教学楼", "").replace("号教室", "")

private val roomParts = Regex("""[\s,，、]+""")
private val buildingToken = Regex("""(?:教学楼)?(\d+)(?:号楼|教学楼)(.*)""")
private val buildingNumber = Regex("""^[^\d]*(\d+)""")

internal class RoomSearchKey(input: String) {
    val text = roomKey(input)
    val alias = compactRoom(input)
    val tokens = input.trim().split(roomParts).map(::roomKey).filter(String::isNotEmpty)
    val building = buildingToken.matchEntire(text)
}

internal data class CampusRoom(
    val code: String, val name: String, val building: String, val category: String,
    val seats: Int?, val note: String
) {
    val restricted = unavailable.containsMatchIn(note) || category == "虚拟场地"
    private val keys = listOf(name, code, building).map(::roomKey)
    private val aliases = listOf(name, code, building).map(::compactRoom)
    private val number = buildingNumber.find(roomKey(building))?.groupValues?.get(1)?.toIntOrNull()
        ?: buildingNumber.find(roomKey(name.substringBefore('-')))?.groupValues?.get(1)?.toIntOrNull()

    fun matches(search: String) = matches(RoomSearchKey(search))
    fun matches(search: RoomSearchKey): Boolean {
        if (search.text.isEmpty()) return true
        search.building?.let {
            if (number == null || it.groupValues[1].toIntOrNull() != number) return false
            val room = it.groupValues[2].removeSuffix("号教室").removeSuffix("室")
            return room.isEmpty() || room in keys[0] || room in keys[1]
        }
        if (keys.any { search.text in it } || search.alias.isNotBlank() && aliases.any { search.alias in it }) return true
        return search.tokens.size > 1 && search.tokens.all { part -> keys.any { part in it } }
    }

    companion object {
        fun read(raw: String) = JSONObject(raw).getJSONArray("rows").objects().map {
            CampusRoom(it.optString("cdbh"), it.getString("cdmc"), it.optString("jxlmc"),
                it.optString("cdlbmc"), it.optString("zws").toIntOrNull(), it.optString("bz"))
        }.distinct().sortedWith(compareBy({ it.restricted }, { it.name }))
    }
}
