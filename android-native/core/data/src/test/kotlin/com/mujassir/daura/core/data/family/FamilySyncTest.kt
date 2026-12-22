package com.mujassir.daura.core.data.family

import com.mujassir.daura.core.data.db.Docs
import com.mujassir.daura.core.data.json.key
import com.mujassir.daura.core.data.lessons.*
import com.mujassir.daura.core.data.people.FamilyRole
import com.mujassir.daura.core.data.people.Profile
import com.mujassir.daura.core.data.people.Stage
import com.mujassir.daura.core.data.settings.Settings
import java.time.Instant
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import mockwebserver3.MockResponse
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = android.app.Application::class)
class FamilySyncTest {
    private val service = FakeService()
    private val phones = mutableListOf<Phone>()
    private fun phone(vault: MemoryVault = MemoryVault()) = Phone(service, vault).also { phones += it }
    @After fun stop() { phones.forEach { it.stop() }; service.server.close() }

    private fun items(vararg results: QaidaItemResult) = results.mapIndexed { index, it -> QaidaItemOutcome("m$index", it, 1, "%03d.wav".format(index)) }
    private fun deletes() = service.requests.flatMap { it.changes }.filter { it.deleted == true }

    @Test fun whatOneParentPlansReachesTheOtherAndTheChild() = runBlocking {
        val mother = phone().parent("p_mother")
        val child = mother.child("Sara Khan")
        val lesson = mother.lesson(child)
        mother.quran.setStart(QuranPractice.Hifz, 114, 2, child.id)
        assertTrue(mother.family.sync())
        assertTrue(service.requests.first().full && service.requests.first().changes.isEmpty()) // fetches before it sends
        assertEquals(emptyList<String>(), mother.unsent())

        val device = phone().start()
        device.family.connect("ABCD2345")
        assertTrue(device.family.sync())
        assertEquals(FamilyRole.OwnDevice(child.id), device.people.now.role)
        assertEquals(listOf("Sara Khan"), device.people.now.children.map { it.name })
        assertEquals("Sara Khan", device.qaida.now.lesson(lesson.id)!!.child)
        assertEquals(2, device.quran.now.track(QuranPractice.Hifz, child.id).ayah)

        // The child practises, then the missed ones.
        device.qaida.add(QaidaAttempt(date = Instant.parse("2026-12-22T09:00:00Z"), seconds = 60.0, items = items(QaidaItemResult.Right, QaidaItemResult.Missed)), lesson.id)
        device.qaida.add(QaidaAttempt(date = Instant.parse("2026-12-22T09:05:00Z"), kind = PracticeKind.Missed, seconds = 9.0, items = listOf(QaidaItemOutcome("m1", QaidaItemResult.Right, 1))), lesson.id)
        assertTrue(device.family.sync())
        val father = phone().parent("p_father")
        assertTrue(father.family.sync())
        val there = father.qaida.now.lesson(lesson.id)!!
        assertEquals(2, there.attempts.size)
        assertTrue(there.passed)
        val (full, missed) = service.records.values.filter { it.type == "attempt" }.map { it.data }
        assertEquals("0.5", full["score"].toString())
        assertEquals("false", full["passed"].toString())
        assertEquals("[\"m1\"]", full["missed"].toString())
        // The whole lesson after the round, and the round's own count.
        assertEquals(1.0, missed["score"]!!.jsonPrimitive.double, 0.0)
        assertEquals("true", missed["passed"].toString())
        assertEquals("1", missed["total"].toString())
        // Nothing is left to send, and nothing goes twice.
        val before = service.requests.size
        assertTrue(father.family.sync())
        assertTrue(service.requests.drop(before).all { it.changes.isEmpty() })
    }

