package com.infogiant.notemanager.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        NoteEntity::class,
        DocumentEntity::class,
        FolderEntity::class,
        TagEntity::class,
        ItemTagCrossRef::class,
        WorkspaceFtsEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class NoteManagerDatabase : RoomDatabase() {
    abstract fun workspaceDao(): WorkspaceDao

    companion object {
        @Volatile
        private var INSTANCE: NoteManagerDatabase? = null

        fun getInstance(context: Context): NoteManagerDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    NoteManagerDatabase::class.java,
                    "notemanager_offline.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
