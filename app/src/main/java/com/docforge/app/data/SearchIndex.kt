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
    val trashed: Boolean = false,
    val lastModified: Long = 0L,
    val pageCount: Int = 0,
    val indexedAt: Long = 0L
)

@Entity(tableName = "page_snippets", primaryKeys = ["uri", "pageIndex"])
data class PageSnippet(
    val uri: String,
    val pageIndex: Int,
    val text: String
)

@Entity(tableName = "doc_vectors")
data class DocVector(
    @PrimaryKey val uri: String,
    val vector: String = "",
    val updatedAt: Long = 0L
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
    @Query("SELECT * FROM doc_index WHERE uri = :uri")
    suspend fun get(uri: String): IndexedDoc?
    @Insert
    suspend fun addVersion(v: DocVersion)
    @Query("SELECT * FROM versions WHERE uri = :uri ORDER BY createdAt DESC")
    suspend fun versions(uri: String): List<DocVersion>
}

@Dao
interface PageSnippetDao {
    @Query("SELECT * FROM page_snippets WHERE uri = :uri ORDER BY pageIndex")
    suspend fun forUri(uri: String): List<PageSnippet>
    @Query("SELECT * FROM page_snippets WHERE text LIKE :q")
    suspend fun search(q: String): List<PageSnippet>
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(snippet: PageSnippet)
    @Query("DELETE FROM page_snippets WHERE uri = :uri")
    suspend fun deleteForUri(uri: String)
}

@Dao
interface VectorDao {
    @Query("SELECT * FROM doc_vectors WHERE uri = :uri")
    suspend fun get(uri: String): DocVector?
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(v: DocVector)
    @Query("SELECT * FROM doc_vectors")
    suspend fun all(): List<DocVector>
}

@Database(entities = [IndexedDoc::class, PageSnippet::class, DocVector::class, DocVersion::class], version = 2, exportSchema = false)
abstract class DocDatabase : RoomDatabase() {
    abstract fun dao(): SearchDao
    abstract fun pageSnippets(): PageSnippetDao
    abstract fun vectors(): VectorDao
}

object SearchIndex {
    @Volatile private var db: DocDatabase? = null
    fun get(context: android.content.Context): DocDatabase {
        return db ?: synchronized(this) {
            db ?: androidx.room.Room.databaseBuilder(context.applicationContext, DocDatabase::class.java, "docforge_index.db")
                .fallbackToDestructiveMigration()
                .build().also { db = it }
        }
    }
}