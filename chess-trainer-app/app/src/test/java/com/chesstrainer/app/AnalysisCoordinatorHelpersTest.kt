package com.chesstrainer.app

import com.chesstrainer.app.Positions.AFTER_E4
import com.chesstrainer.app.Positions.AFTER_E4_E5
import com.chesstrainer.app.Positions.AFTER_E4_E5_NF3
import com.chesstrainer.app.Positions.ALEKHINE_D5
import com.chesstrainer.app.Positions.ALEKHINE_E5
import com.chesstrainer.app.Positions.ITALIAN
import com.chesstrainer.app.Positions.ITALIAN_CASTLED
import com.chesstrainer.app.Positions.FRENCH_EXF6
import com.chesstrainer.app.Positions.FRENCH_F5
import com.chesstrainer.app.Positions.KID
import com.chesstrainer.app.Positions.KID_BE2
import com.chesstrainer.app.Positions.KID_CASTLED
import com.chesstrainer.app.Positions.KID_DXE5
import com.chesstrainer.app.Positions.KID_E5
import com.chesstrainer.app.Positions.KID_NF3
import com.chesstrainer.app.Positions.NAJDORF
import com.chesstrainer.app.Positions.NAJDORF_BE3
import com.chesstrainer.app.Positions.NAJDORF_E5
import com.chesstrainer.app.Positions.NAJDORF_NB3
import com.chesstrainer.app.Positions.PAWN_ENDGAME
import com.chesstrainer.app.Positions.START
import com.chesstrainer.app.Positions.START_PLACEMENT
import com.chesstrainer.app.Positions.placement
import com.chesstrainer.app.service.AnalysisCoordinator
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure helpers of [AnalysisCoordinator]. They are private and the class needs an Android
 * Context, so an instance is allocated without running the constructor and the helpers are
 * called through reflection. None of them touches Android or instance state other than the
 * half-move clock (0 in a fresh instance).
 */
class AnalysisCoordinatorHelpersTest {

    private val coordinator: AnalysisCoordinator = Reflect.allocate(AnalysisCoordinator::class.java)
    private val moveInference = Reflect.singleton("com.chesstrainer.app.service.AnalysisCoordinator\$MoveInference")

    private fun call(name: String, vararg args: Any?): Any? = Reflect.call(coordinator, name, *args)

    private fun parse(placement: String) = call("parsePlacement", placement) as CharArray?
    private fun board(fen: String) = parse(placement(fen))!!
    private fun infer(before: String, after: String, ep: Int = -1): Any? =
        Reflect.call(moveInference, "infer", board(before), board(after), ep)

    // ---------------------------------------------------------------------------------- labels

    @Test
    fun mateLabel() {
        assertEquals("Mate in 1!", call("mateLabel", 1))
        assertEquals("Mate in 2", call("mateLabel", 2))
        assertEquals("Mate in 7", call("mateLabel", 7))
    }

    @Test
    fun isUciMove() {
        for (move in listOf("e2e4", "g1f3", "e1g1", "a7a8q", "h2h1n")) {
            assertTrue(move, call("isUciMove", move) as Boolean)
        }
        for (move in listOf("", "e2", "e2e", "e2e4e5", "i2e4", "e9e4", "e2e0", "E2E4", "Nf3", "O-O")) {
            assertFalse(move, call("isUciMove", move) as Boolean)
        }
    }

    // ---------------------------------------------------------------------------------- FEN fields

    @Test
    fun fenFieldsSplitsAllSixFields() {
        assertEquals(listOf(START_PLACEMENT, "w", "KQkq", "-", "0", "1"), call("fenFields", START))
        assertEquals(
            listOf(placement(AFTER_E4), "b", "KQkq", "e3", "0", "1"),
            call("fenFields", "  ${placement(AFTER_E4)}   b KQkq\te3 0 1 "),
        )
    }