    @Test fun everythingGoesInBatchesOfFiftyAndArrivesInPages() = runBlocking {
        val small = FakeService(page = 40)
        val mother = Phone(small).also { phones += it }.parent("p_mother")
        val child = mother.child("Ali")
        mother.qaida.save(List(301) { QaidaLessonPlan(child = "Ali", childID = child.id, from = "a$it", to = "b") })
        assertTrue(mother.family.sync())
        assertTrue(small.requests.all { it.changes.size <= 50 })
        assertEquals("child", small.requests.first { it.changes.isNotEmpty() }.changes.first().type)
        val father = Phone(small).also { phones += it }.parent("p_father")
        assertTrue(father.family.sync())
        assertEquals(301, father.qaida.now.lessons.size)
        assertEquals(0, father.sync.status.value.waiting)
        small.server.close()
    }

    @Test fun aFirstFetchThatIsCutShortGoesOnFromItsPage() = runBlocking {
        val small = FakeService(page = 40)
        val mother = Phone(small).also { phones += it }.parent("p_mother")
        val child = mother.child("Ali")
        mother.qaida.save(List(120) { QaidaLessonPlan(child = "Ali", childID = child.id, from = "a$it", to = "b") })
        mother.family.sync()
        val father = Phone(small).also { phones += it }.parent("p_father")
        val before = small.requests.size
        var count = 0
        small.before = { if (it.key == "p_father" && ++count == 3) small.failures["/v1/family"] = mutableListOf() }
        // The third page does not arrive.
        small.failures["/v1/sync"] = mutableListOf()
        val pages = mutableListOf<Long>()
        small.before = { request -> pages += request.cursor; if (pages.size == 2) small.failures["/v1/sync"]!! += small.error(503, "server_error") }
        assertFalse(father.family.sync())
        assertEquals("Said by the service: server_error", father.sync.status.value.problem)
        val here = father.qaida.now.lessons.size
        assertTrue(here in 1..119)
        assertTrue(father.family.sync())
        assertEquals(120, father.qaida.now.lessons.size)
        assertEquals(120, father.qaida.now.lessons.map { it.id }.toSet().size)
        assertTrue("it went on from the saved place", pages[2] > pages[1])
        assertTrue(small.requests.drop(before).all { it.changes.isEmpty() })
        small.server.close()
    }

    @Test fun lostDataIsFetchedAgainAndNeverDeleted() = runBlocking {
        val mother = phone().parent("p_mother")
        val children = listOf("Ali", "Sara", "Omar").map { mother.child(it) }
        val lessons = List(20) { mother.lesson(children[it % 3], "a$it") }
        mother.family.sync()
        mother.writer.flush()
        // The rows go without anybody having deleted them.
        val vault = mother.vault
        for (child in children) mother.db.docs().delete(Docs.CHILD, child.id.key)
        for (lesson in lessons) mother.db.docs().delete(Docs.LESSON, lesson.id.key)
        // The app starts again on what is left.
        vault.key = "p_mother"
        val settings = Phone(service, vault, mother.db)
        settings.settings[com.mujassir.daura.core.data.settings.setting("family.role", "")] = "parent"
        phones += settings
        settings.start()
        assertEquals(0, settings.people.now.all.size)
        assertTrue(settings.family.sync() || settings.family.sync())
        assertEquals(emptyList<FamilyChange>(), deletes())
        assertEquals(3, settings.people.now.all.size)
        assertEquals(20, settings.qaida.now.lessons.size)
    }

    @Test fun whatAParentDeletesIsDeletedAlsoWhenItIsEverything() = runBlocking {
        val mother = phone().parent("p_mother")
        val children = listOf("Ali", "Sara").map { mother.child(it) }
        val lesson = mother.lesson(children[0])
        mother.qaida.remember(4, children[0].id)
        mother.family.sync()
        children.forEach(mother.people::remove)
        assertTrue(mother.family.sync())
        // Only the children are sent: what went with them is not.
        assertEquals(setOf("child"), deletes().map { it.type }.toSet())
        assertEquals(2, deletes().size)
        assertNotNull("the lesson stays under Myself", mother.qaida.now.lesson(lesson.id))
        assertTrue(mother.family.sync())
        assertEquals(0, mother.people.now.all.size)
    }

