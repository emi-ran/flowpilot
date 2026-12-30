package com.flowpilot.app.data.backup

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import com.flowpilot.app.BuildConfig
import com.flowpilot.app.data.model.Automation
import com.flowpilot.app.data.model.TriggerDefinition
import com.flowpilot.app.data.model.ConditionNode
import com.flowpilot.app.data.model.ConditionType
import com.flowpilot.app.data.model.normalizeTriggerStorage
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.io.InputStream
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Base64
import java.util.Date
import java.util.Locale
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

@Serializable
data class FlowPilotBackup(
    val version: Int = BACKUP_VERSION,
    val exportedAt: Long = System.currentTimeMillis(),
    val appVersion: String = BuildConfig.VERSION_NAME,
    val automations: List<Automation> = emptyList(),
) {
    companion object {
        const val BACKUP_VERSION = 1
    }
}

@Serializable
data class FlowPilotEncryptedBackup(
    val format: String = ENCRYPTED_BACKUP_FORMAT,
    val version: Int = ENCRYPTED_BACKUP_VERSION,
    val iterations: Int = DEFAULT_PBKDF2_ITERATIONS,
    val salt: String = "",
    val iv: String = "",
    val ciphertext: String = "",
    val data: String = "",
    val exportedAt: Long = System.currentTimeMillis(),
    val appVersion: String = BuildConfig.VERSION_NAME,
) {
    companion object {
        const val ENCRYPTED_BACKUP_FORMAT = "flowpilot_encrypted_backup"
        const val LEGACY_ENCRYPTED_BACKUP_VERSION = 1
        const val ENCRYPTED_BACKUP_VERSION = 2
        const val LEGACY_PBKDF2_ITERATIONS = 100_000
        const val LEGACY_MAX_PBKDF2_ITERATIONS = 500_000
        const val DEFAULT_PBKDF2_ITERATIONS = 600_000
        const val MIN_PBKDF2_ITERATIONS = 10_000
        const val MAX_PBKDF2_ITERATIONS = 1_000_000
    }
}

typealias EncryptedBackupEnvelope = FlowPilotEncryptedBackup

enum class ImportStrategy {
    MERGE,
    REPLACE_ALL,
}

object BackupManager {

    const val MAX_DOCUMENT_BYTES = ImportValidator.MAX_DOCUMENT_BYTES

    internal fun writeDocument(stream: java.io.OutputStream?, content: String) {
        val output = stream ?: throw java.io.IOException("Document provider returned no stream")
        output.use {
            val data = content.toByteArray(Charsets.UTF_8)
            require(data.size in 1..MAX_DOCUMENT_BYTES)
            it.write(data)
            it.flush()
        }
    }

