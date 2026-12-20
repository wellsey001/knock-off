package com.wellsey.knockoff

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

class WrongPassphrase : IOException("That passphrase doesn't open this backup.")

/**
 * A backup file locked with your passphrase (AES-256-GCM). It's written in pieces, each numbered and
 * with the last one marked, so a piece that's changed, missing or out of order is always noticed.
 * No Android code, so it can be tested on its own.
 */
object Sealed {
    private val MAGIC = "KNOCKOF1".toByteArray()
    private const val ROUNDS = 310_000
    private const val PIECE = 1 shl 20

    private fun key(passphrase: String, salt: ByteArray, rounds: Int): SecretKeySpec {
        val made = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(passphrase.toCharArray(), salt, rounds, 256))
        return SecretKeySpec(made.encoded, "AES")
    }

    private fun label(salt: ByteArray, index: Long, last: Boolean): ByteArray =
        ByteBuffer.allocate(salt.size + 9).put(salt).putLong(index).put(if (last) 1 else 0).array()

    fun write(to: OutputStream, passphrase: String): OutputStream {
        val random = SecureRandom()
        val salt = ByteArray(16).also(random::nextBytes)
        val key = key(passphrase, salt, ROUNDS)
        val out = DataOutputStream(to)
        out.write(MAGIC)
        out.writeInt(ROUNDS)
        out.write(salt)
        return object : OutputStream() {
            private val buffer = ByteArray(PIECE)
            private var used = 0
            private var index = 0L
            private var closed = false

            private fun flushPiece(last: Boolean) {
                val iv = ByteArray(12).also(random::nextBytes)
                val c = Cipher.getInstance("AES/GCM/NoPadding")
                c.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
                c.updateAAD(label(salt, index, last))
                val locked = c.doFinal(buffer, 0, used)
                out.writeBoolean(last)
                out.writeInt(locked.size)
                out.write(iv)
                out.write(locked)
                index++
                used = 0
            }

            override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)

            override fun write(b: ByteArray, off: Int, len: Int) {
                var at = off
                var left = len
                while (left > 0) {
                    if (used == PIECE) flushPiece(last = false)
                    val n = minOf(left, PIECE - used)
                    System.arraycopy(b, at, buffer, used, n)
                    used += n
                    at += n
                    left -= n
                }
            }

            override fun close() {
                if (closed) return
                closed = true
                flushPiece(last = true)
                out.close()
            }
        }
    }

    fun read(from: InputStream, passphrase: String): InputStream {
        val input = DataInputStream(from.buffered(64 * 1024))
        val magic = ByteArray(MAGIC.size)
        try {
            input.readFully(magic)
        } catch (e: IOException) {
            throw IOException("That isn't a Knock-Off backup.")
        }
        if (!magic.contentEquals(MAGIC)) throw IOException("That isn't a Knock-Off backup.")
        val rounds = input.readInt()
        if (rounds !in 10_000..5_000_000) throw IOException("This backup is damaged.")
        val salt = ByteArray(16).also(input::readFully)
        val key = key(passphrase, salt, rounds)
        return object : InputStream() {
            private var piece = ByteArray(0)
            private var at = 0
            private var index = 0L
            private var done = false

            private fun next(): Boolean {
                if (done) return false
                try {
                    val last = input.readBoolean()
                    val size = input.readInt()
                    if (size !in 16..PIECE + 16) throw IOException("This backup is damaged.")
                    val iv = ByteArray(12).also(input::readFully)
                    val locked = ByteArray(size).also(input::readFully)
                    val c = Cipher.getInstance("AES/GCM/NoPadding")
                    c.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
                    c.updateAAD(label(salt, index, last))
                    piece = c.doFinal(locked)
                    at = 0
                    index++
                    done = last
                } catch (e: GeneralSecurityException) {
                    if (index == 0L) throw WrongPassphrase()
                    throw IOException("This backup is damaged.")
                } catch (e: java.io.EOFException) {
                    throw IOException("This backup is cut short.")
                }
                return true
            }

            override fun read(): Int {
                val one = ByteArray(1)
                return if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 0xFF
            }

            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (len == 0) return 0
                while (at == piece.size) if (!next()) return -1
                val n = minOf(len, piece.size - at)
                System.arraycopy(piece, at, b, off, n)
                at += n
                return n
            }

            override fun close() = input.close()
        }
    }
}
