package io.legado.app.model.webBook

import io.legado.app.constant.AppConst
import io.legado.app.constant.AppLog
import io.legado.app.data.appDb
import io.legado.app.data.entities.BOOK_SOURCE_QUERY_CHUNK_SIZE
import io.legado.app.data.entities.BookSourcePart
import io.legado.app.data.entities.SearchBook
import io.legado.app.data.entities.isSearchableSource
import io.legado.app.data.entities.prioritizeByResponseTime
import io.legado.app.data.entities.searchSourceBatches
import io.legado.app.data.entities.toBookSource
import io.legado.app.exception.NoStackTraceException
import io.legado.app.help.config.AppConfig
import io.legado.app.ui.book.search.SearchScope
import io.legado.app.utils.mapParallelSafe
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExecutorCoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.min

class SearchModel(private val scope: CoroutineScope, private val callBack: CallBack) {
    val threadCount = AppConfig.threadCount
    private var searchPool: ExecutorCoroutineDispatcher? = null
    private var mSearchId = 0L
    private var searchPage = 1
    private var searchKey: String = ""
    private var bookSourceParts = emptyList<BookSourcePart>()
    private var searchBooks = arrayListOf<SearchBook>()
    private val pageOwner = SearchPageOwner()
    private var workingState = MutableStateFlow(true)
    private val activeProgress = AtomicReference<SearchProgressReporter?>()


    private fun initSearchPool() {
        searchPool?.close()
        searchPool = Executors
            .newFixedThreadPool(min(threadCount, AppConst.MAX_THREAD)).asCoroutineDispatcher()
    }

    fun search(searchId: Long, key: String) {
        synchronized(pageOwner) {
            if (searchId == mSearchId && pageOwner.isRunning()) return
            if (searchId != mSearchId) {
                if (key.isEmpty()) {
                    return
                }
                searchKey = key
                if (mSearchId != 0L) {
                    close()
                }
                searchBooks.clear()
                bookSourceParts = callBack.getSearchScope().getBookSourceParts().prioritizeByResponseTime()
                if (bookSourceParts.isEmpty()) {
                    callBack.onSearchCancel(NoStackTraceException("启用书源为空"))
                    return
                }
                mSearchId = searchId
                searchPage = 1
                initSearchPool()
            } else {
                searchPage++
            }
            startSearch()
        }
    }

