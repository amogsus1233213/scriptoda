package com.chesstrainer.app.service

/**
 * Extracts chess moves from chess.com's accessibility tree.
 *
 * Chess.com shows a horizontal move bar with TextViews containing move numbers ("5.") and
 * move notation ("qg5", "h6", "qxe5+"). This reader finds those nodes and returns
 * an ordered list of (moveNumber, sanMove) pairs.
 *
 * Chess.com uses lowercase piece letters in its move list (q=Queen, n=Knight, etc.).
 */
object MoveListReader {

    data class ExtractedMove(val moveNumber: Int, val isWhite: Boolean, val san: String)

    private val MOVE_NUMBER = Regex("^(\\d+)\\.+$")
    private val CHESS_MOVE = Regex(
        "^([kqrbn])?([a-h])?([1-8])?(x)?([a-h])([1-8])(=[kqrbn])?[+#!?]*$",
        RegexOption.IGNORE_CASE
    )
    private val CASTLING = Regex("^[oO0]-[oO0](-[oO0])?[+#!?]*$")

    private val COMBINED_MOVE = Regex("^(\\d+)\\.\\s+(.+)$")

    fun extract(nodes: List<ViewTreeReader.NodeData>): List<ExtractedMove> {
        // Collect all TextViews with their position for ordering.
        // Chess.com may put the move number and notation in one TextView (e.g. "1. e4 ")
        // or in separate nodes. Split combined text so both formats work.
        val textNodes = mutableListOf<Triple<Int, Int, String>>() // (x, y, text)
        for (n in nodes) {
            val text = n.text?.trim() ?: continue
            if (text.isEmpty()) continue
            if (n.className != "android.widget.TextView") continue
            if (isMoveNumber(text) || isChessMove(text)) {
                textNodes.add(Triple(n.boundsLeft, n.boundsTop, text))
            } else {
                // Try splitting combined text like "1. e4" or "1. e4 e5"
                val parts = text.split("\\s+".toRegex()).filter { it.isNotEmpty() }
                if (parts.size >= 2) {
                    var offset = 0
                    for (part in parts) {
                        if (isMoveNumber(part) || isChessMove(part)) {
                            textNodes.add(Triple(n.boundsLeft + offset, n.boundsTop, part))
                        }
                        offset++
                    }
                }
            }
        }

        if (textNodes.isEmpty()) return emptyList()

        // Sort in reading order: group into rows by y-position, then left to right within each row.
        // This handles both horizontal move bars and vertical move lists.
        val rowHeight = textNodes.map { it.second }.let { tops ->
            if (tops.size < 2) 1
            else tops.sorted().zipWithNext { a, b -> b - a }.filter { it > 0 }.minOrNull() ?: 1
        }.coerceAtLeast(1)
        textNodes.sortWith(compareBy<Triple<Int, Int, String>> { it.second / rowHeight }.thenBy { it.first })

        // Parse: move numbers set the current number, moves alternate white/black
        val moves = mutableListOf<ExtractedMove>()
        var currentNumber = 0
        var expectBlack = false

        for ((_, _, text) in textNodes) {
            val numMatch = MOVE_NUMBER.matchEntire(text)
            if (numMatch != null) {
                currentNumber = numMatch.groupValues[1].toInt()
                expectBlack = false
                continue
            }

            if (isChessMove(text)) {
                if (currentNumber == 0) {
                    // No move number seen yet. This could be a continuation.
                    // If we have no prior context, assume it's part of an ongoing game.
                    // We'll infer the move number from the game tracker.
                    currentNumber = 1
                    expectBlack = true // Assume it's a black move if no number precedes it
                }

                moves.add(ExtractedMove(currentNumber, !expectBlack, text))
                if (expectBlack) {
                    currentNumber++
                }
                expectBlack = !expectBlack
            }
        }

        return moves
    }

    private fun isMoveNumber(text: String): Boolean = MOVE_NUMBER.matches(text)

    private fun isChessMove(text: String): Boolean {
        val t = text.trim()
        return CHESS_MOVE.matches(t) || CASTLING.matches(t)
    }
}
