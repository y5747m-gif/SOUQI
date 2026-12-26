package com.handmotion.ai.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

/**
 * Single source of truth for the user's personal gesture library.
 * Persisted with Room (SQLite) so gestures survive restarts, and included in
 * Auto Backup / export so they survive compatible app updates.
 */
@Database(
    entities = [Gesture::class, GestureSequence::class],
    version = 1,
    exportSchema = false
)
abstract class HandMotionDatabase : RoomDatabase() {
    abstract fun gestureDao(): GestureDao
    abstract fun sequenceDao(): GestureSequenceDao

    companion object {
        const val DB_NAME = "handmotion.db"

        @Volatile
        private var INSTANCE: HandMotionDatabase? = null

        fun get(context: Context): HandMotionDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    HandMotionDatabase::class.java,
                    DB_NAME
                ).fallbackToDestructiveMigration().build()
            }
    }
}