    private fun startSearch() {
        var hasMore = false
        val sourceParts = bookSourceParts
        val key = searchKey
        val page = searchPage
        val startedAt = System.currentTimeMillis()
        var loadedSourceCount = 0
        var sourcesWithResults = 0
        var resultBatchCount = 0
        var rawBookCount = 0
        var attemptedSourceCount = 0
        var skippedNoSearchUrlCount = 0
        var missingSourceCount = 0
        var emptySourceCount = 0
        var failedSourceCount = 0
        val failureKinds = linkedMapOf<String, Int>()
        val sourceOutcomeLock = Any()
        var firstNonEmptyResult = true
        var firstResultCallbackElapsedMs: Long? = null
        var firstResultDbWriteCompleteElapsedMs: Long? = null
        val progress = SearchProgressReporter(sourceParts.size, callBack::onSearchProgress)
        activeProgress.getAndSet(progress)?.cancel()
        val job = scope.launch(searchPool!!, start = CoroutineStart.LAZY) {
            flow {
                val batches = sourceParts.searchSourceBatches(
                    initialBatchSize = min(threadCount.coerceAtLeast(1), AppConst.MAX_THREAD),
                    batchSize = BOOK_SOURCE_QUERY_CHUNK_SIZE
                )
                // Resolve the warm-start sources with one Room query, as in the
                // original chunk path. Per-source reads can serialize behind Room work.
                val initialSourcesByUrl = batches.initial.toBookSource().associateBy { it.bookSourceUrl }
                loadedSourceCount += initialSourcesByUrl.size
                for (bookSourcePart in batches.initial) {
                    val source = initialSourcesByUrl[bookSourcePart.bookSourceUrl]
                    if (source == null) {
                        missingSourceCount++
                        if (currentCoroutineContext().isActive) progress.completeOne()
                    } else if (!source.isSearchableSource()) {
                        skippedNoSearchUrlCount++
                        if (currentCoroutineContext().isActive) progress.completeOne()
                    } else {
                        attemptedSourceCount++
                        emit(source)
                    }
                    workingState.first { it }
                }
                for (sourceBatch in batches.remaining) {
                    val sourcesByUrl = sourceBatch.toBookSource().associateBy { it.bookSourceUrl }
                    loadedSourceCount += sourcesByUrl.size
                    for (bookSourcePart in sourceBatch) {
                        val source = sourcesByUrl[bookSourcePart.bookSourceUrl]
                        if (source == null) {
                            missingSourceCount++
                            if (currentCoroutineContext().isActive) {
                                progress.completeOne()
                            }
                        } else if (!source.isSearchableSource()) {
                            skippedNoSearchUrlCount++
                            if (currentCoroutineContext().isActive) progress.completeOne()
                        } else {
                            attemptedSourceCount++
                            emit(source)
                        }
                        workingState.first { it }
                    }
                }
            }.onStart {
                progress.start(callBack::onSearchStart)
            }.mapParallelSafe(threadCount) { source ->
                try {
                    val items = withTimeout(30000L) {
                        WebBook.searchBookAwait(source, key, page)
                            .filter(::isStructurallyValidSearchBook)
                    }
                    if (items.isEmpty()) {
                        synchronized(sourceOutcomeLock) { emptySourceCount++ }
                    }
                    items
                } catch (error: Throwable) {
                    currentCoroutineContext().ensureActive()
                    synchronized(sourceOutcomeLock) {
                        failedSourceCount++
                        val kind = error.javaClass.simpleName.ifBlank { "Unknown" }
                        failureKinds[kind] = (failureKinds[kind] ?: 0) + 1
                    }
                    emptyList<SearchBook>()
                } finally {
                    if (currentCoroutineContext().isActive) {
                        progress.completeOne()
                    }
                }
            }.onEach { items ->
                for (book in items) {
                    book.releaseHtmlData()
                }
                hasMore = hasMore || items.isNotEmpty()
                if (items.isNotEmpty()) {
                    sourcesWithResults++
                    resultBatchCount++
                    rawBookCount += items.size
                    mergeItems(items, key)
                    currentCoroutineContext().ensureActive()
                    if (firstNonEmptyResult) {
                        firstNonEmptyResult = false
                        callBack.onSearchSuccessFirst(searchBooks)
                        firstResultCallbackElapsedMs = System.currentTimeMillis() - startedAt
                    } else {
                        callBack.onSearchSuccess(searchBooks)
                    }
                    appDb.searchBookDao.insert(*items.toTypedArray())
                    if (firstResultDbWriteCompleteElapsedMs == null) {
                        firstResultDbWriteCompleteElapsedMs = System.currentTimeMillis() - startedAt
                    }
                }
            }.onCompletion { error ->
                val context = currentCoroutineContext()
                pageOwner.complete(context[Job]) {
                    val outcomeSummary = synchronized(sourceOutcomeLock) {
                        "empty=$emptySourceCount, failed=$failedSourceCount, " +
                                "failureKinds=${failureKinds.toSortedMap().entries.joinToString("|") { "${it.key}:${it.value}" }}"
                    }
                    AppLog.put(
                        "搜书统计 candidates=${sourceParts.size}, loaded=$loadedSourceCount, " +
                                "missing=$missingSourceCount, noSearchUrl=$skippedNoSearchUrlCount, " +
                                "attempted=$attemptedSourceCount, $outcomeSummary, " +
                        "sourcesWithResults=$sourcesWithResults, resultBatches=$resultBatchCount, " +
                                "rawBooks=$rawBookCount, firstResultCallbackElapsedMs=${firstResultCallbackElapsedMs ?: -1}, " +
                                "firstResultDbWriteCompleteElapsedMs=${firstResultDbWriteCompleteElapsedMs ?: -1}, " +
                                "elapsedMs=${System.currentTimeMillis() - startedAt}"
                    )
                    when {
                        error == null -> progress.finish {
                            callBack.onSearchFinish(searchBooks.isEmpty(), hasMore)
                        }
                        context.isActive -> progress.finish {
                            callBack.onSearchCancel()
                        }
                        else -> progress.cancel()
                    }
                    activeProgress.compareAndSet(progress, null)
                }
            }.catch {
                AppLog.put("书源搜索出错\n${it.localizedMessage}", it)
            }.collect()
        }
        check(pageOwner.register(job))
        job.start()
    }

    private suspend fun mergeItems(newDataS: List<SearchBook>, key: String) {
        if (newDataS.isNotEmpty()) {
            searchBooks = mergeSearchBooks(searchBooks, newDataS, key)
        }
    }

    fun pause() {
        workingState.value = false
    }

    fun resume() {
        workingState.value = true
    }

    fun cancelSearch() {
        close()
        callBack.onSearchCancel()
    }

    fun close() {
        synchronized(pageOwner) {
            activeProgress.getAndSet(null)?.cancel()
            pageOwner.cancel()?.cancel()
            searchPool?.close()
            searchPool = null
            mSearchId = 0L
        }
    }

