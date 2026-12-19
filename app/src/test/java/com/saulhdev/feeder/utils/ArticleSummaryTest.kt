package com.saulhdev.feeder.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ArticleSummaryTest {
    @Test fun usesExistingSmryReaderForPublicArticles() {
        assertEquals(
            "https://smry.ai/https://example.org/news/hello%20world?id=1",
            articleSummaryUrl("https://example.org/news/hello%20world?id=1#fragment"),
        )
    }

    @Test fun rejectsUnsupportedAndCredentialBearingUrls() {
        assertNull(articleSummaryUrl("file:///data/local/article.html"))
        assertNull(articleSummaryUrl("https://user:pass@example.org/article"))
        assertNull(articleSummaryUrl("https://server.local/article"))
        assertNull(articleSummaryUrl("http://127.0.0.1/article"))
        assertNull(articleSummaryUrl(null))
    }
}
