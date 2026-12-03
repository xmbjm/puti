package io.legado.app.model.webBook

import io.legado.app.data.entities.SearchBook
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class SearchBookMergeTest {

    @Test
    fun mergesSameTitleAndAuthorWithinEachRankAndSortsBySourceCount() = runBlocking {
        val exact = book("exact", "仙逆", "耳根", origin = "source-a")
        val tagged = book("tagged", "另一部", "作者乙", kind = "玄幻,仙逆", origin = "source-b")
        val partial = book("partial", "仙逆后传", "作者丙", origin = "source-c")
        val unrelated = book("other", "别的书", "作者丁", origin = "source-d")
        val extraExact = book("exact-2", "旁篇", "仙逆", origin = "source-f")

        val results = mergeSearchBooks(
            existing = listOf(exact, tagged, partial, unrelated),
            incoming = listOf(
                book("exact-copy", "仙逆", "耳根", origin = "source-e"),
                book("tagged-copy", "另一部", "作者乙", kind = "玄幻,仙逆", origin = "source-g"),
                book("partial-copy", "仙逆后传", "作者丙", origin = "source-h"),
                extraExact,
            ),
            key = "仙逆",
        )

        assertEquals(listOf("exact", "exact-2", "tagged", "partial", "other"), results.map { it.bookUrl })
        assertEquals(linkedSetOf("source-a", "source-e"), exact.origins)
        assertEquals(linkedSetOf("source-b", "source-g"), tagged.origins)
        assertEquals(linkedSetOf("source-c", "source-h"), partial.origins)
        assertSame(extraExact, results[1])
    }

    @Test
    fun addsIncomingOriginToEveryPreviouslyDuplicatedMatch() = runBlocking {
        val first = book("first", "仙逆", "耳根", origin = "source-a")
        val second = book("second", "仙逆", "耳根", origin = "source-b")

        val results = mergeSearchBooks(
            existing = listOf(first, second),
            incoming = listOf(book("incoming", "仙逆", "耳根", origin = "source-c")),
            key = "仙逆",
        )

        assertEquals(listOf("first", "second"), results.map { it.bookUrl })
        assertEquals(linkedSetOf("source-a", "source-c"), first.origins)
        assertEquals(linkedSetOf("source-b", "source-c"), second.origins)
    }

    @Test
    fun precisionSearchKeepsNonMatchingBooksInAReversibleOtherBucket() = runBlocking {
        val tagged = book("tagged", "闲书", "作者", kind = "仙逆", origin = "source-a")
        val unrelated = book("other", "闲书乙", "作者乙", origin = "source-b")

        val results = mergeSearchBooks(emptyList(), listOf(tagged, unrelated), key = "仙逆")
        val groups = groupSearchBooks(results, "仙逆")

        assertEquals(listOf("tagged", "other"), results.map { it.bookUrl })
        assertEquals(listOf("tagged"), groups.primary.map { it.bookUrl })
        assertEquals(listOf("other"), groups.other.map { it.bookUrl })
        assertEquals(results, groups.primary + groups.other)
        assertEquals(groups.primary, groupSearchBooks(groups.primary + groups.other, "仙逆").primary)
    }

    @Test
    fun rejectsOnlyBlankTitleDetailUrlOrSourceAndKeepsMissingOptionalMetadata() = runBlocking {
        val incompleteButPlausible = book("valid", "仙逆番外", "", origin = "source-a").apply {
            coverUrl = null
            intro = null
            kind = null
            wordCount = null
        }
        val plausibleOther = book("other", "新书暂未分类", "", origin = "source-b").apply {
            coverUrl = null
            intro = null
            kind = null
            wordCount = null
        }
        val invalidTitle = book("blank-title", "   ", "作者", origin = "source-c")
        val invalidUrl = book(" ", "书名存在但没有详情链接", "作者", origin = "source-d")
        val invalidSource = book("no-source", "有标题和链接但无来源", "作者", origin = "  ")

        val results = mergeSearchBooks(
            emptyList(),
            listOf(incompleteButPlausible, plausibleOther, invalidTitle, invalidUrl, invalidSource),
            key = "仙逆",
        )
        val groups = groupSearchBooks(results, "仙逆")

        assertEquals(listOf("valid", "other"), results.map { it.bookUrl })
        assertEquals(listOf("valid"), groups.primary.map { it.bookUrl })
        assertEquals(listOf("other"), groups.other.map { it.bookUrl })
        assertEquals(results, groups.primary + groups.other)
    }

    private fun book(
        url: String,
        name: String,
        author: String,
        kind: String? = null,
        origin: String,
    ) = SearchBook(
        bookUrl = url,
        name = name,
        author = author,
        kind = kind,
        origin = origin,
    )
}
