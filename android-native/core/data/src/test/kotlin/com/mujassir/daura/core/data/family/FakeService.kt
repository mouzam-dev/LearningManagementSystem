package com.mujassir.daura.core.data.family

import com.mujassir.daura.core.data.json.DauraJson
import java.util.Collections
import kotlinx.serialization.json.*
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest

/** The family service's sync (family/src/sync.ts) in small: its log, its pages, who may do what, and the later change wins. */
class FakeService(private val page: Int = 300) {
    data class Record(val type: String, val id: String, val changedAt: String, val deleted: Boolean, val data: JsonObject)
    data class Request(val key: String, val full: Boolean, val cursor: Long, val changes: List<FamilyChange>)

    val records = LinkedHashMap<String, Record>()
    private val log = mutableListOf<Triple<Long, String, String>>() // place, record, who
    val requests: MutableList<Request> = Collections.synchronizedList(mutableListOf())
    val paths: MutableList<String> = Collections.synchronizedList(mutableListOf())
    val uploads = LinkedHashMap<String, ByteArray>()
    /** Answers instead of the usual, by path, once each. */
    val failures = mutableMapOf<String, MutableList<MockResponse>>()
    /** Records refused whatever they hold: `type:id` to the reason. */
    val refuse = mutableMapOf<String, String>()
    var familyId = "11111111-1111-4111-8111-111111111111"
    var consent = true
    var recordings = false
    var videos = false
    /** Child → name of the device. */
    val devices = mutableMapOf<String, String>()
    /** Runs before the answer to a sync is made. */
    var before: (Request) -> Unit = {}

    val server = MockWebServer().apply {
        dispatcher = object : Dispatcher() { override fun dispatch(request: RecordedRequest) = answerOne(request) }
        start()
    }
    val address get() = FamilyAddress(server.url("/").toString())

    @Synchronized private fun answerOne(request: RecordedRequest) = answer(request)

    private fun json(value: JsonElement, status: Int = 200) = MockResponse(code = status, body = value.toString())
    fun error(status: Int, code: String) = json(buildJsonObject { putJsonObject("error") { put("code", code); put("message", "Said by the service: $code") } }, status)

    private fun answer(request: RecordedRequest): MockResponse {
        val path = request.url.encodedPath
        paths += "${request.method} $path"
        failures[path]?.removeFirstOrNull()?.let { return it }
        val key = request.headers["Authorization"]?.removePrefix("Bearer ")
        val body = request.body?.utf8()
        return when {
            path == "/v1/auth/options" -> json(buildJsonObject { put("apple", true); put("google", true); put("email", false) })
            path == "/v1/auth/google" -> json(buildJsonObject { put("token", "p_new"); put("created", true); putJsonObject("account") { put("id", "a1") } })
            path == "/v1/pair" -> {
                val child = records.values.first { it.type == "child" && !it.deleted }
                json(buildJsonObject { put("key", "d_${child.id}"); put("child", JsonObject(child.data + ("id" to JsonPrimitive(child.id)))); putJsonObject("family") { put("recordings", recordings); put("videos", videos) } })
            }
            path == "/v1/family" -> {
                if (request.method == "PATCH" && body!!.contains("\"consent\":true")) consent = true
                json(family(key!!))
            }
            path == "/v1/family/join" -> { familyId = "22222222-2222-4222-8222-222222222222"; MockResponse(code = 204) }
            path == "/v1/auth/signout" || path == "/v1/device" || path == "/v1/push" -> MockResponse(code = 204)
            path == "/v1/sync" -> sync(key!!, DauraJson.parseToJsonElement(body!!).jsonObject)
            path.startsWith("/v1/recordings/") -> {
                val name = path.removePrefix("/v1/recordings/")
                when {
                    request.method == "PUT" -> { uploads[name] = request.body!!.toByteArray(); MockResponse(code = 204) }
                    '/' in name -> MockResponse.Builder().body(okio.Buffer().write(uploads.getValue(name))).build()
                    else -> json(buildJsonObject { putJsonArray("recordings") { uploads.keys.filter { it.startsWith("$name/") }.forEach { addJsonObject { put("name", it.substringAfter('/')); put("size", 1) } } } })
                }
            }
            else -> error(404, "not_found")
        }
    }

    private fun family(key: String) = buildJsonObject {
        put("role", if (key.startsWith("d_")) "child" else "owner")
        putJsonObject("family") { put("id", familyId); put("recordings", recordings); put("videos", videos); if (consent) put("consentAt", "2026-12-22T10:00:00.000Z") }
        putJsonArray("devices") { devices.forEach { (child, name) -> addJsonObject { put("id", "device-$child"); put("childId", child); put("name", name); put("platform", "Android") } } }
    }

