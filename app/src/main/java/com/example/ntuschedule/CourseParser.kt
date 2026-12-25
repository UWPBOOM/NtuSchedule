package com.example.ntuschedule

import java.time.LocalDate
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import org.jsoup.nodes.Element

data class ParsedSchedule(val courses: List<Course>, val skipped: Int = 0, val firstMonday: LocalDate? = null) {
    val canReplace get() = skipped == 0 && courses.any { !it.unscheduled }
    val subjects get() = courses.distinctBy { it.name }.size
    val lastWeek get() = maxOf(STANDARD_WEEKS, courses.flatMap { it.weekNumbers() }.maxOrNull() ?: 0)
}

object CourseParser {
    private val gridCell = Regex("""^(?:kb[_-]?)?([0-7])[-_](\d{1,2})(?:[-_]\d+)?$""", RegexOption.IGNORE_CASE)
    private val range = Regex("""第?(\d{1,2})(?:-(\d{1,2}))?""")
    private val time = Regex("""\(?第?(\d{1,2})(?:-(\d{1,2}))?节\)?""")
    private val bareTime = Regex("""\((\d{1,2})(?:-(\d{1,2}))?\)""")
    private val decorations = Regex("""【调】|[■◆▲●★]""")
    private val weekPart = Regex("""第?(\d{1,2})(?:-(\d{1,2}))?周?(?:\(?([单双])周?\)?)?""")

    private val prefix = Regex("""^(?:上课地点|上课教师|任课教师|教师|老师|上课时间|地点|节/周|上课周次|周次|教室|节次|时间|周数)\s*[:：]?\s*""")
    private val totals = Regex("""\((?:共|合计)\d+(?:周|节|学时|次)\)""")
    private val days = Regex("""(?:星期|周|礼拜)?([一二三四五六日天0-7])""")

    private fun normalize(text: String) = text.replace(Regex("""[\s\u00a0\u3000\u200b\ufeff]"""), "")
        .replace('（', '(').replace('）', ')').replace(Regex("[~～至—–－]"), "-")
        .replace(Regex("[，、;；]"), ",")

    internal fun parseWeeks(raw: String): String {
        val result = sortedSetOf<Int>()
        val cleaned = normalize(raw).replace(totals, "").replace(prefix, "")
            .replace("(单)周", "周(单)").replace("(双)周", "周(双)")
            .replace(Regex("""周(?=第?\d)"""), "周,").trim('，', ',', '/', ':', '：')
        for (part in cleaned.split(',').filter { it.isNotEmpty() }) {
            val m = weekPart.matchEntire(part) ?: return ""
            val start = m.groupValues[1].toInt()
            val end = m.groupValues[2].toIntOrNull() ?: start
            if (start !in 1..MAX_WEEKS || end !in start..MAX_WEEKS) return ""
            for (i in start..end) {
                if (m.groupValues[3] == "单" && i % 2 == 0 || m.groupValues[3] == "双" && i % 2 != 0) continue
                result += i
            }
        }
        return result.joinToString(",")
    }

    private class Collector {
        val items = linkedSetOf<Course>()
        var skipped = 0

        fun add(name: String, teacher: String, room: String, day: Int, start: Int, end: Int, weeks: String) {
            val title = name.replace(decorations, "").trim()
            val numbers = parseWeeks(weeks)
            if (title.isBlank() || numbers.isEmpty() || day !in 0..7 ||
                (day > 0 && (start !in 1..PERIODS || end !in start..PERIODS))) {
                skipped++
                return
            }
            items += Course(
                name = title, teacher = teacher.trim().ifBlank { "未知教师" },
                room = room.trim().removePrefix("啬园校区").trim().ifBlank { "未排地点" },
                dayOfWeek = day, startPeriod = start, endPeriod = end, weeks = numbers, colorIndex = 0
            )
        }

        fun practice(raw: String) {
            raw.split(';', '；').filter { it.isNotBlank() }.forEach { entry ->
                val parts = entry.split('/')
                val fields = parts[0].split(decorations, limit = 2)
                val teacher = fields.getOrNull(1).orEmpty().substringBefore('(').substringBefore('（')
                add(fields.first(), teacher, parts.getOrNull(2).orEmpty(), 0, 0, 0, parts.getOrNull(1).orEmpty())
            }
        }

        fun result(): ParsedSchedule {
            val colors = mutableMapOf<String, Int>()
            return ParsedSchedule(items.map { it.copy(colorIndex = colors.getOrPut(it.name) { colors.size }) }, skipped)
        }
    }

