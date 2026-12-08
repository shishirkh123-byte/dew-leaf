package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "bookmarks")
data class BookmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val url: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "history")
data class HistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val url: String,
    val visitedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "downloads")
data class DownloadRecordEntity(
    @PrimaryKey val id: String,
    val filename: String,
    val url: String,
    val totalBytes: Long,
    val downloadedBytes: Long,
    val status: String,
    val localUri: String?,
    val mimeType: String,
    val createdAt: Long = System.currentTimeMillis()
)
