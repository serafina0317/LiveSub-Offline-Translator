package com.example.translate

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.util.Log
import com.example.asr.ModelManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.nio.LongBuffer

/**
 * 100% open-source offline English -> Simplified Chinese translation engine powered by
 * quantized MarianMT / OPUS-MT (`Xenova/opus-mt-en-zh`, same Marian architecture as Mozilla Bergamot)
 * running locally on ONNX Runtime Android. Zero API keys, zero internet required.
 */
class OpusMtOfflineTranslationEngine(private val context: Context) : TranslationEngine {

    override val type: TranslationEngineType = TranslationEngineType.OPUS_MT_OFFLINE

    private val mutex = Mutex()
    private var env: OrtEnvironment? = null
    private var encoderSession: OrtSession? = null
    private var decoderSession: OrtSession? = null
    private var tokenToId: Map<String, Int> = emptyMap()
    private var idToToken: Map<Int, String> = emptyMap()
    private var maxTokenLength: Int = 16
    private var eosTokenId: Int = 0
    private var unkTokenId: Int = 1
    private var decoderStartTokenId: Int = 65000
    @Volatile private var loadAttempted = false
    @Volatile private var isLoaded = false

    fun modelDirectory(): File = File(File(context.filesDir, "models"), ModelManager.MT_EN_ZH_DIR)

    fun isModelAvailable(): Boolean {
        val dir = modelDirectory()
        return File(dir, ENCODER_FILE).length() > 1_000_000L &&
            File(dir, DECODER_FILE).length() > 1_000_000L &&
            File(dir, VOCAB_FILE).length() > 1_000L
    }

    override suspend fun translate(text: String, sourceLang: String, targetLang: String): String? {
        val cleaned = text.trim()
        if (cleaned.isEmpty()) return null
        return withContext(Dispatchers.Default) {
            mutex.withLock {
                if (!ensureLoaded()) return@withLock null
                try {
                    runInference(cleaned)
                } catch (t: Throwable) {
                    Log.w(TAG, "OPUS-MT offline inference failed: ${t.javaClass.simpleName}: ${t.message}")
                    null
                }
            }
        }
    }

    private fun ensureLoaded(): Boolean {
        if (isLoaded) return true
        if (!isModelAvailable()) return false
        if (loadAttempted) return false
        loadAttempted = true
        return try {
            val dir = modelDirectory()
            val configFile = File(dir, CONFIG_FILE)
            if (configFile.exists()) {
                val cfg = JSONObject(configFile.readText())
                eosTokenId = cfg.optInt("eos_token_id", 0)
                decoderStartTokenId = cfg.optInt("decoder_start_token_id", cfg.optInt("pad_token_id", 65000))
            }

            val vocabJson = JSONObject(File(dir, VOCAB_FILE).readText())
            val t2i = HashMap<String, Int>(vocabJson.length() * 2)
            val i2t = HashMap<Int, String>(vocabJson.length() * 2)
            var maxLen = 1
            val keys = vocabJson.keys()
            while (keys.hasNext()) {
                val tok = keys.next()
                val id = vocabJson.getInt(tok)
                t2i[tok] = id
                i2t[id] = tok
                if (tok.length > maxLen && !tok.startsWith("<")) {
                    maxLen = tok.length
                }
            }
            tokenToId = t2i
            idToToken = i2t
            maxTokenLength = maxLen.coerceAtMost(32)
            unkTokenId = t2i["<unk>"] ?: 1

            val ortEnv = OrtEnvironment.getEnvironment()
            val opts = OrtSession.SessionOptions().apply {
                setIntraOpNumThreads(2)
                setOptimizationLevel(OrtSession.SessionOptions.OptLevel.BASIC_OPT)
            }
            encoderSession = ortEnv.createSession(File(dir, ENCODER_FILE).absolutePath, opts)
            decoderSession = ortEnv.createSession(File(dir, DECODER_FILE).absolutePath, opts)
            env = ortEnv
            isLoaded = true
            Log.i(TAG, "OPUS-MT offline En->Zh engine loaded (${t2i.size} vocab tokens)")
            true
        } catch (t: Throwable) {
            Log.e(TAG, "Failed loading OPUS-MT offline model", t)
            releaseInternal()
            false
        }
    }

    /**
     * SentencePiece-compatible greedy longest-match tokenizer over MarianMT `vocab.json`.
     */
    private fun encode(text: String): LongArray {
        val normalized = "▁" + text.trim().replace(Regex("\\s+"), "▁")
        val ids = ArrayList<Long>(normalized.length / 2 + 4)
        var i = 0
        while (i < normalized.length && ids.size < MAX_SOURCE_TOKENS - 1) {
            var matchedId: Int? = null
            var matchedLen = 0
            val upper = minOf(normalized.length, i + maxTokenLength)
            for (end in upper downTo (i + 1)) {
                val piece = normalized.substring(i, end)
                val id = tokenToId[piece]
                if (id != null) {
                    matchedId = id
                    matchedLen = end - i
                    break
                }
            }
            if (matchedId != null) {
                ids.add(matchedId.toLong())
                i += matchedLen
            } else {
                // Fallback: try lowercase single char or <unk>
                val singleLower = normalized.substring(i, i + 1).lowercase()
                ids.add((tokenToId[singleLower] ?: unkTokenId).toLong())
                i += 1
            }
        }
        ids.add(eosTokenId.toLong())
        return ids.toLongArray()
    }