    private fun weekday(input: String): Int? {
        val value = days.matchEntire(normalize(input))?.groupValues?.get(1) ?: return null
        return when (value) {
            "0", "天", "日" -> 7
            else -> value.toIntOrNull() ?: ("一二三四五六".indexOf(value) + 1)
        }
    }

    private fun periods(raw: String): Pair<Int, Int>? {
        val jc = normalize(raw).removeSurrounding("(", ")").removeSuffix("节")
            .removeSurrounding("(", ")").removePrefix("第")
        if (',' in jc) {
            val sequence = jc.split(',').map { it.toIntOrNull() ?: return null }
            if (!sequence.zipWithNext().all { (a,b) -> b == a + 1 }) return null
            return sequence.first() to sequence.last()
        }
        val match = range.matchEntire(jc) ?: return null
        val start = match.groupValues[1].toInt()
        return start to (match.groupValues[2].toIntOrNull() ?: start)
    }

    private fun Element.field(vararg labels: String): String {
        val marker = select("[title]").firstOrNull { node ->
            labels.any { node.attr("title").contains(it) }
        } ?: return ""
        val own = marker.text().trim().trimEnd('：', ':')
        val line = marker.closest("p,li")
        val value = when {
            line != null && line.select("[title]").size == 1 -> line.text()
            own.any { it.isLetterOrDigit() } && own !in labels -> own
            else -> marker.parent()?.text().orEmpty()
        }
        return value.trim().replace(prefix, "")
    }

    private fun readBlock(block: Element, day: Int, fallback: Pair<Int, Int>?, out: Collector) {
        val title = block.selectFirst(".title, .kcmc")?.text().orEmpty().ifBlank { block.attr("data-kcmc") }
        val lines = block.select("p,li").map { it.text().trim().replace(prefix, "") }.filter { it.isNotBlank() }
        val timer = block.field("节/周", "周次", "节次", "上课时间")
        val candidates = listOf(block.attr("data-zcd"), block.selectFirst(".zcd, .time")?.text().orEmpty(),
            timer) + lines + block.select("p font").map { it.text() }
        var slots = periods(block.attr("data-jcs")) ?: fallback
        var weeks = ""
        for (value in candidates) {
            val line = normalize(value).replace(prefix, "").replace(totals, "")
            if (line.isBlank()) continue
            val span = time.find(line) ?: bareTime.find(line)
            if (span != null) {
                val first = span.groupValues[1].toInt()
                slots = first to (span.groupValues[2].toIntOrNull() ?: first)
            }
            if (span == null && "周" !in line && value != timer && value != block.attr("data-zcd") &&
                value != block.selectFirst(".zcd")?.text()) continue
            val rawWeeks = if (span == null) line else line.removeRange(span.range)
            val normalized = rawWeeks.replace(prefix, "").trim('/', ',', ':', '：')
                .removePrefix("周次").trimStart(':','：')
            if (parseWeeks(normalized).isNotEmpty()) {
                weeks = normalized
                break
            }
        }
        val timeIndex = lines.indexOfFirst { it.contains('周') || it.contains('节') }
        fun extra(index: Int): String = if (timeIndex < 0) "" else lines.getOrNull(timeIndex + index).orEmpty()
        val room = block.field("地点", "教室").ifBlank {
            block.selectFirst(".cdmc")?.text().orEmpty().ifBlank { extra(1) }
        }
        val teacher = block.field("教师", "老师").ifBlank {
            block.selectFirst(".xm")?.text().orEmpty().ifBlank { extra(2) }
        }
        out.add(title, teacher, room, day, slots?.first ?: -1, slots?.second ?: -1, weeks)
    }

    private fun readGrid(doc: Element): Collector {
        val out = Collector()
        for (cell in doc.select("td[id],td[data-xqj]")) {
            if (cell.closest("table[id^=kblist_table]") != null) continue
            val match = gridCell.matchEntire(cell.id())
            val day = weekday(cell.attr("data-xqj")) ?: weekday(match?.groupValues?.get(1).orEmpty())
            val index = match?.groupValues?.get(2)?.toIntOrNull()
            val fallback = periods(cell.attr("data-jcs")) ?: index?.let {
                it to (it + (cell.attr("rowspan").toIntOrNull() ?: 1) - 1)
            }
            val blocks = cell.select("[class*=timetable_con], [data-kcmc]").filter { candidate ->
                candidate.selectFirst(".title,.kcmc") != null || candidate.hasAttr("data-kcmc")
            }.filter { candidate ->
                candidate.parents().none { it !== cell && "timetable_con" in it.className() && it.selectFirst(".title,.kcmc") != null }
            }
            if (blocks.isEmpty() && cell.selectFirst(".title,.kcmc") != null && day != null) {
                readBlock(cell, day, fallback, out)
            } else for (block in blocks) readBlock(block, day ?: -1, fallback, out)
        }
        return out
    }

