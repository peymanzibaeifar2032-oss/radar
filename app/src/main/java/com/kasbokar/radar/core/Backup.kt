package com.kasbokar.radar.core

import com.kasbokar.radar.data.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

@Serializable
data class BackupData(
    val format: String = "radar-backup",
    val schema: Int = 1,
    val appVersion: String = "1.0.0",
    val exportedAt: Long = System.currentTimeMillis(),
    val projects: List<Project> = emptyList(),
    val tasks: List<Task> = emptyList(),
    val opportunities: List<Opportunity> = emptyList(),
    val memory: List<MemoryItem> = emptyList(),
    val finance: List<FinanceRecord> = emptyList(),
    val goals: List<Goal> = emptyList(),
    val decisions: List<Decision> = emptyList(),
    val activity: List<Activity> = emptyList(),
    /** Added in 1.1.0 (optional, so 1.0.0 backups still load and 1.0.0 simply ignores it). */
    val budgets: List<Budget> = emptyList(),
    /** Added in 1.3.0 (optional): RADAR Research results. */
    val research: List<ResearchRun> = emptyList(),
    val researchSources: List<ResearchSource> = emptyList(),
    val researchFindings: List<ResearchFinding> = emptyList(),
    /** Added in 1.5.1 (optional). */
    val researchQa: List<ResearchQa> = emptyList(),
    val settings: Map<String, String> = emptyMap(),
) {
    val count get() = projects.size + tasks.size + opportunities.size + memory.size + finance.size + goals.size + decisions.size
}

@Serializable
private data class Envelope(
    val format: String = "radar-backup-encrypted",
    val schema: Int = 1,
    val kdf: String = "PBKDF2WithHmacSHA256",
    val iterations: Int,
    val salt: String,
    val iv: String,
    val cipher: String = "AES/GCM/NoPadding",
    val data: String,
)

class BackupException(msg: String) : Exception(msg)

/** JSON backup with optional password encryption (PBKDF2-SHA256 → AES-256-GCM). */
@OptIn(ExperimentalEncodingApi::class)
object BackupCodec {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = true }
    private const val ITER = 120_000

    fun encode(data: BackupData, password: String? = null): String {
        val plain = json.encodeToString(data)
        if (password.isNullOrEmpty()) return plain
        val rnd = SecureRandom()
        val salt = ByteArray(16).also { rnd.nextBytes(it) }
        val iv = ByteArray(12).also { rnd.nextBytes(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key(password, salt, ITER), GCMParameterSpec(128, iv))
        val enc = c.doFinal(plain.toByteArray(Charsets.UTF_8))
        return json.encodeToString(Envelope(iterations = ITER, salt = Base64.encode(salt), iv = Base64.encode(iv), data = Base64.encode(enc)))
    }

    fun isEncrypted(text: String): Boolean = runCatching {
        Json.parseToJsonElement(text).jsonObject["format"]?.jsonPrimitive?.content == "radar-backup-encrypted"
    }.getOrDefault(false)

    fun decode(text: String, password: String? = null): BackupData {
        val root = runCatching { Json.parseToJsonElement(text).jsonObject }.getOrNull() ?: throw BackupException("فایل پشتیبان معتبر نیست")
        val plain = when (root["format"]?.jsonPrimitive?.content) {
            "radar-backup" -> text
            "radar-backup-encrypted" -> {
                if (password.isNullOrEmpty()) throw BackupException("این پشتیبان رمز دارد؛ رمز را وارد کن")
                val env = json.decodeFromString<Envelope>(text)
                try {
                    val c = Cipher.getInstance("AES/GCM/NoPadding")
                    c.init(Cipher.DECRYPT_MODE, key(password, Base64.decode(env.salt), env.iterations), GCMParameterSpec(128, Base64.decode(env.iv)))
                    String(c.doFinal(Base64.decode(env.data)), Charsets.UTF_8)
                } catch (e: Exception) { throw BackupException("رمز اشتباه است یا فایل آسیب دیده") }
            }
            else -> throw BackupException("این فایل پشتیبان RADAR نیست")
        }
        val d = runCatching { json.decodeFromString<BackupData>(plain) }.getOrElse { throw BackupException("محتوای پشتیبان خوانا نیست") }
        if (d.schema > 1) throw BackupException("این پشتیبان با نسخهٔ جدیدتر RADAR ساخته شده")
        return d
    }

    private fun key(password: String, salt: ByteArray, iter: Int): SecretKeySpec {
        val f = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val k = f.generateSecret(PBEKeySpec(password.toCharArray(), salt, iter, 256)).encoded
        return SecretKeySpec(k, "AES")
    }
}

/** PIN hashing for the optional app lock (salted SHA-256, many rounds). Nothing is stored in plain text. */
@OptIn(ExperimentalEncodingApi::class)
object PinHasher {
    fun newSalt(): String = Base64.encode(ByteArray(16).also { SecureRandom().nextBytes(it) })
    fun hash(pin: String, salt: String): String {
        var h = (salt + ":" + pin).toByteArray()
        val md = MessageDigest.getInstance("SHA-256")
        repeat(20_000) { h = md.digest(h) }
        return Base64.encode(h)
    }
    fun verify(pin: String, salt: String, expected: String) = MessageDigest.isEqual(hash(pin, salt).toByteArray(), expected.toByteArray())
}
