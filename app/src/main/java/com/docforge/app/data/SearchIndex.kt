package com.docforge.app.data

import androidx.room.*

@Entity(tableName = "doc_index")
data class IndexedDoc(
    @PrimaryKey val uri: String,
    val name: String,
    val folder: String = "",
    val tags: String = "",
    val favorite: Boolean = false,
    val text: String = "",
    val trashed: Boolean = false
)

@Entity(tableName = "versions")
data class DocVersion(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val uri: String,
    val snapshotPath: String,
    val createdAt: Long
)

@Dao
interface SearchDao {
    @Query("SELECT * FROM doc_index WHERE trashed = 0")
    suspend fun all(): List<IndexedDoc>
    @Query("SELECT * FROM doc_index WHERE trashed = 1")
    suspend fun trash(): List<IndexedDoc>
    @Query("SELECT * FROM doc_index WHERE favorite = 1 AND trashed = 0")
    suspend fun favorites(): List<IndexedDoc>
    @Query("SELECT * FROM doc_index WHERE (name LIKE :q OR text LIKE :q) AND trashed = 0")
    suspend fun search(q: String): List<IndexedDoc>
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(doc: IndexedDoc)
    @Query("UPDATE doc_index SET trashed = 1 WHERE uri = :uri")
    suspend fun trashUri(uri: String)
    @Query("UPDATE doc_index SET trashed = 0 WHERE uri = :uri")
    suspend fun restoreUri(uri: String)
    @Query("DELETE FROM doc_index WHERE uri = :uri")
    suspend fun deleteUri(uri: String)
    @Insert
    suspend fun addVersion(v: DocVersion)
    @Query("SELECT * FROM versions WHERE uri = :uri ORDER BY createdAt DESC")
    suspend fun versions(uri: String): List<DocVersion>
}

@Database(entities = [IndexedDoc::class, DocVersion::class], version = 1)
abstract class DocDatabase : RoomDatabase() {
    abstract fun dao(): SearchDao
}

object SearchIndex {
    @Volatile private var db: DocDatabase? = null
    fun get(context: android.content.Context): DocDatabase {
        return db ?: synchronized(this) {
            db ?: androidx.room.Room.databaseBuilder(context.applicationContext, DocDatabase::class.java, "docforge_index.db").build().also { db = it }
        }
    }
}