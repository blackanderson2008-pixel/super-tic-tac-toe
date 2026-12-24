package com.jchuang1977.supertictactoe.online.protocol

import com.jchuang1977.supertictactoe.domain.engine.UltimateTttEngine
import com.jchuang1977.supertictactoe.domain.model.GameConfig
import com.jchuang1977.supertictactoe.domain.model.GameMode
import com.jchuang1977.supertictactoe.domain.model.Player
import kotlinx.serialization.encodeToString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OnlineProtocolTest {

    @Test
    fun commitReveal_verifiesHonestRevealAndRejectsTampering() {
        val nonceA = CommitRevealHelper.generateNonce()
        val nonceB = CommitRevealHelper.generateNonce()
        val hashA = CommitRevealHelper.sha256Hex(nonceA)

        assertTrue(CommitRevealHelper.verifyCommitment(nonceA, hashA))
        assertFalse(CommitRevealHelper.verifyCommitment("tampered_nonce", hashA))

        val seedHost = CommitRevealHelper.deriveGameSeed(nonceA, nonceB)
        val seedGuest = CommitRevealHelper.deriveGameSeed(nonceA, nonceB)
        assertEquals(seedHost, seedGuest)
        assertEquals(
            CommitRevealHelper.deriveHostSide(seedHost),
            CommitRevealHelper.deriveHostSide(seedGuest),
        )
    }

    @Test
    fun roomCodeGeneration_excludesAmbiguousCharsAndValidatesLength() {
        repeat(50) {
            val code = CommitRevealHelper.generateRoomCode()
            assertEquals(6, code.length)
            assertTrue(CommitRevealHelper.isValidRoomCode(code))
            assertFalse(code.contains('0'))
            assertFalse(code.contains('O'))
            assertFalse(code.contains('1'))
            assertFalse(code.contains('I'))
        }
    }

    @Test
    fun stateHash_isDeterministicAndSensitiveToMoves() {
        val config = GameConfig(mode = GameMode.PVP)
        val s0 = UltimateTttEngine.newGame(config)
        val s1a = UltimateTttEngine.applyMove(s0, 4, 2)
        val s1b = UltimateTttEngine.applyMove(s0, 4, 2)
        val s1Other = UltimateTttEngine.applyMove(s0, 4, 3)

        assertEquals(UltimateTttEngine.stateHash(s1a), UltimateTttEngine.stateHash(s1b))
        assertNotEquals(UltimateTttEngine.stateHash(s0), UltimateTttEngine.stateHash(s1a))
        assertNotEquals(UltimateTttEngine.stateHash(s1a), UltimateTttEngine.stateHash(s1Other))
    }

    @Test
    fun moveMsgSerialization_roundTripsCleanly() {
        val original = MoveMsg(
            matchId = "m_1234",
            senderId = "sttt_a",
            ply = 0,
            boardIndex = 4,
            cellIndex = 2,
            player = Player.X,
            stateHash = "abc123",
            ts = 1000L,
        )
        val encoded = OnlineJson.codec.encodeToString(original)
        val decoded = OnlineJson.codec.decodeFromString<MoveMsg>(encoded)
        assertEquals(original, decoded)
    }
}