    @Test fun aChildsProfileOpenDeletesNothingForTheOthers() = runBlocking {
        val mother = phone().parent("p_mother")
        val children = listOf("Ali", "Sara", "Omar").map { mother.child(it) }
        children.forEach { mother.lesson(it) }
        mother.people.share()
        mother.family.sync()
        mother.people.open(children[1])
        assertEquals(Profile.OfChild(children[1].id), mother.people.now.profile)
        assertEquals(1, mother.people.now.children.size)
        mother.qaida.add(QaidaAttempt(seconds = 5.0, items = items(QaidaItemResult.Right)), mother.qaida.now.lessons[1].id)
        assertTrue(mother.family.sync())
        assertEquals(emptyList<FamilyChange>(), deletes())
        assertEquals(3, service.records.values.count { it.type == "child" && !it.deleted })
        assertEquals(1, service.records.values.count { it.type == "attempt" })
    }

    @Test fun aChildsOwnDeviceSendsNoPlansAndNoDeletes() = runBlocking {
        val mother = phone().parent("p_mother")
        val child = mother.child("Ali")
        val lesson = mother.lesson(child)
        mother.qaida.assign(emptyList(), 12, setOf(6, 1), child.id)
        mother.family.sync()
        val device = phone().start()
        // A child planned on this phone before it was connected stays here.
        val earlier = device.child("Earlier")
        device.lesson(earlier)
        device.family.connect("ABCD2345")
        device.family.sync()
        device.qaida.delete(lesson.id) // refused by the store
        device.db.docs().delete(Docs.LESSON, lesson.id.key) // and even if it went
        device.edited(Docs.LESSON, lesson.id, Instant.now())
        device.qaida.remember(9, child.id)
        val quick = device.qaida.quick(QaidaLessonPlan(child = "Ali", childID = child.id, from = "a", to = "a", quick = "Page 1", chosen = listOf("a")))
        val before = service.requests.size
        assertTrue(device.family.sync())
        var sent = service.requests.drop(before).flatMap { it.changes }
        assertEquals("a practice nobody finished is not shared", listOf("track"), sent.map { it.type })
        assertEquals("{\"page\":9}", sent.single().data!!["track"].toString())
        device.qaida.add(QaidaAttempt(seconds = 5.0, items = items(QaidaItemResult.Right)), quick.id)
        assertTrue(device.family.sync())
        sent = service.requests.drop(before).flatMap { it.changes }
        assertEquals(listOf("track", "lesson", "attempt"), sent.map { it.type })
        assertTrue(sent.none { it.deleted == true })
        assertFalse(service.records.containsKey("child:${earlier.id.key}"))
        // The parent's plan is still whole.
        val track = service.records.getValue("track:${child.id.key}:qaida").data["track"]!!.jsonObject
        assertEquals("12", track["amount"].toString())
        assertEquals("[1,6]", track["daysOff"].toString())
        assertEquals("9", track["page"].toString())
    }

    @Test fun theLaterOfTwoOfflineEditsStaysOnBothPhones() = runBlocking {
        val mother = phone().parent("p_mother")
        val father = phone().parent("p_father")
        val child = mother.child("Ali")
        val lesson = mother.lesson(child)
        // Mother at 10:00 and again at 12:00, father at 11:00.
        val hour = Instant.now().minusSeconds(4 * 3600)
        mother.edited(Docs.LESSON, lesson.id, hour.minusSeconds(3600))
        mother.family.sync(); father.family.sync()
        mother.qaida.save(mother.qaida.now.lesson(lesson.id)!!.copy(repeats = 2))
        mother.qaida.save(mother.qaida.now.lesson(lesson.id)!!.copy(repeats = 3))
        mother.edited(Docs.LESSON, lesson.id, hour.plusSeconds(2 * 3600))
        father.qaida.save(father.qaida.now.lesson(lesson.id)!!.copy(repeats = 5))
        father.edited(Docs.LESSON, lesson.id, hour.plusSeconds(3600))
        // The earlier one is sent last: it is stale.
        mother.family.sync(); father.family.sync(); mother.family.sync()
        assertEquals(3, mother.qaida.now.lesson(lesson.id)!!.repeats)
        assertEquals(3, father.qaida.now.lesson(lesson.id)!!.repeats)
        assertEquals(emptyList<String>(), father.unsent())
    }

