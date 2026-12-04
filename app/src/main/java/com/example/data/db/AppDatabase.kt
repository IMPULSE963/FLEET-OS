package com.example.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        JobEntity::class,
        GeocodeCacheEntity::class,
        CrewMemberEntity::class,
        ClientProfileEntity::class
    ],
    version = 3,
    exportSchema = false
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun jobDao(): JobDao
    abstract fun geocodeCacheDao(): GeocodeCacheDao
    abstract fun crewMemberDao(): CrewMemberDao
    abstract fun clientProfileDao(): ClientProfileDao

    companion object {
        private const val DB_NAME = "field_fleet.db"

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE jobs ADD COLUMN debrisTypes TEXT")
                db.execSQL("ALTER TABLE jobs ADD COLUMN equipmentStatus TEXT")
                db.execSQL("ALTER TABLE jobs ADD COLUMN inspectionSummary TEXT")
                db.execSQL("ALTER TABLE jobs ADD COLUMN inspectionPhotoPath TEXT")
                db.execSQL("ALTER TABLE jobs ADD COLUMN lastInspectedAt INTEGER")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `crew_members` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `name` TEXT NOT NULL,
                        `role` TEXT NOT NULL,
                        `phone` TEXT,
                        `email` TEXT,
                        `licenseClass` TEXT,
                        `certifications` TEXT,
                        `availability` TEXT NOT NULL,
                        `notes` TEXT,
                        `isSample` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `client_profiles` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `name` TEXT NOT NULL,
                        `companyName` TEXT,
                        `phone` TEXT,
                        `email` TEXT,
                        `primaryAddress` TEXT,
                        `accessNotes` TEXT,
                        `clientType` TEXT NOT NULL,
                        `notes` TEXT,
                        `isSample` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        fun build(context: Context): AppDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                AppDatabase::class.java,
                DB_NAME
            )
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                .fallbackToDestructiveMigration(dropAllTables = false)
                .build()
    }
}
