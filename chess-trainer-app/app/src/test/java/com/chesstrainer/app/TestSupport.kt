package com.chesstrainer.app

import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method

/** Standard chess positions (real games) shared by the tests. */
object Positions {
    const val START = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1"
    const val START_PLACEMENT = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR"

    /** 1.e4 */
    const val AFTER_E4 = "rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq e3 0 1"
    /** 1.e4 e5 */
    const val AFTER_E4_E5 = "rnbqkbnr/pppp1ppp/8/4p3/4P3/8/PPPP1PPP/RNBQKBNR w KQkq e6 0 2"
    /** 1.e4 e5 2.Nf3 */
    const val AFTER_E4_E5_NF3 = "rnbqkbnr/pppp1ppp/8/4p3/4P3/5N2/PPPP1PPP/RNBQKB1R b KQkq - 1 2"

    /** Italian: 1.e4 e5 2.Nf3 Nc6 3.Bc4 Bc5 */
    const val ITALIAN = "r1bqk1nr/pppp1ppp/2n5/2b1p3/2B1P3/5N2/PPPP1PPP/RNBQK2R w KQkq - 4 4"
    /** Italian after 4.O-O */
    const val ITALIAN_CASTLED = "r1bqk1nr/pppp1ppp/2n5/2b1p3/2B1P3/5N2/PPPP1PPP/RNBQ1RK1 b kq - 5 4"

    /** Scandinavian: 1.e4 d5 */
    const val SCANDINAVIAN = "rnbqkbnr/ppp1pppp/8/3p4/4P3/8/PPPP1PPP/RNBQKBNR w KQkq d6 0 2"
    /** Scandinavian after 2.exd5 */
    const val SCANDINAVIAN_EXD5 = "rnbqkbnr/ppp1pppp/8/3P4/8/8/PPPP1PPP/RNBQKBNR b KQkq - 0 2"

    /** Alekhine: 1.e4 Nf6 2.e5 d5 (white may capture en passant on d6) */
    const val ALEKHINE_D5 = "rnbqkb1r/ppp1pppp/5n2/3pP3/8/8/PPPP1PPP/RNBQKBNR w KQkq d6 0 3"
    /** Alekhine after 3.exd6 e.p. */
    const val ALEKHINE_EXD6 = "rnbqkb1r/ppp1pppp/3P1n2/8/8/8/PPPP1PPP/RNBQKBNR b KQkq - 0 3"
    /** Alekhine 1.e4 Nf6 2.e5 (before black's 2...d5) */
    const val ALEKHINE_E5 = "rnbqkb1r/pppppppp/5n2/4P3/8/8/PPPP1PPP/RNBQKBNR b KQkq - 0 2"

    // Mid-game positions: a game joined in progress starts from one of these, not from START.

    /** Sicilian Najdorf: 1.e4 c5 2.Nf3 d6 3.d4 cxd4 4.Nxd4 Nf6 5.Nc3 a6 */
    const val NAJDORF = "rnbqkb1r/1p2pppp/p2p1n2/8/3NP3/2N5/PPP2PPP/R1BQKB1R w KQkq - 0 6"
    /** Najdorf after 6.Be3 */
    const val NAJDORF_BE3 = "rnbqkb1r/1p2pppp/p2p1n2/8/3NP3/2N1B3/PPP2PPP/R2QKB1R b KQkq - 1 6"
    /** Najdorf after 6.Be3 e5 */
    const val NAJDORF_E5 = "rnbqkb1r/1p3ppp/p2p1n2/4p3/3NP3/2N1B3/PPP2PPP/R2QKB1R w KQkq e6 0 7"
    /** Najdorf after 6.Be3 e5 7.Nb3 */
    const val NAJDORF_NB3 = "rnbqkb1r/1p3ppp/p2p1n2/4p3/4P3/1NN1B3/PPP2PPP/R2QKB1R b KQkq - 1 7"

