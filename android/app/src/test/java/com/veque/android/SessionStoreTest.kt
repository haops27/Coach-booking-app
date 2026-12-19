package com.veque.android

import com.veque.android.core.session.Principal
import com.veque.android.core.session.SessionStore
import org.junit.Assert.*
import org.junit.Test

class SessionStoreTest {
    @Test fun logoutAndLoginRejectOldResponseEvenForSameUser() {
        val store = SessionStore()
        val user = Principal("id-a", "subject-a", "Khách A")
        store.login(user, "test-token")
        val before = store.capture()
        store.logout()
        store.login(user, "new-token")
        var published = false
        assertFalse(store.publishIfCurrent(before.stamp) { published = true })
        assertFalse(published)
        assertTrue(store.isCurrent(store.capture().stamp))
        assertFalse(store.capture().toString().contains("new-token"))
    }
    @Test fun anotherAccountCannotReuseOldStamp() {
        val store = SessionStore()
        store.login(Principal("a", "a", "A"), "token-a")
        val old = store.capture().stamp
        store.login(Principal("b", "b", "B"), "token-b")
        assertFalse(store.isCurrent(old))
        assertEquals("b", store.currentPrincipal.value?.authSubject)
        store.logout()
        assertNull(store.currentPrincipal.value)
    }
}
