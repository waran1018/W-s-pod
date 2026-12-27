package com.wspod.player

/**
 * QQ QRC 歌词解密（移植自 music-lib 的 lyrics/qrc_des.go 与 lyrics/lyrics.go）。
 * 与标准 DES/TripleDES 不同：位序、S-box、轮函数均为 QQ 自定义。
 */
object QrcDes {
    private val qrcKey = "!@#)(*$%123ZXC!@!@#)(NHL".toByteArray(Charsets.UTF_8)
    private const val ENCRYPT = 1
    private const val DECRYPT = 0

    private val sBox: Array<IntArray> = arrayOf(
        intArrayOf(14, 4, 13, 1, 2, 15, 11, 8, 3, 10, 6, 12, 5, 9, 0, 7, 0, 15, 7, 4, 14, 2, 13, 1, 10, 6, 12, 11, 9, 5, 3, 8, 4, 1, 14, 8, 13, 6, 2, 11, 15, 12, 9, 7, 3, 10, 5, 0, 15, 12, 8, 2, 4, 9, 1, 7, 5, 11, 3, 14, 10, 0, 6, 13),
        intArrayOf(15, 1, 8, 14, 6, 11, 3, 4, 9, 7, 2, 13, 12, 0, 5, 10, 3, 13, 4, 7, 15, 2, 8, 15, 12, 0, 1, 10, 6, 9, 11, 5, 0, 14, 7, 11, 10, 4, 13, 1, 5, 8, 12, 6, 9, 3, 2, 15, 13, 8, 10, 1, 3, 15, 4, 2, 11, 6, 7, 12, 0, 5, 14, 9),
        intArrayOf(10, 0, 9, 14, 6, 3, 15, 5, 1, 13, 12, 7, 11, 4, 2, 8, 13, 7, 0, 9, 3, 4, 6, 10, 2, 8, 5, 14, 12, 11, 15, 1, 13, 6, 4, 9, 8, 15, 3, 0, 11, 1, 2, 12, 5, 10, 14, 7, 1, 10, 13, 0, 6, 9, 8, 7, 4, 15, 14, 3, 11, 5, 2, 12),
        intArrayOf(7, 13, 14, 3, 0, 6, 9, 10, 1, 2, 8, 5, 11, 12, 4, 15, 13, 8, 11, 5, 6, 15, 0, 3, 4, 7, 2, 12, 1, 10, 14, 9, 10, 6, 9, 0, 12, 11, 7, 13, 15, 1, 3, 14, 5, 2, 8, 4, 3, 15, 0, 6, 10, 10, 13, 8, 9, 4, 5, 11, 12, 7, 2, 14),
        intArrayOf(2, 12, 4, 1, 7, 10, 11, 6, 8, 5, 3, 15, 13, 0, 14, 9, 14, 11, 2, 12, 4, 7, 13, 1, 5, 0, 15, 10, 3, 9, 8, 6, 4, 2, 1, 11, 10, 13, 7, 8, 15, 9, 12, 5, 6, 3, 0, 14, 11, 8, 12, 7, 1, 14, 2, 13, 6, 15, 0, 9, 10, 4, 5, 3),
        intArrayOf(12, 1, 10, 15, 9, 2, 6, 8, 0, 13, 3, 4, 14, 7, 5, 11, 10, 15, 4, 2, 7, 12, 9, 5, 6, 1, 13, 14, 0, 11, 3, 8, 9, 14, 15, 5, 2, 8, 12, 3, 7, 0, 4, 10, 1, 13, 11, 6, 4, 3, 2, 12, 9, 5, 15, 10, 11, 14, 1, 7, 6, 0, 8, 13),
        intArrayOf(4, 11, 2, 14, 15, 0, 8, 13, 3, 12, 9, 7, 5, 10, 6, 1, 13, 0, 11, 7, 4, 9, 1, 10, 14, 3, 5, 12, 2, 15, 8, 6, 1, 4, 11, 13, 12, 3, 7, 14, 10, 15, 6, 8, 0, 5, 9, 2, 6, 11, 13, 8, 1, 4, 10, 7, 9, 5, 0, 15, 14, 2, 3, 12),
        intArrayOf(13, 2, 8, 4, 6, 15, 11, 1, 10, 9, 3, 14, 5, 0, 12, 7, 1, 15, 13, 8, 10, 3, 7, 4, 12, 5, 6, 11, 0, 14, 9, 2, 7, 11, 4, 1, 9, 12, 14, 2, 0, 6, 10, 13, 15, 3, 5, 8, 2, 1, 14, 7, 4, 10, 8, 13, 15, 12, 9, 0, 3, 5, 6, 11)
    )

