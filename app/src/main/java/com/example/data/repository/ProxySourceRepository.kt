package com.example.data.repository

import com.example.data.local.ProxySource
import com.example.data.local.ProxySourceDao
import kotlinx.coroutines.flow.Flow

class ProxySourceRepository(
    private val dao: ProxySourceDao
) {
    val allSources: Flow<List<ProxySource>> = dao.getAllSources()

    suspend fun ensureDefaultSourceSeeded() {
        if (dao.count() == 0) {
            dao.insert(
                ProxySource(
                    url = ProxySource.DEFAULT_SOURCE_URL,
                    name = ProxySource.DEFAULT_SOURCE_NAME,
                    isDefault = true,
                    timestamp = System.currentTimeMillis()
                )
            )
        }
    }

    suspend fun addSource(name: String, url: String): ProxySource {
        val trimmedName = name.trim().ifEmpty { ProxySource.LOCAL_TXT_SOURCE_NAME }
        val trimmedUrl = url.trim()
        val existing = dao.getByUrl(trimmedUrl)
        if (existing != null) {
            return existing
        }
        val source = ProxySource(
            url = trimmedUrl,
            name = trimmedName,
            isDefault = false,
            timestamp = System.currentTimeMillis()
        )
        val insertedId = dao.insert(source).toInt()
        return source.copy(id = insertedId)
    }

    suspend fun deleteSource(id: Int) {
        dao.deleteById(id)
    }
}