    /** The family's data is deleted and the consent with it. */
    @Synchronized fun erase() { records.clear(); log.clear(); consent = false }

    /** Somebody else's change. */
    fun put(change: FamilyChange, who: String = "other") {
        val id = "${change.type}:${change.id.lowercase()}"
        records[id] = Record(change.type, change.id.lowercase(), change.changedAt ?: "2026-12-22T10:00:00.000Z", change.deleted == true, change.data ?: JsonObject(emptyMap()))
        log += Triple(log.size + 1L, id, who)
    }

    private fun JsonObject.text(name: String) = (this[name] as? JsonPrimitive)?.contentOrNull

    private fun sync(key: String, body: JsonObject): MockResponse {
        val changes = body["changes"]!!.jsonArray.map { DauraJson.decodeFromJsonElement(FamilyChange.serializer(), it) }
        val cursor = body["cursor"]!!.jsonPrimitive.long
        val full = body["full"]?.jsonPrimitive?.booleanOrNull == true
        val asked = Request(key, full, cursor, changes)
        requests += asked
        before(asked)
        if (!consent && key.startsWith("p_")) return error(403, "consent_required")
        val mine = key.takeIf { it.startsWith("d_") }?.removePrefix("d_")
        val rejected = mutableListOf<Pair<FamilyChange, String>>()
        val corrections = mutableSetOf<String>()
        val order = listOf("child", "lesson", "attempt", "track", "comment")
        for (change in changes.sortedBy { order.indexOf(it.type) }) {
            val id = "${change.type}:${change.id.lowercase()}"
            val kept = records[id]
            fun refused(reason: String) { rejected += change to reason; if (reason in listOf("stale", "deleted", "forbidden")) corrections += id }
            val reason = refuse[id]
            if (reason != null) { refused(reason); continue }
            val allowed = mine == null || change.deleted != true && (change.type == "attempt" || change.type == "track" || change.type == "lesson" && change.data!!.text("quick") == "true")
            if (!allowed) { refused("forbidden"); continue }
            if (change.deleted == true) {
                if (kept == null || kept.deleted) continue
                put(change, key)
                val gone = change.id.lowercase()
                records.filterValues { it.data.text("childId") == gone || it.data.text("lessonId") == gone }.keys.toList().forEach { records.remove(it) }
                continue
            }
            if (kept?.deleted == true) { refused("deleted"); continue }
            if (change.type == "attempt") {
                val lesson = records["lesson:${change.data!!.text("lessonId")}"]
                if (lesson == null || lesson.deleted) { refused("gone"); continue }
                if (kept != null) continue
                put(change.copy(changedAt = change.data!!.text("practisedAt"), data = JsonObject(change.data!! + ("kind" to lesson.data.getValue("kind")))), key)
                continue
            }
            if (change.type == "lesson" && records["child:${change.data!!.text("childId")}"]?.deleted != false) { refused("gone"); continue }
            if (change.type == "track" && mine != null) {
                val page = change.data!!["track"]!!.jsonObject.filterKeys { it == "page" }
                val whole = JsonObject(kept?.data?.get("track")?.jsonObject.orEmpty() + page)
                put(change.copy(data = JsonObject(change.data!! + ("track" to whole))), key)
                continue
            }
            if (kept != null && kept.changedAt > change.changedAt!!) { refused("stale"); continue }
            put(change, key)
        }
        val rows = log.filter { it.first > cursor && (full || it.third != key) }
        val some = rows.take(page)
        val more = rows.size > page
        val wanted = some.map { it.second } + corrections
        return json(buildJsonObject {
            put("cursor", if (more) some.last().first else maxOf(cursor, log.size.toLong()))
            put("more", more)
            putJsonArray("changes") {
                wanted.distinct().sortedBy { order.indexOf(it.substringBefore(':')) }.forEach { id ->
                    val record = records[id]
                    if (mine != null && record != null && !record.deleted && mine != record.id && record.data.text("childId") != mine) return@forEach
                    addJsonObject {
                        put("type", id.substringBefore(':')); put("id", id.substringAfter(':'))
                        if (record == null || record.deleted) put("deleted", true) else { put("changedAt", record.changedAt); put("data", record.data) }
                    }
                }
            }
            putJsonArray("rejected") { rejected.forEach { (change, reason) -> addJsonObject { put("type", change.type); put("id", change.id.lowercase()); put("reason", reason) } } }
            putJsonObject("family") { put("recordings", recordings); put("videos", videos) }
        })
    }
}
