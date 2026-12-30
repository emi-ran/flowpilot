package com.flowpilot.app.data

import com.flowpilot.app.data.model.Automation
import com.flowpilot.app.data.security.SecretCipher

/**
 * Process-wide memo of the last decoded and last decrypted rules, keyed by the stored text itself, so
 * an entry can never be older than what a reader just loaded. Decrypted values stay in memory only.
 */
internal object RulesCache {
    private var decoded: Pair<String, List<Automation>>? = null
    private var opened: Pair<String, List<Automation>>? = null
    /** The key source [opened] was built with; only tests replace it. */
    private var openedWith: Any? = null

    /** For tests. */
    var decodeCount = 0
        private set
    var decryptCount = 0
        private set

    /** A [decode] that throws is not remembered. */
    @Synchronized
    fun decoded(raw: String, decode: (String) -> List<Automation>): List<Automation> {
        decoded?.let { if (it.first == raw) return it.second }
        decodeCount++
        return decode(raw).also { decoded = raw to it }
    }

    /** A result with a secret that could not be decrypted is not remembered, so a later read retries. */
    @Synchronized
    fun opened(raw: String, open: () -> List<Automation>): List<Automation> {
        val keySource: Any? = SecretCipher.secretKeyProvider
        opened?.let { if (it.first == raw && openedWith === keySource) return it.second }
        decryptCount++
        val result = open()
        if (result.none { it.hasSealedSecret() }) {
            opened = raw to result
            openedWith = keySource
        }
        return result
    }

    @Synchronized
    fun clear() {
        decoded = null
        opened = null
        decodeCount = 0
        decryptCount = 0
    }

    private fun Automation.hasSealedSecret() =
        SecretCipher.isEncrypted(webhookUrl) || SecretCipher.isEncrypted(webhookHeaders) ||
            SecretCipher.isEncrypted(webhookBody) || SecretCipher.isEncrypted(jsonCommandSource) ||
            termux.privateFields().any(SecretCipher::isEncrypted)
}
