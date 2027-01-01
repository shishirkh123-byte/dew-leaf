package com.example.download

import android.content.Context
import com.example.data.local.BrowserDatabase
import com.example.data.local.BrowserRepository

/**
 * Process-level holder for [MultiChunkDownloader] so active downloads continue uninterrupted
 * when MainActivity or BrowserViewModel is backgrounded or recreated.
 */
object DownloadEngineHolder {
    @Volatile
    private var instance: MultiChunkDownloader? = null

    fun get(context: Context): MultiChunkDownloader {
        return instance ?: synchronized(this) {
            instance ?: run {
                val appContext = context.applicationContext
                val db = BrowserDatabase.getInstance(appContext)
                val repo = BrowserRepository(db.browserDao())
                MultiChunkDownloader(appContext, repo).also { instance = it }
            }
        }
    }
}