    @Test fun anArrivingRecordDoesNotReplaceALaterUnsentEdit() = runBlocking {
        val mother = phone().parent("p_mother")
        val child = mother.child("Ali")
        val lesson = mother.lesson(child)
        mother.edited(Docs.LESSON, lesson.id, Instant.now().minusSeconds(7200))
        mother.family.sync()
        // Another phone that has the lesson from before, changed while it was signed out.
        val father = phone().start()
        father.people.merge(listOf(child), emptySet())
        father.qaida.save(lesson.copy(repeats = 4))
        val kept = service.records.size
        father.family.signInWithGoogle("token")
        father.family.sync()
        assertEquals(4, father.qaida.now.lesson(lesson.id)!!.repeats)
        assertEquals(kept, service.records.size)
        mother.family.sync()
        assertEquals(4, mother.qaida.now.lesson(lesson.id)!!.repeats)
    }

    @Test fun whatWasRemovedWhileSignedOutIsNotDeletedForTheFamily() = runBlocking {
        val mother = phone().parent("p_mother")
        val child = mother.child("Ali")
        mother.lesson(child)
        mother.family.sync()
        mother.family.signOut()
        assertNull(mother.vault.key)
        assertEquals("nothing on the phone goes", 1, mother.qaida.now.lessons.size)
        mother.people.remove(child)
        mother.family.signInWithGoogle("token")
        assertTrue(mother.family.sync())
        assertEquals(emptyList<FamilyChange>(), deletes())
        assertEquals(listOf("Ali"), mother.people.now.all.map { it.name })
        assertEquals("no duplicates", 1, mother.qaida.now.lessons.size)
    }

    @Test fun aRefusedRecordWaitsUntilItChanges() = runBlocking {
        val mother = phone().parent("p_mother")
        val child = mother.child("Ali")
        val lesson = mother.lesson(child)
        service.refuse["lesson:${lesson.id.key}"] = "invalid"
        assertTrue(mother.family.sync())
        val sent = { service.requests.flatMap { it.changes }.count { it.id == lesson.id.key } }
        assertEquals(1, sent())
        mother.family.sync()
        assertEquals("not sent again as it is", 1, sent())
        assertNotNull(mother.qaida.now.lesson(lesson.id))
        service.refuse.clear()
        mother.qaida.save(lesson.copy(repeats = 2))
        mother.family.sync()
        assertEquals(2, sent())
        assertTrue("lesson:${lesson.id.key}" in service.records)
    }

    @Test fun aLessonDeletedWhileAChildPractisedItStaysDeleted() = runBlocking {
        val mother = phone().parent("p_mother")
        val child = mother.child("Ali")
        val lesson = mother.lesson(child)
        mother.family.sync()
        val device = phone().start()
        device.family.connect("ABCD2345"); device.family.sync()
        device.qaida.add(QaidaAttempt(seconds = 5.0, items = items(QaidaItemResult.Right)), lesson.id)
        mother.qaida.delete(lesson.id)
        mother.family.sync(); device.family.sync(); mother.family.sync()
        assertNull(device.qaida.now.lesson(lesson.id))
        assertNull(mother.qaida.now.lesson(lesson.id))
        assertEquals(emptyList<String>(), device.unsent().filter { it.startsWith("lesson") })
    }

    @Test fun commentsAreAParentsOnly() = runBlocking {
        val mother = phone().parent("p_mother")
        val child = mother.child("Ali")
        val lesson = mother.lesson(child)
        val attempt = QaidaAttempt(seconds = 5.0, items = items(QaidaItemResult.Right))
        mother.qaida.add(attempt, lesson.id)
        assertTrue(mother.comments.save(attempt.id, child.id, "  Lovely 🌙  "))
        mother.family.sync()
        val device = phone().start()
        device.family.connect("ABCD2345"); device.family.sync()
        assertEquals(listOf("Lovely 🌙"), device.comments.all.value.map { it.body })
        assertFalse(device.comments.save(attempt.id, child.id, "no"))
        mother.people.share(); mother.people.open(child)
        assertFalse("not in a child's profile", mother.comments.save(attempt.id, child.id, "no"))
        mother.people.openMyself()
        mother.comments.delete(mother.comments.all.value.single().id)
        mother.family.sync(); device.family.sync()
        assertEquals(0, device.comments.all.value.size)
        assertEquals(1000, FamilyComments.clean("a".repeat(999) + "bc").length)
        assertEquals(999, FamilyComments.clean("a".repeat(999) + "🌙").length)
    }

