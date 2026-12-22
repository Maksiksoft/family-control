package ru.family.control.core.data

import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import android.content.Context
import net.sqlcipher.database.SupportFactory
import ru.family.control.core.crypto.SecureStorage
import ru.family.control.core.location.GeofenceDao
import ru.family.control.core.location.GeofenceEntity
import ru.family.control.core.location.LocationPointDao
import ru.family.control.core.location.LocationPointEntity
import ru.family.control.core.policy.AppPolicyEntity
import ru.family.control.core.policy.AppPolicyDao
import ru.family.control.core.policy.ControlScheduleEntity
import ru.family.control.core.policy.ControlScheduleDao
import ru.family.control.core.usage.AppUsageEntity
import ru.family.control.core.usage.AppUsageDao
import ru.family.control.core.communications.CommunicationEntity
import ru.family.control.core.communications.CommunicationDao
import ru.family.control.core.network.DnsDomainEntity
import ru.family.control.core.network.DnsDomainDao
import ru.family.control.core.network.DnsPolicyEntity
import ru.family.control.core.network.DnsPolicyDao

@Database(
    entities = [
        LocalEventEntity::class,
        LocationPointEntity::class,
        GeofenceEntity::class,
        AppUsageEntity::class,
        AppPolicyEntity::class,
        ControlScheduleEntity::class,
        CommunicationEntity::class,
        DnsDomainEntity::class,
        DnsPolicyEntity::class
    ],
    version = 5,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun localEventDao(): LocalEventDao
    abstract fun locationPointDao(): LocationPointDao
    abstract fun geofenceDao(): GeofenceDao
    abstract fun appUsageDao(): AppUsageDao
    abstract fun appPolicyDao(): AppPolicyDao
    abstract fun controlScheduleDao(): ControlScheduleDao
    abstract fun communicationDao(): CommunicationDao
    abstract fun dnsDomainDao(): DnsDomainDao
    abstract fun dnsPolicyDao(): DnsPolicyDao

    companion object {
        @Volatile private var instance: AppDatabase? = null

        fun create(context: Context, secureStorage: SecureStorage): AppDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(context, AppDatabase::class.java, "family_control.db")
                    .openHelperFactory(SupportFactory(secureStorage.getOrCreateDatabasePassphrase()))
                    .fallbackToDestructiveMigration()
                    .build()
                    .also { instance = it }
            }
    }
}
