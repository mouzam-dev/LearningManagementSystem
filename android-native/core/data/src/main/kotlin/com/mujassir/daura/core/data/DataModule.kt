package com.mujassir.daura.core.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.mujassir.daura.core.data.db.AppScope
import com.mujassir.daura.core.data.db.DauraDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.TimeUnit
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.OkHttpClient

@Module
@InstallIn(SingletonComponent::class)
object DataModule {
    @Provides @Singleton @AppScope
    fun scope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Provides @Singleton
    fun database(@ApplicationContext context: Context): DauraDatabase =
        Room.databaseBuilder(context, DauraDatabase::class.java, "daura.db").addCallback(SaveAtOnce).build()

    @Provides fun docs(database: DauraDatabase) = database.docs()
    @Provides fun prayers(database: DauraDatabase) = database.prayers()
    @Provides fun sync(database: DauraDatabase) = database.sync()

    @Provides @Singleton
    fun preferences(@ApplicationContext context: Context): DataStore<Preferences> = PreferenceDataStoreFactory.create(
        corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
    ) { context.preferencesDataStoreFile("settings") }

    @Provides @Singleton
    fun http(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()
}

/** A lesson just saved is on the disk before the next one: without this, a phone that loses its power forgets the last seconds. */
private object SaveAtOnce : RoomDatabase.Callback() {
    override fun onOpen(db: SupportSQLiteDatabase) = db.execSQL("PRAGMA synchronous = FULL")
}