    @Test fun aDisconnectedPhoneKeepsWhatWasPractised() = runBlocking {
        val mother = phone().parent("p_mother")
        val child = mother.child("Ali")
        val lesson = mother.lesson(child)
        mother.family.sync()
        val device = phone().start()
        val other = device.child("Omar")
        device.family.connect("ABCD2345"); device.family.sync()
        assertEquals(1, device.people.now.children.size)
        service.failures["/v1/sync"] = mutableListOf(service.error(401, "device_disconnected"))
        assertFalse(device.family.sync())
        assertEquals("A parent disconnected this phone. What was practised here stays on it.", device.messages.message.value!!.text)
        assertEquals(FamilyRole.None, device.people.now.role)
        assertEquals(setOf("Ali", other.name), device.people.now.children.map { it.name }.toSet())
        assertNotNull(device.qaida.now.lesson(lesson.id))
        assertTrue(device.people.now.canPlan)
    }

    @Test fun consentMissingIsSaidAndNothingIsSent() = runBlocking {
        service.consent = false
        val mother = phone().start()
        val child = mother.child("Ali")
        mother.lesson(child)
        mother.family.signInWithGoogle("token")
        assertTrue(mother.session.now.needsConsent)
        assertTrue(mother.settings[Settings.familyConsentMissing])
        assertFalse(mother.family.sync())
        assertEquals(0, service.requests.size)
        mother.family.agree()
        assertFalse(mother.settings[Settings.familyConsentMissing])
        assertTrue(mother.family.sync())
        assertEquals(1, service.records.values.count { it.type == "lesson" })
        // The family's data was deleted elsewhere, and agreed to again: what is here goes once more.
        service.erase()
        mother.family.refresh()
        mother.family.agree()
        assertTrue(mother.family.sync())
        assertEquals(1, service.records.values.count { it.type == "lesson" })
        mother.family.signOut()
        assertFalse(mother.settings[Settings.familyConsentMissing])
    }

    @Test fun theBookIsNotTurnedBackByTheParentsCopy() = runBlocking {
        val mother = phone().parent("p_mother")
        val child = mother.child("Ali")
        mother.qaida.remember(3, child.id)
        mother.family.sync()
        service.devices[child.id.key] = "Ali's phone"
        mother.family.refresh()
        mother.qaida.assign(emptyList(), 8, setOf(6), child.id)
        mother.family.sync()
        val track = service.records.getValue("track:${child.id.key}:qaida").data["track"]!!.jsonObject
        assertEquals("8", track["amount"].toString())
        assertFalse("page" in track)
        assertEquals(3, mother.qaida.now.track(child.id).page)
    }

    @Test fun anOfflinePhoneKeepsItsChangesAndSaysSo() = runBlocking {
        val mother = phone().parent("p_mother")
        mother.family.sync()
        val child = mother.child("Ali")
        // Several: a connection that was open is tried once more on a new one.
        service.failures["/v1/sync"] = MutableList(4) { MockResponse.Builder().onResponseStart(mockwebserver3.SocketEffect.CloseSocket()).build() }
        assertFalse(mother.family.sync())
        assertEquals("No connection. Check the internet and try again.", mother.sync.status.value.problem)
        assertEquals(1, mother.sync.status.value.waiting)
        service.failures.clear()
        assertTrue(mother.family.sync())
        assertTrue("child:${child.id.key}" in service.records)
        assertNull(mother.sync.status.value.problem)
    }