    private fun bitNum(a: ByteArray, b: Int, c: Int): Int {
        val v = (a[(b / 32) * 4 + 3 - (b % 32) / 8].toInt() ushr (7 - b % 8)) and 1
        return v shl c
    }
    private fun bitNumIntr(a: Int, b: Int, c: Int): Int = ((a ushr (31 - b)) and 1) shl c
    private fun bitNumIntl(a: Int, b: Int, c: Int): Int = ((a shl b) and Int.MIN_VALUE) ushr c
    private fun sBoxBit(a: Int): Int = (a and 32) or ((a and 31) shr 1) or ((a and 1) shl 4)

    private fun initialPermutation(input: ByteArray): Pair<Int, Int> {
        val s0 = bitNum(input, 57, 31) or bitNum(input, 49, 30) or bitNum(input, 41, 29) or bitNum(input, 33, 28) or
            bitNum(input, 25, 27) or bitNum(input, 17, 26) or bitNum(input, 9, 25) or bitNum(input, 1, 24) or
            bitNum(input, 59, 23) or bitNum(input, 51, 22) or bitNum(input, 43, 21) or bitNum(input, 35, 20) or
            bitNum(input, 27, 19) or bitNum(input, 19, 18) or bitNum(input, 11, 17) or bitNum(input, 3, 16) or
            bitNum(input, 61, 15) or bitNum(input, 53, 14) or bitNum(input, 45, 13) or bitNum(input, 37, 12) or
            bitNum(input, 29, 11) or bitNum(input, 21, 10) or bitNum(input, 13, 9) or bitNum(input, 5, 8) or
            bitNum(input, 63, 7) or bitNum(input, 55, 6) or bitNum(input, 47, 5) or bitNum(input, 39, 4) or
            bitNum(input, 31, 3) or bitNum(input, 23, 2) or bitNum(input, 15, 1) or bitNum(input, 7, 0)
        val s1 = bitNum(input, 56, 31) or bitNum(input, 48, 30) or bitNum(input, 40, 29) or bitNum(input, 32, 28) or
            bitNum(input, 24, 27) or bitNum(input, 16, 26) or bitNum(input, 8, 25) or bitNum(input, 0, 24) or
            bitNum(input, 58, 23) or bitNum(input, 50, 22) or bitNum(input, 42, 21) or bitNum(input, 34, 20) or
            bitNum(input, 26, 19) or bitNum(input, 18, 18) or bitNum(input, 10, 17) or bitNum(input, 2, 16) or
            bitNum(input, 60, 15) or bitNum(input, 52, 14) or bitNum(input, 44, 13) or bitNum(input, 36, 12) or
            bitNum(input, 28, 11) or bitNum(input, 20, 10) or bitNum(input, 12, 9) or bitNum(input, 4, 8) or
            bitNum(input, 62, 7) or bitNum(input, 54, 6) or bitNum(input, 46, 5) or bitNum(input, 38, 4) or
            bitNum(input, 30, 3) or bitNum(input, 22, 2) or bitNum(input, 14, 1) or bitNum(input, 6, 0)
        return s0 to s1
    }