    @Test
    fun fenFieldsPadsMissingFields() {
        assertEquals(listOf(START_PLACEMENT, "w", "-", "-", "0", "1"), call("fenFields", START_PLACEMENT))
        assertEquals(listOf(START_PLACEMENT, "b", "-", "-", "0", "1"), call("fenFields", "$START_PLACEMENT b"))
    }

    @Test
    fun positionKeyDropsMoveCounters() {
        assertEquals("$START_PLACEMENT w KQkq -", call("positionKey", START))
        assertEquals(call("positionKey", ITALIAN), call("positionKey", ITALIAN.replace("4 4", "12 30")))
        // Side to move and en passant square are part of the identity.
        assertFalse(call("positionKey", AFTER_E4) == call("positionKey", AFTER_E4.replace(" b ", " w ")))
        assertEquals("${placement(AFTER_E4)} b KQkq e3", call("positionKey", AFTER_E4))
    }

    @Test
    fun sideToMoveAndFenEditing() {
        assertEquals(true, call("sideToMoveIsWhite", START))
        assertEquals(false, call("sideToMoveIsWhite", AFTER_E4))
        assertEquals(true, call("sideToMoveIsWhite", START_PLACEMENT))
        // Changing the side drops the en passant square.
        assertEquals("${placement(AFTER_E4)} w KQkq - 0 1", call("withSideToMove", AFTER_E4, true))
        assertEquals(AFTER_E4, call("withEnPassant", "${placement(AFTER_E4)} b KQkq - 0 1", 20))
        assertEquals(20, call("epSquareOf", AFTER_E4))
        assertEquals(44, call("epSquareOf", AFTER_E4_E5))
        assertEquals(-1, call("epSquareOf", START))
    }

    @Test
    fun squareNamesAndIndices() {
        assertEquals("a1", call("squareName", 0))
        assertEquals("h1", call("squareName", 7))
        assertEquals("e4", call("squareName", 28))
        assertEquals("h8", call("squareName", 63))
        for (i in 0 until 64) assertEquals(i, call("squareIndex", call("squareName", i)))
        assertNull(call("squareIndex", "i1"))
        assertNull(call("squareIndex", "a9"))
        assertNull(call("squareIndex", "e"))
        assertNull(call("squareIndex", "-"))
    }

    // ---------------------------------------------------------------------------------- placement

    @Test
    fun parsePlacementOfStartingPosition() {
        val b = parse(START_PLACEMENT)!!
        assertEquals(64, b.size)
        assertEquals("RNBQKBNR", String(b, 0, 8))
        assertEquals("PPPPPPPP", String(b, 8, 8))
        for (i in 16 until 48) assertEquals('.', b[i])
        assertEquals("pppppppp", String(b, 48, 8))
        assertEquals("rnbqkbnr", String(b, 56, 8))
        assertEquals('K', b[4]) // e1
        assertEquals('k', b[60]) // e8
    }

    @Test
    fun parsePlacementAfterMoves() {
        val b = board(AFTER_E4_E5_NF3)
        assertEquals('P', b[28]) // e4
        assertEquals('p', b[36]) // e5
        assertEquals('N', b[21]) // f3
        assertEquals('.', b[6]) // g1
        assertEquals('.', b[12]) // e2
    }

    @Test
    fun parsePlacementRejectsMalformedInput() {
        assertNull(parse(""))
        assertNull(parse("8/8/8/8/8/8/8")) // seven ranks
        assertNull(parse("8/8/8/8/8/8/8/8/8")) // nine ranks
        assertNull(parse("rnbqkbnrr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR")) // nine files
        assertNull(parse("rnbqkbn/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR")) // seven files
        assertNull(parse("44/8/8/8/8/8/8/9"))
        // A full FEN is not a placement: the trailing fields break the last rank.
        assertNull(parse(START))
    }

    @Test
    fun placementRoundTrip() {
        for (fen in listOf(START, AFTER_E4, AFTER_E4_E5, AFTER_E4_E5_NF3, ITALIAN, ITALIAN_CASTLED, ALEKHINE_D5)) {
            assertEquals(placement(fen), call("placementOf", board(fen)))
        }
        assertEquals("8/8/8/8/8/8/8/8", call("placementOf", CharArray(64) { '.' }))
    }

