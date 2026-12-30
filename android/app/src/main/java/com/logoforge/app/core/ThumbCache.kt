package com.logoforge.app.core

import android.graphics.Bitmap
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/** 帧缩略图缓存：按需解压 / 抽样，限制并发，避免 219 帧同时解压把内存打爆。 */
class ThumbCache(private val maxSide: Int = 288) {

    private val cache = object : LruCache<Long, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: Long, value: Bitmap): Int = value.byteCount
    }
    private val gate = Semaphore(2)

    private fun key(seg: Int, idx: Int): Long = (seg.toLong() shl 32) or idx.toLong()

    suspend fun get(doc: LogoDocument, seg: Int, idx: Int): Bitmap? = withContext(Dispatchers.Default) {
        cache.get(key(seg, idx))?.let { return@withContext it }
        gate.withPermit {
            cache.get(key(seg, idx))?.let { return@withPermit it }
            runCatching {
                val (raw, w, h) = doc.decodeFrame(seg, idx)
                Media.rawToThumb(raw, w, h, maxSide)
            }.getOrNull()?.also { cache.put(key(seg, idx), it) }
        }
    }

    /** 大图预览（选中帧）。 */
    suspend fun preview(doc: LogoDocument, seg: Int, idx: Int): Bitmap? = withContext(Dispatchers.Default) {
        runCatching {
            val (raw, w, h) = doc.decodeFrame(seg, idx)
            Media.rawToThumb(raw, w, h, 900)
        }.getOrNull()
    }

    fun clear() = cache.evictAll()
}
