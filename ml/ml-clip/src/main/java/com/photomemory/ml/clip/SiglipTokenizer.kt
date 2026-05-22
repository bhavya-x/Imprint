package com.photomemory.ml.clip

import android.content.Context
import com.photomemory.core.model.ModelAsset
import com.photomemory.core.util.AssetUtils
import com.photomemory.core.util.Logger
import java.io.RandomAccessFile

/**
 * Minimal SentencePiece reader sufficient for SigLIP. SigLIP tokenization is *unigram*
 * SentencePiece — a vocabulary file lookup with longest-prefix-match.
 *
 * We deliberately do NOT pull in the full SentencePiece native library to keep the APK lean.
 * Instead, we read the `.model` proto and build an in-memory trie of pieces -> ids.
 *
 * For maximum portability the model file may also be a plain text vocab (one piece + score per
 * line) which is what most quantization exporters output for SigLIP. Both formats are supported.
 *
 * If your toolchain exports the SentencePiece processor as part of the text-encoder ONNX (using
 * onnxruntime-extensions' `SentencepieceTokenizer` op) then this tokenizer is NOT invoked and you
 * can leave [SiglipTextEncoder] to feed raw strings directly.
 */
class SiglipTokenizer private constructor(
    private val pieceToId: Map<String, Int>,
    private val unkId: Int,
    private val bosId: Int,
    private val eosId: Int,
    private val padId: Int,
) {

    fun encode(text: String, maxLength: Int = 64): EncodedTokens {
        val normalised = normalize(text)
        val ids = ArrayList<Int>(maxLength)
        ids += bosId

        // Greedy longest-prefix-match over the piece dictionary.
        var i = 0
        val s = normalised
        while (i < s.length && ids.size < maxLength - 1) {
            var matched: String? = null
            // SentencePiece pieces include the ▁ prefix for word-initial; we prepend it at word
            // boundaries (start of string OR after whitespace).
            val prefix = if (i == 0 || s[i - 1].isWhitespace()) "\u2581" else ""

            for (end in minOf(s.length, i + 32) downTo i + 1) {
                val candidate = prefix + s.substring(i, end)
                if (pieceToId.containsKey(candidate)) {
                    matched = candidate
                    i = end
                    break
                }
            }
            if (matched == null) {
                if (s[i].isWhitespace()) {
                    i++
                } else {
                    ids += unkId
                    i++
                }
            } else {
                ids += pieceToId.getValue(matched)
            }
        }
        ids += eosId

        val length = ids.size
        val padded = LongArray(maxLength) { idx -> if (idx < length) ids[idx].toLong() else padId.toLong() }
        val mask = LongArray(maxLength) { idx -> if (idx < length) 1L else 0L }
        return EncodedTokens(padded, mask)
    }

    private fun normalize(s: String): String {
        // SentencePiece normalisation: strip control chars, lowercase, collapse whitespace.
        val cleaned = s.replace("\\s+".toRegex(), " ").trim().lowercase()
        return cleaned
    }

    data class EncodedTokens(val inputIds: LongArray, val attentionMask: LongArray) {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is EncodedTokens) return false
            return inputIds.contentEquals(other.inputIds) && attentionMask.contentEquals(other.attentionMask)
        }
        override fun hashCode(): Int = 31 * inputIds.contentHashCode() + attentionMask.contentHashCode()
    }

    companion object {
        private const val TAG = "SiglipTokenizer"

        fun load(context: Context): SiglipTokenizer {
            val staged = AssetUtils.stageModel(context, ModelAsset.SiglipTokenizer)
            // We support two formats:
            //  1) plain text — one "piece\tscore" per line (most exporters)
            //  2) SentencePiece protobuf — we parse a minimal subset
            val bytes = RandomAccessFile(staged, "r").use { raf ->
                val data = ByteArray(raf.length().toInt())
                raf.readFully(data)
                data
            }

            val pieceToId = HashMap<String, Int>(64_000)
            val asText = runCatching { String(bytes, Charsets.UTF_8) }.getOrNull()
            val looksTextual = asText != null && asText.lineSequence().take(10)
                .all { it.isBlank() || it.contains('\t') || it.matches(Regex("[^\\x00-\\x08\\x0E-\\x1F].*")) }

            if (looksTextual) {
                var idx = 0
                asText!!.lineSequence().forEach { rawLine ->
                    val line = rawLine.trimEnd()
                    if (line.isEmpty()) return@forEach
                    val piece = if ('\t' in line) line.substringBefore('\t') else line
                    if (piece.isNotEmpty() && piece !in pieceToId) {
                        pieceToId[piece] = idx++
                    }
                }
                Logger.i(TAG, "Loaded text-format SigLIP vocab: ${pieceToId.size} pieces")
            } else {
                // Best-effort proto extraction: scan for length-prefixed UTF-8 piece strings.
                var i = 0
                var idx = 0
                while (i < bytes.size - 2) {
                    val tag = bytes[i].toInt() and 0xFF
                    if (tag == 0x0A) { // field 1, wire type 2 (length-delimited)
                        val (len, next) = readVarint(bytes, i + 1)
                        if (next + len <= bytes.size && len in 1..128) {
                            val piece = String(bytes, next, len, Charsets.UTF_8)
                            if (piece.all { c -> !c.isISOControl() }) {
                                if (piece !in pieceToId) pieceToId[piece] = idx++
                            }
                            i = next + len
                            continue
                        }
                    }
                    i++
                }
                Logger.i(TAG, "Loaded proto-format SigLIP vocab: ${pieceToId.size} pieces")
            }

            check(pieceToId.isNotEmpty()) { "SigLIP tokenizer vocab is empty" }
            val unkId = pieceToId["<unk>"] ?: pieceToId["<UNK>"] ?: 0
            val bosId = pieceToId["<s>"] ?: pieceToId["<bos>"] ?: 1
            val eosId = pieceToId["</s>"] ?: pieceToId["<eos>"] ?: 2
            val padId = pieceToId["<pad>"] ?: 1
            return SiglipTokenizer(pieceToId, unkId, bosId, eosId, padId)
        }

        private fun readVarint(bytes: ByteArray, start: Int): Pair<Int, Int> {
            var result = 0
            var shift = 0
            var i = start
            while (i < bytes.size) {
                val b = bytes[i].toInt()
                result = result or ((b and 0x7F) shl shift)
                i++
                if ((b and 0x80) == 0) return Pair(result, i)
                shift += 7
                if (shift > 28) break
            }
            return Pair(result, i)
        }
    }
}