    fun readImportDocument(stream: InputStream): String {
        val output = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val count = stream.read(buffer)
            if (count < 0) break
            require(output.size() + count <= MAX_DOCUMENT_BYTES) { "Backup document too large" }
            output.write(buffer, 0, count)
        }
        val bytes = output.toByteArray()
        require(bytes.size <= MAX_DOCUMENT_BYTES) { "Backup document too large" }
        return Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString()
    }

    private fun validateDocument(content: String) {
        require(content.length <= MAX_DOCUMENT_BYTES && content.toByteArray(Charsets.UTF_8).size <= MAX_DOCUMENT_BYTES) { "Backup document too large" }
    }

    const val MIN_PASSWORD_LENGTH = 8
    /** Minimum password length accepted when decrypting legacy (version 1) backups. */
    const val LEGACY_MIN_PASSWORD_LENGTH = 6
    const val LEGACY_ENCRYPTED_BACKUP_VERSION = FlowPilotEncryptedBackup.LEGACY_ENCRYPTED_BACKUP_VERSION
    const val LEGACY_MAX_PBKDF2_ITERATIONS = FlowPilotEncryptedBackup.LEGACY_MAX_PBKDF2_ITERATIONS
    const val ENCRYPTED_BACKUP_FORMAT = FlowPilotEncryptedBackup.ENCRYPTED_BACKUP_FORMAT
    const val ENCRYPTED_BACKUP_VERSION = FlowPilotEncryptedBackup.ENCRYPTED_BACKUP_VERSION
    const val DEFAULT_PBKDF2_ITERATIONS = FlowPilotEncryptedBackup.DEFAULT_PBKDF2_ITERATIONS
    const val MIN_PBKDF2_ITERATIONS = FlowPilotEncryptedBackup.MIN_PBKDF2_ITERATIONS
    const val MAX_PBKDF2_ITERATIONS = FlowPilotEncryptedBackup.MAX_PBKDF2_ITERATIONS

    private const val PBKDF2_ALGORITHM = "PBKDF2WithHmacSHA256"
    private const val CIPHER_TRANSFORMATION = "AES/GCM/NoPadding"
    private const val KEY_LENGTH_BITS = 256
    private const val GCM_TAG_LENGTH_BITS = 128
    private const val GCM_IV_LENGTH_BYTES = 12
    private const val SALT_LENGTH_BYTES = 16

    private val supportedEncryptedFormats = setOf(
        ENCRYPTED_BACKUP_FORMAT,
        "flowpilot-encrypted-backup",
        "flowpilot_encrypted",
    )

    private val prettyJson = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val parserJson = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    /** Marker that keeps imports valid (non-blank) but is not a dialable number or a usable sender match. */
    internal const val REDACTED_PLACEHOLDER = "[REDACTED]"
    // Android ICU rejects an unmatched closing brace at object initialization.
    private val templateOnlyValue = Regex("""^\$\{[A-Za-z0-9_.]+\}$""")

    private fun redactPhoneValue(value: String): String =
        if (value.isBlank() || templateOnlyValue.matches(value.trim())) value else REDACTED_PLACEHOLDER

    private fun sanitizeBranch(node: ConditionNode): ConditionNode = when (node) {
        is ConditionNode.Leaf -> node.copy(condition = if (node.condition.type == ConditionType.VARIABLE_EQUALS && node.condition.variableValue.isNotBlank()) node.condition.copy(variableValue = REDACTED_PLACEHOLDER) else node.condition)
        is ConditionNode.Group -> node.copy(children = node.children.map(::sanitizeBranch))
    }

    /** Removes webhook/JSON secrets, calendar account identity and phone numbers from a plain export. */
    internal fun sanitizeForPlainExport(rule: Automation): Automation = rule.copy(
        webhookUrl = "",
        webhookHeaders = "",
        webhookBody = "",
        jsonCommandSource = "",
        termux = rule.termux.mapPrivateFields { "" },
        calendarAccountName = "",
        calendarAccountType = "",
        calendarName = "",
        phoneNumber = redactPhoneValue(rule.phoneNumber),
        smsRecipient = redactPhoneValue(rule.smsRecipient),
        smsSenderFilter = redactPhoneValue(rule.smsSenderFilter),
        flow = rule.flow?.let { flow -> flow.copy(branch = flow.branch?.let { sanitizeBranch(it) as ConditionNode.Group }) },
        triggerDefinitions = rule.triggerDefinitions?.let { defs ->
            defs.copy(items = defs.items.map { trigger ->
                if (trigger is TriggerDefinition.Sms) {
                    trigger.copy(smsSenderFilter = redactPhoneValue(trigger.smsSenderFilter))
                } else {
                    trigger
                }
            })
        },
    )

    fun exportToString(automations: List<Automation>): String {
        val safeRules = automations.map(::sanitizeForPlainExport)
        val backup = FlowPilotBackup(
            version = FlowPilotBackup.BACKUP_VERSION,
            exportedAt = System.currentTimeMillis(),
            automations = safeRules,
        )
        return prettyJson.encodeToString(FlowPilotBackup.serializer(), backup)
    }

    fun exportSingleToString(rule: Automation): String {
        val safeRule = sanitizeForPlainExport(rule)
        return prettyJson.encodeToString(Automation.serializer(), safeRule)
    }

    fun isValidPassword(password: CharSequence?): Boolean =
        password != null && password.length >= MIN_PASSWORD_LENGTH

    fun isValidPassword(password: CharArray?): Boolean =
        password != null && password.size >= MIN_PASSWORD_LENGTH

    private fun deriveKey(password: CharArray, salt: ByteArray, iterations: Int): SecretKey {
        val spec = PBEKeySpec(password, salt, iterations, KEY_LENGTH_BITS)
        return try {
            val factory = SecretKeyFactory.getInstance(PBKDF2_ALGORITHM)
            val keyBytes = factory.generateSecret(spec).encoded
            try {
                SecretKeySpec(keyBytes, "AES")
            } finally {
                keyBytes.fill(0)
            }
        } finally {
            spec.clearPassword()
        }
    }

    fun exportEncryptedToString(
        automations: List<Automation>,
        password: CharArray,
        iterations: Int = DEFAULT_PBKDF2_ITERATIONS,
    ): String {
        if (!isValidPassword(password)) {
            throw IllegalArgumentException("Password must be at least $MIN_PASSWORD_LENGTH characters")
        }
        val fullRules = automations.map { it.withDecryptedSecretsStrict() }
        val backup = FlowPilotBackup(
            version = FlowPilotBackup.BACKUP_VERSION,
            exportedAt = System.currentTimeMillis(),
            automations = fullRules,
        )
        val plaintext = prettyJson.encodeToString(FlowPilotBackup.serializer(), backup)
        return encryptPayload(plaintext, password, iterations)
    }

    fun exportEncryptedToString(
        automations: List<Automation>,
        password: String,
        iterations: Int = DEFAULT_PBKDF2_ITERATIONS,
    ): String {
        val chars = password.toCharArray()
        return try {
            exportEncryptedToString(automations, chars, iterations)
        } finally {
            chars.fill('\u0000')
        }
    }

    fun exportEncryptedSingleToString(
        rule: Automation,
        password: CharArray,
        iterations: Int = DEFAULT_PBKDF2_ITERATIONS,
    ): String {
        if (!isValidPassword(password)) {
            throw IllegalArgumentException("Password must be at least $MIN_PASSWORD_LENGTH characters")
        }
        val fullRule = rule.withDecryptedSecretsStrict()
        val plaintext = prettyJson.encodeToString(Automation.serializer(), fullRule)
        return encryptPayload(plaintext, password, iterations)
    }

    fun exportEncryptedSingleToString(
        rule: Automation,
        password: String,
        iterations: Int = DEFAULT_PBKDF2_ITERATIONS,
    ): String {
        val chars = password.toCharArray()
        return try {
            exportEncryptedSingleToString(rule, chars, iterations)
        } finally {
            chars.fill('\u0000')
        }
    }

    private fun encryptPayload(
        plaintext: String,
        password: CharArray,
        iterations: Int,
    ): String {
        require(iterations in MIN_PBKDF2_ITERATIONS..MAX_PBKDF2_ITERATIONS) {
            "Iteration count out of allowed range: $iterations"
        }
        val random = SecureRandom()
        val salt = ByteArray(SALT_LENGTH_BYTES).apply { random.nextBytes(this) }
        val iv = ByteArray(GCM_IV_LENGTH_BYTES).apply { random.nextBytes(this) }

        val secretKey = deriveKey(password, salt, iterations)
        val cipher = Cipher.getInstance(CIPHER_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))

        val ciphertextBytes = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        val saltBase64 = Base64.getEncoder().encodeToString(salt)
        val ivBase64 = Base64.getEncoder().encodeToString(iv)
        val ciphertextBase64 = Base64.getEncoder().encodeToString(ciphertextBytes)

        val envelope = FlowPilotEncryptedBackup(
            format = ENCRYPTED_BACKUP_FORMAT,
            version = ENCRYPTED_BACKUP_VERSION,
            iterations = iterations,
            salt = saltBase64,
            iv = ivBase64,
            ciphertext = ciphertextBase64,
            data = ciphertextBase64,
            exportedAt = System.currentTimeMillis(),
        )
        return prettyJson.encodeToString(FlowPilotEncryptedBackup.serializer(), envelope)
    }

    fun parseEncryptedImport(
        jsonContent: String,
        password: CharArray,
    ): Result<List<Automation>> {
        // Cheap pre-check at the legacy minimum; the version-specific minimum is enforced
        // in decryptPayload once the envelope version is known (still before key derivation).
        if (password.size < LEGACY_MIN_PASSWORD_LENGTH) {
            return Result.failure(IllegalArgumentException("Password must be at least $LEGACY_MIN_PASSWORD_LENGTH characters"))
        }
        return runCatching { validateDocument(jsonContent); decryptPayload(jsonContent, password).getOrThrow() }
    }

    fun parseEncryptedImport(
        jsonContent: String,
        password: String,
    ): Result<List<Automation>> {
        val chars = password.toCharArray()
        return try {
            parseEncryptedImport(jsonContent, chars)
        } finally {
            chars.fill('\u0000')
        }
    }

    private fun decryptPayload(
        jsonContent: String,
        password: CharArray,
    ): Result<List<Automation>> {
        val trimmed = jsonContent.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Empty content"))
        }

        val envelope = try {
            parserJson.decodeFromString(FlowPilotEncryptedBackup.serializer(), trimmed)
        } catch (e: Exception) {
            return Result.failure(IllegalArgumentException("Invalid encrypted backup format", e))
        }

        if (envelope.format !in supportedEncryptedFormats) {
            return Result.failure(IllegalArgumentException("Unsupported backup format: ${envelope.format}"))
        }

        val isLegacy = envelope.version == LEGACY_ENCRYPTED_BACKUP_VERSION
        if (!isLegacy && envelope.version != ENCRYPTED_BACKUP_VERSION) {
            return Result.failure(IllegalArgumentException("Unsupported backup version: ${envelope.version}"))
        }

        if (!isLegacy && password.size < MIN_PASSWORD_LENGTH) {
            return Result.failure(IllegalArgumentException("Password must be at least $MIN_PASSWORD_LENGTH characters"))
        }

        val maxIterations = if (isLegacy) LEGACY_MAX_PBKDF2_ITERATIONS else MAX_PBKDF2_ITERATIONS
        if (envelope.iterations !in MIN_PBKDF2_ITERATIONS..maxIterations) {
            return Result.failure(IllegalArgumentException("Iteration count out of allowed range: ${envelope.iterations}"))
        }

        val cipherBase64 = envelope.ciphertext.ifBlank { envelope.data }
        if (cipherBase64.isBlank() || envelope.salt.isBlank() || envelope.iv.isBlank()) {
            return Result.failure(IllegalArgumentException("Corrupted backup envelope: missing cryptographic fields"))
        }
        if (envelope.salt.length > 32 || envelope.iv.length > 24 || cipherBase64.length > ((ImportValidator.MAX_PLAINTEXT_BYTES + 16 + 2) / 3) * 4) {
            return Result.failure(IllegalArgumentException("Encrypted backup field too large"))
        }

        val salt = try {
            Base64.getDecoder().decode(envelope.salt)
        } catch (e: Exception) {
            return Result.failure(IllegalArgumentException("Corrupted salt encoding", e))
        }

        val iv = try {
            Base64.getDecoder().decode(envelope.iv)
        } catch (e: Exception) {
            return Result.failure(IllegalArgumentException("Corrupted IV encoding", e))
        }

        val ciphertext = try {
            Base64.getDecoder().decode(cipherBase64)
        } catch (e: Exception) {
            return Result.failure(IllegalArgumentException("Corrupted ciphertext encoding", e))
        }
        if (salt.size != SALT_LENGTH_BYTES || iv.size != GCM_IV_LENGTH_BYTES || ciphertext.size !in 16..ImportValidator.MAX_PLAINTEXT_BYTES + 16) {
            return Result.failure(IllegalArgumentException("Invalid encrypted backup field size"))
        }

        val secretKey = try {
            deriveKey(password, salt, envelope.iterations)
        } catch (e: Exception) {
            return Result.failure(SecurityException("Key derivation failed", e))
        }

        val plaintextBytes = try {
            val cipher = Cipher.getInstance(CIPHER_TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv))
            cipher.doFinal(ciphertext)
        } catch (e: AEADBadTagException) {
            return Result.failure(SecurityException("Invalid password or corrupted backup payload", e))
        } catch (e: GeneralSecurityException) {
            return Result.failure(SecurityException("Decryption failed: invalid password or tampered data", e))
        } catch (e: Exception) {
            return Result.failure(SecurityException("Decryption failed", e))
        }

        if (plaintextBytes.size > ImportValidator.MAX_PLAINTEXT_BYTES) return Result.failure(IllegalArgumentException("Backup plaintext too large"))
        return runCatching {
            val plaintext = Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(plaintextBytes)).toString()
            parseDecryptedContent(plaintext).getOrThrow().also { ImportValidator.validate(it) }.map { it.normalizeTriggerStorage() }
        }
    }

    private fun parseDecryptedContent(plaintext: String): Result<List<Automation>> {
        val trimmed = plaintext.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Decrypted content is empty"))
        }

        // 1. Try parsing as full FlowPilotBackup
        try {
            val backup = parserJson.decodeFromString(FlowPilotBackup.serializer(), trimmed)
            if (backup.automations.isNotEmpty() || trimmed.contains("\"automations\"")) {
                return Result.success(backup.automations)
            }
        } catch (_: Throwable) {}

        // 2. Try parsing as List<Automation>
        try {
            val list = parserJson.decodeFromString(ListSerializer(Automation.serializer()), trimmed)
            return Result.success(list)
        } catch (_: Throwable) {}

        // 3. Try parsing as single Automation
        try {
            val single = parserJson.decodeFromString(Automation.serializer(), trimmed)
            return Result.success(listOf(single))
        } catch (_: Throwable) {}

        return Result.failure(IllegalArgumentException("Invalid decrypted automation format"))
    }

    fun isEncryptedBackup(jsonContent: String): Boolean {
        if (jsonContent.length > MAX_DOCUMENT_BYTES) return false
        val trimmed = jsonContent.trim()
        if (!trimmed.startsWith("{") || !trimmed.endsWith("}")) return false
        return try {
            val envelope = parserJson.decodeFromString(FlowPilotEncryptedBackup.serializer(), trimmed)
            envelope.format in supportedEncryptedFormats &&
                envelope.salt.isNotBlank() &&
                envelope.iv.isNotBlank() &&
                (envelope.ciphertext.isNotBlank() || envelope.data.isNotBlank())
        } catch (_: Throwable) {
            false
        }
    }

    private fun disableImportedRules(rules: List<Automation>): List<Automation> =
        rules.map { it.copy(enabled = false) }

    fun parseImport(jsonContent: String): Result<List<Automation>> {
        return runCatching {
            validateDocument(jsonContent)
            parseNormalContent(jsonContent).getOrThrow().also { ImportValidator.validate(it) }.map { it.normalizeTriggerStorage() }
        }

    }

    private fun parseNormalContent(jsonContent: String): Result<List<Automation>> {
        val trimmed = jsonContent.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Empty content"))
        }

        if (isEncryptedBackup(trimmed)) {
            return Result.failure(IllegalArgumentException("Backup is encrypted; use encrypted restore with password"))
        }

        // A malformed envelope must not be reinterpreted as a single rule.
        val root = try { parserJson.parseToJsonElement(trimmed) } catch (_: Exception) {
            return Result.failure(IllegalArgumentException("Invalid JSON format for automations"))
        }
        if (root is kotlinx.serialization.json.JsonObject && "automations" in root) {
            return try { Result.success(disableImportedRules(parserJson.decodeFromString(FlowPilotBackup.serializer(), trimmed).automations)) }
            catch (_: Exception) { Result.failure(IllegalArgumentException("Invalid JSON format for automations")) }
        }

        // 1. Try parsing as full FlowPilotBackup
        try {
            val backup = parserJson.decodeFromString(FlowPilotBackup.serializer(), trimmed)
            if (backup.automations.isNotEmpty()) {
                return Result.success(disableImportedRules(backup.automations))
            }
        } catch (_: Throwable) {}

        // 2. Try parsing as List<Automation>
        try {
            val list = parserJson.decodeFromString(ListSerializer(Automation.serializer()), trimmed)
            if (list.isNotEmpty()) {
                return Result.success(disableImportedRules(list))
            }
        } catch (_: Throwable) {}

        // 3. Try parsing as single Automation
        try {
            val single = parserJson.decodeFromString(Automation.serializer(), trimmed)
            return Result.success(listOf(single.copy(enabled = false)))
        } catch (_: Throwable) {}

        return Result.failure(IllegalArgumentException("Invalid JSON format for automations"))
    }

    internal fun resolveShareFile(shareDir: File, fileName: String): File {
        require(fileName.isNotBlank() && '/' !in fileName && '\\' !in fileName && fileName != "." && fileName != "..") {
            "Invalid share file name"
        }
        val canonicalDir = shareDir.canonicalFile
        val canonicalFile = File(canonicalDir, fileName).canonicalFile
        require(canonicalFile.parentFile == canonicalDir) {
            "Share file escapes share directory"
        }
        return canonicalFile
    }

    fun prepareShareFile(context: Context, fileName: String, content: String): Uri {
        val shareDir = File(context.cacheDir, "shares").apply { mkdirs() }
        val file = resolveShareFile(shareDir, fileName)
        file.writeText(content, Charsets.UTF_8)
        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
    }

    fun generateBackupFileName(): String {
        val dateStr = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        return "flowpilot_backup_$dateStr.json"
    }

    fun generateEncryptedBackupFileName(): String {
        val dateStr = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        return "flowpilot_encrypted_backup_$dateStr.json"
    }

    fun generateRuleFileName(ruleName: String): String {
        val safeName = ruleName.trim()
            .replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
            .take(30)
            .ifBlank { "rule" }
        return "flowpilot_$safeName.json"
    }

    fun generateEncryptedRuleFileName(ruleName: String): String {
        val safeName = ruleName.trim()
            .replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
            .take(30)
            .ifBlank { "rule" }
        return "flowpilot_encrypted_$safeName.json"
    }
}