    @Test
    fun composeFen() {
        assertEquals(START, call("composeFen", START_PLACEMENT, true, "KQkq", null, 1))
        assertEquals(AFTER_E4, call("composeFen", placement(AFTER_E4), false, "KQkq", 20, 1))
        assertEquals(
            "${placement(ITALIAN_CASTLED)} b kq - 0 4",
            call("composeFen", placement(ITALIAN_CASTLED), false, "kq", null, 4),
        )
        // Empty castling becomes "-", the move number is at least 1.
        assertEquals("4k3/8/8/8/8/8/8/4K3 w - - 0 1", call("composeFen", "4k3/8/8/8/8/8/8/4K3", true, "", null, 0))
    }

    @Test
    fun squaresDiffering() {
        assertEquals(0, call("squaresDiffering", START_PLACEMENT, START_PLACEMENT))
        assertEquals(2, call("squaresDiffering", START_PLACEMENT, placement(AFTER_E4)))
        assertEquals(4, call("squaresDiffering", START_PLACEMENT, placement(AFTER_E4_E5)))
        assertEquals(6, call("squaresDiffering", START_PLACEMENT, placement(AFTER_E4_E5_NF3)))
        assertEquals(4, call("squaresDiffering", placement(ITALIAN), placement(ITALIAN_CASTLED)))
        assertNull(call("squaresDiffering", START_PLACEMENT, "garbage"))
        assertNull(call("squaresDiffering", "8/8/8", START_PLACEMENT))
    }

    @Test
    fun opponentKingSquare() {
        assertEquals("e8", call("opponentKingSquare", START))
        assertEquals("e1", call("opponentKingSquare", AFTER_E4))
        assertEquals("g1", call("opponentKingSquare", ITALIAN_CASTLED))
        // Scholar's mate final position, black to move and mated: white's king is the opponent's.
        val scholars = "r1bqkb1r/pppp1Qpp/2n2n2/4p3/2B1P3/8/PPPP1PPP/RNB1K1NR b KQkq - 0 4"
        assertEquals("e1", call("opponentKingSquare", scholars))
        assertEquals("e8", call("opponentKingSquare", scholars.replace(" b ", " w ")))
        assertNull(call("opponentKingSquare", START_PLACEMENT)) // no side to move
        assertNull(call("opponentKingSquare", "$START_PLACEMENT x KQkq - 0 1"))
        assertNull(call("opponentKingSquare", "8/8/8/8/8/8/8/4K3 w - - 0 1")) // no black king
        assertNull(call("opponentKingSquare", "rnbqkbnr/8 w - - 0 1"))
    }

    @Test
    fun castlingFromPlacement() {
        assertEquals("KQkq", call("castlingFromPlacement", board(START)))
        assertEquals("kq", call("castlingFromPlacement", board(ITALIAN_CASTLED)))
        assertEquals("", call("castlingFromPlacement", board("4k3/8/8/8/8/8/8/4K3 w - - 0 1")))
    }

    @Test
    fun updatedCastlingRightsAfterKingAndRookMoves() {
        val castle = infer(ITALIAN, ITALIAN_CASTLED)!!
        assertEquals("kq", call("updatedCastlingRights", "KQkq", castle, board(ITALIAN_CASTLED)))
        // 1.e4: nothing touched.
        val e4 = infer(START, AFTER_E4)!!
        assertEquals("KQkq", call("updatedCastlingRights", "KQkq", e4, board(AFTER_E4)))
        // A rook leaving h1 and returning still loses the right through the move that touched h1.
        val before = "r3k2r/8/8/8/8/8/8/R3K2R w KQkq - 0 1"
        val after = "r3k2r/8/8/8/8/8/8/R3K1R1 b Qkq - 1 1"
        val rookMove = infer(before, after)!!
        assertEquals("Qkq", call("updatedCastlingRights", "KQkq", rookMove, board(after)))
    }

