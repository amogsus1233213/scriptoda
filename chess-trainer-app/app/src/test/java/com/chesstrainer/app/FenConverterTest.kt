package com.chesstrainer.app

import com.chesstrainer.app.Positions.AFTER_E4
import com.chesstrainer.app.Positions.AFTER_E4_E5_NF3
import com.chesstrainer.app.Positions.ITALIAN
import com.chesstrainer.app.Positions.ITALIAN_CASTLED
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
}
