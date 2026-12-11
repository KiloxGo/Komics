package com.kiloxgo.komics

/** lz-string 的 decompressFromBase64 移植。漫画柜用它压缩章节图片清单和 18+ 作品的章节目录。 */
internal object LZString {
    private const val KEY = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/="

    fun decompressFromBase64(input: String): String? {
        if (input.isEmpty()) return ""
        val values = IntArray(input.length) { KEY.indexOf(input[it]).coerceAtLeast(0) }
        return decompress(values, 32)
    }

    private fun decompress(values: IntArray, resetValue: Int): String? {
        val length = values.size
        var dataVal = values[0]
        var dataPosition = resetValue
        var dataIndex = 1

        fun readBits(count: Int): Int {
            var bits = 0
            var power = 1
            val maxPower = 1 shl count
            while (power != maxPower) {
                val bit = dataVal and dataPosition
                dataPosition = dataPosition shr 1
                if (dataPosition == 0) {
                    dataPosition = resetValue
                    dataVal = if (dataIndex < length) values[dataIndex] else 0
                    dataIndex++
                }
                if (bit > 0) bits = bits or power
                power = power shl 1
            }
            return bits
        }

        val dictionary = arrayListOf("0", "1", "2")
        var enlargeIn = 4
        var numBits = 3
        val first = when (readBits(2)) {
            0 -> readBits(8).toChar().toString()
            1 -> readBits(16).toChar().toString()
            2 -> return ""
            else -> return null
        }
        dictionary.add(first)
        var previous = first
        val result = StringBuilder(first)

        while (true) {
            if (dataIndex > length) return ""
            var code = readBits(numBits)
            when (code) {
                0, 1 -> {
                    dictionary.add(readBits(if (code == 0) 8 else 16).toChar().toString())
                    code = dictionary.size - 1
                    enlargeIn--
                }
                2 -> return result.toString()
            }
            if (enlargeIn == 0) {
                enlargeIn = 1 shl numBits
                numBits++
            }
            val entry = when {
                code < dictionary.size -> dictionary[code]
                code == dictionary.size -> previous + previous[0]
                else -> return null
            }
            result.append(entry)
            dictionary.add(previous + entry[0])
            enlargeIn--
            previous = entry
            if (enlargeIn == 0) {
                enlargeIn = 1 shl numBits
                numBits++
            }
        }
    }
}

/** Dean Edwards packer 的解包，参数含义与 eval(function(p,a,c,k,e,d){...}) 一致。 */
internal object JsUnpacker {
    private val word = Regex("\\b\\w+\\b")

    fun unpack(payload: String, radix: Int, count: Int, words: List<String>): String {
        fun encode(value: Int): String {
            val head = if (value < radix) "" else encode(value / radix)
            val rest = value % radix
            return head + if (rest > 35) (rest + 29).toChar().toString() else rest.toString(36)
        }
        val dictionary = HashMap<String, String>(count * 2)
        for (index in count - 1 downTo 0) {
            val key = encode(index)
            dictionary[key] = words.getOrNull(index)?.takeIf(String::isNotEmpty) ?: key
        }
        return word.replace(payload) { dictionary[it.value] ?: it.value }
    }
}