    @Test
    fun enPassantTarget() {
        // 1.e4 from the start: no black pawn next to e4, so no en passant square.
        assertNull(call("enPassantTarget", infer(START, AFTER_E4), board(AFTER_E4)))
        // 1.e4 Nf6 2.e5 d5: white's e5 pawn can take on d6.
        val d5 = infer(ALEKHINE_E5, ALEKHINE_D5)!!
        assertEquals(43, call("enPassantTarget", d5, board(ALEKHINE_D5)))
    }

    @Test
    fun applyUciPlaysMoves() {
        @Suppress("UNCHECKED_CAST")
        fun apply(fen: String, uci: String) = call("applyUci", board(fen), uci) as Pair<Any, CharArray>?

        val e4 = apply(START, "e2e4")!!
        assertEquals(placement(AFTER_E4), call("placementOf", e4.second))
        assertEquals("e2e4", Reflect.get(e4.first, "uci"))

        val castle = apply(ITALIAN, "e1g1")!!
        assertEquals(placement(ITALIAN_CASTLED), call("placementOf", castle.second))

        val ep = apply(ALEKHINE_D5, "e5d6")!!
        assertEquals(placement(Positions.ALEKHINE_EXD6), call("placementOf", ep.second))
        assertEquals(true, Reflect.get(ep.first, "enPassant"))

        val promo = apply("8/4P1k1/8/8/8/8/8/4K3 w - - 0 1", "e7e8n")!!
        assertEquals("4N3/6k1/8/8/8/8/8/4K3", call("placementOf", promo.second))

        assertNull(apply(START, "e4e5")) // empty square
        assertNull(apply(START, "e2e2"))
        assertNull(apply(START, "xyz"))
        assertNull(apply("8/4P1k1/8/8/8/8/8/4K3 w - - 0 1", "e7e8k"))
    }

    // ---------------------------------------------------------------------------------- MoveInference

    private fun assertMove(move: Any?, uci: String, white: Boolean, enPassant: Boolean = false, promotion: Char? = null) {
        assertNotNull("expected $uci", move)
        assertEquals(uci, Reflect.get(move!!, "uci"))
        assertEquals(white, Reflect.get(move, "white"))
        assertEquals(enPassant, Reflect.get(move, "enPassant"))
        assertEquals(promotion, Reflect.get(move, "promotion"))
    }

    @Test
    fun infersPawnMoves() {
        assertMove(infer(START, AFTER_E4), "e2e4", white = true)
        assertMove(infer(AFTER_E4, AFTER_E4_E5), "e7e5", white = false)
        val d3 = "rnbqkbnr/pppppppp/8/8/8/3P4/PPP1PPPP/RNBQKBNR b KQkq - 0 1"
        assertMove(infer(START, d3), "d2d3", white = true)
    }

    @Test
    fun infersKnightMove() {
        assertMove(infer(AFTER_E4_E5, AFTER_E4_E5_NF3), "g1f3", white = true)
    }

    @Test
    fun infersCapture() {
        assertMove(infer(Positions.SCANDINAVIAN, Positions.SCANDINAVIAN_EXD5), "e4d5", white = true)
        // 2...Qxd5 recapture.
        val qxd5 = "rnb1kbnr/ppp1pppp/8/3q4/8/8/PPPP1PPP/RNBQKBNR w KQkq - 0 3"
        assertMove(infer(Positions.SCANDINAVIAN_EXD5, qxd5), "d8d5", white = false)
    }

    @Test
    fun infersKingsideCastling() {
        assertMove(infer(ITALIAN, ITALIAN_CASTLED), "e1g1", white = true)
    }

    @Test
    fun infersQueensideCastlingForBlack() {
        val before = "r3k2r/8/8/8/8/8/8/R3K2R b KQkq - 0 1"
        val after = "2kr3r/8/8/8/8/8/8/R3K2R w KQ - 1 2"
        assertMove(infer(before, after), "e8c8", white = false)
    }

