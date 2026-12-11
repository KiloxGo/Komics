package com.kiloxgo.komics

import android.util.LruCache
import androidx.compose.runtime.mutableStateMapOf
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import java.io.IOException

/** 推荐页和分类页按来源分别加载、分别报错，切换标签时不重新请求。 */
internal class SourceFeed<T>(private val load: suspend (OnlineSource) -> T) {
    val results = mutableStateMapOf<String, SourceResult<T>>()

    suspend fun refresh(sources: List<OnlineSource>, onlyFailed: Boolean = false) = coroutineScope {
        sources.filter { source ->
            val current = results[source.id]
            if (onlyFailed) current is SourceResult.Problem else current == null || current is SourceResult.Problem
        }.map { source ->
            results[source.id] = SourceResult.Loading
            async {
                results[source.id] = try {
                    SourceResult.Ready(load(source))
                } catch (error: IOException) {
                    SourceResult.Problem(error.message ?: "加载失败")
                } catch (error: RuntimeException) {
                    SourceResult.Problem(error.message ?: "加载失败")
                }
            }
        }.forEach { it.await() }
    }

    fun clear(sourceId: String) {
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
        details.evictAll()
    }

    private val details = LruCache<String, OnlineDetail>(40)

    fun cachedDetail(book: OnlineBook): OnlineDetail? = details.get(book.key)

    suspend fun detail(book: OnlineBook): OnlineDetail {
        details.get(book.key)?.let { return it }
        val source = Sources.get(book.source) ?: throw IOException("这个来源已不可用")
        val detail = source.detail(book.id)
        // 详情页有时缺少列表里已有的封面或作者，用列表数据补齐。
        val merged = detail.copy(book = detail.book.copy(
            cover = detail.book.cover ?: book.cover,
            author = detail.book.author.ifBlank { book.author },
        ))
        details.put(book.key, merged)
        return merged
    }
}
