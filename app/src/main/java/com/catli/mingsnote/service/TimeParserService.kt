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
        val textLower = text.lowercase()

        val containsToday = text.contains("今天") || textLower.contains("today")
        val containsTomorrow = text.contains("明天") || textLower.contains("tomorrow")
        val containsDayAfterTomorrow = text.contains("后天") || text.contains("後天") ||
            textLower.contains("day after tomorrow")

        // 明天 / tomorrow
        if (containsTomorrow) {
            val tomorrow = today.plus(1, DateTimeUnit.DAY)
            results.add(
                ParsedTime(
                    instant = parseTimeWithDate(text, tomorrow),
                    description = "Tomorrow",
                    confidence = 0.9f
                )
            )
        }

        // 今天 / today
        if (containsToday) {
            results.add(
                ParsedTime(
                    instant = parseTimeWithDate(text, today),
                    description = "Today",
                    confidence = 0.95f
                )
            )
        }

        // 后天 / 後天 / day after tomorrow
        if (containsDayAfterTomorrow) {
            val dayAfterTomorrow = today.plus(2, DateTimeUnit.DAY)
            results.add(
                ParsedTime(
                    instant = parseTimeWithDate(text, dayAfterTomorrow),
                    description = "Day after tomorrow",
                    confidence = 0.85f
                )
            )
        }

        // 解析具体时间（中英混合）
        // 1) 英文格式，包含 am/pm
        val engTimePattern = Regex(
            pattern = "(?i)\\b(\\d{1,2})(?::\\s*(\\d{1,2}))?\\s*([ap]\\s*\\.?\\s*m\\.?)\\b"
        )
        engTimePattern.findAll(text).forEach { match ->
            val rawHour = match.groupValues[1].toIntOrNull() ?: return@forEach
            val minute = match.groupValues[2].toIntOrNull() ?: 0
            val meridiem = match.groupValues[3].lowercase()
            var hour = rawHour
            if (meridiem.startsWith("p") && hour in 1..11) hour += 12
            if (meridiem.startsWith("a") && hour == 12) hour = 0

            if (hour in 0..23 && minute in 0..59) {
                val targetDate = when {
                    containsTomorrow -> today.plus(1, DateTimeUnit.DAY)
                    containsDayAfterTomorrow -> today.plus(2, DateTimeUnit.DAY)
                    else -> today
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

        // 2) 中文/24小时格式：冒号必须有两位分钟；“点/點/时/時”可选分钟（可带“分”）
        val zhColonPattern = Regex("(?<!\\d)(\\d{1,2})[:：](\\d{2})(?!\\d)")
        zhColonPattern.findAll(text).forEach { match ->
            val hour = match.groupValues[1].toIntOrNull() ?: return@forEach
            val minute = match.groupValues[2].toIntOrNull() ?: 0
            if (hour in 0..23 && minute in 0..59) {
                val targetDate = when {
                    containsTomorrow -> today.plus(1, DateTimeUnit.DAY)
                    containsDayAfterTomorrow -> today.plus(2, DateTimeUnit.DAY)
                    else -> today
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

        // 支持中文数字和阿拉伯数字的时间表达（包括"半"=30分钟）
        val zhWordTimePattern = Regex("(\\d{1,2}|[零〇一二两兩三四五六七八九十壹贰貳叁叄肆伍陆陸柒捌玖拾]+)\\s*(?:[点點时時钟鐘])(?:\\s*(\\d{1,2}|[零〇一二两兩三四五六七八九十壹贰貳叁叄肆伍陆陸柒捌玖拾]+|半)\\s*分?)?")
        zhWordTimePattern.findAll(text).forEach { match ->
            val hourStr = match.groupValues[1]
            val minuteStr = match.groupValues.getOrNull(2) ?: "0"

            val rawHour = parseChineseNumber(hourStr) ?: return@forEach
            val minute = parseChineseNumber(minuteStr) ?: 0

            // 根据时间段调整小时数
            val adjustedHour = adjustHourByTimePeriod(text, rawHour)

            if (adjustedHour in 0..23 && minute in 0..59) {
                val targetDate = when {
                    containsTomorrow -> today.plus(1, DateTimeUnit.DAY)
                    containsDayAfterTomorrow -> today.plus(2, DateTimeUnit.DAY)
                    else -> today
                }
                val instant = LocalDateTime(targetDate, LocalTime(adjustedHour, minute))
                    .toInstant(TimeZone.currentSystemDefault())
                results.add(
                    ParsedTime(
                        instant = instant,
                        description = "$adjustedHour:${minute.toString().padStart(2, '0')}",
                        confidence = 0.8f
                    )
                )
            }
        }

        // 解析相对时间
        parseRelativeTime(text)?.let { results.add(it) }

        // 去重：合并相同时间点的检测结果，保留置信度最高的
        return results
            .groupBy { it.instant }
            .map { (_, group) ->
                group.maxByOrNull { it.confidence } ?: group.first()
            }
            .sortedByDescending { it.confidence }
    }

    private fun parseChineseNumber(chinese: String): Int? {
        return when (chinese) {
            // 简体和繁体零
            "零", "〇" -> 0
            // 简体和繁体一到九
            "一", "壹", "1" -> 1
            "二", "两", "兩", "贰", "貳", "2" -> 2
            "三", "叁", "叄", "3" -> 3
            "四", "肆", "4" -> 4
            "五", "伍", "5" -> 5
            "六", "陆", "陸", "6" -> 6
            "七", "柒", "7" -> 7
            "八", "捌", "8" -> 8
            "九", "玖", "9" -> 9
            // 十
            "十", "拾" -> 10
            "十一", "拾壹" -> 11
            "十二", "拾貳" -> 12
            "十三", "拾叄" -> 13
            "十四", "拾肆" -> 14
            "十五", "拾伍" -> 15
            "十六", "拾陸" -> 16
            "十七", "拾柒" -> 17
            "十八", "拾捌" -> 18
            "十九", "拾玖" -> 19
            // 二十
            "二十", "貳拾" -> 20
            "二十一", "貳拾壹" -> 21
            "二十二", "貳拾貳" -> 22
            "二十三", "貳拾叄" -> 23
            "二十四", "貳拾肆" -> 24
            "二十五", "貳拾伍" -> 25
            "二十六", "貳拾陸" -> 26
            "二十七", "貳拾柒" -> 27
            "二十八", "貳拾捌" -> 28
            "二十九", "貳拾玖" -> 29
            // 三十
            "三十", "叄拾" -> 30
            "三十一", "叄拾壹" -> 31
            "三十二", "叄拾貳" -> 32
            "三十三", "叄拾叄" -> 33
            "三十四", "叄拾肆" -> 34
            "三十五", "叄拾伍" -> 35
            "三十六", "叄拾陸" -> 36
            "三十七", "叄拾柒" -> 37
            "三十八", "叄拾捌" -> 38
            "三十九", "叄拾玖" -> 39
            // 四十
            "四十", "肆拾" -> 40
            "四十一", "肆拾壹" -> 41
            "四十二", "肆拾貳" -> 42
            "四十三", "肆拾叄" -> 43
            "四十四", "肆拾肆" -> 44
            "四十五", "肆拾伍" -> 45
            "四十六", "肆拾陸" -> 46
            "四十七", "肆拾柒" -> 47
            "四十八", "肆拾捌" -> 48
            "四十九", "肆拾玖" -> 49
            // 五十
            "五十", "伍拾" -> 50
            "五十一", "伍拾壹" -> 51
            "五十二", "伍拾貳" -> 52
            "五十三", "伍拾叄" -> 53
            "五十四", "伍拾肆" -> 54
            "五十五", "伍拾伍" -> 55
            "五十六", "伍拾陸" -> 56
            "五十七", "伍拾柒" -> 57
            "五十八", "伍拾捌" -> 58
            "五十九", "伍拾玖" -> 59
            // 半点表示30分钟
            "半" -> 30
            else -> chinese.toIntOrNull()
        }
    }

    private fun adjustHourByTimePeriod(text: String, hour: Int): Int {
        return when {
            // 下午时间段：1-11点加12变成13-23点，12点保持不变
            (text.contains("下午") || text.contains("午后")) && hour in 1..11 -> hour + 12

            // 晚上时间段：1-11点加12变成13-23点，12点变成0点
            text.contains("晚上") && hour in 1..11 -> hour + 12
            text.contains("晚上") && hour == 12 -> 0

            // 傍晚时间段：1-11点加12变成13-23点
            text.contains("傍晚") && hour in 1..11 -> hour + 12

            // 深夜时间段：1-11点加12变成13-23点，12点变成0点
            text.contains("深夜") && hour in 1..11 -> hour + 12
            text.contains("深夜") && hour == 12 -> 0

            // 凌晨时间段：12点变成0点，其他保持不变
            text.contains("凌晨") && hour == 12 -> 0

            // 上午、早上、早晨时间段：12点变成0点，其他保持不变
            (text.contains("上午") || text.contains("早上") || text.contains("早晨")) && hour == 12 -> 0

            // 其他情况保持不变
            else -> hour
        }
    }

    private fun parseTimeWithDate(text: String, date: LocalDate): Instant {
        val textLower = text.lowercase()
        // 默认时间设置（中英）
        val defaultTime = when {
            // 中文
            text.contains("凌晨") -> LocalTime(6, 0)
            text.contains("早上") || text.contains("早晨") -> LocalTime(8, 0)
            text.contains("上午") -> LocalTime(10, 0)
            text.contains("中午") -> LocalTime(12, 0)
            text.contains("下午") -> LocalTime(15, 0)
            text.contains("傍晚") -> LocalTime(18, 0)
            text.contains("晚上") -> LocalTime(20, 0)
            text.contains("深夜") -> LocalTime(23, 0)
            // English
            textLower.contains("midnight") -> LocalTime(0, 0)
            textLower.contains("noon") -> LocalTime(12, 0)
            textLower.contains("morning") -> LocalTime(9, 0)
            textLower.contains("afternoon") -> LocalTime(15, 0)
            textLower.contains("evening") -> LocalTime(19, 0)
            textLower.contains("tonight") || textLower.contains("night") -> LocalTime(20, 0)
            else -> LocalTime(9, 0)
        }

        // 尝试解析具体时间（英文优先，支持 am/pm）
        val engTimePattern = Regex(
            pattern = "(?i)\\b(\\d{1,2})(?::\\s*(\\d{1,2}))?\\s*([ap]\\s*\\.?\\s*m\\.?)\\b"
        )
        val eng = engTimePattern.find(text)
        val time = if (eng != null) {
            val rawHour = eng.groupValues[1].toIntOrNull() ?: defaultTime.hour
            val minute = eng.groupValues[2].toIntOrNull() ?: 0
            val meridiem = eng.groupValues[3].lowercase()
            var hour = rawHour
            if (meridiem.startsWith("p") && hour in 1..11) hour += 12
            if (meridiem.startsWith("a") && hour == 12) hour = 0
            LocalTime(hour.coerceIn(0, 23), minute.coerceIn(0, 59))
        } else {
            // 中文/24小时制：先匹配冒号严格格式，否则匹配“点/時”格式
            val zhColonPattern = Regex("(?<!\\d)(\\d{1,2})[:：](\\d{2})(?!\\d)")
            val colon = zhColonPattern.find(text)
            if (colon != null) {
                val rawHour = colon.groupValues[1].toIntOrNull() ?: defaultTime.hour
                val minute = colon.groupValues[2].toIntOrNull() ?: 0
                val adjustedHour = adjustHourByTimePeriod(text, rawHour)
                LocalTime(adjustedHour.coerceIn(0, 23), minute.coerceIn(0, 59))
            } else {
                // 支持中文数字和阿拉伯数字的时间表达（包括"半"=30分钟）
                val zhWordTimePattern = Regex("(\\d{1,2}|[零〇一二两兩三四五六七八九十壹贰貳叁叄肆伍陆陸柒捌玖拾]+)\\s*(?:[点點时時钟鐘])(?:\\s*(\\d{1,2}|[零〇一二两兩三四五六七八九十壹贰貳叁叄肆伍陆陸柒捌玖拾]+|半)\\s*分?)?")
                val w = zhWordTimePattern.find(text)
                if (w != null) {
                    val hourStr = w.groupValues[1]
                    val minuteStr = w.groupValues.getOrNull(3) ?: "0"
                    val rawHour = parseChineseNumber(hourStr) ?: defaultTime.hour
                    val minute = parseChineseNumber(minuteStr) ?: 0

                    // 根据时间段调整小时数
                    val adjustedHour = adjustHourByTimePeriod(text, rawHour)
                    LocalTime(adjustedHour.coerceIn(0, 23), minute.coerceIn(0, 59))
                } else {
                    defaultTime
                }
            }
        }

        return LocalDateTime(date, time).toInstant(TimeZone.currentSystemDefault())
    }

    private fun parseRelativeTime(text: String): ParsedTime? {
        val now = Clock.System.now()

        // 中文（简/繁）：X小时后 / X小時後
        Regex("(\\d+)\\s*小时后").find(text)?.let { match ->
            val hours = match.groupValues[1].toIntOrNull() ?: return null
            return ParsedTime(
                instant = now.plus(hours, DateTimeUnit.HOUR),
                description = "$hours hours later",
                confidence = 0.85f
            )
        }
        Regex("(\\d+)\\s*小時後").find(text)?.let { match ->
            val hours = match.groupValues[1].toIntOrNull() ?: return null
            return ParsedTime(
                instant = now.plus(hours, DateTimeUnit.HOUR),
                description = "$hours hours later",
                confidence = 0.85f
            )
        }

        // 中文（简/繁）：X分钟后 / X分鐘後
        Regex("(\\d+)\\s*分钟后").find(text)?.let { match ->
            val minutes = match.groupValues[1].toIntOrNull() ?: return null
            return ParsedTime(
                instant = now.plus(minutes, DateTimeUnit.MINUTE),
                description = "$minutes minutes later",
                confidence = 0.85f
            )
        }
        Regex("(\\d+)\\s*分鐘後").find(text)?.let { match ->
            val minutes = match.groupValues[1].toIntOrNull() ?: return null
            return ParsedTime(
                instant = now.plus(minutes, DateTimeUnit.MINUTE),
                description = "$minutes minutes later",
                confidence = 0.85f
            )
        }

        // English: in X hours/minutes or X hours/minutes later
        Regex("(?i)in\\s*(\\d+)\\s*hours?").find(text)?.let { match ->
            val hours = match.groupValues[1].toIntOrNull() ?: return null
            return ParsedTime(
                instant = now.plus(hours, DateTimeUnit.HOUR),
                description = "$hours hours later",
                confidence = 0.85f
            )
        }
        Regex("(?i)(\\d+)\\s*hours?\\s*later").find(text)?.let { match ->
            val hours = match.groupValues[1].toIntOrNull() ?: return null
            return ParsedTime(
                instant = now.plus(hours, DateTimeUnit.HOUR),
                description = "$hours hours later",
                confidence = 0.85f
            )
        }
        Regex("(?i)in\\s*(\\d+)\\s*minutes?").find(text)?.let { match ->
            val minutes = match.groupValues[1].toIntOrNull() ?: return null
            return ParsedTime(
                instant = now.plus(minutes, DateTimeUnit.MINUTE),
                description = "$minutes minutes later",
                confidence = 0.85f
            )
        }
        Regex("(?i)(\\d+)\\s*minutes?\\s*later").find(text)?.let { match ->
            val minutes = match.groupValues[1].toIntOrNull() ?: return null
            return ParsedTime(
                instant = now.plus(minutes, DateTimeUnit.MINUTE),
                description = "$minutes minutes later",
                confidence = 0.85f
            )
        }

        // 中文：周/週/星期/礼拜/禮拜 + [一二三四五六日天]，可选“下/下个/下個”
        val weekZhPattern = Regex("(下*|下个|下個)?(周|週|星期|礼拜|禮拜)([一二三四五六日天])")
        weekZhPattern.find(text)?.let { match ->
            val nextWeek = match.groupValues[1].isNotEmpty()
            val dayOfWeek = parseDayOfWeek(match.groupValues[3])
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

        // English: (next )?Monday..Sunday
        val weekEnPattern = Regex("(?i)(next\\s+)?(mon(?:day)?|tue(?:sday)?|wed(?:nesday)?|thu(?:rsday)?|fri(?:day)?|sat(?:urday)?|sun(?:day)?)")
        weekEnPattern.find(text)?.let { match ->
            val next = match.groupValues[1].isNotEmpty()
            val dayToken = match.groupValues[2].lowercase()
            val dayOfWeek = parseEnglishDayOfWeek(dayToken)
            if (dayOfWeek != null) {
                val targetDate = calculateWeekDate(dayOfWeek, next)
                return ParsedTime(
                    instant = LocalDateTime(targetDate, LocalTime(9, 0))
                        .toInstant(TimeZone.currentSystemDefault()),
                    description = if (next) "Next $dayOfWeek" else "$dayOfWeek",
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

    private fun parseEnglishDayOfWeek(token: String): DayOfWeek? {
        return when (token.take(3)) {
            "mon" -> DayOfWeek.MONDAY
            "tue" -> DayOfWeek.TUESDAY
            "wed" -> DayOfWeek.WEDNESDAY
            "thu" -> DayOfWeek.THURSDAY
            "fri" -> DayOfWeek.FRIDAY
            "sat" -> DayOfWeek.SATURDAY
            "sun" -> DayOfWeek.SUNDAY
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