    private fun inversePermutation(s0: Int, s1: Int): ByteArray {
        val data = ByteArray(8)
        data[3] = (bitNumIntr(s1, 7, 7) or bitNumIntr(s0, 7, 6) or bitNumIntr(s1, 15, 5) or bitNumIntr(s0, 15, 4) or
            bitNumIntr(s1, 23, 3) or bitNumIntr(s0, 23, 2) or bitNumIntr(s1, 31, 1) or bitNumIntr(s0, 31, 0)).toByte()
        data[2] = (bitNumIntr(s1, 6, 7) or bitNumIntr(s0, 6, 6) or bitNumIntr(s1, 14, 5) or bitNumIntr(s0, 14, 4) or
            bitNumIntr(s1, 22, 3) or bitNumIntr(s0, 22, 2) or bitNumIntr(s1, 30, 1) or bitNumIntr(s0, 30, 0)).toByte()
        data[1] = (bitNumIntr(s1, 5, 7) or bitNumIntr(s0, 5, 6) or bitNumIntr(s1, 13, 5) or bitNumIntr(s0, 13, 4) or
            bitNumIntr(s1, 21, 3) or bitNumIntr(s0, 21, 2) or bitNumIntr(s1, 29, 1) or bitNumIntr(s0, 29, 0)).toByte()
        data[0] = (bitNumIntr(s1, 4, 7) or bitNumIntr(s0, 4, 6) or bitNumIntr(s1, 12, 5) or bitNumIntr(s0, 12, 4) or
            bitNumIntr(s1, 20, 3) or bitNumIntr(s0, 20, 2) or bitNumIntr(s1, 28, 1) or bitNumIntr(s0, 28, 0)).toByte()
        data[7] = (bitNumIntr(s1, 3, 7) or bitNumIntr(s0, 3, 6) or bitNumIntr(s1, 11, 5) or bitNumIntr(s0, 11, 4) or
            bitNumIntr(s1, 19, 3) or bitNumIntr(s0, 19, 2) or bitNumIntr(s1, 27, 1) or bitNumIntr(s0, 27, 0)).toByte()
        data[6] = (bitNumIntr(s1, 2, 7) or bitNumIntr(s0, 2, 6) or bitNumIntr(s1, 10, 5) or bitNumIntr(s0, 10, 4) or
            bitNumIntr(s1, 18, 3) or bitNumIntr(s0, 18, 2) or bitNumIntr(s1, 26, 1) or bitNumIntr(s0, 26, 0)).toByte()
        data[5] = (bitNumIntr(s1, 1, 7) or bitNumIntr(s0, 1, 6) or bitNumIntr(s1, 9, 5) or bitNumIntr(s0, 9, 4) or
            bitNumIntr(s1, 17, 3) or bitNumIntr(s0, 17, 2) or bitNumIntr(s1, 25, 1) or bitNumIntr(s0, 25, 0)).toByte()
        data[4] = (bitNumIntr(s1, 0, 7) or bitNumIntr(s0, 0, 6) or bitNumIntr(s1, 8, 5) or bitNumIntr(s0, 8, 4) or
            bitNumIntr(s1, 16, 3) or bitNumIntr(s0, 16, 2) or bitNumIntr(s1, 24, 1) or bitNumIntr(s0, 24, 0)).toByte()
        return data
    }

