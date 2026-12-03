package com.chesstrainer.app

import com.chesstrainer.app.engine.AnalysisResult
import com.chesstrainer.app.engine.StockfishEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * UCI output parsing of [StockfishEngine]. The constructor only stores the binary path, so an
 * engine is created without starting any process. parseInfo / buildResults are private and are
 * called through reflection.
 *
 * The "bestmove" line itself is split inline in searchOnce (which needs a live process), so it
 * is covered here through its token handed to buildResults ("bestmove e2e4 ponder e7e5" ->
 * "e2e4"; "bestmove (none)" -> "(none)").
 */
class StockfishEngineParsingTest {

    private val engine = StockfishEngine("/nonexistent/stockfish")

    private fun parseInfo(line: String): Any? = Reflect.call(engine, "parseInfo", line)

    private fun field(info: Any, name: String): Any? = Reflect.get(info, name)

    @Suppress("UNCHECKED_CAST")
    private fun buildResults(bestMoveLine: String, vararg infoLines: String): List<AnalysisResult> {
        // Latest line per multipv slot, the way searchOnce stores them for ordinary output.
        val infos = LinkedHashMap<Int, Any>()
        for (line in infoLines) {
            val info = parseInfo(line) ?: continue
            infos[field(info, "multiPv") as Int] = info
        }
        val token = bestMoveLine.split(Regex("\\s+")).getOrNull(1) ?: "(none)"
        return Reflect.call(engine, "buildResults", token, infos, emptyList<Any>(), emptyMap<String, Any>())
            as List<AnalysisResult>
    }

    @Test
    fun parsesCentipawnInfoLine() {
        val info = parseInfo("info depth 20 score cp 150 pv e2e4 e7e5")!!
        assertEquals(20, field(info, "depth"))
        assertEquals(1, field(info, "multiPv"))
        assertEquals(150, field(info, "cp"))
        assertNull(field(info, "mate"))
        assertEquals(false, field(info, "isBound"))
        assertEquals(listOf("e2e4", "e7e5"), field(info, "pv"))
    }

    @Test
    fun parsesMateInfoLine() {
        val info = parseInfo("info depth 15 score mate 3 pv e2e4 e7e5 d1h5")!!
        assertEquals(15, field(info, "depth"))
        assertNull(field(info, "cp"))
        assertEquals(3, field(info, "mate"))
        assertEquals(listOf("e2e4", "e7e5", "d1h5"), field(info, "pv"))
        assertEquals(true, field(info, "provesMate"))
    }

    @Test
    fun parsesNegativeMateAndFullStockfishLine() {
        val line = "info depth 24 seldepth 31 multipv 2 score mate -4 nodes 1234567 nps 987654 " +
            "hashfull 412 tbhits 0 time 1250 pv g8f6 d1h5 f6h5 f1c4"
        val info = parseInfo(line)!!
        assertEquals(24, field(info, "depth"))
        assertEquals(2, field(info, "multiPv"))
        assertEquals(-4, field(info, "mate"))
        assertEquals(listOf("g8f6", "d1h5", "f6h5", "f1c4"), field(info, "pv"))
    }

    @Test
    fun parsesBounds() {
        val lower = parseInfo("info depth 18 seldepth 25 multipv 1 score cp 42 lowerbound nodes 100 pv d2d4")!!
        assertEquals(true, field(lower, "isBound"))
        assertEquals(true, field(lower, "isLowerBound"))
        assertEquals(42, field(lower, "cp"))
        assertEquals(listOf("d2d4"), field(lower, "pv"))

        val upper = parseInfo("info depth 18 score mate 3 upperbound pv d1h5")!!
        assertEquals(true, field(upper, "isBound"))
        assertEquals(false, field(upper, "isLowerBound"))
        // "at most mate in 3" proves nothing.
        assertEquals(false, field(upper, "provesMate"))
    }

