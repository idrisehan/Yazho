package com.yazho.music.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        TrackEntity::class,
        PlaylistEntity::class,
        PlaylistTrackEntity::class,
        SyncedLyricsEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class YazhoDatabase : RoomDatabase() {
    abstract fun dao(): YazhoDao

    companion object {
        const val DATABASE_NAME = "Yazho_music.db"

        @Volatile
        private var INSTANCE: YazhoDatabase? = null

        fun getInstance(context: Context): YazhoDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    YazhoDatabase::class.java,
                    DATABASE_NAME
                )
                    .fallbackToDestructiveMigration()
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}