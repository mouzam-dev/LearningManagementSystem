package com.mujassir.daura.feature.family

import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.mujassir.daura.core.data.family.FamilyInfo
import com.mujassir.daura.core.data.family.FamilyState
import com.mujassir.daura.core.data.people.Child
import com.mujassir.daura.core.data.people.FamilyRole
import com.mujassir.daura.core.data.people.Who
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.UUID
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FamilyRulesTest {
    private val today = LocalDate.of(2026, 12, 22)
    private fun practised(daysAgo: Long, seconds: Double, score: Double = 1.0) =
        Practised(today.minusDays(daysAgo).atTime(10, 0).toInstant(ZoneOffset.UTC), seconds) { score to (score >= 0.7) }

    @Test fun theWeekCountsDaysInARow() {
        val week = ChildWeek.of(listOf(practised(1, 60.0, 0.5), practised(2, 30.0), practised(2, 30.0), practised(3, 0.0), practised(5, 10.0), practised(9, 10.0)), today, ZoneOffset.UTC)
        assertEquals(3, week.streak) // up to yesterday, while today has none yet
        assertEquals(4, week.practised)
        assertEquals(0.0, week.today, 0.0)
        assertEquals(60.0, week.days[4].second, 0.0)
        assertEquals(0.5, week.score, 0.0)
        assertEquals(false, week.passed)
        assertEquals(0, ChildWeek.of(listOf(practised(2, 5.0)), today, ZoneOffset.UTC).streak)
        assertNull(ChildWeek.of(emptyList(), today, ZoneOffset.UTC).last)
    }

    @Test fun theLineUnderAccountSetup() {
        val (ali, sara, omar) = listOf("Ali", "Sara", "Omar").map { Child(name = it) }
        val alone = FamilyState(isSetUp = true)
        assertEquals("Just me", subtitle(Who(), alone))
        assertEquals("You and 1 child on this phone", subtitle(Who(all = listOf(ali)), alone))
        assertEquals("You and 3 children, 1 on their own device", subtitle(Who(all = listOf(ali, sara, omar), away = setOf(sara.id)), alone))
        assertEquals("Connected to a parent", subtitle(Who(all = listOf(ali), role = FamilyRole.OwnDevice(ali.id)), alone.copy(role = FamilyRole.OwnDevice(ali.id))))
        assertEquals("One more step", subtitle(Who(all = listOf(ali), role = FamilyRole.Parent), alone.copy(role = FamilyRole.Parent, info = FamilyInfo("owner", family = FamilyInfo.Settings()))))
    }

    @Test fun onlyAFinishedLessonOpensSomething() {
        val lesson = UUID.randomUUID().toString()
        assertEquals("daura://result?kind=hifz&lesson=$lesson&attempt=a1", FamilyAlerts.link(mapOf("kind" to "attempt", "practice" to "hifz", "lessonId" to lesson, "attemptId" to "a1")))
        assertNull(FamilyAlerts.link(mapOf("kind" to "comment", "lessonId" to lesson)))
        assertNull(FamilyAlerts.link(mapOf("kind" to "weekly")))
    }

    @Test fun theCodeCanBeScanned() {
        val link = "daura://pair?code=ABCD2345"
        val code = qr(link)
        val scale = 8
        val side = (code.width + 8) * scale
        val pixels = IntArray(side * side) { at ->
            val x = at % side / scale - 4
            val y = at / side / scale - 4
            if (x in 0 until code.width && y in 0 until code.height && code[x, y]) 0 else 0xffffff
        }
        assertEquals(link, QRCodeReader().decode(BinaryBitmap(HybridBinarizer(RGBLuminanceSource(side, side, pixels)))).text)
    }

    @Test fun wavesAreReadAndWritten() {
        val sound = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putShort(100).putShort(-300).putShort(32767).putShort(32767).array()
        val file = File.createTempFile("voice", ".wav")
        file.writeBytes(WaveInfo.header(16_000, 8) + sound)
        RandomAccessFile(file, "r").use { val info = WaveInfo.read(it)!!; assertEquals(listOf(16_000L, 1L, 44L, 8L), listOf(info.rate.toLong(), info.channels.toLong(), info.start, info.size)) }
        // A box before the sound, and a size that names more than there is.
        val header = WaveInfo.header(24_000, 999)
        file.writeBytes(header.copyOf(36) + "LIST".toByteArray() + byteArrayOf(2, 0, 0, 0, 1, 1) + header.copyOfRange(36, 44) + sound)
        RandomAccessFile(file, "r").use { val info = WaveInfo.read(it)!!; assertEquals(54L to 8L, info.start to info.size) }
        file.writeBytes("not a sound at all, but long enough to be one maybe".toByteArray())
        RandomAccessFile(file, "r").use { assertNull(WaveInfo.read(it)) }
        val mixed = ByteBuffer.wrap(mono(ByteBuffer.wrap(sound).order(ByteOrder.LITTLE_ENDIAN), 2)).order(ByteOrder.LITTLE_ENDIAN)
        assertArrayEquals(shortArrayOf(-100, 32767), shortArrayOf(mixed.short, mixed.short))
    }
}