    /** King's Indian before castling: 1.d4 Nf6 2.c4 g6 3.Nc3 Bg7 4.e4 d6 5.Nf3 */
    const val KID_NF3 = "rnbqk2r/ppp1ppbp/3p1np1/8/2PPP3/2N2N2/PP3PPP/R1BQKB1R b KQkq - 1 5"
    /** King's Indian after 5...O-O: black has castled, white has not (asymmetric rights). */
    const val KID = "rnbq1rk1/ppp1ppbp/3p1np1/8/2PPP3/2N2N2/PP3PPP/R1BQKB1R w KQ - 2 6"
    /** King's Indian after 6.Be2 */
    const val KID_BE2 = "rnbq1rk1/ppp1ppbp/3p1np1/8/2PPP3/2N2N2/PP2BPPP/R1BQK2R b KQ - 3 6"
    /** King's Indian after 6.Be2 e5 */
    const val KID_E5 = "rnbq1rk1/ppp2pbp/3p1np1/4p3/2PPP3/2N2N2/PP2BPPP/R1BQK2R w KQ e6 0 7"
    /** King's Indian after 6.Be2 e5 7.O-O: no castling rights left. */
    const val KID_CASTLED = "rnbq1rk1/ppp2pbp/3p1np1/4p3/2PPP3/2N2N2/PP2BPPP/R1BQ1RK1 b - - 1 7"
    /** King's Indian after 6.Be2 e5 7.dxe5 */
    const val KID_DXE5 = "rnbq1rk1/ppp2pbp/3p1np1/4P3/2P1P3/2N2N2/PP2BPPP/R1BQK2R b KQ - 0 7"

    /** 1.e4 e6 2.d4 d5 3.e5 f5: white may take en passant on f6. */
    const val FRENCH_F5 = "rnbqkbnr/ppp3pp/4p3/3pPp2/3P4/8/PPP2PPP/RNBQKBNR w KQkq f6 0 4"
    /** After 4.exf6 e.p. */
    const val FRENCH_EXF6 = "rnbqkbnr/ppp3pp/4pP2/3p4/3P4/8/PPP2PPP/RNBQKBNR b KQkq - 0 4"

    /** Pawn endgame, black to move, deep into the game. */
    const val PAWN_ENDGAME = "8/5pk1/6p1/8/3K4/8/5P2/8 b - - 4 45"

    fun placement(fen: String): String = fen.trim().split(Regex("\\s+"))[0]
}

/** Reflection access to private members, so the tests need no changes in the sources. */
object Reflect {
    private val unsafe: Any by lazy {
        val cls = Class.forName("sun.misc.Unsafe")
        cls.getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null)
    }

    /** Creates an instance without running any constructor (no Android Context needed). */
    @Suppress("UNCHECKED_CAST")
    fun <T> allocate(cls: Class<T>): T =
        unsafe.javaClass.getMethod("allocateInstance", Class::class.java).invoke(unsafe, cls) as T

    fun method(cls: Class<*>, name: String, argCount: Int): Method {
        val candidates = cls.declaredMethods.filter { it.name == name && it.parameterCount == argCount }
        require(candidates.size == 1) { "Expected one $name/$argCount in ${cls.name}, found ${candidates.size}" }
        return candidates[0].apply { isAccessible = true }
    }

    fun call(target: Any, name: String, vararg args: Any?): Any? =
        invoke(method(target.javaClass, name, args.size), target, *args)

    fun invoke(m: Method, target: Any?, vararg args: Any?): Any? = try {
        m.invoke(target, *args)
    } catch (e: InvocationTargetException) {
        throw e.targetException
    }

    fun get(target: Any, property: String): Any? {
        val cap = property.replaceFirstChar { it.uppercase() }
        val m = target.javaClass.declaredMethods.firstOrNull {
            it.parameterCount == 0 && (it.name == "get$cap" || it.name == property)
        } ?: error("No getter for $property on ${target.javaClass.name}")
        m.isAccessible = true
        return invoke(m, target)
    }

    fun singleton(className: String): Any {
        val cls = Class.forName(className)
        return cls.getDeclaredField("INSTANCE").apply { isAccessible = true }.get(null)!!
    }
}