    @Test
    fun rejectsCastlingThroughPieces() {
        // The f1 bishop is still home: O-O is impossible.
        val before = "r1bqkbnr/pppp1ppp/2n5/4p3/4P3/5N2/PPPP1PPP/RNBQKB1R w KQkq - 2 3"
        val after = "r1bqkbnr/pppp1ppp/2n5/4p3/4P3/5N2/PPPP1PPP/RNBQ1RK1 b kq - 3 3"
        assertNull(infer(before, after))
    }

    @Test
    fun infersEnPassant() {
        assertMove(infer(ALEKHINE_D5, Positions.ALEKHINE_EXD6, ep = 43), "e5d6", white = true, enPassant = true)
        // Unknown en passant square (-1) is accepted too.
        assertMove(infer(ALEKHINE_D5, Positions.ALEKHINE_EXD6), "e5d6", white = true, enPassant = true)
        // A different en passant square than the capture target is not.
        assertNull(infer(ALEKHINE_D5, Positions.ALEKHINE_EXD6, ep = 42))
    }

    @Test
    fun infersPromotion() {
        val before = "8/4P1k1/8/8/8/8/8/4K3 w - - 0 1"
        assertMove(infer(before, "4Q3/6k1/8/8/8/8/8/4K3 b - - 0 1"), "e7e8q", white = true, promotion = 'Q')
        assertMove(infer(before, "4N3/6k1/8/8/8/8/8/4K3 b - - 0 1"), "e7e8n", white = true, promotion = 'N')
        // Black capture-promotion: ...bxa1=Q.
        val blackBefore = "4k3/8/8/8/8/8/1p6/R3K3 b Q - 0 1"
        val blackAfter = "4k3/8/8/8/8/8/8/q3K3 w - - 0 2"
        assertMove(infer(blackBefore, blackAfter), "b2a1q", white = false, promotion = 'q')
    }

    @Test
    fun rejectsPawnOnLastRankWithoutPromotion() {
        assertNull(infer("8/4P1k1/8/8/8/8/8/4K3 w - - 0 1", "4P3/6k1/8/8/8/8/8/4K3 b - - 0 1"))
        // Promoting to a king is not allowed.
        assertNull(infer("8/4P1k1/8/8/8/8/8/4K3 w - - 0 1", "4K3/6k1/8/8/8/8/8/8 b - - 0 1"))
    }

    @Test
    fun returnsNullForNoChange() {
        assertNull(infer(START, START))
    }

    @Test
    fun returnsNullForTwoMovesAtOnce() {
        // 1.e4 e5 seen as one change: both colours moved.
        assertNull(infer(START, AFTER_E4_E5))
        // 1.e4 e5 2.Nf3 Nc6 seen at once: too many squares changed.
        val nc6 = "r1bqkbnr/pppp1ppp/2n5/4p3/4P3/5N2/PPPP1PPP/RNBQKB1R w KQkq - 2 3"
        assertNull(infer(START, nc6))
    }

    @Test
    fun returnsNullForImpossibleMoves() {
        // Rook a1 to a3 jumping over the a2 pawn.
        assertNull(infer(START, "rnbqkbnr/pppppppp/8/8/8/R7/PPPPPPPP/1NBQKBNR b Kkq - 1 1"))
        // Pawn e2 to e5 (three squares).
        assertNull(infer(START, "rnbqkbnr/pppppppp/8/4P3/8/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1"))
        // A piece appearing from nowhere.
        assertNull(infer(START, "rnbqkbnr/pppppppp/8/8/4Q3/8/PPPPPPPP/RNBQKBNR b KQkq - 0 1"))
        // A piece vanishing (misread) with no arrival.
        assertNull(infer(START, "rnbqkbnr/pppppppp/8/8/8/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1"))
        // A piece changing type in place (misread).
        assertNull(infer(START, "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBBR b KQkq - 0 1"))
    }

    @Test
    fun returnsNullForKingCapture() {
        // White rook on e1 "taking" the black king on e8 along the open e-file.
        assertNull(infer("4k3/8/8/8/8/8/8/K3R3 w - - 0 1", "4R3/8/8/8/8/8/8/K7 b - - 0 1"))
    }

