package com.example.data.local

import kotlinx.coroutines.flow.Flow

class BrowserRepository(private val dao: BrowserDao) {
    val bookmarks: Flow<List<BookmarkEntity>> = dao.getAllBookmarks()
    val history: Flow<List<HistoryEntity>> = dao.getRecentHistory()
    val downloads: Flow<List<DownloadRecordEntity>> = dao.getAllDownloads()

    suspend fun toggleBookmark(title: String, url: String): Boolean {
        val exists = dao.countBookmarkByUrl(url) > 0
        if (exists) {
            dao.deleteBookmarkByUrl(url)
            return false
        } else {
            dao.insertBookmark(BookmarkEntity(title = title.ifBlank { url }, url = url))
            return true
        }
    }

    suspend fun removeBookmark(id: Long) = dao.deleteBookmarkById(id)

    suspend fun seedDefaultBookmarksIfEmpty(currentCount: Int) {
        if (currentCount == 0) {
            dao.insertBookmark(BookmarkEntity(title = "GitHub Trending", url = "https://github.com/trending"))
            dao.insertBookmark(BookmarkEntity(title = "F-Droid Open Apps", url = "https://f-droid.org"))
            dao.insertBookmark(BookmarkEntity(title = "Wikipedia", url = "https://en.wikipedia.org"))
            dao.insertBookmark(BookmarkEntity(title = "Quran.com", url = "https://quran.com"))
        }
    }

    suspend fun addHistory(title: String, url: String) {
        if (url.isBlank() || url.startsWith("about:")) return
        dao.insertHistory(HistoryEntity(title = title.ifBlank { url }, url = url))
    }

    suspend fun removeHistoryItem(id: Long) = dao.deleteHistoryById(id)

    suspend fun clearHistory() = dao.clearHistory()

    suspend fun saveDownloadRecord(record: DownloadRecordEntity) = dao.upsertDownload(record)

    suspend fun deleteDownloadRecord(id: String) = dao.deleteDownloadById(id)
}
