package com.jchuang1977.supertictactoe.online.protocol

import com.jchuang1977.supertictactoe.domain.model.Player
import java.security.MessageDigest
import java.security.SecureRandom

object CommitRevealHelper {
    private const val ROOM_CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    private val secureRandom = SecureRandom()

    fun sha256Hex(input: String): String {
        val bytes = MessageDigest.getInstance("SHA-256")
            .digest(input.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun generateNonce(): String {
        val bytes = ByteArray(16)
        secureRandom.nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun generateMatchId(): String {
        val bytes = ByteArray(8)
        secureRandom.nextBytes(bytes)
        return "m_${bytes.joinToString("") { "%02x".format(it) }}"
    }

    fun generateRoomCode(): String = buildString(6) {
        repeat(6) {
            append(ROOM_CODE_ALPHABET[secureRandom.nextInt(ROOM_CODE_ALPHABET.length)])
        }
    }

    fun sanitizeRoomCode(raw: String): String =
        raw.uppercase().filter { it in ROOM_CODE_ALPHABET }.take(6)

    fun isValidRoomCode(code: String): Boolean =
        code.length == 6 && code.all { it in ROOM_CODE_ALPHABET }

    fun verifyCommitment(nonceA: String, expectedHashA: String): Boolean =
        sha256Hex(nonceA).equals(expectedHashA, ignoreCase = true)

    fun deriveGameSeed(nonceA: String, nonceB: String): String =
        sha256Hex("$nonceA:$nonceB")

    fun deriveHostSide(gameSeed: String): Player {
        val firstByte = gameSeed.take(2).toIntOrNull(16) ?: 0
        return if (firstByte % 2 == 0) Player.X else Player.O
    }
}