    // ---------------------------------------------------------------------------------- mid-game

    private fun setHalfMoveClock(value: Int) {
        AnalysisCoordinator::class.java.getDeclaredField("halfMoveClock").apply { isAccessible = true }
            .setInt(coordinator, value)
    }

    @Test
    fun infersMovesFromMidGamePositions() {
        // Sicilian Najdorf: tracking picks up from move 6, not from the starting position.
        assertMove(infer(NAJDORF, NAJDORF_BE3), "c1e3", white = true)
        assertMove(infer(NAJDORF_BE3, NAJDORF_E5), "e7e5", white = false)
        assertMove(infer(NAJDORF_E5, NAJDORF_NB3, ep = 44), "d4b3", white = true)
        // King's Indian: castling of either side, and a pawn capture in the centre.
        assertMove(infer(KID_NF3, KID), "e8g8", white = false)
        assertMove(infer(KID, KID_BE2), "f1e2", white = true)
        assertMove(infer(KID_BE2, KID_E5), "e7e5", white = false)
        assertMove(infer(KID_E5, KID_CASTLED), "e1g1", white = true)
        assertMove(infer(KID_E5, KID_DXE5), "d4e5", white = true)
        // French: en passant from a mid-game position.
        assertMove(infer(FRENCH_F5, FRENCH_EXF6, ep = 45), "e5f6", white = true, enPassant = true)
    }

    @Test
    fun midGameInferenceRejectsSkippedOrUnrelatedChanges() {
        // Two plies seen as one change (6.Be3 e5): no single move explains it.
        assertNull(infer(NAJDORF, NAJDORF_E5))
        // Another game entirely (joining a different match): not a move.
        assertNull(infer(NAJDORF, KID))
        // Unchanged mid-game position.
        assertNull(infer(KID_E5, KID_E5))
        // Black has castled already: a black king appearing on c8 is no move.
        assertNull(infer(KID, "rnkq1r2/ppp1ppbp/3p1np1/8/2PPP3/2N2N2/PP3PPP/R1BQKB1R b KQ - 3 6"))
    }

    @Test
    fun parsePlacementOfMidGamePositions() {
        val najdorf = board(NAJDORF)
        assertEquals(30, najdorf.count { it != '.' })
        assertEquals('N', najdorf[27]) // d4
        assertEquals('P', najdorf[28]) // e4
        assertEquals('N', najdorf[18]) // c3
        // 3...cxd4 4.Nxd4: white's d-pawn and black's c-pawn are gone.
        assertEquals('.', najdorf[11]) // d2
        assertEquals('.', najdorf[50]) // c7
        assertEquals('P', najdorf[10]) // c2
        assertEquals('p', najdorf[40]) // a6
        assertEquals('p', najdorf[43]) // d6
        assertEquals('n', najdorf[45]) // f6

        val kid = board(KID)
        assertEquals(32, kid.count { it != '.' })
        assertEquals('k', kid[62]) // g8: black has castled
        assertEquals('r', kid[61]) // f8
        assertEquals('.', kid[60]) // e8
        assertEquals('.', kid[63]) // h8
        assertEquals('b', kid[54]) // g7: fianchettoed bishop
        assertEquals('K', kid[4]) // e1: white has not castled
        assertEquals('R', kid[7]) // h1

        val endgame = board(PAWN_ENDGAME)
        assertEquals(5, endgame.count { it != '.' })
        assertEquals('K', endgame[27]) // d4
        assertEquals('k', endgame[54]) // g7
        assertEquals('P', endgame[13]) // f2

        for (fen in listOf(NAJDORF, NAJDORF_BE3, NAJDORF_E5, NAJDORF_NB3, KID_NF3, KID, KID_BE2, KID_E5,
            KID_CASTLED, KID_DXE5, FRENCH_F5, FRENCH_EXF6, PAWN_ENDGAME)) {
            assertEquals(fen, placement(fen), call("placementOf", board(fen)))
        }
    }

