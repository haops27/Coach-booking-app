package com.veque.android.core.local

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(entities = [LocalDraftEntity::class, LocalCacheEntity::class, PendingOperationEntity::class], version = 1, exportSchema = true)
abstract class AppDatabase : RoomDatabase() { abstract fun localDao(): LocalDao }
