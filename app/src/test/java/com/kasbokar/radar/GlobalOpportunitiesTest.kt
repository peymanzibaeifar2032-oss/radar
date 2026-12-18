package com.kasbokar.radar

import com.kasbokar.radar.research.GlobalOpportunities as G
import org.junit.Assert.*
import org.junit.Test

class GlobalOpportunitiesTest {
    private val sample = """
      {"ok":true,"updatedAt":1700000000000,"updatedAtFa":"x","items":[
        {"id":"a","sourceUrl":"https://a.example/job","titleFa":"فرصت الف","score":40,"countryCode":"DE","perksFa":["بازاریابی"],
         "contacts":[{"type":"source","label":"مشاهده آگهی در کروم","url":"https://a.example/job"},{"type":"x","label":"بد","url":"javascript:alert(1)"}]},
        {"id":"b","sourceUrl":"https://b.example/job","titleFa":"فرصت ب","score":80,"countryCode":"AE","payStated":true,"payFa":"۷۰ درصد","perksFa":["اقامت","ویزا","تجهیزات"],
         "contacts":[{"type":"email","label":"ایمیل","url":"mailto:jobs@b.example"},{"type":"phone","label":"تماس","url":"tel:+971501234567"},{"type":"y","label":"بد","url":"intent://evil"}]},
        {"id":"c","sourceUrl":"javascript:alert(1)","titleFa":"بد","score":99},
        {"id":"d","sourceUrl":"https://b.example/job/","titleFa":"تکراری","score":10}
      ]}
    """.trimIndent()

    @Test fun parsesSortsAndDropsUnsafe() {
        val l = G.parse(sample)
        assertEquals(listOf("b", "a"), l.items.map { it.id })
        val b = l.items[0]
        assertTrue(b.contacts.any { it.url == "mailto:jobs@b.example" })
        assertTrue(b.contacts.any { it.url.startsWith("tel:") })
        assertTrue(l.items.all { o -> o.contacts.all { G.safeLink(it.url) != null } })
        assertTrue(l.items[1].contacts.none { it.url.startsWith("javascript") })
        assertEquals("https://a.example/job", l.items[1].contacts[0].url)
    }

    @Test fun linkValidation() {
        for (ok in listOf("https://x.com/a", "http://x.com", "mailto:a@b.com", "tel:+9821123456")) assertNotNull(ok, G.safeLink(ok))
        for (bad in listOf("javascript:alert(1)", "JAVASCRIPT:alert(1)", "data:text/html,x", "intent://x", "file:///sdcard", "https://", "mailto:nobody", "tel:12", "", null, "https://a b.com")) assertNull(bad, G.safeLink(bad))
    }

    @Test fun dailyFreshness() {
        val now = 1_700_000_000_000L
        assertTrue(G.isStale(0, now))
        assertFalse(G.isStale(now - 23 * 3600_000L, now))
        assertTrue(G.isStale(now - 24 * 3600_000L, now))
    }

    @Test fun filters() {
        val l = G.parse(sample).items
        assertEquals(listOf("b"), G.filter(l, "pay").map { it.id })
        assertEquals("b", G.filter(l, "perks").first().id)
        assertEquals(listOf("b"), G.filter(l, "country").map { it.id })
        assertEquals("b", G.filter(l, "all").first().id)
    }

    @Test fun errorReplyThrows() {
        try { G.parse("""{"ok":false,"message":"خطا"}"""); fail() } catch (e: IllegalStateException) { assertEquals("خطا", e.message) }
    }
}
