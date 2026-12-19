package dev.meditime

import dev.meditime.data.entities.*
import dev.meditime.domain.usecases.*
import dev.meditime.alarms.wake
import dev.meditime.settings.Options
import java.time.*
import org.junit.Assert.*
import org.junit.Test

class TimingTest {
    private val utc=ZoneId.of("UTC")
    private val day=LocalDate.of(2024,2,28).toEpochDay()
    private val now=wall(day,0,utc)
    private val m=Medicine(1,"Test","A","1 unit","Other","","","",30000,1000,1500,true,day,day+2)
    private val s=MedicineSchedule(1,1,480,"Once daily",0,1,now)
    private fun events(plan: MedicineSchedule=s)=generate(m,plan,now,now,utc)
    @Test fun dailyInclusiveEnd() { assertEquals(3,events().size) }
    @Test fun leapDay() { assertEquals("2024-02-29",events()[1].scheduled.date(utc).toString()) }
    @Test fun multiple() { assertEquals(6,(events()+events(s.copy(time=600))).distinctBy { it.scheduled }.size) }
    @Test fun weekdays() { assertEquals(day+1,events(s.copy(frequency="Weekdays",weekdays=8)).single().localDay) }
    @Test fun mondayWednesdayFridayMatchesPreviewAcrossWeeks() {
        val mask=DayOfWeek.MONDAY.bit or DayOfWeek.WEDNESDAY.bit or DayOfWeek.FRIDAY.bit
        val times=listOf(1200,480)
        val from=now+10*60*MINUTE
        val rows=times.flatMap { t ->
            generate(m.copy(end=day+14),s.copy(frequency="Weekdays",weekdays=mask,time=t),from,now,utc)
        }.map {it.scheduled}.sorted()
        assertEquals(listOf(wall(day,1200,utc),wall(day+2,480,utc),wall(day+2,1200,utc)),rows.take(3))
        assertEquals(rows.take(3),weeklyPreview(mask,times,day,day+14,from,utc))
        assertTrue(rows.all { mask.includesDay(it.date(utc).dayOfWeek) })
        assertTrue(wall(day+5,480,utc) in rows)
    }
    @Test fun weekendsAndNoMatchingDates() {
        val dates=weeklyPreview(96,listOf(540),day,null,now,utc)
        assertEquals(listOf(day+3,day+4,day+10),dates.map {it.date(utc).toEpochDay()})
        assertTrue(weeklyPreview(96,listOf(540),day,day+2,now,utc).isEmpty())
        assertTrue(generate(m.copy(end=null),s.copy(frequency="Weekdays",weekdays=0),now,now,utc).isEmpty())
    }
    @Test fun springGapKeepsBothSlotsInChronologicalOrder() {
        val zone=ZoneId.of("America/New_York")
        val sunday=LocalDate.of(2025,3,9).toEpochDay()
        val preview=weeklyPreview(64,listOf(150,195,210),sunday,sunday,wall(sunday,0,zone),zone)
        assertEquals(listOf(195,210,210).map {wall(sunday,it,zone)},preview)
    }
    @Test fun everyOther() { assertEquals(listOf(day,day+2),events(s.copy(frequency="Every N days",interval=2)).map {it.localDay}) }
    @Test fun once() { assertEquals(1,events(s.copy(frequency="One time")).size) }
    @Test fun midnight() { assertEquals(now+DAY,events(s.copy(time=0))[1].scheduled) }
    @Test fun timezone() {
        val target=ZoneId.of("Asia/Kolkata")
        assertEquals(now+150*MINUTE,generate(m,s,now,now,target).first().scheduled)
    }
    @Test fun hourlyIsElapsed() {
        val plan=s.copy(frequency="Hourly",interval=6,scheduleType="Elapsed")
        val times=generate(m,plan,now,now,ZoneId.of("Asia/Kolkata"))
        assertEquals(now,times.first().scheduled)
        assertTrue(times.zipWithNext().all { (a,b) -> b.scheduled-a.scheduled==360*MINUTE })
    }
    @Test fun daylightSaving() {
        val start=LocalDate.of(2025,3,8).toEpochDay()
        val list=generate(m.copy(start=start,end=start+1),s,wall(start,0,utc),wall(start,0,utc),ZoneId.of("America/New_York"))
        assertEquals(23*60*MINUTE,list[1].scheduled-list[0].scheduled)
    }
    @Test fun snoozePreservesTime() {
        val d=events().first()
        val z=d.snooze(d.scheduled,15)
        assertEquals(d.scheduled,z.scheduled)
        assertEquals(d.scheduled+15*MINUTE,z.due)
        assertEquals(1,z.snoozes)
    }
    @Test fun missedDeadline() {
        val d=events().first()
        val ringing=d.copy(status=Status.Ringing,ringStart=d.scheduled,repeats=2)
        assertEquals(d.scheduled+60*MINUTE,ringing.wake(Options()))
    }
    @Test fun adherenceExcludesFuture() {
        val a=events()
        assertEquals(50,listOf(a[0].copy(status=Status.Taken),a[1].copy(status=Status.Skipped),a[2]).adherence(a[1].scheduled))
    }
    @Test fun fractional() { assertEquals(1250L,units("1.25")); assertNull(units("-1")); assertNull(units("0.0001")) }
    @Test fun stockFloor() { assertEquals(500L,deduction(500,1500));assertEquals(0L,deduction(0,500)) }
    @Test fun paused() { assertTrue(generate(m.copy(active=false),s,now,now,utc).isEmpty()) }
    @Test fun cursor() { assertEquals(2,generate(m,s,events().first().scheduled+1,now,utc).size) }
}
