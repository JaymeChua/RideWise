package np.capstone.ridewise

import androidx.room.*
import kotlinx.coroutines.flow.Flow

// 1. The Data Structure
@Entity(tableName = "fav_stops")
data class FavoriteStop(
    @PrimaryKey val busStopCode: String,
    val description: String,
    val roadName: String
)

// 2. The Actions (Save, Delete, Check)
@Dao
interface FavoriteDao {
    @Query("SELECT * FROM fav_stops")
    fun getAll(): Flow<List<FavoriteStop>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(stop: FavoriteStop)

    @Delete
    suspend fun delete(stop: FavoriteStop)

    @Query("SELECT EXISTS(SELECT * FROM fav_stops WHERE busStopCode = :code)")
    suspend fun isFavorite(code: String): Boolean
}

// 3. The Database Instance
@Database(entities = [FavoriteStop::class], version = 1)
abstract class AppDatabase : RoomDatabase() {
    abstract fun favoriteDao(): FavoriteDao
}