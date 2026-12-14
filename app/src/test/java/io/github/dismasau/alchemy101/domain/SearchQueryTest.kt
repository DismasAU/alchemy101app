package io.github.dismasau.alchemy101.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SearchQueryTest {
    @Test
    fun `each word becomes a prefix term`() {
        assertEquals("chick* brea*", SearchQuery.toMatch("Chick brea"))
        assertEquals("milk*", SearchQuery.toMatch("  milk "))
    }

    @Test
    fun `punctuation and full-text operators are neutralised`() {
        assertEquals("weet* bix*", SearchQuery.toMatch("Weet-Bix"))
        assertEquals("a* or* b*", SearchQuery.toMatch("a OR \"b\"*"))
        assertEquals("2* milk*", SearchQuery.toMatch("2% milk"))
    }

    @Test
    fun `blank input has nothing to match`() {
        assertNull(SearchQuery.toMatch(""))
        assertNull(SearchQuery.toMatch("  -- "))
    }
}