    @Test
    fun opponentKingSquareInMidGamePositions() {
        assertEquals("e8", call("opponentKingSquare", NAJDORF))
        assertEquals("e1", call("opponentKingSquare", NAJDORF_BE3))
        // Black has castled: its king is on g8.
        assertEquals("g8", call("opponentKingSquare", KID))
        assertEquals("e1", call("opponentKingSquare", KID_BE2))
        // Both sides castled.
        assertEquals("g1", call("opponentKingSquare", KID_CASTLED))
        assertEquals("g8", call("opponentKingSquare", KID_CASTLED.replace(" b ", " w ")))
        // Kings in the middle of the board in an endgame.
        assertEquals("d4", call("opponentKingSquare", PAWN_ENDGAME))
        assertEquals("g7", call("opponentKingSquare", PAWN_ENDGAME.replace(" b ", " w ")))
    }

    @Test
    fun composeFenWithMidGameClocks() {
        setHalfMoveClock(3)
        assertEquals(KID_BE2, call("composeFen", placement(KID_BE2), false, "KQ", null, 6))
        setHalfMoveClock(1)
        assertEquals(NAJDORF_NB3, call("composeFen", placement(NAJDORF_NB3), false, "KQkq", null, 7))
        assertEquals(KID_CASTLED, call("composeFen", placement(KID_CASTLED), false, "", null, 7))
        setHalfMoveClock(4)
        assertEquals(PAWN_ENDGAME, call("composeFen", placement(PAWN_ENDGAME), false, "", null, 45))
        // An en passant square together with a reset clock.
        setHalfMoveClock(0)
        assertEquals(FRENCH_F5, call("composeFen", placement(FRENCH_F5), true, "KQkq", 45, 4))
        // The fifty-move counter is written as is, however high.
        setHalfMoveClock(99)
        assertEquals("${placement(PAWN_ENDGAME)} w - - 99 80",
            call("composeFen", placement(PAWN_ENDGAME), true, "", null, 80))
    }

    @Test
    fun applyUciFromMidGamePositions() {
        @Suppress("UNCHECKED_CAST")
        fun apply(fen: String, uci: String) = call("applyUci", board(fen), uci) as Pair<Any, CharArray>?
        fun assertApplied(fen: String, uci: String, expected: String, white: Boolean) {
            val result = apply(fen, uci)
            assertNotNull("$uci from $fen", result)
            assertEquals(placement(expected), call("placementOf", result!!.second))
            assertEquals(uci, Reflect.get(result.first, "uci"))
            assertEquals(white, Reflect.get(result.first, "white"))
        }

        assertApplied(NAJDORF, "c1e3", NAJDORF_BE3, white = true)
        assertApplied(NAJDORF_BE3, "e7e5", NAJDORF_E5, white = false)
        assertApplied(NAJDORF_E5, "d4b3", NAJDORF_NB3, white = true)
        // Castling moves the rook as well, for either colour.
        assertApplied(KID_NF3, "e8g8", KID, white = false)
        assertApplied(KID_E5, "e1g1", KID_CASTLED, white = true)
        assertApplied(KID_E5, "d4e5", KID_DXE5, white = true)

        val ep = apply(FRENCH_F5, "e5f6")!!
        assertEquals(placement(FRENCH_EXF6), call("placementOf", ep.second))
        assertEquals(true, Reflect.get(ep.first, "enPassant"))

        // An engine line played on from a mid-game position, move after move.
        var b = board(NAJDORF)
        for (uci in listOf("c1e3", "e7e5", "d4b3")) b = apply(placementFen(b), uci)!!.second
        assertEquals(placement(NAJDORF_NB3), call("placementOf", b))

        // Moving from an empty square of a mid-game position fails.
        assertNull(apply(NAJDORF, "d2d4")) // the d-pawn was traded
        assertNull(apply(KID, "e8g8")) // black has castled already: e8 is empty
    }

    /** Placement of [b] as a FEN with dummy fields, for [board]. */
    private fun placementFen(b: CharArray) = "${call("placementOf", b)} w - - 0 1"
}
