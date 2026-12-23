package pl.autobudzet.app.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(entities = [CarRow::class, CategoryRow::class, EntryRow::class, ServiceItemRow::class], version = 1)
abstract class AppDatabase : RoomDatabase() {
    abstract fun dao(): EntryDao

    companion object {
        private val builtInCategories = listOf("OC/AC", "Parking", "Myjnia", "Autostrady", "Mandaty", "Opony", "Przegląd", "Inne")

        val SEED = object : Callback() {
            override fun onCreate(db: SupportSQLiteDatabase) {
                builtInCategories.forEach { db.execSQL("INSERT INTO categories (name, builtIn) VALUES (?, 1)", arrayOf(it)) }
            }
        }

        // Bez fallbackToDestructiveMigration: brak przejścia między wersjami ma być błędem, a nie skasowaniem danych
        fun open(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "autobudzet.db").addCallback(SEED).build()
    }
}
