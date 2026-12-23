package pl.autobudzet.app.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(entities = [CarRow::class, CategoryRow::class, EntryRow::class, ServiceItemRow::class, ReminderRow::class], version = 2)
abstract class AppDatabase : RoomDatabase() {
    abstract fun dao(): EntryDao

    companion object {
        private val builtInCategories = listOf("OC/AC", "Parking", "Myjnia", "Autostrady", "Mandaty", "Opony", "Przegląd", "Inne")

        val SEED = object : Callback() {
            override fun onCreate(db: SupportSQLiteDatabase) {
                builtInCategories.forEach { db.execSQL("INSERT INTO categories (name, builtIn) VALUES (?, 1)", arrayOf(it)) }
            }
        }

        /** Terminy. */
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `reminders` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `carId` INTEGER NOT NULL, " +
                        "`name` TEXT NOT NULL, `date` TEXT, `odometerKm` INTEGER, `repeatMonths` INTEGER, `repeatKm` INTEGER, `notified` TEXT NOT NULL, " +
                        "FOREIGN KEY(`carId`) REFERENCES `cars`(`id`) ON UPDATE NO ACTION ON DELETE NO ACTION )",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_reminders_carId` ON `reminders` (`carId`)")
            }
        }

        // Bez fallbackToDestructiveMigration: brak przejścia między wersjami ma być błędem, a nie skasowaniem danych
        fun open(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "autobudzet.db").addCallback(SEED).addMigrations(MIGRATION_1_2).build()
    }
}
