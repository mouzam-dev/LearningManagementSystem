package com.mujassir.daura.core.audio

import com.mujassir.daura.core.data.reading.QuranPlayback
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@Module
@InstallIn(SingletonComponent::class)
internal interface AudioModule {
    @Binds fun playback(player: RecitationPlayer): QuranPlayback
}
