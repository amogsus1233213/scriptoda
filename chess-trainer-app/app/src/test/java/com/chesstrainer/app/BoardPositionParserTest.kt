package com.chesstrainer.app

import com.chesstrainer.app.Positions.START
import com.chesstrainer.app.Positions.START_PLACEMENT
import com.chesstrainer.app.service.BoardPositionParser
import com.chesstrainer.app.service.FenConverter
import com.chesstrainer.app.service.ViewTreeReader.NodeData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BoardPositionParserTest {

    private val cell = 100
    private val boardLeft = 40
    private val boardTop = 400

    /** A node drawn on [square] (white at the bottom unless [flipped]). */
    private fun squareNode(square: String, description: String?, flipped: Boolean = false): NodeData {
        val file = square[0] - 'a'
        val rank = square[1] - '1'
        val col = if (flipped) 7 - file else file
        val row = if (flipped) rank else 7 - rank
        val left = boardLeft + col * cell
        val top = boardTop + row * cell
        return NodeData("android.view.View", null, description, null, left, top, left + cell, top + cell, 5)
    }

    private fun textNode(text: String) = NodeData("android.widget.TextView", text, null, null, 0, 0, 300, 50, 3)

    private val english = mapOf('p' to "Pawn", 'n' to "Knight", 'b' to "Bishop", 'r' to "Rook", 'q' to "Queen", 'k' to "King")
    private val spanish = mapOf('p' to "peón", 'n' to "caballo", 'b' to "alfil", 'r' to "torre", 'q' to "dama", 'k' to "rey")
    private val german = mapOf('p' to "Bauer", 'n' to "Springer", 'b' to "Läufer", 'r' to "Turm", 'q' to "Dame", 'k' to "König")

    /** chess.com-style nodes "White Knight on g1" for every piece of [fen]. */
    private fun englishNodes(fen: String, flipped: Boolean = false) =
        FenConverter.fenToPositions(fen).map { (sq, c) ->
            val colour = if (c.isUpperCase()) "White" else "Black"
            squareNode(sq, "$colour ${english.getValue(c.lowercaseChar())} on $sq", flipped)
        }

    @Test
    fun parsesEnglishDescriptionsOfStartingPosition() {
        val result = BoardPositionParser.parse(englishNodes(START))
        assertNull(result.rejectReason)
        assertEquals(FenConverter.fenToPositions(START), result.positions)
        assertEquals(32, result.boardNodesFound)
        assertEquals(true, result.whiteAtBottom)
        assertNull(result.fen)
        assertEquals(START, BoardPositionParser.positionsToFen(result.positions!!))
    }

    @Test
    fun readsOrientationWhenBlackIsAtTheBottom() {
        val fen = Positions.AFTER_E4_E5_NF3
        val result = BoardPositionParser.parse(englishNodes(fen, flipped = true))
        assertEquals(FenConverter.fenToPositions(fen), result.positions)
        assertEquals(false, result.whiteAtBottom)
    }

    @Test
    fun wordOrderDoesNotMatter() {
        val nodes = FenConverter.fenToPositions(Positions.ITALIAN).map { (sq, c) ->
            val colour = if (c.isUpperCase()) "white" else "black"
            squareNode(sq, "$sq ${english.getValue(c.lowercaseChar()).uppercase()} $colour")
        }
        assertEquals(FenConverter.fenToPositions(Positions.ITALIAN), BoardPositionParser.parse(nodes).positions)
    }

    @Test
    fun parsesSpanishDescriptions() {
        val nodes = FenConverter.fenToPositions(START).map { (sq, c) ->
            val colour = if (c.isUpperCase()) "blanco" else "negro"
            squareNode(sq, "${spanish.getValue(c.lowercaseChar())} $colour en $sq")
        }
        assertEquals(FenConverter.fenToPositions(START), BoardPositionParser.parse(nodes).positions)
    }

    @Test
    fun parsesGermanDescriptionsWithUmlautsAndSharpS() {
        val nodes = FenConverter.fenToPositions(START).map { (sq, c) ->
            val colour = if (c.isUpperCase()) "Weißer" else "Schwarzer"
            squareNode(sq, "$colour ${german.getValue(c.lowercaseChar())} auf $sq")
        }
        assertEquals(FenConverter.fenToPositions(START), BoardPositionParser.parse(nodes).positions)
    }

    @Test
    fun fenInTreeWinsOverDescriptions() {
        val fen = "rnbqkbnr/pppp1ppp/8/4p3/4P3/5N2/PPPP1PPP/RNBQKB1R"
        val nodes = englishNodes(START) + textNode("Position: $fen b KQkq - 1 2")
        val result = BoardPositionParser.parse(nodes)
        assertEquals(fen, result.fen)
        assertEquals(FenConverter.fenToPositions(fen), result.positions)
        assertEquals(1, result.boardNodesFound)
    }

    @Test
    fun implausibleFenInTextIsIgnored() {
        // Valid FEN syntax, but no kings: not taken as the board.
        val result = BoardPositionParser.parse(listOf(textNode("8/8/8/8/8/8/8/8")))
        assertNull(result.fen)
        assertNull(result.positions)
        assertEquals(0, result.boardNodesFound)
    }

    @Test
    fun rejectsContradictingDescriptions() {
        val nodes = englishNodes(START) + squareNode("e4", "White Knight on e4") + squareNode("e4", "Black Bishop on e4")
        val result = BoardPositionParser.parse(nodes)
        assertNull(result.positions)
        assertTrue(result.rejectReason!!.contains("contradict"))
    }

    @Test
    fun rejectsPositionWithTwoWhiteKings() {
        val nodes = englishNodes(START) + squareNode("e4", "White King on e4")
        val result = BoardPositionParser.parse(nodes)
        assertNull(result.positions)
        assertEquals("2 white kings", result.rejectReason)
    }

    @Test
    fun rejectsPawnOnBackRank() {
        val nodes = englishNodes("4k3/8/8/8/8/8/8/4K3 w - - 0 1") +
            squareNode("a1", "White Pawn on a1") + squareNode("h8", "Black Rook on h8") +
            squareNode("d4", "d4") + squareNode("c6", "c6")
        val result = BoardPositionParser.parse(nodes)
        assertNull(result.positions)
        assertEquals("pawn on the first or last rank", result.rejectReason)
    }

    @Test
    fun rejectsColouredPieceThatCannotBePlaced() {
        // No square in the text, no bounds: there is no way to tell where the knight stands.
        val node = NodeData("android.view.View", null, "White Knight", null, 0, 0, 0, 0, 4)
        val result = BoardPositionParser.parse(listOf(node))
        assertNull(result.positions)
        assertEquals("1 pieces could not be placed or coloured", result.rejectReason)
    }

    @Test
    fun moveDescriptionsAreNotPieces() {
        // Move list entries name two squares or two pieces; they must not end up on the board.
        val nodes = englishNodes(START) + textNode("Knight from g1 to f3") + textNode("Knight takes Bishop")
        val result = BoardPositionParser.parse(nodes)
        assertEquals(FenConverter.fenToPositions(START), result.positions)
    }

    @Test
    fun emptyInputGivesNoBoard() {
        val result = BoardPositionParser.parse(emptyList())
        assertNull(result.positions)
        assertNull(result.fen)
        assertEquals(0, result.nodeCount)
        assertEquals(0, result.boardNodesFound)
        assertNull(result.rejectReason)
    }

    @Test
    fun emptyAndBlankStringsGiveNoBoard() {
        val result = BoardPositionParser.parse(listOf(textNode(""), textNode("   "), squareNode("e4", "")))
        assertNull(result.positions)
        assertEquals(3, result.nodeCount)
        assertEquals(0, result.boardNodesFound)
    }

    @Test
    fun veryLongIrrelevantTextGivesNoBoard() {
        val long = "Lorem ipsum dolor sit amet ".repeat(20_000)
        val result = BoardPositionParser.parse(listOf(textNode(long)))
        assertNull(result.positions)
        assertEquals(0, result.boardNodesFound)
    }

    @Test
    fun fenFoundInsideVeryLongText() {
        val text = "x".repeat(50_000) + " $START_PLACEMENT w KQkq - 0 1 " + "y".repeat(50_000)
        val result = BoardPositionParser.parse(listOf(textNode(text)))
        assertEquals(START_PLACEMENT, result.fen)
        assertEquals(FenConverter.fenToPositions(START), result.positions)
    }

    @Test
    fun descriptionsWithoutBoundsUseTheirSquareNames() {
        // No geometry at all: the square named in the text is used.
        val nodes = FenConverter.fenToPositions("4k3/8/8/8/8/8/8/4K3").map { (sq, c) ->
            val colour = if (c.isUpperCase()) "White" else "Black"
            NodeData("android.view.View", null, "$colour King on $sq", null, 0, 0, 0, 0, 4)
        }
        val result = BoardPositionParser.parse(nodes)
        assertEquals(mapOf("e1" to 'K', "e8" to 'k'), result.positions)
        assertNull(result.whiteAtBottom)
        assertFalse(result.positions.isNullOrEmpty())
        assertNotNull(result.positions)
    }
}