    private fun f(state: Int, key: ByteArray): Int {
        val t1 = bitNumIntl(state, 31, 0) or ((state and -268435456) ushr 1) or bitNumIntl(state, 4, 5) or
            bitNumIntl(state, 3, 6) or ((state and 0x0f000000) ushr 3) or bitNumIntl(state, 8, 11) or
            bitNumIntl(state, 7, 12) or ((state and 0x00f00000) ushr 5) or bitNumIntl(state, 12, 17) or
            bitNumIntl(state, 11, 18) or ((state and 0x000f0000) ushr 7) or bitNumIntl(state, 16, 23)
        val t2 = bitNumIntl(state, 15, 0) or ((state and 0x0000f000) shl 15) or bitNumIntl(state, 20, 5) or
            bitNumIntl(state, 19, 6) or ((state and 0x00000f00) shl 13) or bitNumIntl(state, 24, 11) or
            bitNumIntl(state, 23, 12) or ((state and 0x000000f0) shl 11) or bitNumIntl(state, 28, 17) or
            bitNumIntl(state, 27, 18) or ((state and 0x0000000f) shl 9) or bitNumIntl(state, 0, 23)
        val lrg = intArrayOf(
            (t1 ushr 24) and 0xFF, (t1 ushr 16) and 0xFF, (t1 ushr 8) and 0xFF,
            (t2 ushr 24) and 0xFF, (t2 ushr 16) and 0xFF, (t2 ushr 8) and 0xFF
        )
        for (i in lrg.indices) lrg[i] = lrg[i] xor (key[i].toInt() and 0xFF)
        val st = (sBox[0][sBoxBit(lrg[0] ushr 2)] shl 28) or
            (sBox[1][sBoxBit(((lrg[0] and 0x03) shl 4) or (lrg[1] ushr 4))] shl 24) or
            (sBox[2][sBoxBit(((lrg[1] and 0x0f) shl 2) or (lrg[2] ushr 6))] shl 20) or
            (sBox[3][sBoxBit(lrg[2] and 0x3f)] shl 16) or
            (sBox[4][sBoxBit(lrg[3] ushr 2)] shl 12) or
            (sBox[5][sBoxBit(((lrg[3] and 0x03) shl 4) or (lrg[4] ushr 4))] shl 8) or
            (sBox[6][sBoxBit(((lrg[4] and 0x0f) shl 2) or (lrg[5] ushr 6))] shl 4) or
            sBox[7][sBoxBit(lrg[5] and 0x3f)]
        return bitNumIntl(st, 15, 0) or bitNumIntl(st, 6, 1) or bitNumIntl(st, 19, 2) or
            bitNumIntl(st, 20, 3) or bitNumIntl(st, 28, 4) or bitNumIntl(st, 11, 5) or
            bitNumIntl(st, 27, 6) or bitNumIntl(st, 16, 7) or bitNumIntl(st, 0, 8) or
            bitNumIntl(st, 14, 9) or bitNumIntl(st, 22, 10) or bitNumIntl(st, 25, 11) or
            bitNumIntl(st, 4, 12) or bitNumIntl(st, 17, 13) or bitNumIntl(st, 30, 14) or
            bitNumIntl(st, 9, 15) or bitNumIntl(st, 1, 16) or bitNumIntl(st, 7, 17) or
            bitNumIntl(st, 23, 18) or bitNumIntl(st, 13, 19) or bitNumIntl(st, 31, 20) or
            bitNumIntl(st, 26, 21) or bitNumIntl(st, 2, 22) or bitNumIntl(st, 8, 23) or
            bitNumIntl(st, 18, 24) or bitNumIntl(st, 12, 25) or bitNumIntl(st, 29, 26) or
            bitNumIntl(st, 5, 27) or bitNumIntl(st, 21, 28) or bitNumIntl(st, 10, 29) or
            bitNumIntl(st, 3, 30) or bitNumIntl(st, 24, 31)
    }

    private fun desCrypt(input: ByteArray, key: Array<ByteArray>): ByteArray {
        val perm = initialPermutation(input)
        var s0 = perm.first
        var s1 = perm.second
        for (i in 0 until 15) {
            val prev = s1
            s1 = f(s1, key[i]) xor s0
            s0 = prev
        }
        s0 = f(s1, key[15]) xor s0
        return inversePermutation(s0, s1)
    }

