package dev.meditime
import dev.meditime.family.*
import dev.meditime.data.entities.*
import dev.meditime.data.repository.*
import dev.meditime.domain.usecases.*
import java.time.*
import org.junit.*
import org.junit.Assert.*

class V2RulesTest {
    @Test fun streakRequiresAllDosesAndConsecutiveFinishedDays() {
        fun row(day:Long)=DoseOccurrence(1,1,1,0,status=Status.Taken,label="A",cost=0,localDay=day)
        val rows=listOf(row(1),row(2),row(3),row(5),row(6),row(7))
        assertEquals(3,longestCompleteRun(rows,8))
        assertEquals(2,longestCompleteRun(rows+row(2).copy(status=Status.Missed),7))
    }
    @Test fun expiryUsesEndOfMonth() {
        assertEquals("2024-02-29",expiryDate("2024-02")!!.iso())
        assertNull(expiryDate("2024-13"))
        assertEquals("2024-02-03",printedExpiry(listOf("Expiry: 2024-02-03"))!!.iso())
        assertEquals("2024-02-29",printedExpiry(listOf("Expiry 2024-02"))!!.iso())
        assertNull(printedExpiry(listOf("Expiry 2024-02-31")))
        assertNull(printedExpiry(listOf("Expiry 2024-02 2025-09")))
        assertNull(printedExpiry(listOf("Expiry 2024-02","Expiry 2025-09")))
    }
    @Test fun conversions() {
        assertEquals(32.0,convert(0.0,"°C","°F"),0.001)
        assertEquals(70.0,convert(convert(70.0,"kg","lb"),"lb","kg"),0.001)
        assertEquals(1000.0,convert(1.0,"L","mL"),0.001)
    }
    @Test fun exactCurrency() {
        assertTrue(validMoney("5.25","INR"))
        assertFalse(validMoney("0.001","INR"))
        assertFalse(validMoney("-1","INR"))
        assertFalse(validMoney("1.1","JPY"))
        assertTrue(csvCell("=cmd").startsWith("\"'"))
    }
    @Test fun opaqueCodes() {
        val token=java.util.UUID.randomUUID().toString()
        assertEquals(token,medicineToken(PREFIX+token))
        listOf("https://invalid.test",PREFIX+"../",PREFIX+token+" ",token).forEach { assertNull(medicineToken(it)) }
    }
    @Test fun authenticatedBackup() {
        val pass="local test phrase"
        val bytes="Synthetic records".toByteArray()
        val file=encryptBackup(bytes,pass)
        assertArrayEquals(bytes,decryptBackup(file,pass))
        assertTrue(runCatching {decryptBackup(file,"incorrect pass")}.isFailure)
        val bad=file.clone()
        bad[0]=0
        assertTrue(runCatching {decryptBackup(bad,pass)}.isFailure)
        file[file.lastIndex]=(file.last().toInt() xor 1).toByte()
        assertTrue(runCatching {decryptBackup(file,pass)}.isFailure)
        assertTrue(runCatching {decryptBackup(ByteArray(10),pass)}.isFailure)
    }
}