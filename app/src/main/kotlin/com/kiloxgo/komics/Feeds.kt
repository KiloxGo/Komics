package com.kiloxgo.komics

import android.util.LruCache
import androidx.compose.runtime.mutableStateMapOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import java.io.IOException

/** 推荐页和分类页按来源分别加载、分别报错，切换标签时不重新请求。 */
internal class SourceFeed<T>(private val load: suspend (OnlineSource) -> T) {
    val results = mutableStateMapOf<String, SourceResult<T>>()
    private val updatedAt = mutableMapOf<String, Long>()

    suspend fun refresh(sources: List<OnlineSource>, onlyFailed: Boolean = false) = coroutineScope {
        sources.filter { source ->
            val current = results[source.id]
            if (onlyFailed) current is SourceResult.Problem
            else current != SourceResult.Loading &&
                (current !is SourceResult.Ready || System.currentTimeMillis() - (updatedAt[source.id] ?: 0L) > 60_000)
        }.map { source ->
            async {
                results[source.id] = SourceResult.Loading
                results[source.id] = try {
                    SourceResult.Ready(load(source)).also { updatedAt[source.id] = System.currentTimeMillis() }
                } catch (cancelled: CancellationException) {
                    results.remove(source.id)
                    throw cancelled
                } catch (error: IOException) {
                    SourceResult.Problem(error.message ?: "加载失败")
                } catch (error: RuntimeException) {
                    SourceResult.Problem(error.message ?: "加载失败")
                }
            }
        }.forEach { it.await() }
    }

    fun clear(sourceId: String) {
        updatedAt.remove(sourceId)
        results.remove(sourceId)
    }
}

internal object Feeds {
    val home = SourceFeed { source -> source.home().map { it.copy(books = Blocking.filter(source.id, it.books)) } }
    val categories = SourceFeed { it.categories() }

    /** 登录或退出后，这个来源的内容要重新加载。 */
    fun invalidate(sourceId: String) {
        home.clear(sourceId)
        categories.clear(sourceId)
        details.snapshot().keys.filter { it.startsWith("$sourceId:") }.forEach { details.remove(it) }
        Sources.get(sourceId)?.invalidateCache()
    }

    private data class CachedDetail(val value: OnlineDetail, val updatedAt: Long)
    private val details = LruCache<String, CachedDetail>(40)

    fun cachedDetail(book: OnlineBook): OnlineDetail? = details.get(book.key)?.value

    suspend fun detail(book: OnlineBook, force: Boolean = false): OnlineDetail {
        if (!force) details.get(book.key)?.takeIf { System.currentTimeMillis() - it.updatedAt < 60_000 }
            ?.let { return it.value }
        val source = Sources.get(book.source) ?: throw IOException("这个来源已不可用")
        if (force) source.invalidateCache()
        val detail = source.detail(book.id)
        // 详情页有时缺少列表里已有的封面或作者，用列表数据补齐。
        val merged = detail.copy(book = detail.book.copy(
            cover = detail.book.cover ?: book.cover,
            author = detail.book.author.ifBlank { book.author },
        ))
        details.put(book.key, CachedDetail(merged, System.currentTimeMillis()))
        return merged
    }
}