    private fun decode(ids: List<Int>): String {
        val sb = StringBuilder()
        for (id in ids) {
            if (id == eosTokenId || id == decoderStartTokenId) continue
            val tok = idToToken[id] ?: continue
            if (tok == "<pad>" || tok == "</s>" || tok == "<unk>") continue
            sb.append(tok)
        }
        return sb.toString()
            .replace("▁", " ")
            .replace(SPACE_BETWEEN_CJK, "")
            .replace(Regex("\\s{2,}"), " ")
            .trim()
    }

    private fun runInference(text: String): String? {
        val ortEnv = env ?: return null
        val enc = encoderSession ?: return null
        val dec = decoderSession ?: return null

        val inputIds = encode(text)
        val seqLen = inputIds.size.toLong()
        val attentionMask = LongArray(inputIds.size) { 1L }

        val inputIdsTensor = OnnxTensor.createTensor(ortEnv, LongBuffer.wrap(inputIds), longArrayOf(1, seqLen))
        val attnMaskTensor = OnnxTensor.createTensor(ortEnv, LongBuffer.wrap(attentionMask), longArrayOf(1, seqLen))

        var encoderResult: OrtSession.Result? = null
        try {
            val encInputs = HashMap<String, OnnxTensor>(2)
            encInputs["input_ids"] = inputIdsTensor
            if ("attention_mask" in enc.inputNames) {
                encInputs["attention_mask"] = attnMaskTensor
            }
            encoderResult = enc.run(encInputs)
            val encoderHiddenStates = encoderResult[0] as OnnxTensor

            val generated = ArrayList<Int>(MAX_TARGET_TOKENS)
            generated.add(decoderStartTokenId)

            val decInputNames = dec.inputNames
            var repeatedCount = 0
            var lastToken = -1

            for (step in 0 until MAX_TARGET_TOKENS) {
                val decIds = LongArray(generated.size) { generated[it].toLong() }
                val decIdsTensor = OnnxTensor.createTensor(
                    ortEnv,
                    LongBuffer.wrap(decIds),
                    longArrayOf(1, decIds.size.toLong())
                )
                try {
                    val decInputs = HashMap<String, OnnxTensor>(3)
                    decInputs["input_ids"] = decIdsTensor
                    if ("encoder_hidden_states" in decInputNames) {
                        decInputs["encoder_hidden_states"] = encoderHiddenStates
                    }
                    if ("encoder_attention_mask" in decInputNames) {
                        decInputs["encoder_attention_mask"] = attnMaskTensor
                    }
                    dec.run(decInputs).use { decResult ->
                        @Suppress("UNCHECKED_CAST")
                        val logits = decResult[0].value as Array<Array<FloatArray>>
                        val lastLogits = logits[0][logits[0].lastIndex]
                        var bestId = 0
                        var bestScore = Float.NEGATIVE_INFINITY
                        for (idx in lastLogits.indices) {
                            val v = lastLogits[idx]
                            if (v > bestScore) {
                                bestScore = v
                                bestId = idx
                            }
                        }
                        if (bestId == eosTokenId) break
                        if (bestId == lastToken) {
                            repeatedCount++
                            if (repeatedCount >= 4) break
                        } else {
                            repeatedCount = 0
                            lastToken = bestId
                        }
                        generated.add(bestId)
                    }
                } finally {
                    decIdsTensor.close()
                }
            }

            return decode(generated).takeIf { it.isNotBlank() }
        } finally {
            encoderResult?.close()
            inputIdsTensor.close()
            attnMaskTensor.close()
        }
    }

    fun release() {
        releaseInternal()
    }

    private fun releaseInternal() {
        try { encoderSession?.close() } catch (_: Throwable) {}
        try { decoderSession?.close() } catch (_: Throwable) {}
        encoderSession = null
        decoderSession = null
        isLoaded = false
    }

    companion object {
        private const val TAG = "OpusMtOfflineTranslator"
        const val ENCODER_FILE = "encoder_model_quantized.onnx"
        const val DECODER_FILE = "decoder_model_quantized.onnx"
        const val VOCAB_FILE = "vocab.json"
        const val CONFIG_FILE = "config.json"

        private const val MAX_SOURCE_TOKENS = 96
        private const val MAX_TARGET_TOKENS = 64
        private val SPACE_BETWEEN_CJK = Regex("(?<=[\\p{IsHan}，。！？、；：（）「」])\\s+(?=[\\p{IsHan}，。！？、；：（）「」])")
    }
}
