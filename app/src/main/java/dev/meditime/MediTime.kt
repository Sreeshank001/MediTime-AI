package dev.meditime

import android.app.Application
import android.content.Context
import androidx.room.Room
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.HiltAndroidApp
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dev.meditime.data.database.MedicineDb
import javax.inject.Singleton

@HiltAndroidApp
class MediTime : Application()

@Module @InstallIn(SingletonComponent::class)
object Storage {
    @Provides @Singleton fun database(@ApplicationContext context: Context): MedicineDb =
        Room.databaseBuilder(context, MedicineDb::class.java, "medicine.db").build()
}
