package ru.family.control.core.di

import android.content.Context
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.hilt.android.qualifiers.ApplicationContext
import ru.family.control.core.crypto.SecureStorage
import ru.family.control.core.data.AppDatabase
import ru.family.control.core.data.LocalEventDao
import ru.family.control.core.location.GeofenceDao
import ru.family.control.core.location.LocationPointDao
import ru.family.control.core.policy.AppPolicyDao
import ru.family.control.core.policy.ControlScheduleDao
import ru.family.control.core.usage.AppUsageDao
import ru.family.control.core.communications.CommunicationDao
import ru.family.control.core.network.DnsDomainDao
import ru.family.control.core.network.DnsPolicyDao
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides @Singleton
    fun provideDatabase(
        @ApplicationContext context: Context,
        secureStorage: SecureStorage
    ): AppDatabase = AppDatabase.create(context, secureStorage)

    @Provides
    fun provideLocalEventDao(database: AppDatabase): LocalEventDao =
        database.localEventDao()

    @Provides
    fun provideLocationPointDao(database: AppDatabase): LocationPointDao =
        database.locationPointDao()

    @Provides
    fun provideGeofenceDao(database: AppDatabase): GeofenceDao =
        database.geofenceDao()

    @Provides
    fun provideAppUsageDao(database: AppDatabase): AppUsageDao =
        database.appUsageDao()

    @Provides
    fun provideAppPolicyDao(database: AppDatabase): AppPolicyDao =
        database.appPolicyDao()

    @Provides
    fun provideControlScheduleDao(database: AppDatabase): ControlScheduleDao =
        database.controlScheduleDao()

    @Provides
    fun provideCommunicationDao(database: AppDatabase): CommunicationDao =
        database.communicationDao()

    @Provides
    fun provideDnsDomainDao(database: AppDatabase): DnsDomainDao =
        database.dnsDomainDao()

    @Provides
    fun provideDnsPolicyDao(database: AppDatabase): DnsPolicyDao =
        database.dnsPolicyDao()
}
