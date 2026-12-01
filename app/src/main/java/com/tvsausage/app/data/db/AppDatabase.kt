package com.tvsausage.app.data.db

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        PlaylistEntity::class, ChannelEntity::class, GroupEntity::class, FavoriteEntity::class,
        MediaGroupEntity::class, VodEntity::class, SeriesEntity::class, EpisodeEntity::class,
        ProgrammeEntity::class, WatchProgressEntity::class, MediaFavoriteEntity::class,
        HiddenGroupEntity::class,
    ],
    version = 4,
    exportSchema = true,
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3), AutoMigration(from = 3, to = 4)],
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun playlistDao(): PlaylistDao
    abstract fun channelDao(): ChannelDao
    abstract fun refreshDao(): RefreshDao
    abstract fun vodDao(): VodDao
    abstract fun seriesDao(): SeriesDao
    abstract fun epgDao(): EpgDao
    abstract fun progressDao(): ProgressDao
    abstract fun mediaRefreshDao(): MediaRefreshDao
    abstract fun mediaFavoriteDao(): MediaFavoriteDao
    abstract fun hiddenGroupDao(): HiddenGroupDao

    companion object {
        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "tvsausage.db")
                .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                .build()
    }
}
