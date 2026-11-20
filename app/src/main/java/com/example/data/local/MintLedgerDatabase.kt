package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [LocalExpenseEntity::class, LocalBudgetEntity::class],
    version = 2,
    exportSchema = false
)
abstract class MintLedgerDatabase : RoomDatabase() {
    abstract fun localLedgerDao(): LocalLedgerDao

    companion object {
        @Volatile
        private var instance: MintLedgerDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE local_expenses ADD COLUMN recurringMonthly INTEGER NOT NULL DEFAULT 0"
                )
            }
        }

        fun getInstance(context: Context): MintLedgerDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    MintLedgerDatabase::class.java,
                    "mintledger_local.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { instance = it }
            }
        }
    }
}