    private fun readList(doc: Element): Collector {
        val out = Collector()
        for (table in doc.select("table[id^=kblist_table]")) {
            val bodies = table.select("tbody")
            for ((index, body) in bodies.withIndex()) {
                val explicit = Regex("""(?:星期|周|礼拜)[一二三四五六日天1-7]""")
                    .find(body.select("th, .xqj, tr:first-child td:first-child").text())?.value
                val day = weekday(body.attr("data-xqj")) ?: weekday(explicit.orEmpty())
                    ?: when (bodies.size) { 8 -> index; 7 -> index + 1; else -> -1 }
                var sections: Pair<Int,Int>? = null
                for (row in body.select("tr")) {
                    val cells = row.children().filter { it.tagName() == "td" }
                    if (cells.isEmpty()) continue
                    val cell = cells.firstOrNull { it.selectFirst(".title,.kcmc") != null } ?: continue
                    if (cell !== cells.first()) sections = periods(cells.first().text())
                    readBlock(cell, weekday(row.attr("data-xqj")) ?: day, sections, out)
                }
            }
        }
        return out
    }

    fun parseHtml(html: String): List<Course> = parse(html).courses

    fun parse(input: String): ParsedSchedule {
        val raw = input.trim().removePrefix("\uFEFF").trimStart()
        val text = if (raw.startsWith('"') && raw.endsWith('"')) JSONArray("[$raw]").getString(0) else raw
        if (text.startsWith("{") || text.startsWith("[")) return parseJson(text)
        val doc = Jsoup.parse(text)
        val grid = readGrid(doc)
        val list = readList(doc)
        // Zhengfang can render the same timetable twice (grid and list).
        val out = if (list.items.size > grid.items.size) list else grid
        if (grid.items.isEmpty() && list.items.isEmpty()) out.skipped = maxOf(grid.skipped, list.skipped)
        for (label in doc.select("span, th, strong, label, b")) {
            if (label.ownText().trim().trimEnd('：', ':') in listOf("其它课程", "其他课程")) {
                label.nextElementSibling()?.text()?.let(out::practice)
            }
        }
        return out.result()
    }

    private fun JSONObject.field(key: String) = if (isNull(key)) "" else optString(key)

    private fun parseJson(text: String): ParsedSchedule {
        val obj = if (text.startsWith("[")) JSONObject().put("kbList", JSONArray(text)) else JSONObject(text)
        val out = Collector()
        val candidates = listOfNotNull(obj, obj.optJSONObject("datas"), obj.optJSONObject("data"),
            obj.optJSONObject("data")?.optJSONObject("datas"))
        val source = candidates.firstOrNull { it.has("kbList") || it.has("rows") }
            ?: candidates.firstOrNull { it.has("sjkList") } ?: obj
        val rows = source.optJSONArray("kbList") ?: source.optJSONArray("rows") ?: JSONArray()
        for (i in 0 until rows.length()) {
            val row = rows.optJSONObject(i)
            if (row == null) { out.skipped++; continue }
            val slots = periods(row.field("jcs")) ?: periods(row.field("jc"))
            val day = weekday(row.field("xqj")) ?: weekday(row.field("xqjmc"))
            out.add(row.field("kcmc"), row.field("xm"), row.field("cdmc"),
                day ?: -1, slots?.first ?: -1, slots?.second ?: -1, row.field("zcd"))
        }
        if (source.field("practiceText").isNotBlank()) out.practice(source.field("practiceText"))
        val other = source.optJSONArray("sjkList") ?: JSONArray()
        if (source.opt("sjkList") is String) out.practice(source.field("sjkList"))
        else if (source.has("sjkList") && !source.isNull("sjkList") && source.optJSONArray("sjkList") == null) out.skipped++
        for (i in 0 until other.length()) {
            val row = other.optJSONObject(i)
            if (row == null) { out.skipped++; continue }
            out.add(row.field("kcmc"), row.field("xm"), row.field("cdmc"),
                0, 0, 0, row.field("zcd"))
        }
        val monday = runCatching { LocalDate.parse(obj.optString("monday")) }.getOrNull()
            ?.takeIf { it.year in 2000..2100 && it.dayOfWeek.value == 1 }
        return out.result().copy(firstMonday = monday)
    }
}