    @Test
    fun malformedLinesAreIgnored() {
        assertNull(parseInfo("info string NNUE evaluation using nn-1111cefa1111.nnue enabled"))
        assertNull(parseInfo("info currmove e2e4 currmovenumber 1"))
        assertNull(parseInfo("info depth 10")) // no score
        assertNull(parseInfo("info score cp 30 pv e2e4")) // no depth
        assertNull(parseInfo("info depth x score cp 30 pv e2e4"))
        assertNull(parseInfo("info depth 10 score cp"))
        assertNull(parseInfo("info depth 10 score wdl 500 400 100"))
        assertNull(parseInfo(""))
        assertNull(parseInfo("garbage"))
    }

    @Test
    fun scoreWithoutPvParses() {
        val info = parseInfo("info depth 1 seldepth 1 score cp 18 nodes 20")!!
        assertEquals(18, field(info, "cp"))
        assertTrue((field(info, "pv") as List<*>).isEmpty())
    }

    @Test
    fun bestMoveWithPonder() {
        val results = buildResults(
            "bestmove e2e4 ponder e7e5",
            "info depth 19 score cp 35 pv e2e4 c7c5",
            "info depth 20 score cp 31 pv e2e4 e7e5 g1f3",
        )
        assertEquals(1, results.size)
        val best = results[0]
        assertEquals("e2e4", best.bestMove)
        assertEquals(31, best.eval)
        assertNull(best.mate)
        assertEquals(20, best.depth)
        assertEquals(listOf("e2e4", "e7e5", "g1f3"), best.pv)
    }

    @Test
    fun mateScoreBecomesLargeEval() {
        // Scholar's mate pattern: 1.e4 e5 2.Bc4 Nc6 3.Qh5 Nf6?? 4.Qxf7#.
        val results = buildResults(
            "bestmove h5f7",
            "info depth 5 score mate 1 pv h5f7",
        )
        assertEquals("h5f7", results[0].bestMove)
        assertEquals(1, results[0].mate)
        assertEquals(StockfishEngine.MATE_SCORE - 1, results[0].eval)
        assertTrue(results[0].mateConfirmed)

        val losing = buildResults("bestmove e8e7", "info depth 12 score mate -2 pv e8e7 d1h5")
        assertEquals(-2, losing[0].mate)
        assertEquals(-StockfishEngine.MATE_SCORE + 2, losing[0].eval)
    }

    @Test
    fun noLegalMove() {
        val mated = buildResults("bestmove (none)", "info depth 0 score mate 0")
        assertEquals("", mated[0].bestMove)
        assertEquals(0, mated[0].mate)
        assertEquals(-StockfishEngine.MATE_SCORE, mated[0].eval)

        val nothing = buildResults("bestmove (none)")
        assertEquals(listOf(AnalysisResult("", 0, null, 0, emptyList())), nothing)
        assertEquals("", buildResults("bestmove 0000")[0].bestMove)
    }

    @Test
    fun multiPvResultsAreOrdered() {
        val results = buildResults(
            "bestmove e2e4 ponder c7c5",
            "info depth 22 multipv 3 score cp 18 pv g1f3 d7d5 d2d4",
            "info depth 22 multipv 1 score cp 32 pv e2e4 c7c5 g1f3",
            "info depth 22 multipv 2 score cp 27 pv d2d4 g8f6 c2c4",
        )
        assertEquals(listOf("e2e4", "d2d4", "g1f3"), results.map { it.bestMove })
        assertEquals(listOf(32, 27, 18), results.map { it.eval })
        assertEquals(listOf("d2d4", "g8f6", "c2c4"), results[1].pv)
        assertTrue(results.all { it.depth == 22 && it.mate == null })
    }

    @Test
    fun boundMateIsNotConfirmed() {
        val results = buildResults("bestmove d1h5", "info depth 30 score mate 5 lowerbound pv d1h5")
        assertEquals(5, results[0].mate)
        assertFalse(results[0].mateConfirmed)
    }

    @Test
    fun bestMoveDifferentFromStoredLineUsesBestMove() {
        // Helper thread picked another move without a line of its own: the PV is cut to it.
        val results = buildResults("bestmove d2d4", "info depth 20 score cp 30 pv e2e4 e7e5")
        assertEquals("d2d4", results[0].bestMove)
        assertEquals(listOf("d2d4"), results[0].pv)
    }
}