    @Test fun voicesGoOnlyWhenTurnedOnAndClipsOnlyOnAFreeNetwork() = runBlocking {
        val mother = phone().parent("p_mother")
        val child = mother.child("Ali")
        val lesson = mother.lesson(child)
        val attempt = QaidaAttempt(seconds = 5.0, items = listOf(QaidaItemOutcome("m0", QaidaItemResult.Right, 1, "000.wav", clip = "000.mp4")))
        mother.recordings.keep(attempt.id, "000.wav", "voice".encodeToByteArray())
        mother.recordings.keep(attempt.id, "000.mp4", "film".encodeToByteArray())
        mother.qaida.add(attempt, lesson.id)
        mother.family.sync(); mother.family.finishRecordings()
        assertTrue(service.paths.none { "recordings" in it })
        service.recordings = true; service.videos = true
        mother.free = false
        mother.family.sync(); mother.family.finishRecordings()
        assertEquals(setOf("${attempt.id.key}/000.m4a"), service.uploads.keys)
        assertTrue(mother.transfers.clipsWait)
        mother.free = true
        mother.family.finishRecordings()
        assertEquals("small film", service.uploads["${attempt.id.key}/000.mp4"]!!.decodeToString())
        // Another phone gets them under their own names.
        mother.recordings.delete(attempt.id)
        val father = phone().parent("p_father")
        father.family.sync(); father.family.finishRecordings()
        assertEquals("voice", father.recordings.file(attempt.id, "000.wav")!!.readText())
        assertEquals("small film", father.recordings.file(attempt.id, "000.mp4")!!.readText())
        val puts = service.paths.count { it.startsWith("PUT") }
        father.family.finishRecordings()
        assertEquals("what came is not sent back", puts, service.paths.count { it.startsWith("PUT") })
    }

    @Test fun aQuranQuizStaysOnItsPhone() = runBlocking {
        val mother = phone().parent("p_mother")
        val child = mother.child("Ali")
        mother.quran.save(QuranLessonPlan(practice = QuranPractice.Nazra, child = "Ali", childID = child.id, surah = 67, surahName = "Al-Mulk", from = 1, to = 1, quiz = java.util.UUID.randomUUID()))
        mother.quran.save(QuranLessonPlan(practice = QuranPractice.Nazra, child = "Ali", childID = child.id, surah = 67, surahName = "Al-Mulk", from = 1, to = 5))
        mother.family.sync()
        assertEquals(1, service.records.values.count { it.type == "lesson" })
    }

    @Test fun aNewerAppsRecordIsKeptAndSentBackWhole() = runBlocking {
        val mother = phone().parent("p_mother")
        val child = mother.child("Ali")
        val lesson = mother.lesson(child)
        mother.family.sync()
        val kept = service.records.getValue("lesson:${lesson.id.key}")
        val plan = JsonObject(kept.data["plan"]!!.jsonObject + ("later" to buildJsonObject { put("x", 1) }))
        service.put(FamilyChange("lesson", lesson.id.key, FamilyTime.text(Instant.now()), data = JsonObject(kept.data + ("plan" to plan))))
        // And one this version cannot read at all.
        val strange = java.util.UUID.randomUUID()
        service.put(FamilyChange("lesson", strange.key, FamilyTime.text(Instant.now()), data = JsonObject(kept.data + ("plan" to JsonObject(plan + ("speed" to JsonPrimitive("fastest")))))))
        mother.family.sync()
        mother.qaida.save(mother.qaida.now.lesson(lesson.id)!!.copy(repeats = 2))
        mother.edited(Docs.LESSON, lesson.id, Instant.now().plusSeconds(1))
        mother.family.sync(); mother.family.sync()
        val back = service.records.getValue("lesson:${lesson.id.key}").data["plan"]!!.jsonObject
        assertEquals("2", back["repeats"].toString())
        assertEquals("{\"x\":1}", back["later"].toString())
        assertEquals(emptyList<FamilyChange>(), deletes())
        assertNotNull(mother.db.docs().one(Docs.LESSON, strange.key))
    }
}
