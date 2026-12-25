package com.mujassir.daura.core.audio

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import androidx.annotation.MainThread
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingSimpleBasePlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlaybackException
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.RenderersFactory
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaController
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.mujassir.daura.core.audio.offline.OfflineRecitations
import com.mujassir.daura.core.content.quran.QuranContent
import com.mujassir.daura.core.content.quran.QuranText
import com.mujassir.daura.core.content.quran.ReadingPlaces
import com.mujassir.daura.core.content.quran.Translation
import com.mujassir.daura.core.data.AppMessages
import com.mujassir.daura.core.data.reading.QuranPlayback
import com.mujassir.daura.core.data.settings.AppSettings
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient

enum class Repeat { Off, Ayah, Surah }

/** What is heard now. It changes with every word. */
data class Recitation(
    val status: Status = Status.Idle,
    /** The ayah, as a verse index; null when idle. */
    val verse: Int? = null,
    /** The word's place in the ayah as the timings count, from 1; 0 before the first. See [QuranText.wordAt]. */
    val position: Int = 0,
    /** The ayah's translation is being read; [position] stays on the last word. */
    val translating: Boolean = false,
    /** From a download, not over the network. */
    val offline: Boolean = false,
    /** Whose recitation it is: the chosen reciter, or a lesson's. */
    val reciter: Int = 0,
    /** One ayah for a student ([RecitationPlayer.recite]). The readers do not follow it. */
    val lesson: Boolean = false,
) {
    enum class Status { Idle, Loading, Playing, Paused }
    val isOn get() = status != Status.Idle
}

/** How [RecitationPlayer.recite] ended. */
sealed interface LessonEnd {
    data object Heard : LessonEnd
    /** Something else was played, or it was stopped. */
    data object Stopped : LessonEnd
    data class Failed(val reason: String) : LessonEnd
}

/**
 * The one reciter of the app: both readers, Today, the widget and the lessons share it. A surah is one recording, played
 * from any ayah and on into the next surahs. With a spoken translation, or when an ayah repeats, it is cut into ayat that
 * take turns with the translation's clips. All functions are for the main thread.
 */
