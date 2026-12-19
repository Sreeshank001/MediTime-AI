package dev.meditime.domain.usecases

import dev.meditime.data.entities.*
import java.time.*

const val MINUTE = 60000L
const val DAY = 1440 * MINUTE
fun Long.date(zone: ZoneId = ZoneId.systemDefault()): LocalDate = Instant.ofEpochMilli(this).atZone(zone).toLocalDate()
fun wall(day: Long, minute: Int, zone: ZoneId = ZoneId.systemDefault()) =
    LocalDate.ofEpochDay(day).atStartOfDay().plusMinutes(minute.toLong()).atZone(zone).toInstant().toEpochMilli()

val DayOfWeek.bit get() = 1 shl ordinal
fun Int.includesDay(day: DayOfWeek) = this and day.bit != 0

fun weeklyPreview(mask: Int, times: List<Int>, start: Long, end: Long?, now: Long,
                  zone: ZoneId = ZoneId.systemDefault()): List<Long> {
    val first = maxOf(start, now.date(zone).toEpochDay())
    return (first..minOf(first+21, end ?: Long.MAX_VALUE)).asSequence()
        .filter { mask.includesDay(LocalDate.ofEpochDay(it).dayOfWeek) }
        // Distinct schedule slots can coincide during a daylight saving gap.
        .flatMap { day -> times.map { wall(day,it,zone) }.sorted() }
        .filter { it > now }.take(3).toList()
}

// Materialize a week and the next more distant event, even for sparse schedules.
fun generate(m: Medicine, s: MedicineSchedule, from: Long, now: Long, zone: ZoneId = ZoneId.systemDefault(), limit: Long = now + 8 * DAY): List<DoseOccurrence> {
    val result = mutableListOf<DoseOccurrence>()

    fun add(at: Long) {
        if (at >= from) result += DoseOccurrence(medicineId = m.id, scheduleId = s.id, scheduled = at,
            label = listOf(m.name, m.strength, m.dosage).filter { it.isNotBlank() }.joinToString(" · "),
            cost = if (m.tracking) m.consumption else 0, localDay = at.date(zone).toEpochDay())
    }
    if (!m.active || !s.enabled) return result
    if (s.frequency=="Weekdays" && (s.weekdays and 127)==0) return result
    if (s.scheduleType == "Elapsed") {
        val step = s.interval * 60 * MINUTE
        var at = s.anchor + ((from - s.anchor).coerceAtLeast(0) + step - 1) / step * step
        while (m.end == null || at.date(zone).toEpochDay() <= m.end) {
            add(at)
            if (at > limit) break
            at += step
        }
    } else {
        var day = maxOf(m.start, from.date(zone).toEpochDay())
        while (m.end == null || day <= m.end) {
            if (s.frequency == "One time" && day != m.start) break
            val matches = when (s.frequency) {
                "Weekdays" -> s.weekdays.includesDay(LocalDate.ofEpochDay(day).dayOfWeek)
                "Every N days" -> (day - m.start) % s.interval == 0L
                else -> true
            }
            if (matches) {
                val at = wall(day, s.time, zone)
                add(at)
                if (at > limit) break
            }
            day++
        }
    }
    return result
}

val DoseOccurrence.due get() = next ?: scheduled
val DoseOccurrence.open get() = status in setOf(Status.Upcoming, Status.Snoozed, Status.Ringing)
fun DoseOccurrence.deadline(grace: Int) = due + grace * MINUTE
fun DoseOccurrence.snooze(now: Long, minutes: Int) = copy(status = Status.Snoozed, snoozes = snoozes + 1,
    next = now + minutes * MINUTE, ringStart = null, repeats = 0)
fun List<DoseOccurrence>.adherence(now: Long): Int {
    val eligible = filter { it.scheduled <= now }
    return 100 * eligible.count { it.status == Status.Taken } / eligible.size.coerceAtLeast(1)
}
fun deduction(stock: Long, cost: Long) = minOf(stock, cost).coerceAtLeast(0)
fun units(value: String): Long? = runCatching {
    require(value.matches(Regex("""[0-9]{1,9}(\.[0-9]{1,3})?""")))
    value.toBigDecimal().movePointRight(3).longValueExact()
}.getOrNull()
fun Long.amount() = toBigDecimal().movePointLeft(3).stripTrailingZeros().toPlainString()
