package com.logoforge.app.core

import java.security.MessageDigest

/**
 * cert2 证书摘要检查。
 *
 *  * OID 2.16.886.2454.2.4 = SHA-256(该段 512 字节头部)，已逐字节验证
 *  * OID 2.16.886.2454.2.1 = 32 字节镜像摘要，厂商自定义算法
 *
 * 本工具只做“是否仍然匹配”的诊断，绝不重签证书。
 */
object Cert {

    private val OID_PREFIX = byteArrayOf(0x06, 0x07, 0x60, 0x86.toByte(), 0x76, 0x93.toByte(), 0x16, 0x02)

    data class CertReport(
        val imageDigest: ByteArray?,
        val headerDigest: ByteArray?,
        val headerOk: Boolean,
        val payloadOk: Boolean
    )

    fun extractDigests(cert2: ByteArray): Map<Int, ByteArray> {
        val out = LinkedHashMap<Int, ByteArray>()
        var i = 0
        while (true) {
            val j = indexOf(cert2, OID_PREFIX, i)
            if (j < 0) break
            val suffixOff = j + OID_PREFIX.size
            if (suffixOff >= cert2.size) break
            val oidLast = cert2[suffixOff].toInt() and 0xFF
            val k = suffixOff + 1
            if (k + 3 + 32 <= cert2.size &&
                cert2[k] == 0x03.toByte() &&
                cert2[k + 1] == 0x21.toByte() &&
                cert2[k + 2] == 0x00.toByte()
            ) {
                out[oidLast] = cert2.copyOfRange(k + 3, k + 3 + 32)
            }
            i = suffixOff
        }
        return out
    }

    fun analyze(header: ByteArray, payload: ByteArray, cert2: ByteArray): CertReport {
        val digests = extractDigests(cert2)
        val image = digests[0x01]
        val hdr = digests[0x04]
        val headerOk = hdr != null && sha256(header).contentEquals(hdr)
        val payloadOk = image != null && sha256(payload).contentEquals(image)
        return CertReport(image, hdr, headerOk, payloadOk)
    }

    fun sha256(data: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(data)

    fun hex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it) }

    private fun indexOf(haystack: ByteArray, needle: ByteArray, from: Int): Int {
        if (needle.isEmpty()) return -1
        val last = haystack.size - needle.size
        var i = from
        while (i <= last) {
            var k = 0
            while (k < needle.size && haystack[i + k] == needle[k]) k++
            if (k == needle.size) return i
            i++
        }
        return -1
    }
}
