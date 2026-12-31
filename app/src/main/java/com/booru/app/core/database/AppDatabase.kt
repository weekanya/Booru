package com.booru.app.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(entities = [FavoriteEntity::class, HistoryEntity::class], version = 5, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {

    abstract fun favoriteDao(): FavoriteDao

    abstract fun historyDao(): HistoryDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS favorites_new (
                        mediaKey TEXT NOT NULL PRIMARY KEY,
                        url TEXT NOT NULL,
                        id TEXT NOT NULL,
                        preview TEXT NOT NULL,
                        sample TEXT NOT NULL,
                        tags TEXT NOT NULL,
                        score INTEGER NOT NULL,
                        source TEXT NOT NULL,
                        rating TEXT NOT NULL,
                        width INTEGER NOT NULL,
                        height INTEGER NOT NULL,
                        createdAt INTEGER NOT NULL,
                        savedAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT OR REPLACE INTO favorites_new (mediaKey, url, id, preview, sample, tags, score, source, rating, width, height, createdAt, savedAt)
                    SELECT
                        CASE WHEN length(trim(source)) > 0 AND length(trim(id)) > 0 THEN lower(trim(source)) || '_' || trim(id) ELSE url END,
                        url, id, preview, sample, tags, score, source, rating, width, height, createdAt, savedAt
                    FROM favorites
                    ORDER BY savedAt ASC, url ASC
                    """.trimIndent()
                )
                db.execSQL("DROP TABLE favorites")
                db.execSQL("ALTER TABLE favorites_new RENAME TO favorites")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    DELETE FROM favorites
                    WHERE substr(favorites.mediaKey, 1, 9) = 'yande.re_'
                    AND EXISTS (
                        SELECT 1 FROM favorites AS current
                        WHERE current.mediaKey = 'yande_' || substr(favorites.mediaKey, 10)
                        AND current.savedAt >= favorites.savedAt
                    )
                    """.trimIndent()
                )
                db.execSQL("UPDATE OR REPLACE favorites SET mediaKey = 'yande_' || substr(mediaKey, 10) WHERE substr(mediaKey, 1, 9) = 'yande.re_'")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `history` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `kind` TEXT NOT NULL, `mediaKey` TEXT NOT NULL, `url` TEXT NOT NULL, `preview` TEXT NOT NULL, `tags` TEXT NOT NULL, `source` TEXT NOT NULL, `rating` TEXT NOT NULL, `score` INTEGER NOT NULL, `query` TEXT NOT NULL, `at` INTEGER NOT NULL)"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_history_at` ON `history` (`at`)")
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_favorites_savedAt` ON `favorites` (`savedAt`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_history_kind_at_mediaKey` ON `history` (`kind`, `at`, `mediaKey`)")
            }
        }

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "booru_database"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
                    .build().also { INSTANCE = it }
            }
        }
    }
}
