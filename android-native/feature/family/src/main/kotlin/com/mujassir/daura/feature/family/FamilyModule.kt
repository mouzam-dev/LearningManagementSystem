package com.mujassir.daura.feature.family

import com.mujassir.daura.core.data.AppStart
import com.mujassir.daura.core.data.family.FamilyMedia
import com.mujassir.daura.core.data.family.FamilyPush
import com.mujassir.daura.core.data.people.ParentCheck
import com.mujassir.daura.core.design.FamilyParts
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet

@Module @InstallIn(SingletonComponent::class)
interface FamilyModule {
    @Binds fun check(it: ScreenLockCheck): ParentCheck
    @Binds fun media(it: DeviceMedia): FamilyMedia
    @Binds fun push(it: Push): FamilyPush
    @Binds fun parts(it: Parts): FamilyParts
    @Binds @IntoSet fun start(it: FamilyStart): AppStart
}
