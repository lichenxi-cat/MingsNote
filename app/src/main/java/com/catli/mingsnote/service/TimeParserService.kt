package com.catli.mingsnote.service

import kotlinx.datetime.*
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class TimeParserService @Inject constructor() {

    data class ParsedTime(
        val instant: Instant,
        val description: String,
        val confidence: Float // 0.0 - 1.0
    )

    fun parseTimeReferences(text: String): List<ParsedTime> {
        val results = mutableListOf<ParsedTime>()
        val now = Clock.System.now()
        val today = now.toLocalDateTime(TimeZone.currentSystemDefault()).date

        // 明天
        if (text.contains("明天")) {
            val tomorrow = today.plus(1, DateTimeUnit.DAY)
            results.add(
                ParsedTime(
                    instant = parseTimeWithDate(text, tomorrow),
                    description = "Tomorrow",
                    confidence = 0.9f
                )
            )
        }

        // 今天
        if (text.contains("今天")) {
            results.add(
                ParsedTime(
                    instant = parseTimeWithDate(text, today),
                    description = "Today",
                    confidence = 0.95f
                )
            )
        }

        // 后天
        if (text.contains("后天")) {
            val dayAfterTomorrow = today.plus(2, DateTimeUnit.DAY)
            results.add(
                ParsedTime(
                    instant = parseTimeWithDate(text, dayAfterTomorrow),
                    description = "Day after tomorrow",
                    confidence = 0.85f
                )
            )
        }

        // 解析具体时间
        val timePattern = Regex("(\\d{1,2})[:：点](\\d{0,2})?")
        timePattern.findAll(text).forEach { match ->
            val hour = match.groupValues[1].toIntOrNull() ?: return@forEach
            val minute = match.groupValues[2].toIntOrNull() ?: 0

            if (hour in 0..23 && minute in 0..59) {
                val targetDate = if (text.contains("明天")) {
                    today.plus(1, DateTimeUnit.DAY)
                } else if (text.contains("后天")) {
                    today.plus(2, DateTimeUnit.DAY)
                } else {
                    today
                }

                val instant = LocalDateTime(targetDate, LocalTime(hour, minute))
                    .toInstant(TimeZone.currentSystemDefault())

                results.add(
                    ParsedTime(
                        instant = instant,
                        description = "$hour:${minute.toString().padStart(2, '0')}",
                        confidence = 0.8f
                    )
                )
            }
        }

        // 解析相对时间
        parseRelativeTime(text)?.let { results.add(it) }

        return results
    }

    private fun parseTimeWithDate(text: String, date: LocalDate): Instant {
        // 默认时间设置
        val defaultTime = when {
            text.contains("早上") || text.contains("早晨") -> LocalTime(8, 0)
            text.contains("上午") -> LocalTime(10, 0)
            text.contains("中午") -> LocalTime(12, 0)
            text.contains("下午") -> LocalTime(15, 0)
            text.contains("傍晚") -> LocalTime(18, 0)
            text.contains("晚上") -> LocalTime(20, 0)
            text.contains("深夜") -> LocalTime(23, 0)
            else -> LocalTime(9, 0) // 默认早上9点
        }

        // 尝试解析具体时间
        val timePattern = Regex("(\\d{1,2})[:：点](\\d{0,2})?")
        val match = timePattern.find(text)
        val time = if (match != null) {
            val hour = match.groupValues[1].toIntOrNull() ?: defaultTime.hour
            val minute = match.groupValues[2].toIntOrNull() ?: 0
            LocalTime(hour.coerceIn(0, 23), minute.coerceIn(0, 59))
        } else {
            defaultTime
        }

        return LocalDateTime(date, time).toInstant(TimeZone.currentSystemDefault())
    }

    private fun parseRelativeTime(text: String): ParsedTime? {
        val now = Clock.System.now()

        // 解析"X小时后"
        val hoursPattern = Regex("(\\d+)\\s*小时后")
        hoursPattern.find(text)?.let { match ->
            val hours = match.groupValues[1].toIntOrNull() ?: return null
            return ParsedTime(
                instant = now.plus(hours, DateTimeUnit.HOUR),
                description = "$hours hours later",
                confidence = 0.85f
            )
        }

        // 解析"X分钟后"
        val minutesPattern = Regex("(\\d+)\\s*分钟后")
        minutesPattern.find(text)?.let { match ->
            val minutes = match.groupValues[1].toIntOrNull() ?: return null
            return ParsedTime(
                instant = now.plus(minutes, DateTimeUnit.MINUTE),
                description = "$minutes minutes later",
                confidence = 0.85f
            )
        }

        // 解析周几
        val weekPattern = Regex("(下*)周([一二三四五六日天])")
        weekPattern.find(text)?.let { match ->
            val nextWeek = match.groupValues[1].isNotEmpty()
            val dayOfWeek = parseDayOfWeek(match.groupValues[2])

            if (dayOfWeek != null) {
                val targetDate = calculateWeekDate(dayOfWeek, nextWeek)
                return ParsedTime(
                    instant = LocalDateTime(targetDate, LocalTime(9, 0))
                        .toInstant(TimeZone.currentSystemDefault()),
                    description = if (nextWeek) "Next $dayOfWeek" else "$dayOfWeek",
                    confidence = 0.75f
                )
            }
        }

        return null
    }

    private fun parseDayOfWeek(chinese: String): DayOfWeek? {
        return when (chinese) {
            "一" -> DayOfWeek.MONDAY
            "二" -> DayOfWeek.TUESDAY
            "三" -> DayOfWeek.WEDNESDAY
            "四" -> DayOfWeek.THURSDAY
            "五" -> DayOfWeek.FRIDAY
            "六" -> DayOfWeek.SATURDAY
            "日", "天" -> DayOfWeek.SUNDAY
            else -> null
        }
    }

    private fun calculateWeekDate(targetDayOfWeek: DayOfWeek, nextWeek: Boolean): LocalDate {
        val today = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date
        val currentDayOfWeek = today.dayOfWeek

        var daysToAdd = targetDayOfWeek.ordinal - currentDayOfWeek.ordinal
        if (daysToAdd <= 0) {
            daysToAdd += 7
        }
        if (nextWeek) {
            daysToAdd += 7
        }

        return today.plus(daysToAdd, DateTimeUnit.DAY)
    }
}