    interface CallBack {
        fun getSearchScope(): SearchScope
        fun onSearchStart()
        fun onSearchProgress(searched: Int, total: Int)
        fun onSearchSuccess(searchBooks: List<SearchBook>)
        fun onSearchSuccessFirst(searchBooks: List<SearchBook>) {
            onSearchSuccess(searchBooks)
        }
        fun onSearchFinish(isEmpty: Boolean, hasMore: Boolean)
        fun onSearchCancel(exception: Throwable? = null)
    }

}

internal fun isStructurallyValidSearchBook(book: SearchBook): Boolean =
    book.name.isNotBlank() && book.bookUrl.isNotBlank() && book.origin.isNotBlank()

internal data class SearchBookGroups(
    val primary: List<SearchBook>,
    val other: List<SearchBook>,
)

internal fun groupSearchBooks(books: List<SearchBook>, key: String): SearchBookGroups {
    val primary = ArrayList<SearchBook>()
    val other = ArrayList<SearchBook>()
    for (book in books) {
        if (book.name == key || book.author == key || book.kind?.contains(key) == true ||
            book.name.contains(key) || book.author.contains(key)
        ) {
            primary.add(book)
        } else {
            other.add(book)
        }
    }
    return SearchBookGroups(primary, other)
}

internal suspend fun mergeSearchBooks(
    existing: List<SearchBook>,
    incoming: List<SearchBook>,
    key: String,
): ArrayList<SearchBook> {
    val exact = SearchBookMergeBucket()
    val tagged = SearchBookMergeBucket()
    val contains = SearchBookMergeBucket()
    val other = SearchBookMergeBucket()

    fun bucketFor(book: SearchBook): SearchBookMergeBucket = when {
        book.name == key || book.author == key -> exact
        book.kind?.contains(key) == true -> tagged
        book.name.contains(key) || book.author.contains(key) -> contains
        else -> other
    }

    existing.forEach { book ->
        currentCoroutineContext().ensureActive()
        if (isStructurallyValidSearchBook(book)) bucketFor(book).addExisting(book)
    }
    incoming.forEach { book ->
        currentCoroutineContext().ensureActive()
        if (isStructurallyValidSearchBook(book)) bucketFor(book).addOrMerge(book)
    }

    currentCoroutineContext().ensureActive()
    exact.books.sortByDescending { it.origins.size }
    val result = ArrayList<SearchBook>(
        exact.books.size + tagged.books.size + contains.books.size + other.books.size
    )
    result.addAll(exact.books)
    result.addAll(tagged.books.sortedByDescending { it.origins.size })
    result.addAll(contains.books.sortedByDescending { it.origins.size })
    result.addAll(other.books)
    currentCoroutineContext().ensureActive()
    return result
}

private class SearchBookMergeBucket {
    val books = arrayListOf<SearchBook>()
    private val byNameAndAuthor = HashMap<Pair<String, String>, MutableList<SearchBook>>()

    fun addExisting(book: SearchBook) {
        books.add(book)
        val identity = book.name to book.author
        byNameAndAuthor.getOrPut(identity) { arrayListOf() }.add(book)
    }

    fun addOrMerge(book: SearchBook) {
        val identity = book.name to book.author
        val existingBooks = byNameAndAuthor[identity]
        if (existingBooks == null) {
            books.add(book)
            byNameAndAuthor[identity] = arrayListOf(book)
        } else {
            existingBooks.forEach { it.addOrigin(book.origin) }
        }
    }
}

internal class SearchPageOwner {
    private var owner: Job? = null

    @Synchronized
    fun isRunning(): Boolean = owner != null

    @Synchronized
    fun register(job: Job): Boolean {
        if (owner != null) return false
        owner = job
        return true
    }

    @Synchronized
    fun complete(job: Job?, onComplete: () -> Unit): Boolean {
        if (job == null || owner !== job) return false
        owner = null
        onComplete()
        return true
    }

    @Synchronized
    fun cancel(): Job? {
        val job = owner
        owner = null
        return job
    }
}

internal class SearchProgressReporter(
    total: Int,
    private val onProgress: (searched: Int, total: Int) -> Unit,
) {
    private val total = total.coerceAtLeast(0)
    private var completed = 0
    private var active = true
    private var started = false

    @Synchronized
    fun start(onStart: () -> Unit = {}) {
        if (!active || started) return
        started = true
        onStart()
        onProgress(0, total)
    }

    @Synchronized
    fun completeOne() {
        if (!active || !started || completed >= total) return
        completed++
        onProgress(completed, total)
    }

    @Synchronized
    fun finish(onFinish: () -> Unit) {
        if (!active || !started) return
        active = false
        onFinish()
    }

    @Synchronized
    fun cancel() {
        active = false
    }
}
