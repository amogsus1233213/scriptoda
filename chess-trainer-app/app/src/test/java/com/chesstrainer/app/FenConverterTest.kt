package com.chesstrainer.app

import com.chesstrainer.app.Positions.AFTER_E4
import com.chesstrainer.app.Positions.AFTER_E4_E5_NF3
import com.chesstrainer.app.Positions.ITALIAN
import com.chesstrainer.app.Positions.ITALIAN_CASTLED
import com.chesstrainer.app.Positions.FRENCH_EXF6
import com.chesstrainer.app.Positions.FRENCH_F5
import com.chesstrainer.app.Positions.KID
import com.chesstrainer.app.Positions.KID_CASTLED
import com.chesstrainer.app.Positions.KID_E5
import com.chesstrainer.app.Positions.KID_NF3
import com.chesstrainer.app.Positions.NAJDORF
import com.chesstrainer.app.Positions.NAJDORF_E5
import com.chesstrainer.app.Positions.NAJDORF_NB3
import com.chesstrainer.app.Positions.PAWN_ENDGAME
import com.chesstrainer.app.Positions.START
import com.chesstrainer.app.Positions.placement
import com.chesstrainer.app.service.BoardPositionParser
import com.chesstrainer.app.service.FenConverter
import com.chesstrainer.app.vision.Fen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FenConverterTest {

    private fun startPositions(): Map<String, Char> = buildMap {
        "rnbqkbnr".forEachIndexed { i, c ->
            put("${'a' + i}1", c.uppercaseChar())
            put("${'a' + i}2", 'P')
            put("${'a' + i}7", 'p')
            put("${'a' + i}8", c)
        }
    }

    @Test
    fun startingPositionProducesStandardFen() {
        assertEquals(START, FenConverter.positionsToFen(startPositions()))
    }

    @Test
    fun blackToMoveAfterE4() {
        val positions = startPositions().toMutableMap()
        positions.remove("e2")
        positions["e4"] = 'P'
        // The placement cannot know the en passant square or counters.
        assertEquals(
            "rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1",
            FenConverter.positionsToFen(positions, whiteToMove = false),
        )
    }

    @Test
    fun fenToPositionsReadsStartingPosition() {
        val positions = FenConverter.fenToPositions(START)
        assertEquals(32, positions.size)
        assertEquals('K', positions["e1"])
        assertEquals('k', positions["e8"])
        assertEquals('Q', positions["d1"])
        assertEquals('q', positions["d8"])
        assertEquals('N', positions["g1"])
        assertEquals('p', positions["h7"])
        assertEquals(null, positions["e4"])
        assertEquals(startPositions(), positions)
    }

    @Test
    fun fenToPositionsAcceptsPlacementOnly() {
        val positions = FenConverter.fenToPositions(placement(AFTER_E4_E5_NF3))
        assertEquals('N', positions["f3"])
        assertEquals('P', positions["e4"])
        assertEquals('p', positions["e5"])
        assertEquals(null, positions["g1"])
        assertEquals(null, positions["e2"])
    }

    @Test
    fun roundTripPositionsToFenAndBack() {
        for (fen in listOf(START, AFTER_E4, AFTER_E4_E5_NF3, ITALIAN, ITALIAN_CASTLED)) {
            val positions = FenConverter.fenToPositions(fen)
            val rebuilt = FenConverter.positionsToFen(positions, FenConverter.sideToMove(fen))
            assertEquals(placement(fen), placement(rebuilt))
            assertEquals(positions, FenConverter.fenToPositions(rebuilt))
        }
    }

    @Test
    fun castlingRightsInferredFromPlacement() {
        // After 4.O-O white has no rights left; the placement shows that too.
        val fen = FenConverter.positionsToFen(FenConverter.fenToPositions(ITALIAN_CASTLED), whiteToMove = false)
        assertEquals("r1bqk1nr/pppp1ppp/2n5/2b1p3/2B1P3/5N2/PPPP1PPP/RNBQ1RK1 b kq - 0 1", fen)
        // Bare kings: no rights at all.
        val kings = FenConverter.positionsToFen(mapOf("e1" to 'K', "e8" to 'k'))
        assertEquals("4k3/8/8/8/8/8/8/4K3 w - - 0 1", kings)
    }

    @Test
    fun invalidEntriesAreLeftOut() {
        val fen = FenConverter.positionsToFen(mapOf("e1" to 'K', "e8" to 'k', "z9" to 'Q', "d4" to 'x'))
        assertEquals("4k3/8/8/8/8/8/8/4K3 w - - 0 1", fen)
    }

    @Test
    fun malformedFenGivesEmptyMap() {
        assertTrue(FenConverter.fenToPositions("").isEmpty())
        assertTrue(FenConverter.fenToPositions("not a fen").isEmpty())
        // Seven ranks.
        assertTrue(FenConverter.fenToPositions("rnbqkbnr/pppppppp/8/8/8/PPPPPPPP/RNBQKBNR w - - 0 1").isEmpty())
        // Rank with nine files.
        assertTrue(FenConverter.fenToPositions("rnbqkbnrp/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR").isEmpty())
        // Rank with seven files.
        assertTrue(FenConverter.fenToPositions("rnbqkbn/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR").isEmpty())
        // Unknown piece letter.
        assertTrue(FenConverter.fenToPositions("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNX").isEmpty())
        // Digit 9 is not valid.
        assertTrue(FenConverter.fenToPositions("9/8/8/8/8/8/8/8").isEmpty())
    }

    @Test
    fun emptyBoardIsWellFormed() {
        assertTrue(FenConverter.fenToPositions("8/8/8/8/8/8/8/8").isEmpty())
        assertEquals("8/8/8/8/8/8/8/8 w - - 0 1", FenConverter.positionsToFen(emptyMap()))
    }

    @Test
    fun sideToMove() {
        assertTrue(FenConverter.sideToMove(START))
        assertFalse(FenConverter.sideToMove(AFTER_E4))
        assertFalse(FenConverter.sideToMove("${placement(AFTER_E4)}   B"))
        // Missing field defaults to white.
        assertTrue(FenConverter.sideToMove(placement(AFTER_E4)))
    }

    @Test
    fun boardPositionParserPositionsToFenMatchesFenConverter() {
        for (fen in listOf(START, AFTER_E4_E5_NF3, ITALIAN, ITALIAN_CASTLED)) {
            val positions = FenConverter.fenToPositions(fen)
            assertEquals(FenConverter.positionsToFen(positions), BoardPositionParser.positionsToFen(positions))
        }
    }

    @Test
    fun inferCastlingRights() {
        assertEquals("KQkq", BoardPositionParser.inferCastlingRights(startPositions()))
        assertEquals("kq", BoardPositionParser.inferCastlingRights(FenConverter.fenToPositions(ITALIAN_CASTLED)))
        val noRookH1 = startPositions() - "h1"
        assertEquals("Qkq", BoardPositionParser.inferCastlingRights(noRookH1))
        assertEquals("-", BoardPositionParser.inferCastlingRights(emptyMap()))
    }

    // vision.Fen builds a FEN from the 8x8 letters read off the screen.

    private fun screenLetters(fen: String): Array<CharArray> =
        placement(fen).split('/').map { row ->
            buildString { row.forEach { c -> if (c.isDigit()) repeat(c - '0') { append('.') } else append(c) } }
                .toCharArray()
        }.toTypedArray()

    @Test
    fun visionFenBuildWithWhiteAtBottom() {
        assertEquals(START, Fen.build(screenLetters(START), whiteAtBottom = true))
        assertEquals(
            "r1bqk1nr/pppp1ppp/2n5/2b1p3/2B1P3/5N2/PPPP1PPP/RNBQK2R w KQkq - 0 1",
            Fen.build(screenLetters(ITALIAN), whiteAtBottom = true),
        )
    }

    @Test
    fun visionFenBuildWithBoardFlipped() {
        // Black at the bottom: the screen shows the board rotated by 180 degrees.
        val rotated = screenLetters(AFTER_E4_E5_NF3).reversedArray().map { it.reversedArray() }.toTypedArray()
        assertEquals(
            "rnbqkbnr/pppp1ppp/8/4p3/4P3/5N2/PPPP1PPP/RNBQKB1R b KQkq - 0 1",
            Fen.build(rotated, whiteAtBottom = false, whiteToMove = false),
        )
    }

    // ---------------------------------------------------------------------------------- mid-game

    private val midGame = listOf(
        NAJDORF, NAJDORF_E5, NAJDORF_NB3, KID_NF3, KID, KID_E5, KID_CASTLED, FRENCH_F5, FRENCH_EXF6, PAWN_ENDGAME,
    )

    /** The FEN fields a placement alone can tell: placement, side to move and castling. */
    private fun firstThreeFields(fen: String) = fen.trim().split(Regex("\\s+")).take(3)

    @Test
    fun midGameRoundTrips() {
        for (fen in midGame) {
            val positions = FenConverter.fenToPositions(fen)
            assertFalse(fen, positions.isEmpty())
            val rebuilt = FenConverter.positionsToFen(positions, FenConverter.sideToMove(fen))
            // In all of these the castling rights are exactly what the placement allows.
            assertEquals(fen, firstThreeFields(fen), firstThreeFields(rebuilt))
            assertEquals(fen, positions, FenConverter.fenToPositions(rebuilt))
            // The history-dependent fields are reset: a placement cannot know them.
            assertTrue(rebuilt, rebuilt.endsWith(" - 0 1"))
        }
    }

    @Test
    fun midGamePieceCounts() {
        assertEquals(30, FenConverter.fenToPositions(NAJDORF).size)
        assertEquals(32, FenConverter.fenToPositions(KID).size)
        assertEquals(31, FenConverter.fenToPositions(FRENCH_EXF6).size)
        assertEquals(5, FenConverter.fenToPositions(PAWN_ENDGAME).size)
        val najdorf = FenConverter.fenToPositions(NAJDORF)
        assertEquals('N', najdorf["d4"])
        assertEquals(null, najdorf["d2"])
        assertEquals('P', najdorf["c2"])
        assertEquals(null, najdorf["c7"])
        assertEquals('p', najdorf["a6"])
    }

    @Test
    fun asymmetricCastlingRights() {
        // King's Indian: black has castled, white has not.
        assertEquals("KQ", firstThreeFields(FenConverter.positionsToFen(FenConverter.fenToPositions(KID)))[2])
        // Italian after 4.O-O: only black keeps its rights.
        assertEquals(
            "kq",
            firstThreeFields(FenConverter.positionsToFen(FenConverter.fenToPositions(ITALIAN_CASTLED)))[2],
        )
        // One rook gone on each side, on opposite wings.
        val mixed = "4k2r/pppq1ppp/2npbn2/4p3/4P3/2NPBN2/PPPQ1PPP/R3K3 w Qk - 0 12"
        val positions = FenConverter.fenToPositions(mixed)
        assertEquals("Qk", firstThreeFields(FenConverter.positionsToFen(positions))[2])
        assertEquals("Qk", BoardPositionParser.inferCastlingRights(positions))
        // Kings off their home squares: no rights for anyone, rooks at home or not.
        assertEquals("-", firstThreeFields(FenConverter.positionsToFen(FenConverter.fenToPositions(KID_CASTLED)))[2])
        // The placement only gives an upper bound: a king that moved and went back looks unmoved.
        val kingReturned = "rnbqkbnr/pppp1ppp/8/4p3/4P3/8/PPPP1PPP/RNBQKBNR w kq - 2 3"
        assertEquals("KQkq", firstThreeFields(FenConverter.positionsToFen(FenConverter.fenToPositions(kingReturned)))[2])
    }

    @Test
    fun midGameEnPassantPositions() {
        // The en passant field is read past, not mistaken for part of the placement.
        val before = FenConverter.fenToPositions(FRENCH_F5)
        assertEquals('p', before["f5"])
        assertEquals('P', before["e5"])
        assertEquals(null, before["f6"])
        assertTrue(FenConverter.sideToMove(FRENCH_F5))
        // After exf6 e.p. the captured pawn is gone from f5, not from f6.
        val after = FenConverter.fenToPositions(FRENCH_EXF6)
        assertEquals('P', after["f6"])
        assertEquals(null, after["f5"])
        assertEquals(null, after["e5"])
        assertEquals(before.size - 1, after.size)
        assertFalse(FenConverter.sideToMove(FRENCH_EXF6))
        // Rebuilt from the placement, the en passant square is unknown.
        assertEquals(
            "${placement(FRENCH_F5)} w KQkq - 0 1",
            FenConverter.positionsToFen(before, whiteToMove = true),
        )
        assertEquals(
            "${placement(NAJDORF_E5)} w KQkq - 0 1",
            FenConverter.positionsToFen(FenConverter.fenToPositions(NAJDORF_E5), whiteToMove = true),
        )
    }

    @Test
    fun visionFenBuildOfMidGamePositions() {
        for (fen in listOf(NAJDORF, KID, PAWN_ENDGAME)) {
            val white = FenConverter.sideToMove(fen)
            assertEquals(placement(fen), placement(Fen.build(screenLetters(fen), whiteAtBottom = true, whiteToMove = white)))
            // Joined as black: the screen shows the board rotated.
            val rotated = screenLetters(fen).reversedArray().map { it.reversedArray() }.toTypedArray()
            assertEquals(placement(fen), placement(Fen.build(rotated, whiteAtBottom = false, whiteToMove = white)))
        }
    }
}
