package com.example.ntuschedule

data class ConflictGroup(val mainCourse: Course, val allCourses: List<Course>) {
    val start = allCourses.minOf(Course::startPeriod)
    val end = allCourses.maxOf(Course::endPeriod)
    val conflict get() = allCourses.size > 1
}

object ScheduleConflictResolver {
    // Input is one calendar day, including lessons moved from a different weekday.
    fun resolveDay(courses: List<Course>): List<ConflictGroup> {
        val groups = mutableListOf<MutableList<Course>>()
        var last = 0
        for (course in courses.sortedBy(Course::startPeriod)) {
            if (course.startPeriod > last) groups.add(mutableListOf())
            groups.last().add(course)
            last = maxOf(last, course.endPeriod)
        }
        return groups.map { items ->
            val main = items.maxBy { it.endPeriod - it.startPeriod }
            ConflictGroup(main, items)
        }
    }
}
