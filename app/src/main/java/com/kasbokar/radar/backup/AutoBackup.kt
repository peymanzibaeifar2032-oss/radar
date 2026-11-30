package com.kasbokar.radar.backup

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.work.*
import com.kasbokar.radar.RadarApp
import com.kasbokar.radar.core.BackupCodec
import com.kasbokar.radar.core.Jalali
import com.kasbokar.radar.core.Time
import com.kasbokar.radar.data.AppSettings
import java.io.File
import java.security.KeyStore
import java.time.LocalDate
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/** Encrypts small secrets on the device. Production uses the Android Keystore (key never leaves secure hardware/OS). */
interface SecretBox {
    fun seal(plain: ByteArray): String
    fun open(sealed: String): ByteArray
}

@OptIn(ExperimentalEncodingApi::class)
class KeystoreSecretBox(private val alias: String = "radar_auto_backup_v1") : SecretBox {
    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry(alias, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return gen.generateKey()
    }

    override fun seal(plain: ByteArray): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key())
        return Base64.encode(c.iv) + ":" + Base64.encode(c.doFinal(plain))
    }

    override fun open(sealed: String): ByteArray {
        val (iv, data) = sealed.split(':').let { it[0] to it[1] }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, Base64.decode(iv)))
        return c.doFinal(Base64.decode(data))
    }

    fun deleteKey() = runCatching { KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.deleteEntry(alias) }
}

/**
 * Holds the automatic-backup passphrase, encrypted with a Keystore key. The passphrase is chosen by the user,
 * never hard-coded, never included in any backup file and never sent anywhere.
 */
class PassphraseStore(ctx: Context, private val box: SecretBox) {
    private val sp = ctx.getSharedPreferences("radar_secure", Context.MODE_PRIVATE)
    fun has(): Boolean = sp.contains("autoPass")
    fun set(pass: String) { sp.edit().putString("autoPass", box.seal(pass.toByteArray(Charsets.UTF_8))).apply() }
    fun get(): String? = sp.getString("autoPass", null)?.let { runCatching { String(box.open(it), Charsets.UTF_8) }.getOrNull() }
    fun clear() { sp.edit().remove("autoPass").apply() }
}

data class AutoBackupFile(val name: String, val modified: Long, val size: Long, val uri: Uri?, val file: File?)

object AutoBackup {
    const val PREFIX = "RADAR-auto-"
    private const val WORK = "radar-auto-backup"
    val DAY_OPTIONS = listOf(1, 3, 7)
    val KEEP_OPTIONS = listOf(3, 5, 10)

    @Volatile var boxFactory: () -> SecretBox = { KeystoreSecretBox() }
    fun passphrases(ctx: Context) = PassphraseStore(ctx.applicationContext, boxFactory())

