package com.mujassir.daura.core.data.family

import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** [FamilyMedia] and [FamilyPush] come from the family feature. */
@Module
@InstallIn(SingletonComponent::class)
interface FamilyDataModule {
    @Binds fun vault(it: DeviceKeyVault): KeyVault
    @Binds fun network(it: DeviceNetwork): FreeNetwork
    @Binds fun name(it: PhoneName): DeviceName

    companion object { @Provides fun address(): FamilyAddress = FamilyAddress.built }
}
