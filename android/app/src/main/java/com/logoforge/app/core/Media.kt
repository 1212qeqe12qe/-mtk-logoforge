package com.logoforge.app.core

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import java.io.ByteArrayOutputStream

/** SAF 文件读写与位图转换。 */
object Media {

    fun displayName(ctx: Context, uri: Uri): String {
        runCatching {
            ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) return c.getString(idx) ?: "未知文件"
                }
            }
        }
        return uri.lastPathSegment ?: "未知文件"
    }

    fun readAllBytes(ctx: Context, uri: Uri): ByteArray {
        val resolver = ctx.contentResolver
        val declared = runCatching {
            resolver.openAssetFileDescriptor(uri, "r")?.use { it.length }
        }.getOrNull() ?: -1L

        if (declared in 1..Int.MAX_VALUE.toLong()) {
            val out = ByteArray(declared.toInt())
            resolver.openInputStream(uri)?.use { input ->
                var read = 0
                while (read < out.size) {
                    val n = input.read(out, read, out.size - read)
                    if (n <= 0) break
                    read += n
                }
                if (read > 0 && read < out.size) return out.copyOf(read)
                if (read == out.size) return out
            }
        }

        val buffer = ByteArrayOutputStream()
        resolver.openInputStream(uri)?.use { input ->
            val chunk = ByteArray(1 shl 16)
            while (true) {
                val n = input.read(chunk)
                if (n <= 0) break
                buffer.write(chunk, 0, n)
            }
        } ?: throw FormatException("无法读取该文件")
        return buffer.toByteArray()
    }

    /**
     * 直接写入公共下载目录，返回实际文件名。
     * 不走 SAF 的“另存为”，避免系统按 MIME 把 .img 改成 .bin。
     */
    fun saveToDownloads(ctx: Context, displayName: String, data: ByteArray): String {
        val resolver = ctx.contentResolver
        val pending = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, displayName)
            put(MediaStore.Downloads.MIME_TYPE, "application/octet-stream")
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, pending)
            ?: throw FormatException("无法在下载目录创建文件")
        try {
            resolver.openOutputStream(uri)?.use { out ->
                out.write(data)
                out.flush()
            } ?: throw FormatException("无法写入下载目录")
            val done = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
            resolver.update(uri, done, null, null)
        } catch (t: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            throw t
        }
        return displayName
    }

    fun decodeBounds(ctx: Context, uri: Uri): Pair<Int, Int> {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
        if (opts.outWidth <= 0 || opts.outHeight <= 0) throw FormatException("无法解析该图片")
        return opts.outWidth to opts.outHeight
    }

    /** 解码成 maxSide 以内的预览位图。 */
    fun loadScaled(ctx: Context, uri: Uri, maxSide: Int): Bitmap {
        val (w, h) = decodeBounds(ctx, uri)
        var sample = 1
        while (w / (sample * 2) >= maxSide && h / (sample * 2) >= maxSide) sample *= 2
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            ?: throw FormatException("无法解码该图片")
    }

    /**
     * 解码并缩放到目标帧尺寸（等比 contain，黑底填充）。
     * 尺寸完全一致时直接返回原图，避免多余拷贝。
     */
    fun loadContain(ctx: Context, uri: Uri, targetW: Int, targetH: Int): Bitmap {
        val (w, h) = decodeBounds(ctx, uri)
        var sample = 1
        while (w / (sample * 2) >= targetW && h / (sample * 2) >= targetH) sample *= 2
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            ?: throw FormatException("无法解码该图片")
        if (decoded.width == targetW && decoded.height == targetH) return decoded

        val target = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(target)
        canvas.drawColor(Color.BLACK)
        val scale = minOf(targetW.toFloat() / decoded.width, targetH.toFloat() / decoded.height)
        val dw = decoded.width * scale
        val dh = decoded.height * scale
        val left = (targetW - dw) / 2f
        val top = (targetH - dh) / 2f
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        canvas.drawBitmap(
            decoded,
            Rect(0, 0, decoded.width, decoded.height),
            RectF(left, top, left + dw, top + dh),
            paint
        )
        if (decoded !== target) decoded.recycle()
        return target
    }

    /** 位图转 BGRA8888（透明像素合成到黑底，Alpha 置 0xFF）。 */
    fun bitmapToBgra(bmp: Bitmap): ByteArray {
        val w = bmp.width
        val h = bmp.height
        val out = ByteArray(w * h * 4)
        val row = IntArray(w)
        var o = 0
        for (y in 0 until h) {
            bmp.getPixels(row, 0, w, 0, y, w, 1)
            for (x in 0 until w) {
                val c = row[x]
                val a = (c ushr 24) and 0xFF
                var r = (c shr 16) and 0xFF
                var g = (c shr 8) and 0xFF
                var b = c and 0xFF
                if (a != 255) {
                    r = r * a / 255
                    g = g * a / 255
                    b = b * a / 255
                }
                out[o] = b.toByte()
                out[o + 1] = g.toByte()
                out[o + 2] = r.toByte()
                out[o + 3] = 0xFF.toByte()
                o += 4
            }
        }
        return out
    }

    /** 原始 BGRA 帧直接抽样成缩略图，不创建全尺寸位图。 */
    fun rawToThumb(raw: ByteArray, w: Int, h: Int, maxSide: Int): Bitmap {
        val scale = minOf(maxSide.toFloat() / w, maxSide.toFloat() / h, 1f)
        val tw = maxOf(1, (w * scale).toInt())
        val th = maxOf(1, (h * scale).toInt())
        val ints = IntArray(tw * th)
        val sx = w.toFloat() / tw
        val sy = h.toFloat() / th
        var i = 0
        for (y in 0 until th) {
            val srcY = minOf(h - 1, (y * sy).toInt())
            val rowBase = srcY * w
            for (x in 0 until tw) {
                val srcX = minOf(w - 1, (x * sx).toInt())
                val o = (rowBase + srcX) * 4
                val b = raw[o].toInt() and 0xFF
                val g = raw[o + 1].toInt() and 0xFF
                val r = raw[o + 2].toInt() and 0xFF
                ints[i++] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return Bitmap.createBitmap(ints, tw, th, Bitmap.Config.ARGB_8888)
    }
}