    fun schedule(ctx: Context, s: AppSettings, replace: Boolean = false) {
        val wm = WorkManager.getInstance(ctx)
        if (!s.autoBackup) { wm.cancelUniqueWork(WORK); return }
        val days = s.autoBackupDays.coerceIn(1, 30).toLong()
        val req = PeriodicWorkRequestBuilder<AutoBackupWorker>(days, TimeUnit.DAYS)
            .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).setRequiresStorageNotLow(true).build())
            .setInitialDelay(15, TimeUnit.MINUTES)
            .build()
        wm.enqueueUniquePeriodicWork(WORK, if (replace) ExistingPeriodicWorkPolicy.UPDATE else ExistingPeriodicWorkPolicy.KEEP, req)
    }

    fun runNow(ctx: Context) {
        WorkManager.getInstance(ctx).enqueueUniqueWork("$WORK-now", ExistingWorkPolicy.REPLACE, OneTimeWorkRequestBuilder<AutoBackupWorker>().build())
    }

    fun fileName(now: Long = System.currentTimeMillis()): String {
        val d = Time.dateTime(now)
        val j = Jalali.fromGregorian(d.toLocalDate())
        return PREFIX + "%04d-%02d-%02d-%02d%02d%02d.json".format(j.y, j.m, j.d, d.hour, d.minute, d.second)
    }

    /** App-specific folder (Android/data/com.kasbokar.radar/files/RADAR-backups). No storage permission needed. */
    fun appFolder(ctx: Context): File = (ctx.getExternalFilesDir("RADAR-backups") ?: File(ctx.filesDir, "auto-backups")).apply { mkdirs() }

    /** Writes one encrypted backup and deletes the oldest automatic ones beyond [keep]. Returns the file name. */
    fun write(ctx: Context, tree: String, text: String, keep: Int): String {
        val name = fileName()
        if (tree.isBlank()) {
            val dir = appFolder(ctx)
            File(dir, name).writeText(text)
            dir.listFiles { f -> f.name.startsWith(PREFIX) }?.sortedByDescending { it.name }?.drop(keep)?.forEach { it.delete() }
        } else {
            val treeUri = Uri.parse(tree)
            val cr = ctx.contentResolver
            val parent = DocumentsContract.buildDocumentUriUsingTree(treeUri, DocumentsContract.getTreeDocumentId(treeUri))
            val doc = DocumentsContract.createDocument(cr, parent, "application/json", name) ?: error("ساخت فایل در پوشهٔ انتخابی ممکن نشد")
            cr.openOutputStream(doc, "wt")!!.use { it.write(text.toByteArray(Charsets.UTF_8)) }
            list(ctx, tree).drop(keep).forEach { f -> f.uri?.let { runCatching { DocumentsContract.deleteDocument(cr, it) } } }
        }
        return name
    }

    /** Automatic backups, newest first. */
    fun list(ctx: Context, tree: String): List<AutoBackupFile> {
        if (tree.isBlank()) {
            return appFolder(ctx).listFiles { f -> f.name.startsWith(PREFIX) }?.sortedByDescending { it.name }
                ?.map { AutoBackupFile(it.name, it.lastModified(), it.length(), null, it) } ?: emptyList()
        }
        return runCatching {
            val treeUri = Uri.parse(tree)
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, DocumentsContract.getTreeDocumentId(treeUri))
            val out = mutableListOf<AutoBackupFile>()
            ctx.contentResolver.query(children, arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_LAST_MODIFIED, DocumentsContract.Document.COLUMN_SIZE,
            ), null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    val name = c.getString(1) ?: continue
                    if (!name.startsWith(PREFIX)) continue
                    out += AutoBackupFile(name, c.getLong(2), c.getLong(3), DocumentsContract.buildDocumentUriUsingTree(treeUri, c.getString(0)), null)
                }
            }
            out.sortedByDescending { it.name }
        }.getOrDefault(emptyList())
    }

    fun read(ctx: Context, f: AutoBackupFile): String =
        f.file?.readText() ?: ctx.contentResolver.openInputStream(f.uri!!)!!.use { it.readBytes().toString(Charsets.UTF_8) }
}

class AutoBackupWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val repo = (applicationContext as RadarApp).repo
        val s = repo.settings.state.value
        if (!s.autoBackup) return Result.success()
        val pass = AutoBackup.passphrases(applicationContext).get()
        if (pass.isNullOrEmpty()) {
            repo.settings.update { it.copy(autoBackupLastError = "رمز پشتیبان خودکار پیدا نشد؛ دوباره تنظیمش کن") }
            return Result.success()
        }
        return runCatching {
            val text = BackupCodec.encode(repo.snapshot(), pass)
            AutoBackup.write(applicationContext, s.autoBackupTree, text, s.autoBackupKeep.coerceIn(1, 30))
        }.fold(
            onSuccess = { repo.settings.update { it.copy(autoBackupLastAt = System.currentTimeMillis(), autoBackupLastError = "") }; Result.success() },
            onFailure = { e ->
                repo.settings.update { it.copy(autoBackupLastError = (e.message ?: e.javaClass.simpleName).take(160)) }
                if (runAttemptCount < 2) Result.retry() else Result.success()
            },
        )
    }
}
