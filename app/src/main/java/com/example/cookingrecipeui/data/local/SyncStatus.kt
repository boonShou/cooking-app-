package com.example.cookingrecipeui.data.local

/**
 * Shared offline-first synchronization state constants stored in local Room SQLite tables.
 */
object SyncStatus {
    const val SYNCED = "SYNCED"
    const val PENDING_UPLOAD = "PENDING_UPLOAD"
    const val PENDING_DELETE = "PENDING_DELETE"
}
