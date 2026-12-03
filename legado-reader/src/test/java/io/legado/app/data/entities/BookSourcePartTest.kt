package io.legado.app.data.entities

import org.junit.Assert.assertEquals
import org.junit.Test

class BookSourcePartTest {

    @Test
    fun bookSourceUrlsAreSplitInto900ItemChunksWithoutLossOrReordering() {
        val parts = (0 until 1901).map { BookSourcePart(bookSourceUrl = "source-$it") }
        val chunks = parts.bookSourceKeyChunks()

        assertEquals(listOf(900, 900, 101), chunks.map { it.size })
        assertEquals((0 until 1901).map { "source-$it" }, chunks.flatten())
    }

    @Test
    fun duplicateUrlsAreQueriedOnceInTheFirstSeenOrder() {
        val parts = listOf(
            BookSourcePart(bookSourceUrl = "source-c"),
            BookSourcePart(bookSourceUrl = "source-a"),
            BookSourcePart(bookSourceUrl = "source-c"),
            BookSourcePart(bookSourceUrl = "source-b"),
        )

        assertEquals(
            listOf("source-c", "source-a", "source-b"),
            parts.bookSourceKeyChunks().flatten(),
        )
    }

    @Test
    fun searchWarmStartLeavesEveryRemainingSourceInOriginalOrder() {
        val parts = (0 until 1901).map { BookSourcePart(bookSourceUrl = "source-$it") }

        val batches = parts.searchSourceBatches(initialBatchSize = 9, batchSize = 900)

        assertEquals((0 until 9).map { "source-$it" }, batches.initial.map { it.bookSourceUrl })
        assertEquals(listOf(900, 900, 92), batches.remaining.map { it.size })
        assertEquals(
            (0 until 1901).map { "source-$it" },
            batches.initial.map { it.bookSourceUrl } + batches.remaining.flatten().map { it.bookSourceUrl },
        )
    }

    @Test
    fun warmStartFitsInOneBulkDaoQueryChunk() {
        val parts = (0 until 9).map { BookSourcePart(bookSourceUrl = "source-$it") }
        val batches = parts.searchSourceBatches(initialBatchSize = 9, batchSize = 900)

        assertEquals(1, batches.initial.bookSourceKeyChunks().size)
        assertEquals(9, batches.initial.bookSourceKeyChunks().single().size)
    }

    @Test
    fun emptySearchSourceListProducesNoBatches() {
        val batches = emptyList<BookSourcePart>().searchSourceBatches(initialBatchSize = 9, batchSize = 900)

        assertEquals(emptyList<BookSourcePart>(), batches.initial)
        assertEquals(emptyList<List<BookSourcePart>>(), batches.remaining)
    }

    @Test
    fun searchPriorityUsesMeasuredResponseTimeThenConfiguredOrder() {
        val parts = listOf(
            BookSourcePart(bookSourceUrl = "slow", customOrder = 0, respondTime = 5000),
            BookSourcePart(bookSourceUrl = "fast-late", customOrder = 9, respondTime = 300),
            BookSourcePart(bookSourceUrl = "fast-early", customOrder = 2, respondTime = 300),
        )

        assertEquals(
            listOf("fast-early", "fast-late", "slow"),
            parts.prioritizeByResponseTime().map { it.bookSourceUrl },
        )
    }

    @Test
    fun unknownResponseTimesFollowMeasuredSourcesAndKeepConfiguredOrder() {
        val parts = listOf(
            BookSourcePart(bookSourceUrl = "new-zero", customOrder = 99, respondTime = 0),
            BookSourcePart(bookSourceUrl = "measured-slow", customOrder = 20, respondTime = 5000),
            BookSourcePart(bookSourceUrl = "default", customOrder = 1, respondTime = 180000),
            BookSourcePart(bookSourceUrl = "measured-fast", customOrder = 30, respondTime = 250),
        )

        assertEquals(
            listOf("measured-fast", "measured-slow", "default", "new-zero"),
            parts.prioritizeByResponseTime().map { it.bookSourceUrl },
        )
    }

    @Test
    fun sourcesWithoutSearchUrlAreExcludedButJavaScriptSourcesRemainSearchable() {
        val sources = listOf(
            BookSource(bookSourceUrl = "no-search-url"),
            BookSource(bookSourceUrl = "web-search", searchUrl = "https://books.example/search"),
            BookSource(bookSourceUrl = "js-search", mainJs = "function searchBook() { return []; }")
        )

        assertEquals(
            listOf("web-search", "js-search"),
            sources.filter { it.isSearchableSource() }.map { it.bookSourceUrl },
        )
    }

    @Test
    fun loadedBookSourcesAreRestoredToSearchScopeOrderAndMissingRowsAreSkipped() {
        val requested = listOf(
            BookSourcePart(bookSourceUrl = "source-b"),
            BookSourcePart(bookSourceUrl = "missing"),
            BookSourcePart(bookSourceUrl = "source-a"),
        )
        val resolved = listOf(
            BookSource(bookSourceUrl = "source-a"),
            BookSource(bookSourceUrl = "source-b"),
        )

        assertEquals(
            listOf("source-b", "source-a"),
            requested.orderResolvedBookSources(resolved).map { it.bookSourceUrl },
        )
    }
}
