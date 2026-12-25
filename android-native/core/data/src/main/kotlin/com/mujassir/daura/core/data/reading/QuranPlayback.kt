package com.mujassir.daura.core.data.reading

import dagger.BindsOptionalOf
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.StateFlow

/**
 * The recitation, as much of it as Today and the widgets show. The module that plays binds it once with `@Binds`;
 * without it, Today leaves the play button out.
 */
interface QuranPlayback {
    enum class Status { Idle, Loading, Playing, Paused }
    data class Now(
        val status: Status = Status.Idle,
        /** Such as "Al-Mulk · Ayah 3"; null until it is known. */
        val place: String? = null,
        val reciter: String = "",
        /** It plays from a download, not over the network. */
        val offline: Boolean = false,
        /** [place] in Urdu, such as "سورۃ الملک · آیت 3". */
        val placeInUrdu: String? = null,
    )

    val now: StateFlow<Now>
    fun toggle()
    /** Starts the chosen reciter where the person using the app stopped reading: on a page, at the first ayah that starts on it. */
    suspend fun listenFromPlace()
    /** The same from where [person] stopped, for a widget that shows somebody the app has not opened for yet. */
    suspend fun listenFromPlace(person: String) = listenFromPlace()
}

@Module
@InstallIn(SingletonComponent::class)
internal interface ReadingModule {
    @BindsOptionalOf fun playback(): QuranPlayback
}
