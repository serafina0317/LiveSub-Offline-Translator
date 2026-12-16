package com.example.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Single Source of Truth for a bilingual subtitle entry shared by both the main app timeline
 * and the floating subtitle overlay.
 *
 * Strict field contract:
 * - [enText] is ALWAYS the English original text.
 * - [zhText] is ALWAYS the Simplified Chinese translation (empty while pending; never filled with English).
 */
data class SubtitleItem(
    val id: Long,
    val enText: String,
    val zhText: String = "",
    val isFinal: Boolean = false,
    val timestamp: Long = System.currentTimeMillis()
)

/**
 * Process-wide thread-safe ephemeral subtitle store (in-memory only, max 400 items).
 * Both MainScreen (Tab 1) and FloatingSubtitleService/SubtitleOverlay subscribe to [items]
 * so both views stay 100% synchronized with zero duplicate English lines or dropped translations.
 */
object SubtitleStore {

    private const val MAX_ITEMS = 400

    private val _items = MutableStateFlow<List<SubtitleItem>>(emptyList())
    val items: StateFlow<List<SubtitleItem>> = _items.asStateFlow()

    /**
     * Updates or inserts the live in-progress English draft.
     * Never overwrites an already-finalized item with the same [id], and keeps only one active draft.
     */
    fun upsertDraft(id: Long, enText: String) {
        val cleaned = enText.trim()
        if (cleaned.isEmpty()) return
        _items.update { list ->
            val existingIdx = list.indexOfLast { it.id == id }
            if (existingIdx >= 0) {
                val existing = list[existingIdx]
                if (existing.isFinal) return@update list
                list.toMutableList().also {
                    it[existingIdx] = existing.copy(enText = cleaned)
                }
            } else {
                // Keep all finalized items intact; replace any older un-finalized draft
                val withoutOldDrafts = list.filter { it.isFinal }
                (withoutOldDrafts + SubtitleItem(id = id, enText = cleaned, zhText = "", isFinal = false))
                    .takeLast(MAX_ITEMS)
            }
        }
    }

    /**
     * Updates ONLY the Chinese draft translation of an in-progress item.
     * Never modifies [enText] and never overwrites a finalized item's translation.
     */
    fun updateDraftTranslation(id: Long, zhText: String) {
        val cleanedZh = zhText.trim()
        if (cleanedZh.isEmpty()) return
        _items.update { list ->
            val idx = list.indexOfLast { it.id == id }
            if (idx < 0 || list[idx].isFinal) return@update list
            list.toMutableList().also {
                it[idx] = it[idx].copy(zhText = cleanedZh)
            }
        }
    }

    /**
     * Atomically commits a finalized English sentence to the list.
     * Preserves any existing draft [zhText] until the FIFO final translation arrives via [fillFinalTranslation].
     */
    fun commitFinalEnglish(id: Long, enText: String, timestamp: Long = System.currentTimeMillis()) {
        val cleaned = enText.trim()
        if (cleaned.isEmpty()) return
        _items.update { list ->
            val idx = list.indexOfLast { it.id == id }
            if (idx >= 0) {
                val existing = list[idx]
                list.toMutableList().also {
                    it[idx] = existing.copy(enText = cleaned, isFinal = true, timestamp = timestamp)
                }
            } else {
                // Remove stale un-finalized draft if it was the same sentence being finalized under a new id
                val norm = normalize(cleaned)
                val filtered = list.filterNot { !it.isFinal && normalize(it.enText) == norm }
                (filtered + SubtitleItem(id = id, enText = cleaned, zhText = "", isFinal = true, timestamp = timestamp))
                    .takeLast(MAX_ITEMS)
            }
        }
    }

    /**
     * Backfills the finalized Chinese translation for the exact item matching [id],
     * regardless of how many newer sentences have arrived in the meantime (FIFO guarantee).
     */
    fun fillFinalTranslation(id: Long, enText: String, zhText: String) {
        val cleanedZh = zhText.trim()
        val cleanedEn = enText.trim()
        if (cleanedEn.isEmpty() && cleanedZh.isEmpty()) return
        _items.update { list ->
            val idx = list.indexOfLast { it.id == id }
            if (idx >= 0) {
                val existing = list[idx]
                list.toMutableList().also {
                    it[idx] = existing.copy(
                        enText = cleanedEn.ifEmpty { existing.enText },
                        zhText = cleanedZh.ifEmpty { existing.zhText },
                        isFinal = true
                    )
                }
            } else if (cleanedEn.isNotEmpty()) {
                // Edge case: translation arrived for an ID not yet committed
                (list.filter { it.isFinal || it.id != id } +
                    SubtitleItem(id = id, enText = cleanedEn, zhText = cleanedZh, isFinal = true))
                    .takeLast(MAX_ITEMS)
            } else {
                list
            }
        }
    }

    fun clear() {
        _items.value = emptyList()
    }

    private fun normalize(text: String): String =
        text.lowercase(java.util.Locale.US).replace(Regex("[^a-z0-9\\s]"), "").replace(Regex("\\s+"), " ").trim()
}
