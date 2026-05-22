package com.photomemory.core.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.photomemory.core.db.dao.ClusterDao
import com.photomemory.core.db.dao.FaceDao
import com.photomemory.core.db.dao.IndexingJobDao
import com.photomemory.core.db.dao.OcrTokenDao
import com.photomemory.core.db.dao.PhotoDao
import com.photomemory.core.db.dao.PhotoFtsDao
import com.photomemory.core.db.entity.ClusterEntity
import com.photomemory.core.db.entity.FaceEntity
import com.photomemory.core.db.entity.IndexingJobEntity
import com.photomemory.core.db.entity.OcrTokenEntity
import com.photomemory.core.db.entity.PhotoEntity
import com.photomemory.core.db.entity.PhotoFtsEntity
import com.photomemory.core.db.vec.SqliteVecBootstrap
import com.photomemory.core.db.vec.VecEnabledSQLiteOpenHelperFactory
import com.photomemory.core.util.Logger

@Database(
    entities = [
        PhotoEntity::class,
        FaceEntity::class,
        ClusterEntity::class,
        IndexingJobEntity::class,
        OcrTokenEntity::class,
        PhotoFtsEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun photoDao(): PhotoDao
    abstract fun faceDao(): FaceDao
    abstract fun clusterDao(): ClusterDao
    abstract fun indexingJobDao(): IndexingJobDao
    abstract fun ocrTokenDao(): OcrTokenDao
    abstract fun photoFtsDao(): PhotoFtsDao

    companion object {
        private const val DB_NAME = "photomemory.db"

        fun build(context: Context): AppDatabase {
            // sqlite-vec native lib MUST be loaded before any DB operation. This is idempotent.
            SqliteVecBootstrap.loadNativeLibrary()

            val extensionPath = SqliteVecBootstrap.extensionPath(context)

            return Room.databaseBuilder(context, AppDatabase::class.java, DB_NAME)
                // Custom factory that loads sqlite-vec via requery's native JNI
                // loadExtension() during onConfigure — before Room opens the DB.
                .openHelperFactory(VecEnabledSQLiteOpenHelperFactory(extensionPath))
                .addCallback(VecCallback())
                .fallbackToDestructiveMigration()
                .build()
        }

        private class VecCallback : RoomDatabase.Callback() {
            override fun onOpen(db: SupportSQLiteDatabase) {
                super.onOpen(db)
                runCatching {
                    // Smoke test — extension was loaded by the factory in onConfigure.
                    SqliteVecBootstrap.verifyExtension(db)

                    // The vec virtual tables are created idempotently — they survive across opens.
                    db.execSQL(
                        """
                        CREATE VIRTUAL TABLE IF NOT EXISTS clip_embeddings USING vec0(
                            photo_id INTEGER PRIMARY KEY,
                            embedding FLOAT[${VecDimensions.CLIP}]
                        )
                        """.trimIndent(),
                    )
                    db.execSQL(
                        """
                        CREATE VIRTUAL TABLE IF NOT EXISTS face_embeddings USING vec0(
                            face_id INTEGER PRIMARY KEY,
                            embedding FLOAT[${VecDimensions.FACE}]
                        )
                        """.trimIndent(),
                    )
                }.onFailure {
                    Logger.e("AppDatabase", "Failed to bootstrap sqlite-vec: ${it.message}", it)
                }
            }
        }
    }
}

object VecDimensions {
    /** Must match SigLIP image/text encoder output dimensionality. */
    const val CLIP = 768

    /** MobileFaceNet output dimensionality. */
    const val FACE = 128
}
