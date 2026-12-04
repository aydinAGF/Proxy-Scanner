package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "proxy_sources")
data class ProxySource(
    @PrimaryKey(autoGenerate = true) val id: Int = 0,
    val url: String,
    val name: String,
    val isDefault: Boolean = false,
    val timestamp: Long = System.currentTimeMillis()
) {
    companion object {
        const val DEFAULT_SOURCE_NAME = "SoliSpirit Default"
        const val DEFAULT_SOURCE_URL =
            "https://raw.githubusercontent.com/SoliSpirit/mtproto/master/all_proxies.txt"
        const val CLIPBOARD_SOURCE_URL = "clipboard://paste"
        const val CLIPBOARD_SOURCE_NAME = "Clipboard"
        const val LOCAL_TXT_SOURCE_NAME = "Local TXT File"
    }
}
