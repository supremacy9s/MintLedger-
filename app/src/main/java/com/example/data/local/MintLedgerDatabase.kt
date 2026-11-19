package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [LocalExpenseEntity::class, LocalBudgetEntity::class],
    version = 1,
    exportSchema = false
)
abstract class MintLedgerDatabase : RoomDatabase() {
    abstract fun localLedgerDao(): LocalLedgerDao

    companion object {
        @Volatile
        private var instance: MintLedgerDatabase? = null

        fun getInstance(context: Context): MintLedgerDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    MintLedgerDatabase::class.java,
                    "mintledger_local.db"
                ).build().also { instance = it }
            }
        }
    }
}
