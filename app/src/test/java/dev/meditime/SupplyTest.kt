package dev.meditime

import dev.meditime.data.entities.*
import dev.meditime.domain.usecases.*
import dev.meditime.scan.*
import java.time.*
import org.junit.Assert.*
import org.junit.Test

class SupplyTest {
    private val z=ZoneId.of("UTC")
    private val day=LocalDate.parse("2026-12-14").toEpochDay()
    private val now=wall(day,420,z)
    private val med=Medicine(1,"Example","10 mg","1 tablet","Tablet","","","",3000,2000,1000,true,day,null)
    private val morning=MedicineSchedule(1,1,480,"Once daily",0,1,now)
    private fun project(m:Medicine=med,p:List<MedicineSchedule> = listOf(morning),
                        rows:List<DoseOccurrence> = emptyList(), expiry:Long=day+1) =
        supply(m,p,rows,now,expiry,z)

    @Test fun firstUncoveredDose(){
        assertEquals(day+3,project()!!.shortage)
        assertEquals(day,project(med.copy(stock=0))!!.shortage)
        assertEquals(day+1,project(p=listOf(morning,morning.copy(id=2,time=1200)))!!.shortage)
    }
    @Test fun partialAndFinite(){
        assertEquals(2000L,project(med.copy(consumption=500))!!.surplus)
        assertNull(project(med.copy(end=day+2))!!.shortage)
        assertEquals(2000L,project(p=listOf(morning.copy(frequency="One time")))!!.surplus)
    }
    @Test fun sparseSchedules(){
        assertEquals(day+21,project(p=listOf(morning.copy(frequency="Weekdays",weekdays=1)))!!.shortage)
        assertEquals(day+9,project(p=listOf(morning.copy(frequency="Every N days",interval=3)))!!.shortage)
        assertEquals(day+1,project(p=listOf(morning.copy(frequency="Hourly",interval=8,scheduleType="Elapsed")))!!.shortage)
    }
    @Test fun avoidDoubleCounting(){
        val event=generate(med,morning,now,now,z).first()
        assertEquals(1000L,project(rows=listOf(event))!!.surplus)
        assertEquals(2000L,project(rows=listOf(event.copy(status=Status.Skipped)))!!.surplus)
        assertEquals(2000L,project(rows=listOf(event.copy(status=Status.Snoozed,next=now+3*DAY)))!!.surplus)
    }
    @Test fun resolvedBeforeTimeZoneRebuild(){
        val early=generate(med,morning,now,now,z).first().copy(scheduled=now-3600000,status=Status.Taken)
        assertEquals(2000L,project(rows=listOf(early))!!.surplus)
    }
    @Test fun boundaries(){
        assertNull(project(expiry=day-1)!!.surplus)
        assertNull(project(expiry=day+366)!!.surplus)
        assertNull(project(med.copy(active=false)))
        assertNull(project(med.copy(tracking=false)))
        assertNull(project(p=listOf(morning.copy(enabled=false))))
        assertEquals(0L,project(expiry=day+12)!!.surplus)
    }
    @Test fun matching(){
        assertNull(checkBatch(med,"10mg","tablets",3000))
        assertNotNull(checkBatch(med,"20mg","tablets",3000))
        assertNotNull(checkBatch(med,"10mg","mL",3000))
        assertNotNull(checkBatch(med,"10mg","tablets",4000))
    }
}