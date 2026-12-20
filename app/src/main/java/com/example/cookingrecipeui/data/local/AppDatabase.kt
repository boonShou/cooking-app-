package com.example.cookingrecipeui.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Primary Jetpack Room SQLite database for CookingRecipeUI (v2).
 * Offline-first single source of truth storing:
 * - `recipes` (with soft-delete Trash & sync status)
 * - `scheduled_meals` (with sync status)
 * - `categories` (migrated out of SharedPreferences JSON)
 * - `cooking_mistakes` (migrated out of SharedPreferences JSON)
 */
@Database(
    entities = [
        RecipeEntity::class,
        ScheduledMealEntity::class,
        CategoryEntity::class,
        CookingMistakeEntity::class
    ],
    version = 2,
    exportSchema = true
)
@TypeConverters(RoomConverters::class)
abstract class AppDatabase : RoomDatabase() {

    abstract fun recipeDao(): RecipeDao
    abstract fun scheduledMealDao(): ScheduledMealDao
    abstract fun categoryDao(): CategoryDao
    abstract fun cookingMistakeDao(): CookingMistakeDao

    companion object {
        const val DATABASE_NAME = "cooking_recipe_app.db"

        /**
         * Explicit non-destructive SQLite schema migration from Room v1 to v2.
         * Preserves all existing `recipes` and `scheduled_meals` rows while adding
         * sync/soft-delete columns, query indices, and the new `categories` and
         * `cooking_mistakes` tables.
         */
        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // 1. Upgrade `recipes` table with sync & soft-delete columns + indices
                db.execSQL("ALTER TABLE `recipes` ADD COLUMN `syncStatus` TEXT NOT NULL DEFAULT 'SYNCED'")
                db.execSQL("ALTER TABLE `recipes` ADD COLUMN `updatedAt` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `recipes` ADD COLUMN `isDeleted` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `recipes` ADD COLUMN `deletedAt` INTEGER")

                db.execSQL("CREATE INDEX IF NOT EXISTS `index_recipes_category` ON `recipes` (`category`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_recipes_isSaved` ON `recipes` (`isSaved`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_recipes_syncStatus` ON `recipes` (`syncStatus`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_recipes_isDeleted` ON `recipes` (`isDeleted`)")

                // 2. Upgrade `scheduled_meals` table with sync & soft-delete columns + indices
                db.execSQL("ALTER TABLE `scheduled_meals` ADD COLUMN `syncStatus` TEXT NOT NULL DEFAULT 'SYNCED'")
                db.execSQL("ALTER TABLE `scheduled_meals` ADD COLUMN `updatedAt` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `scheduled_meals` ADD COLUMN `isDeleted` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `scheduled_meals` ADD COLUMN `deletedAt` INTEGER")

                db.execSQL("CREATE INDEX IF NOT EXISTS `index_scheduled_meals_scheduledTimeMillis` ON `scheduled_meals` (`scheduledTimeMillis`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_scheduled_meals_recipeId` ON `scheduled_meals` (`recipeId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_scheduled_meals_syncStatus` ON `scheduled_meals` (`syncStatus`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_scheduled_meals_isDeleted` ON `scheduled_meals` (`isDeleted`)")

                // 3. Create `categories` table + indices
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `categories` (
                        `id` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `sortOrder` INTEGER NOT NULL,
                        `isGlobal` INTEGER NOT NULL,
                        `isHidden` INTEGER NOT NULL,
                        `iconMetaJson` TEXT NOT NULL,
                        `syncStatus` TEXT NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        `isDeleted` INTEGER NOT NULL,
                        `deletedAt` INTEGER,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_categories_sortOrder` ON `categories` (`sortOrder`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_categories_isGlobal` ON `categories` (`isGlobal`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_categories_isHidden` ON `categories` (`isHidden`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_categories_syncStatus` ON `categories` (`syncStatus`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_categories_isDeleted` ON `categories` (`isDeleted`)")

                // 4. Create `cooking_mistakes` table + indices
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `cooking_mistakes` (
                        `id` TEXT NOT NULL,
                        `issueType` TEXT NOT NULL,
                        `displayLabel` TEXT NOT NULL,
                        `recipeId` TEXT NOT NULL,
                        `recipeTitle` TEXT NOT NULL,
                        `stepIndex` INTEGER NOT NULL,
                        `detail` TEXT NOT NULL,
                        `preventionTip` TEXT NOT NULL,
                        `count` INTEGER NOT NULL,
                        `lastUpdatedMs` INTEGER NOT NULL,
                        `syncStatus` TEXT NOT NULL,
                        `isDeleted` INTEGER NOT NULL,
                        `deletedAt` INTEGER,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_cooking_mistakes_recipeId` ON `cooking_mistakes` (`recipeId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_cooking_mistakes_issueType` ON `cooking_mistakes` (`issueType`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_cooking_mistakes_lastUpdatedMs` ON `cooking_mistakes` (`lastUpdatedMs`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_cooking_mistakes_syncStatus` ON `cooking_mistakes` (`syncStatus`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_cooking_mistakes_isDeleted` ON `cooking_mistakes` (`isDeleted`)")
            }
        }

        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    DATABASE_NAME
                )
                    .allowMainThreadQueries()
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
