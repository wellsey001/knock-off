package com.wellsey.knockoff

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.msfscc.FileAttributes
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2ShareAccess
import com.hierynomus.mssmb2.SMBApiException
import com.hierynomus.security.bc.BCSecurityProvider
import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.SmbConfig
import com.hierynomus.smbj.auth.AuthenticationContext
import com.hierynomus.smbj.share.DiskShare
import java.io.File
import java.io.IOException
import java.security.KeyStore
import java.util.EnumSet
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Where backups go: a shared folder on your server. */
data class Place(val host: String, val share: String, val user: String, val password: String, val passphrase: String)

/** Keeps the server details on the phone, with the passwords locked by a key that never leaves it. */
class PlaceStore(ctx: Context) {
    private val prefs = ctx.getSharedPreferences("server", Context.MODE_PRIVATE)

    fun load(): Place? {
        val host = prefs.getString("host", null) ?: return null
        return try {
            Place(host, prefs.getString("share", "")!!, prefs.getString("user", "")!!, open(prefs.getString("password", "")!!), open(prefs.getString("passphrase", "")!!))
        } catch (e: Exception) {
            null
        }
    }

    fun save(p: Place) = prefs.edit().putString("host", p.host).putString("share", p.share).putString("user", p.user)
        .putString("password", lock(p.password)).putString("passphrase", lock(p.passphrase)).apply()

    fun forget() = prefs.edit().clear().apply()

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey("server", null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(
                KeyGenParameterSpec.Builder("server", KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build(),
            )
        }.generateKey()
    }

    private fun lock(text: String): String {
        if (text.isEmpty()) return ""
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        return Base64.encodeToString(c.iv + c.doFinal(text.toByteArray()), Base64.NO_WRAP)
    }

    private fun open(text: String): String {
        if (text.isEmpty()) return ""
        val b = Base64.decode(text, Base64.NO_WRAP)
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, b, 0, 12)) }
        return String(c.doFinal(b, 12, b.size - 12))
    }
}

data class SavedFile(val name: String, val size: Long, val time: Long)

/** Reads and writes backups on the server, over Windows file sharing (SMB), which Unraid uses. Blocking. */
class Server(private val place: Place) {
    private val folder = "Knock-Off backups"

    /** The shared folder, and any folder inside it: "backups/phone" is the share "backups", then "phone". */
    private val parts = place.share.replace('\\', '/').split('/').map { it.trim() }.filter { it.isNotEmpty() }
    private val path = (parts.drop(1) + folder).joinToString("\\")

    private fun <T> use(work: (DiskShare) -> T): T {
        val client = SMBClient(
            SmbConfig.builder().withSecurityProvider(BCSecurityProvider())
                .withTimeout(30, TimeUnit.SECONDS).withSoTimeout(30, TimeUnit.SECONDS).withBufferSize(1 shl 20).build(),
        )
        try {
            return client.use { c ->
                val host = place.host.trim().removePrefix("smb://").removePrefix("\\\\").trim('/', '\\')
                val link = try {
                    c.connect(host)
                } catch (e: Exception) {
                    throw IOException("Couldn't reach $host. Check the address, and that you're on your home Wi-Fi.")
                }
                link.use {
                    val session = try {
                        link.authenticate(
                            if (place.user.isBlank()) AuthenticationContext.guest()
                            else AuthenticationContext(place.user.trim(), place.password.toCharArray(), null),
                        )
                    } catch (e: SMBApiException) {
                        throw IOException("The server didn't accept that username and password.")
                    }
                    val share = try {
                        session.connectShare(parts.firstOrNull() ?: throw IOException("Type the name of a shared folder.")) as? DiskShare
                    } catch (e: SMBApiException) {
                        null
                    } ?: throw IOException("Couldn't open the shared folder “${parts.first()}”. Check its name, and that ${place.user.ifBlank { "guests" }} can use it.")
                    share.use { work(it) }
                }
            }
        } catch (e: SMBApiException) {
            throw IOException("The server wouldn't allow that. Check you can save files in “${place.share}”.")
        } catch (e: com.hierynomus.protocol.transport.TransportException) {
            throw IOException("The connection to your server dropped. Try again.")
        } catch (e: com.hierynomus.smbj.common.SMBRuntimeException) {
            throw IOException("The connection to your server dropped. Try again.")
        }
    }

    private fun makeFolder(d: DiskShare) {
        var at = ""
        for (p in path.split('\\')) {
            at = if (at.isEmpty()) p else "$at\\$p"
            if (!d.folderExists(at)) d.mkdir(at)
        }
    }

    /** Newest first. */
    fun list(): List<SavedFile> = use { d ->
        if (!d.folderExists(path)) emptyList()
        else d.list(path, "*.knockoff").map { SavedFile(it.fileName, it.endOfFile, it.lastWriteTime.toEpochMillis()) }.sortedByDescending { it.name }
    }

    /** Uploads under a temporary name first, so a dropped connection never leaves half a backup looking like a whole one. */
    fun put(file: File, name: String, keep: Int) = use { d ->
        makeFolder(d)
        val part = "$path\\$name.part"
        d.openFile(
            part, EnumSet.of(AccessMask.GENERIC_WRITE, AccessMask.DELETE), EnumSet.of(FileAttributes.FILE_ATTRIBUTE_NORMAL),
            SMB2ShareAccess.ALL, SMB2CreateDisposition.FILE_OVERWRITE_IF, null,
        ).use { f ->
            f.outputStream.use { out -> file.inputStream().use { it.copyTo(out, 1 shl 20) } }
            f.rename("$path\\$name", true)
        }
        // Only ever tidies files Knock-Off made itself
        d.list(path, "*.knockoff").map { it.fileName }.filter { MINE.matches(it) }.sortedDescending().drop(keep).forEach { d.rm("$path\\$it") }
    }

    fun get(name: String, to: File) = use { d ->
        d.openFile(
            "$path\\$name", EnumSet.of(AccessMask.GENERIC_READ), null, SMB2ShareAccess.ALL, SMB2CreateDisposition.FILE_OPEN, null,
        ).use { f -> f.inputStream.use { input -> to.outputStream().use { input.copyTo(it, 1 shl 20) } } }
    }

    private companion object { val MINE = Regex("""\d{4}-\d\d-\d\d \d{4}( .*)?\.knockoff""") }
}
