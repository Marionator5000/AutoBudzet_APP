package pl.autobudzet.app.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import pl.autobudzet.core.BuiltInCategories

@Database(entities = [CarRow::class, CategoryRow::class, EntryRow::class, ExpenseItemRow::class, ReminderRow::class, LoanRow::class], version = 13)
abstract class AppDatabase : RoomDatabase() {
    abstract fun dao(): EntryDao

    companion object {
        /** Uzupełnia wbudowane kategorie przy każdym otwarciu, więc nowa podkategoria w następnej wersji nie wymaga migracji. */
        val SEED = object : Callback() {
            override fun onOpen(db: SupportSQLiteDatabase) = addBuiltInCategories(db)
        }

        private fun addBuiltInCategories(db: SupportSQLiteDatabase) = BuiltInCategories.all.forEach {
            db.execSQL("INSERT OR IGNORE INTO categories (id, name, builtIn, parentId) VALUES (?, ?, 1, ?)", arrayOf<Any?>(it.id, it.name, it.parentId))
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

        /** Godzina wpisu; w dotychczasowych jest nieznana. */
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) = db.execSQL("ALTER TABLE `entries` ADD COLUMN `time` TEXT")
        }

        /**
         * Kategorie dwupoziomowe i wydatek z pozycjami, także zamiast serwisu. Stare tabele znikają dopiero po skopiowaniu
         * wszystkiego, a zamiana kategorii jest taka sama jak w [pl.autobudzet.core.LegacyCategories].
         */
        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `categories` ADD COLUMN `parentId` INTEGER")
                addBuiltInCategories(db)
                listOf("carId", "categoryId", "date").forEach { db.execSQL("DROP INDEX IF EXISTS `index_entries_$it`") }
                db.execSQL("ALTER TABLE `entries` RENAME TO `entries_old`")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `entries` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `carId` INTEGER NOT NULL, `kind` TEXT NOT NULL, " +
                        "`date` TEXT NOT NULL, `odometerKm` INTEGER, `amountGr` INTEGER NOT NULL, `priceMilli` INTEGER, `volumeMl` INTEGER, `fuel` TEXT, " +
                        "`station` TEXT, `full` INTEGER, `missedPrevious` INTEGER, `place` TEXT, `time` TEXT, " +
                        "FOREIGN KEY(`carId`) REFERENCES `cars`(`id`) ON UPDATE NO ACTION ON DELETE NO ACTION )",
                )
                db.execSQL(
                    "INSERT INTO entries (id, carId, kind, date, odometerKm, amountGr, priceMilli, volumeMl, fuel, station, full, missedPrevious, place, time) " +
                        "SELECT id, carId, CASE kind WHEN 'SERWIS' THEN 'WYDATEK' ELSE kind END, date, odometerKm, amountGr, priceMilli, volumeMl, fuel, " +
                        "station, full, missedPrevious, workshop, time FROM entries_old",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_entries_carId` ON `entries` (`carId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_entries_date` ON `entries` (`date`)")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `expense_items` (`entryId` INTEGER NOT NULL, `position` INTEGER NOT NULL, `categoryId` INTEGER NOT NULL, " +
                        "`amountGr` INTEGER NOT NULL, `description` TEXT, PRIMARY KEY(`entryId`, `position`), " +
                        "FOREIGN KEY(`entryId`) REFERENCES `entries`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE , " +
                        "FOREIGN KEY(`categoryId`) REFERENCES `categories`(`id`) ON UPDATE NO ACTION ON DELETE NO ACTION )",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_expense_items_categoryId` ON `expense_items` (`categoryId`)")
                db.execSQL(
                    "INSERT INTO expense_items (entryId, position, categoryId, amountGr, description) SELECT id, 0, CASE categoryId " +
                        "WHEN 1 THEN 3001 WHEN 2 THEN 7001 WHEN 3 THEN 6005 WHEN 4 THEN 7003 WHEN 5 THEN 7006 WHEN 6 THEN 5000 WHEN 7 THEN 3006 WHEN 8 THEN 9000 " +
                        "ELSE categoryId END, amountGr, description FROM entries_old WHERE kind = 'WYDATEK'",
                )
                db.execSQL(
                    "INSERT INTO expense_items (entryId, position, categoryId, amountGr, description) " +
                        "SELECT entryId, position, 4000, amountGr, name FROM service_items",
                )
                db.execSQL("DROP TABLE `service_items`")
                db.execSQL("DROP TABLE `entries_old`")
                db.execSQL("UPDATE categories SET parentId = 9000 WHERE builtIn = 0")
                db.execSQL("DELETE FROM categories WHERE id <= 8 AND builtIn = 1")
            }
        }

        /** Raty. */
        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) = db.execSQL(
                "CREATE TABLE IF NOT EXISTS `loans` (`carId` INTEGER NOT NULL, `amountGr` INTEGER NOT NULL, `firstMonth` TEXT NOT NULL, `day` INTEGER NOT NULL, " +
                    "`count` INTEGER NOT NULL, `added` INTEGER NOT NULL, PRIMARY KEY(`carId`), " +
                    "FOREIGN KEY(`carId`) REFERENCES `cars`(`id`) ON UPDATE NO ACTION ON DELETE NO ACTION )",
            )
        }

        /** Kilka aut; dotychczasowe jest pierwsze i ma numer [pl.autobudzet.core.Car.FIRST]. */
        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `cars` ADD COLUMN `uid` TEXT NOT NULL DEFAULT 'auto-1'")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_cars_uid` ON `cars` (`uid`)")
            }
        }

        /** Przebieg „teraz”, zakup i kwota kredytu; w dotychczasowych danych nieznane. */
        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                listOf("nowKm INTEGER", "nowDate TEXT", "priceGr INTEGER", "boughtOn TEXT").forEach { db.execSQL("ALTER TABLE `cars` ADD COLUMN $it") }
                listOf("creditGr INTEGER", "creditFrom TEXT", "rateNano INTEGER").forEach { db.execSQL("ALTER TABLE `loans` ADD COLUMN $it") }
            }
        }

        /** Jedno „Ubezpieczenie” zamiast pięciu podkategorii; zakres przechodzi do opisu, tak samo jak w [pl.autobudzet.core.OldInsurance]. */
        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                val scopes = "CASE categoryId WHEN 3001 THEN 'OC, AC' WHEN 3002 THEN 'OC' WHEN 3003 THEN 'AC' WHEN 3004 THEN 'Assistance' ELSE 'NNW' END"
                db.execSQL(
                    "UPDATE expense_items SET description = $scopes || CASE WHEN TRIM(COALESCE(description, '')) = '' " +
                        "OR categoryId = CASE LOWER(TRIM(description)) WHEN 'oc i ac' THEN 3001 WHEN 'oc/ac' THEN 3001 WHEN 'oc' THEN 3002 WHEN 'ac' THEN 3003 " +
                        "WHEN 'assistance' THEN 3004 WHEN 'nnw' THEN 3005 END THEN '' ELSE '; ' || TRIM(description) END " +
                        "WHERE categoryId BETWEEN 3001 AND 3005",
                )
                db.execSQL("UPDATE expense_items SET categoryId = 3001 WHERE categoryId BETWEEN 3002 AND 3005")
                db.execSQL("DELETE FROM categories WHERE id BETWEEN 3002 AND 3005")
                // Własna podkategoria o tej samej nazwie byłaby drugą taką samą na liście
                val own = "SELECT id FROM categories WHERE builtIn = 0 AND parentId = 3000 AND LOWER(name) = 'ubezpieczenie'"
                db.execSQL("UPDATE expense_items SET categoryId = 3001 WHERE categoryId IN ($own)")
                db.execSQL("DELETE FROM categories WHERE id IN ($own)")
                db.execSQL("UPDATE categories SET name = 'Ubezpieczenie' WHERE id = 3001")
            }
        }

        /** Dawne auta; dotychczasowe są obecne. */
        private val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                listOf("formerSince TEXT", "stillRepaying INTEGER").forEach { db.execSQL("ALTER TABLE `cars` ADD COLUMN $it") }
            }
        }

        /** Cena sprzedaży i przebieg z dnia rozstania z autem. */
        private val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                listOf("saleGr INTEGER", "endKm INTEGER").forEach { db.execSQL("ALTER TABLE `cars` ADD COLUMN $it") }
            }
        }

        /** Ile kredytu zostało według banku. */
        private val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) = db.execSQL("ALTER TABLE `loans` ADD COLUMN bank TEXT")
        }

        /** Godzina przypomnienia; w dotychczasowych terminach zwykła. */
        private val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) = db.execSQL("ALTER TABLE `reminders` ADD COLUMN time TEXT")
        }

        /** Wartość auta podana przez właściciela. */
        private val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) = listOf("worthGr INTEGER", "worthOn TEXT").forEach { db.execSQL("ALTER TABLE `cars` ADD COLUMN $it") }
        }

        // Bez fallbackToDestructiveMigration: brak przejścia między wersjami ma być błędem, a nie skasowaniem danych
        fun open(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "autobudzet.db").openHelperFactory(KeepDamaged).addCallback(SEED)
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13).build()
    }
}