    private fun keySchedule(key: ByteArray, mode: Int): Array<ByteArray> {
        val schedule = Array(16) { ByteArray(6) }
        val keyRndShift = intArrayOf(1, 1, 2, 2, 2, 2, 2, 2, 1, 2, 2, 2, 2, 2, 2, 1)
        val keyPermC = intArrayOf(56, 48, 40, 32, 24, 16, 8, 0, 57, 49, 41, 33, 25, 17, 9, 1, 58, 50, 42, 34, 26, 18, 10, 2, 59, 51, 43, 35)
        val keyPermD = intArrayOf(62, 54, 46, 38, 30, 22, 14, 6, 61, 53, 45, 37, 29, 21, 13, 5, 60, 52, 44, 36, 28, 20, 12, 4, 27, 19, 11, 3)
        val keyCompression = intArrayOf(13, 16, 10, 23, 0, 4, 2, 27, 14, 5, 20, 9, 22, 18, 11, 3, 25, 7, 15, 6, 26, 19, 12, 1, 40, 51, 30, 36, 46, 54, 29, 39, 50, 44, 32, 47, 43, 48, 38, 55, 33, 52, 45, 41, 49, 35, 28, 31)
        var c = 0
        var d = 0
        for (i in 0 until 28) {
            c = c or bitNum(key, keyPermC[i], 31 - i)
            d = d or bitNum(key, keyPermD[i], 31 - i)
        }
        for (i in 0 until 16) {
            val shift = keyRndShift[i]
            c = ((c shl shift) or (c ushr (28 - shift))) and (-16)
            d = ((d shl shift) or (d ushr (28 - shift))) and (-16)
            val toGen = if (mode == DECRYPT) 15 - i else i
            for (j in 0 until 24) {
                schedule[toGen][j / 8] = (schedule[toGen][j / 8].toInt() or bitNumIntr(c, keyCompression[j], 7 - (j % 8))).toByte()
            }
            for (j in 24 until 48) {
                schedule[toGen][j / 8] = (schedule[toGen][j / 8].toInt() or bitNumIntr(d, keyCompression[j] - 27, 7 - (j % 8))).toByte()
            }
        }
        return schedule
    }

    private fun tripleDesDecrypt(block: ByteArray): ByteArray {
        val schedules = arrayOf(
            keySchedule(qrcKey.copyOfRange(16, 24), DECRYPT),
            keySchedule(qrcKey.copyOfRange(8, 16), ENCRYPT),
            keySchedule(qrcKey.copyOfRange(0, 8), DECRYPT)
        )
        var data = block.copyOf()
        for (i in 0 until 3) data = desCrypt(data, schedules[i])
        return data
    }

    private fun zlibString(data: ByteArray): String? {
        for (nowrap in booleanArrayOf(false, true)) {
            try {
                val inflater = java.util.zip.Inflater(nowrap)
                if (nowrap) {
                    if (data.size <= 2) continue
                    inflater.setInput(data, 2, data.size - 2)
                } else {
                    inflater.setInput(data)
                }
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(8192)
                while (!inflater.finished()) {
                    val n = inflater.inflate(buf)
                    if (n == 0) {
                        if (inflater.needsInput() || inflater.needsDictionary()) break
                    } else out.write(buf, 0, n)
                }
                inflater.end()
                val s = out.toString("UTF-8")
                if (s.isNotBlank()) return s
            } catch (_: Exception) { }
        }
        return null
    }

    fun decryptHex(content: String): String? {
        return try {
            val s = content.trim()
            if (s.isEmpty()) return null
            if (s.length % 2 != 0) return null
            val encrypted = ByteArray(s.length / 2) { i -> s.substring(i * 2, i * 2 + 2).toInt(16).toByte() }
            if (encrypted.size % 8 != 0) return null
            val plain = ByteArray(encrypted.size)
            var i = 0
            while (i < encrypted.size) {
                val block = encrypted.copyOfRange(i, i + 8)
                val dec = tripleDesDecrypt(block)
                System.arraycopy(dec, 0, plain, i, 8)
                i += 8
            }
            val head = plain.take(16).joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }
            val text = zlibString(plain)
            android.util.Log.i("WspodQqLyric", "qrc des plain len=${plain.size} head=$head inflate=${text?.length ?: -1}")
            text
        } catch (e: Exception) {
            android.util.Log.w("WspodQqLyric", "qrc des exception: ${e.message}")
            null
        }
    }
}