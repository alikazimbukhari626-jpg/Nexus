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
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "cached_places")
data class CachedPlaceEntity(
    @PrimaryKey val id: String,
    val name: String,
    val category: String,
    val address: String,
    val latitude: Double,
    val longitude: Double,
    val source: String,
    val cachedAtMs: Long = System.currentTimeMillis(),
)

@Entity(tableName = "offline_regions")
data class OfflineRegionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val providerName: String,
    val centerLat: Double,
    val centerLon: Double,
    val zoomLevel: Int,
    val tileCount: Int,
    val sizeBytes: Long,
    val downloadedAtMs: Long = System.currentTimeMillis(),
)

@Entity(tableName = "cached_tiles")
data class CachedTileEntity(
    @PrimaryKey val tileKey: String, // "${provider}_${z}_${x}_${y}"
    val providerName: String,
    val z: Int,
    val x: Int,
    val y: Int,
    val regionId: Long,
    val pngBytes: ByteArray,
    val cachedAtMs: Long = System.currentTimeMillis(),
)

@Entity(tableName = "cached_routes")
data class CachedRouteEntity(
    @PrimaryKey val id: String,
    val summary: String,
    val travelMode: String,
    val startLat: Double,
    val startLon: Double,
    val endLat: Double,
    val endLon: Double,
    val distanceMeters: Double,
    val durationSeconds: Double,
    val geometryJson: String,
    val stepsJson: String,
    val savedAtMs: Long = System.currentTimeMillis(),
)

@Dao
interface NexusOfflineDao {
    @Query("SELECT * FROM cached_places ORDER BY cachedAtMs DESC LIMIT 200")
    fun observeCachedPlaces(): Flow<List<CachedPlaceEntity>>

    @Query("SELECT * FROM cached_places WHERE name LIKE '%' || :query || '%' OR category LIKE '%' || :query || '%' OR address LIKE '%' || :query || '%' LIMIT 30")
    suspend fun searchCachedPlaces(query: String): List<CachedPlaceEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlaces(places: List<CachedPlaceEntity>)

    @Query("SELECT * FROM offline_regions ORDER BY downloadedAtMs DESC")
    fun observeOfflineRegions(): Flow<List<OfflineRegionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRegion(region: OfflineRegionEntity): Long

    @Query("DELETE FROM offline_regions WHERE id = :regionId")
    suspend fun deleteRegion(regionId: Long)

    @Query("DELETE FROM cached_tiles WHERE regionId = :regionId")
    suspend fun deleteTilesForRegion(regionId: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTiles(tiles: List<CachedTileEntity>)

    @Query("SELECT pngBytes FROM cached_tiles WHERE tileKey = :tileKey LIMIT 1")
    suspend fun getTileBytes(tileKey: String): ByteArray?

    @Query("SELECT COUNT(*) FROM cached_tiles")
    fun observeTileCount(): Flow<Int>

    @Query("SELECT * FROM cached_routes ORDER BY savedAtMs DESC LIMIT 25")
    fun observeCachedRoutes(): Flow<List<CachedRouteEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRoute(route: CachedRouteEntity)

    @Query("DELETE FROM cached_routes WHERE id = :routeId")
    suspend fun deleteRoute(routeId: String)
}

@Database(
    entities = [
        CachedPlaceEntity::class,
        OfflineRegionEntity::class,
        CachedTileEntity::class,
        CachedRouteEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class NexusDatabase : RoomDatabase() {
    abstract fun offlineDao(): NexusOfflineDao

    companion object {
        @Volatile
        private var INSTANCE: NexusDatabase? = null

        fun getInstance(context: Context): NexusDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    NexusDatabase::class.java,
                    "nexus_maps_offline.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