@OptIn(UnstableApi::class)
@Singleton
class RecitationPlayer @Inject constructor(
    @ApplicationContext private val context: Context, private val http: OkHttpClient, private val source: RecitationSource, private val offline: OfflineRecitations,
    private val quran: QuranContent, private val places: ReadingPlaces, private val settings: AppSettings, private val messages: AppMessages,
    private val photos: ReciterPhotos,
) : QuranPlayback {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(Recitation())
    val state: StateFlow<Recitation> = _state
    private val _repeat = MutableStateFlow(Repeat.Off)
    /** Until the recitation stops. */
    val repeat: StateFlow<Repeat> = _repeat
    private val _now = MutableStateFlow(QuranPlayback.Now(reciter = Reciter.find(settings[ListenSettings.reciter]).name))
    override val now: StateFlow<QuranPlayback.Now> = _now

    /** A stretch of the player's list: a surah from its start, one ayah of it, or that ayah's translation. */
    private class Piece(
        val audio: SurahAudio, /** The only ayah in it, or -1. */ val index: Int, /** Where it begins in the surah's recording. */ val start: Double = 0.0,
        val translation: Boolean = false,
    )
    /** Some words, from a word of one ayah to a word of the same or a later one. */
    private class Quote(val from: Int, val fromWord: Int, val to: Int, val toWord: Int)
    private class Lesson(val verse: Int, val quote: Quote? = null, val end: CompletableDeferred<LessonEnd> = CompletableDeferred())

    /** Set by tests, which have no sound. */
    internal var renderers: RenderersFactory? = null
    private var player: ExoPlayer? = null
    private var session: MediaSession? = null
    private var controller: ListenableFuture<MediaController>? = null
    private var text: QuranText? = null
    private var loading: Job? = null
    private var following: Job? = null
    private var ticking: Job? = null
    private var resting: Job? = null
    private var lesson: Lesson? = null
    /** The ayah to stop after. */
    private var last: Int? = null
    private var translated = true
    private var reciter = 0
    /** The ayah asked for, while it loads. */
    private var wanted: Int? = null
    private var playWhenLoaded = true
    private var titled: Pair<Int, Boolean>? = null

    val chosenReciter: Reciter get() = Reciter.find(settings[ListenSettings.reciter])

    // Playing

    /** From the start of an ayah and on through the following surahs, or to the end of the ayah [through] of the same surah. */
    @MainThread
    fun play(verse: Int, through: Int? = null, translated: Boolean = true) {
        endLesson(LessonEnd.Stopped)
        begin(verse, through, translated, settings[ListenSettings.reciter], playing = true)
    }

    /**
     * One ayah for a student, by any reciter, without translation, notification or skipping. Returns when it was heard,
     * stopped or could not play; cancelling the caller stops it. [Recitation.position] tells the word. Pausing (a call,
     * unplugged headphones) shows in [state]; [resume] goes on.
     */
    suspend fun recite(verse: Int, reciter: Int, speed: Float = 1f): LessonEnd = recite(Lesson(verse), reciter, speed)

    /** The same for words quoted from a surah: from a word of one ayah to a word of the same or a later one, both from 1. */
    suspend fun recite(surah: Int, fromAyah: Int, fromWord: Int, toAyah: Int, toWord: Int, reciter: Int): LessonEnd {
        val text = quran.text()
        val from = text.verse(surah, fromAyah)
        val to = text.verse(surah, toAyah)
        if (from == null || to == null) return LessonEnd.Failed("The recitation could not load. Check your connection.")
        return recite(Lesson(from, Quote(from, fromWord, to, toWord)), reciter, 1f)
    }

    private suspend fun recite(mine: Lesson, reciter: Int, speed: Float): LessonEnd = withContext(Dispatchers.Main.immediate) {
        stop()
        lesson = mine
        lessonSpeed = speed
        begin(mine.verse, mine.verse, translated = false, reciter, playing = true)
        try {
            mine.end.await()
        } finally {
            withContext(NonCancellable) { if (lesson === mine) stop() }
        }
    }

    /** How fast a lesson is recited, at the same pitch. It changes at once. */
    var lessonSpeed: Float = 1f
        set(value) { field = value; if (lesson != null) player?.playbackParameters = PlaybackParameters(value) }

    /** The readers' speed. It is kept. */
    @MainThread
    fun setSpeed(speed: Float) {
        settings[ListenSettings.speed] = speed.toDouble()
        if (lesson == null) player?.playbackParameters = PlaybackParameters(speed)
    }

    @MainThread
    fun pause() {
        if (loading?.isActive == true) { playWhenLoaded = false; show(_state.value.copy(status = Recitation.Status.Paused)) } else player?.pause()
    }

    @MainThread
    fun resume() {
        if (loading?.isActive == true) { playWhenLoaded = true; show(_state.value.copy(status = Recitation.Status.Loading)); return }
        val player = player ?: return
        if (_state.value.status != Recitation.Status.Paused) return
        if (player.playbackState == Player.STATE_IDLE) player.prepare()
        player.play()
    }

    /** Play, pause, or start where reading stopped. */
    @MainThread
    override fun toggle() {
        when (_state.value.status) {
            Recitation.Status.Playing -> pause()
            Recitation.Status.Paused -> resume()
            Recitation.Status.Loading -> stop()
            Recitation.Status.Idle -> scope.launch { listenFromPlace() }
        }
    }

    override suspend fun listenFromPlace() = withContext(Dispatchers.Main.immediate) { play(places.listening()?.verse ?: 0) }
    override suspend fun listenFromPlace(person: String) = withContext(Dispatchers.Main.immediate) { play(places.listening(person)?.verse ?: 0) }

    @MainThread
    fun stop() {
        loading?.cancel()
        following?.cancel()
        ticking?.cancel()
        endLesson(LessonEnd.Stopped)
        wanted = null
        last = null
        titled = null
        _repeat.value = Repeat.Off
        player?.run { stop(); clearMediaItems(); repeatMode = Player.REPEAT_MODE_OFF }
        closeSession()
        show(Recitation())
        // Lessons start one ayah after another: the player is kept for a while.
        resting?.cancel()
        resting = scope.launch { delay(60_000); player?.release(); player = null }
    }

    private fun endLesson(how: LessonEnd) { lesson?.let { lesson = null; it.end.complete(how) } }

    private fun fail(reason: String) {
        val student = lesson
        lesson = null
        stop()
        if (student != null) student.end.complete(LessonEnd.Failed(reason)) else messages.show("Recitation", reason)
    }

    /** [at]: a moment of the surah to begin at, when not at the ayah's start. */
    private fun begin(verse: Int, through: Int?, translated: Boolean, reciter: Int, playing: Boolean, at: Double? = null) {
        loading?.cancel()
        following?.cancel()
        ticking?.cancel()
        resting?.cancel()
        playWhenLoaded = playing
        // The last ayah must not go on while this one loads.
        player?.pause()
        this.translated = translated
        this.reciter = reciter
        last = through
        wanted = verse
        show(Recitation(if (playing) Recitation.Status.Loading else Recitation.Status.Paused, verse, reciter = reciter, lesson = lesson != null))
        loading = scope.launch {
            val text = quran.text().also { text = it }
            val audio = try {
                source.surah(reciter, text.surahOf(verse))
            } catch (_: IOException) {
                fail("The recitation could not load. Check your connection.")
                return@launch
            }
            start(audio, verse, at)
        }
    }

    private val voice: Voice? get() = if (translated && lesson == null) listening()?.let { Voice.of(it.id) }?.takeIf { settings[ListenSettings.readAloud] } else null
    /** The surah is played ayah by ayah. */
    private val isCut get() = lesson != null || voice != null || _repeat.value == Repeat.Ayah

    private suspend fun start(audio: SurahAudio, verse: Int, at: Double?) {
        val index = audio.timings.verses.indexOfFirst { it.verse == verse }
        if (index < 0) return fail("The recitation could not load. Check your connection.")
        val quote = lesson?.quote
        if (quote != null && audio.timings.span(quote.from, quote.fromWord, quote.to, quote.toWord) == null)
            return fail("${Reciter.find(audio.reciter).name}’s recitation cannot be played word by word here. Choose another reciter in Options.")
        val pieces = if (isCut) pieces(audio, index) else listOf(whole(audio))
        val player = open()
        wanted = null
        // The opening of a surah is heard with its first ayah.
        val from = at ?: if (lesson == null && text!!.ayahOf(verse) == 1) 0.0 else audio.timings.verses[index].from
        player.repeatMode = if (_repeat.value == Repeat.Ayah) Player.REPEAT_MODE_ALL else Player.REPEAT_MODE_OFF
        player.playbackParameters = PlaybackParameters(if (lesson != null) lessonSpeed else settings[ListenSettings.speed].toFloat())
        player.setMediaItems(pieces, 0, (from - (pieces[0].piece?.start ?: 0.0)).toLong().coerceAtLeast(0))
        titled = null
        player.prepare()
        player.playWhenReady = playWhenLoaded
        if (lesson == null) openSession()
        tick()
        ticking?.cancel()
        ticking = scope.launch {
            while (true) {
                // Fast enough for each word, but only while somebody looks.
                delay(if (_state.subscriptionCount.value > 0) 50 else 250)
                tick()
            }
        }
    }

    // The list of pieces

    private val MediaItem.piece get() = localConfiguration?.tag as? Piece

    private fun whole(audio: SurahAudio): MediaItem {
        val end = last?.let { last -> audio.timings.verses.firstOrNull { it.verse == last } }?.takeIf { it !== audio.timings.verses.last() }?.to
        return item(audio.uri, Piece(audio, -1), end)
    }

    /** One ayah and, with a voice, its translation. */
    private suspend fun pieces(audio: SurahAudio, index: Int): List<MediaItem> {
        val verse = audio.timings.verses[index]
        lesson?.quote?.let { quote ->
            audio.timings.span(quote.from, quote.fromWord, quote.to, quote.toWord)?.let { return listOf(item(audio.uri, Piece(audio, index, it.start), it.endInclusive)) }
        }
        val end = if (lesson != null) audio.timings.endOfLesson(index, audio.reciter, text!!) else verse.to
        // The first ayah begins with the recording, for the Basmala that opens it.
        val from = if (index == 0 && lesson == null && _repeat.value != Repeat.Ayah) 0.0 else verse.from
        val arabic = item(audio.uri, Piece(audio, index, from), end)
        val voice = voice ?: return listOf(arabic)
        val ayah = text!!.ayahOf(verse.verse)
        val clip = withContext(Dispatchers.IO) { offline.clip(voice.id, audio.surah, ayah) }
        return listOf(arabic, item(clip?.let(Uri::fromFile) ?: Uri.parse(voice.url(audio.surah, ayah)), Piece(audio, index, translation = true), null))
    }

    private fun item(uri: Uri, piece: Piece, to: Double?): MediaItem = MediaItem.Builder()
        .setUri(uri).setTag(piece).setMediaId("${piece.audio.reciter}-${piece.audio.surah}-${piece.index}-${piece.translation}")
        .setClippingConfiguration(MediaItem.ClippingConfiguration.Builder().setStartPositionMs(piece.start.toLong()).setEndPositionMs(to?.toLong() ?: C.TIME_END_OF_SOURCE).build())
        .setMediaMetadata(metadata(piece, maxOf(0, piece.index)))
        .build()

    /** Keeps what comes next in the list before it is needed, so that there is no gap, also between surahs. */
    private fun follow() {
        val player = player ?: return
        val end = player.currentTimeline.windowCount.takeIf { it > 0 }?.let { player.getMediaItemAt(it - 1).piece } ?: return
        if (lesson != null || _repeat.value == Repeat.Ayah || following?.isActive == true) return
        val verses = end.audio.timings.verses
        val ahead = player.mediaItemCount - 1 - player.currentMediaItemIndex
        val lastIndex = if (end.index < 0) verses.size - 1 else end.index
        if (last != null && (end.index < 0 || verses[lastIndex].verse >= last!!)) return
        when {
            end.index >= 0 && lastIndex + 1 < verses.size -> if (ahead < 4) following = scope.launch {
                player.addMediaItems(pieces(end.audio, lastIndex + 1))
                following = null
                follow()
            }
            // The next surah, once this one's end is near.
            ahead < 4 && (end.index >= 0 || current().first >= verses.size - 2) -> {
                val surah = if (_repeat.value == Repeat.Surah) end.audio.surah else end.audio.surah + 1
                if (surah <= 114) following = scope.launch {
                    val next = try { source.surah(end.audio.reciter, surah) } catch (_: IOException) {
                        delay(5_000) // and then again, if there is still time
                        return@launch
                    }
                    player.addMediaItems(if (isCut) pieces(next, 0) else listOf(whole(next)))
                }
            }
        }
    }

    /** The ayah heard now, as a place in its surah's timings, and the moment in the surah. */
    private fun current(): Pair<Int, Double> {
        val player = player ?: return 0 to 0.0
        val piece = player.currentMediaItem?.piece ?: return 0 to 0.0
        val ms = piece.start + player.currentPosition
        return when {
            piece.translation -> piece.index to piece.audio.timings.verses[piece.index].to
            piece.index >= 0 -> piece.index to ms
            else -> piece.audio.timings.indexAt(ms) to ms
        }
    }

    private fun tick() {
        val player = player ?: return
        val piece = player.currentMediaItem?.piece ?: return
        val (index, ms) = current()
        val verse = piece.audio.timings.verses[index]
        val before = _state.value
        // Before the surah's first ayah nothing is marked.
        val position = if (piece.translation) verse.segments.lastOrNull()?.position ?: 0
            else piece.audio.timings.positionAt(index, ms) ?: if (before.verse == verse.verse) before.position else 0
        val status = when {
            !player.playWhenReady || player.playbackSuppressionReason != Player.PLAYBACK_SUPPRESSION_REASON_NONE -> Recitation.Status.Paused
            player.playbackState == Player.STATE_BUFFERING || player.playbackState == Player.STATE_IDLE -> Recitation.Status.Loading
            else -> Recitation.Status.Playing
        }
        show(Recitation(status, verse.verse, position, piece.translation, piece.audio.offline, piece.audio.reciter, lesson != null))
        if (titled != verse.verse to piece.translation && lesson == null) {
            titled = verse.verse to piece.translation
            val item = player.currentMediaItem!!
            player.replaceMediaItem(player.currentMediaItemIndex, item.buildUpon().setMediaMetadata(metadata(piece, index)).build())
        }
        follow()
    }

    private fun show(new: Recitation) {
        val before = _state.value.verse
        _state.value = new
        // A lesson, or a part asked for in practice, is not where somebody was listening.
        if (new.verse != null && new.verse != before && !new.lesson && last == null) text?.let { places.saveListening(it.key(new.verse)) }
        val shown = if (new.lesson) Recitation() else new
        val text = text
        _now.value = QuranPlayback.Now(
            QuranPlayback.Status.valueOf(shown.status.name), shown.verse?.let { verse -> text?.let { "${it.chapterOf(verse).name} · Ayah ${it.ayahOf(verse)}" } },
            (if (shown.isOn) Reciter.find(shown.reciter) else chosenReciter).name, shown.offline,
            shown.verse?.let { verse -> text?.let { it.chapterOf(verse).inUrdu(it.ayahOf(verse)) } },
        )
    }

    private val events = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (loading?.isActive == true || player.mediaItemCount == 0) return
            if (player.playbackState == Player.STATE_ENDED) ended() else tick()
        }

        override fun onPlayerError(error: PlaybackException) {
            val player = player ?: return
            // Which of the pieces it was: the next is loaded while this one plays.
            val period = (error as? ExoPlaybackException)?.mediaPeriodId?.periodUid
            val index = period?.let { player.currentTimeline.getIndexOfPeriod(it) }?.takeIf { it >= 0 } ?: player.currentMediaItemIndex
            val piece = if (index < player.mediaItemCount) player.getMediaItemAt(index).piece else null
            if (piece?.translation == true) {
                // Without a connection the Arabic goes on alone.
                if (index == player.mediaItemCount - 1 && player.repeatMode == Player.REPEAT_MODE_OFF && index == player.currentMediaItemIndex) {
                    player.removeMediaItem(index)
                    ended()
                    return
                }
                player.removeMediaItem(index)
                player.prepare()
                return
            }
            piece?.audio?.let { if (!it.offline) source.forget(it) }
            fail("The recitation could not play. Check your connection.")
        }
    }

    private fun ended() {
        lesson?.let { heard ->
            lesson = null
            stop()
            heard.end.complete(LessonEnd.Heard)
            return
        }
        val piece = player?.run { if (mediaItemCount > 0) getMediaItemAt(mediaItemCount - 1).piece else null }
        val verses = piece?.audio?.timings?.verses
        // What follows could not be loaded in time: ask for it again, and say so if it fails.
        val next = when {
            piece == null || verses == null || last != null && (piece.index < 0 || verses[piece.index].verse >= last!!) -> null
            piece.index >= 0 && piece.index + 1 < verses.size -> verses[piece.index + 1].verse
            _repeat.value == Repeat.Surah -> verses.first().verse
            piece.audio.surah < 114 -> text?.verse(piece.audio.surah + 1, 1)
            else -> null
        }
        if (next == null) stop() else begin(next, last, translated, reciter, playing = true)
    }

    // Moving

    /** The next ayah, or back to the start of this one, or the one before within its first two seconds. */
    @MainThread
    fun skip(step: Int) {
        val player = player ?: return
        val piece = player.currentMediaItem?.piece ?: return
        if (lesson != null || loading?.isActive == true) return
        val (index, ms) = current()
        val verses = piece.audio.timings.verses
        val target = if (step < 0 && (piece.translation || ms - verses[index].from > 2000)) index else index + step
        val verse = verses.getOrNull(target)?.verse ?: if (target < 0) return else text?.verse(piece.audio.surah + 1, 1) ?: return stop()
        if (piece.index < 0 && target < verses.size) { player.seekTo(verses[target].from.toLong()); tick() }
        else begin(verse, last, translated, reciter, player.playWhenReady)
    }

    @MainThread
    fun setRepeat(repeat: Repeat) {
        if (repeat == _repeat.value || lesson != null) return
        val cut = isCut
        _repeat.value = repeat
        val player = player ?: return
        val piece = player.currentMediaItem?.piece ?: return
        val (index, ms) = current()
        if (cut || isCut || repeat == Repeat.Ayah) {
            // The list is another one now. It goes on from the same moment.
            begin(piece.audio.timings.verses[index].verse, last, translated, reciter, player.playWhenReady, at = ms.takeIf { !piece.translation })
        } else {
            following?.cancel()
            following = null
            if (player.mediaItemCount > player.currentMediaItemIndex + 1) player.removeMediaItems(player.currentMediaItemIndex + 1, player.mediaItemCount)
            follow()
        }
    }

    // Choosing

    /** Another reciter goes on from the start of the ayah being heard. */
    @MainThread
    fun choose(reciter: Reciter) {
        if (reciter.id == settings[ListenSettings.reciter]) return
        settings[ListenSettings.reciter] = reciter.id
        if (lesson == null) again()
        if (!_state.value.isOn) show(_state.value)
    }

    /** From the start of the ayah, as a choice was changed. Paused stays paused. */
    private fun again() {
        val state = _state.value
        val verse = wanted ?: state.verse ?: return
        if (state.isOn) begin(verse, last, translated, settings[ListenSettings.reciter], playing = state.status != Recitation.Status.Paused)
    }

    /** The translation shown while listening, and read aloud if it can be; null for Arabic only. */
    fun listening(): Translation? =
        if (settings[ListenSettings.listenTranslation]) Translation.find(settings[ListenSettings.translation]) else null

    /** A choice in the list of translations, for both readers. null is Arabic only. */
    @MainThread
    fun choose(translation: Translation?) = changingVoice {
        settings[ListenSettings.showTranslation] = translation != null
        settings[ListenSettings.listenTranslation] = translation != null
        if (translation != null) settings[ListenSettings.translation] = translation.id
    }

    @MainThread
    fun readAloud(on: Boolean, translation: Translation) = changingVoice {
        settings[ListenSettings.readAloud] = on
        settings[ListenSettings.showTranslation] = true
        settings[ListenSettings.listenTranslation] = true
        settings[ListenSettings.translation] = translation.id
    }

    private fun changingVoice(change: () -> Unit) {
        val before = voice
        change()
        if (lesson == null && voice != before) again()
    }

    // The player, the lock screen and the notification

    private fun open(): ExoPlayer = player ?: ExoPlayer.Builder(context, DefaultMediaSourceFactory(sounds, ExtractorsFactory { arrayOf(RecitationExtractor()) }))
        .setLooper(Looper.getMainLooper())
        .apply { renderers?.let(::setRenderersFactory) }
        // Calls and other apps pause it, and so do unplugged headphones.
        .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_SPEECH).build(), true)
        .setHandleAudioBecomingNoisy(true)
        .setWakeMode(C.WAKE_MODE_NETWORK)
        .build().also { it.addListener(events); player = it }

    private val sounds by lazy {
        val cache = SimpleCache(File(context.cacheDir, "recitations"), LeastRecentlyUsedCacheEvictor(512L * 1024 * 1024), StandaloneDatabaseProvider(context))
        DefaultDataSource.Factory(
            context, CacheDataSource.Factory().setCache(cache).setUpstreamDataSourceFactory(OkHttpDataSource.Factory(http)).setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR),
        )
    }

    private fun metadata(piece: Piece, index: Int): MediaMetadata {
        val text = text ?: return MediaMetadata.EMPTY
        val chapter = text.chapter(piece.audio.surah) ?: return MediaMetadata.EMPTY
        val reciter = Reciter.find(piece.audio.reciter)
        return MediaMetadata.Builder()
            .setTitle("${chapter.name} · Ayah ${text.ayahOf(piece.audio.timings.verses[index].verse)}")
            .setArtist(reciter.name).setAlbumTitle("Surah ${chapter.id} · ${chapter.meaning}")
            .setArtworkUri(photos.saved(reciter)?.let(Uri::fromFile) ?: reciter.photoUrl?.let(Uri::parse))
            .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC).setIsPlayable(true).setIsBrowsable(false)
            .build()
    }

    /** What the lock screen, headset and car see: their next and previous are ayat. */
    private inner class Outside(player: Player) : ForwardingSimpleBasePlayer(player) {
        override fun getState(): State {
            val state = super.getState()
            val commands = state.availableCommands.buildUpon()
                .addAll(COMMAND_SEEK_TO_NEXT, COMMAND_SEEK_TO_PREVIOUS, COMMAND_SEEK_TO_NEXT_MEDIA_ITEM, COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                .removeAll(COMMAND_SET_REPEAT_MODE, COMMAND_SET_SHUFFLE_MODE, COMMAND_CHANGE_MEDIA_ITEMS, COMMAND_SET_MEDIA_ITEM, COMMAND_SEEK_TO_MEDIA_ITEM)
                .build()
            return state.buildUpon().setAvailableCommands(commands).build()
        }

        override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> {
            when (seekCommand) {
                COMMAND_SEEK_TO_NEXT, COMMAND_SEEK_TO_NEXT_MEDIA_ITEM -> skip(1)
                COMMAND_SEEK_TO_PREVIOUS, COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM -> skip(-1)
                else -> return super.handleSeek(mediaItemIndex, positionMs, seekCommand)
            }
            return Futures.immediateVoidFuture()
        }

        override fun handleStop(): ListenableFuture<*> {
            // After this call, as it closes the session that is asking.
            scope.launch(Dispatchers.Main) { stop() }
            return Futures.immediateVoidFuture()
        }
    }

    private fun openSession() {
        if (session != null) return
        val stop = SessionCommand(STOP, Bundle.EMPTY)
        val open = context.packageManager.getLaunchIntentForPackage(context.packageName)
        val session = MediaSession.Builder(context, Outside(player!!)).setId("recitation")
            .setMediaButtonPreferences(listOf(CommandButton.Builder(CommandButton.ICON_STOP).setDisplayName("Stop").setSessionCommand(stop).build()))
            .setCallback(object : MediaSession.Callback {
                override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult =
                    MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                        .setAvailableSessionCommands(MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon().add(stop).build()).build()

                override fun onCustomCommand(session: MediaSession, controller: MediaSession.ControllerInfo, customCommand: SessionCommand, args: Bundle): ListenableFuture<SessionResult> {
                    if (customCommand.customAction == STOP) scope.launch(Dispatchers.Main) { stop() }
                    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }
            })
            .apply { if (open != null) setSessionActivity(PendingIntent.getActivity(context, 0, open, PendingIntent.FLAG_IMMUTABLE)) }
            .build()
        this.session = session
        RecitationService.session = session
        // Being connected starts the service, which then keeps itself and the app alive while it plays.
        controller = MediaController.Builder(context, SessionToken(context, ComponentName(context, RecitationService::class.java))).buildAsync()
    }

    private fun closeSession() {
        controller?.let(MediaController::releaseFuture)
        controller = null
        RecitationService.close()
        session?.release()
        session = null
    }

    private companion object { const val STOP = "com.mujassir.daura.stop" }
}
