package dev.meditime.data.database

import androidx.room.*
import dev.meditime.data.dao.Records
import dev.meditime.data.entities.*

@Database(entities = [Medicine::class, MedicineSchedule::class, DoseOccurrence::class, StockTransaction::class, Profile::class, Entry::class],
    version = 3, autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from=2,to=3,spec=MeMigration::class)])
abstract class MedicineDb : RoomDatabase() {
    abstract fun records(): Records
}

class MeMigration : androidx.room.migration.AutoMigrationSpec {
    override fun onPostMigrate(db:androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL("INSERT OR IGNORE INTO Profile(id,name,info,archived,created) VALUES(1,'Me','{}',0,?)",arrayOf(System.currentTimeMillis()))
    }
}
