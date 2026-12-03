package com.example.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "video_interactions")
data class VideoInteractionEntity(
  @PrimaryKey val videoId: String,
  val isLiked: Boolean = false,
  val isDisliked: Boolean = false,
  val isWatchLater: Boolean = false,
  val isDownloaded: Boolean = false,
  val watchProgressSec: Int = 0,
  val lastWatchedAt: Long = 0L,
)

@Entity(tableName = "subscriptions")
data class SubscriptionEntity(
  @PrimaryKey val channelId: String,
  val subscribedAt: Long = System.currentTimeMillis(),
  val bellEnabled: Boolean = false,
)

@Entity(tableName = "user_comments")
data class UserCommentEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val videoId: String,
  val authorName: String,
  val text: String,
  val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "search_history")
data class SearchHistoryEntity(
  @PrimaryKey val query: String,
  val searchedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "user_videos")
data class UserVideoEntity(
  @PrimaryKey val id: String,
  val title: String,
  val category: String,
  val description: String,
  val mediaUri: String,
  val isShort: Boolean,
  val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "cached_videos")
data class CachedVideoEntity(
  @PrimaryKey val id: String,
  val title: String,
  val channelId: String,
  val channelName: String,
  val channelAvatarUrl: String?,
  val category: String,
  val viewsText: String,
  val publishedAgo: String,
  val durationText: String,
  val durationSec: Int,
  val isLive: Boolean,
  val isShort: Boolean,
  val thumbnailUrl: String?,
  val youtubeVideoId: String?,
  val description: String,
  val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "cached_channels")
data class CachedChannelEntity(
  @PrimaryKey val id: String,
  val name: String,
  val handle: String,
  val subscriberCountText: String,
  val avatarColorHex: Long,
  val avatarInitials: String,
  val avatarUrl: String?,
  val isVerified: Boolean,
  val description: String,
)

@Dao
interface StreamTubeDao {
  @Query("SELECT * FROM video_interactions")
  fun observeInteractions(): Flow<List<VideoInteractionEntity>>

  @Query("SELECT * FROM video_interactions WHERE videoId = :videoId LIMIT 1")
  suspend fun getInteraction(videoId: String): VideoInteractionEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertInteraction(entity: VideoInteractionEntity)

  @Query("SELECT * FROM subscriptions ORDER BY subscribedAt DESC")
  fun observeSubscriptions(): Flow<List<SubscriptionEntity>>

  @Query("SELECT * FROM subscriptions WHERE channelId = :channelId LIMIT 1")
  suspend fun getSubscription(channelId: String): SubscriptionEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertSubscription(entity: SubscriptionEntity)

  @Query("DELETE FROM subscriptions WHERE channelId = :channelId")
  suspend fun deleteSubscription(channelId: String)

  @Query("SELECT * FROM user_comments ORDER BY createdAt DESC")
  fun observeUserComments(): Flow<List<UserCommentEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertComment(entity: UserCommentEntity)

  @Query("SELECT * FROM search_history ORDER BY searchedAt DESC LIMIT 12")
  fun observeSearchHistory(): Flow<List<SearchHistoryEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertSearchHistory(entity: SearchHistoryEntity)

  @Query("DELETE FROM search_history WHERE query = :query")
  suspend fun deleteSearchHistory(query: String)

  @Query("SELECT * FROM user_videos ORDER BY createdAt DESC")
  fun observeUserVideos(): Flow<List<UserVideoEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertUserVideo(entity: UserVideoEntity)

  @Query("SELECT * FROM cached_videos ORDER BY updatedAt DESC LIMIT 120")
  fun observeCachedVideos(): Flow<List<CachedVideoEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertCachedVideos(entities: List<CachedVideoEntity>)

  @Query("SELECT * FROM cached_channels")
  fun observeCachedChannels(): Flow<List<CachedChannelEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertCachedChannels(entities: List<CachedChannelEntity>)
}

val MIGRATION_1_2 =
  object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
      db.execSQL(
        """
        CREATE TABLE IF NOT EXISTS `cached_videos` (
          `id` TEXT NOT NULL,
          `title` TEXT NOT NULL,
          `channelId` TEXT NOT NULL,
          `channelName` TEXT NOT NULL,
          `channelAvatarUrl` TEXT,
          `category` TEXT NOT NULL,
          `viewsText` TEXT NOT NULL,
          `publishedAgo` TEXT NOT NULL,
          `durationText` TEXT NOT NULL,
          `durationSec` INTEGER NOT NULL,
          `isLive` INTEGER NOT NULL,
          `isShort` INTEGER NOT NULL,
          `thumbnailUrl` TEXT,
          `youtubeVideoId` TEXT,
          `description` TEXT NOT NULL,
          `updatedAt` INTEGER NOT NULL,
          PRIMARY KEY(`id`)
        )
        """.trimIndent()
      )
      db.execSQL(
        """
        CREATE TABLE IF NOT EXISTS `cached_channels` (
          `id` TEXT NOT NULL,
          `name` TEXT NOT NULL,
          `handle` TEXT NOT NULL,
          `subscriberCountText` TEXT NOT NULL,
          `avatarColorHex` INTEGER NOT NULL,
          `avatarInitials` TEXT NOT NULL,
          `avatarUrl` TEXT,
          `isVerified` INTEGER NOT NULL,
          `description` TEXT NOT NULL,
          PRIMARY KEY(`id`)
        )
        """.trimIndent()
      )
    }
  }

@Database(
  entities = [
    VideoInteractionEntity::class,
    SubscriptionEntity::class,
    UserCommentEntity::class,
    SearchHistoryEntity::class,
    UserVideoEntity::class,
    CachedVideoEntity::class,
    CachedChannelEntity::class,
  ],
  version = 2,
  exportSchema = false,
)
abstract class StreamTubeDatabase : RoomDatabase() {
  abstract fun streamTubeDao(): StreamTubeDao

  companion object {
    @Volatile private var instance: StreamTubeDatabase? = null

    fun getInstance(context: Context): StreamTubeDatabase {
      return instance
        ?: synchronized(this) {
          instance
            ?: Room.databaseBuilder(
                context.applicationContext,
                StreamTubeDatabase::class.java,
                "streamtube_local.db",
              )
              .addMigrations(MIGRATION_1_2)
              .build()
              .also { instance = it }
        }
    }
  }
}
