package com.veque.android

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.veque.android.core.local.*
import com.veque.android.core.session.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LocalDatabaseTest {
    @Test fun accountBoundaryTakesOwnerFromSessionNotScreen() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val sessions = SessionStore()
            val store = AccountLocalStore(database.localDao(), sessions)
            sessions.login(Principal("a", "owner-a", "A"), "test-a")
            store.saveDraft("shared-id", "BOOKING", "private-a", 1L)
            sessions.logout()
            sessions.login(Principal("b", "owner-b", "B"), "test-b")
            assertNull(store.draft("shared-id"))
            sessions.logout()
            sessions.login(Principal("a", "owner-a", "A"), "test-a2")
            assertEquals("private-a", store.draft("shared-id")?.payloadJson)
        } finally { database.close() }
    }
    @Test fun dataSurvivesReopenAndOwnerQueriesAreIsolated() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val file = "phase0-persistence-test.db"
        context.deleteDatabase(file)
        var database = Room.databaseBuilder(context, AppDatabase::class.java, file).build()
        try {
            val dao = database.localDao()
            dao.saveDraft(LocalDraftEntity("owner-a", "draft", "BOOKING", "{}", 123L))
            dao.saveCache(LocalCacheEntity("owner-a", "BOOKING", "id", "{}", 1L, 123L))
            dao.prepare(PendingOperationEntity("owner-a", "key", "SUBMIT", "hash", "{}", "UNKNOWN", 123L))
            database.close()
            database = Room.databaseBuilder(context, AppDatabase::class.java, file).build()
            assertNotNull(database.localDao().draft("owner-a", "draft"))
            assertNotNull(database.localDao().operation("owner-a", "SUBMIT", "key"))
            assertNull(database.localDao().draft("owner-b", "draft"))
            assertNull(database.localDao().cache("owner-b", "BOOKING", "id"))
            assertNull(database.localDao().operation("owner-b", "SUBMIT", "key"))
            database.localDao().clearPrivateCache("owner-a")
            assertNull(database.localDao().cache("owner-a", "BOOKING", "id"))
            assertNotNull(database.localDao().operation("owner-a", "SUBMIT", "key"))
        } finally { database.close(); context.deleteDatabase(file) }
    }

    @Test fun existingOperationCannotBeReplacedWithDifferentPayload() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        try {
            val operation = PendingOperationEntity("owner-a", "key", "SUBMIT", "hash", "{}", "UNKNOWN", null)
            database.localDao().prepare(operation)
            try { database.localDao().prepare(operation.copy(payloadJson = "changed")); fail("Duplicate key must fail") }
            catch (_: android.database.sqlite.SQLiteConstraintException) { /* expected */ }
            assertEquals("{}", database.localDao().operation("owner-a", "SUBMIT", "key")!!.payloadJson)
        } finally { database.close() }
    }
}
