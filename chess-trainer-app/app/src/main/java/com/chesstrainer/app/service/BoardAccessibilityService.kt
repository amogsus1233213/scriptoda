package com.chesstrainer.app.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Intent
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import com.chesstrainer.app.util.DebugLog
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo

/**
 * Reads the target app's layout from the accessibility tree and publishes it in [AccessibilityData].
 *
 * Reads are throttled to one per [MIN_INTERVAL_MS]. An event that arrives sooner is not dropped:
 * it schedules a read for the end of the interval, so the final state after a burst of events (a
 * move and its animation) is always read. A read with a new position or orientation schedules one
 * more read to confirm it, even if chess.com sends no further events. The stable position
 * ([AccessibilityData.lastStablePositions]) and the user's side
 * ([AccessibilityData.userPlaysWhite]) wait for that confirmation.
 *
 * Everything runs on the main thread: accessibility events and the [handler] callbacks.
 */
class BoardAccessibilityService : AccessibilityService() {

    companion object {
        private const val TAG = "BoardA11y"
        private const val MONITORED_APP = "com.chess"

        /** Shortest time between two view tree reads. */
        private const val MIN_INTERVAL_MS = 200L

        /**
         * While the chess app is in front the tree is read again at least this often, events or
         * not. A board that just stands there sends no events, and [AnalysisCoordinator] takes
         * a recent read as the proof that the board is still on screen.
         */
        private const val HEARTBEAT_MS = 1000L

        /** Identical consecutive reads after which a position or orientation counts as stable. */
        private const val STABLE_READS = 2

        /** Nodes included in [AccessibilityData.lastViewDump]. */
        private const val DUMP_NODES = 100

        /** Packages whose window-state events should NOT reset the game tracker. */
        private val TRANSIENT_SYSTEM_PACKAGES = setOf(
            "com.android.systemui",
            "com.android.settings",
            "android",
            "com.sec.android.app.launcher",
            "com.samsung.android.honeyboard",
            "com.samsung.android.app.cocktailbarservice",
        )
        /** Package prefixes that are transient system UI (keyboards, etc.). */
        private val TRANSIENT_SYSTEM_PREFIXES = listOf(
            "com.google.android.inputmethod",
            "com.samsung.android.inputmethod",
            "com.swiftkey",
            "com.samsung.android.",
            "com.sec.android.",
        )
        private const val TARGET_LEFT_DELAY_MS = 2000L

        @Volatile
        var instance: BoardAccessibilityService? = null
            private set
    }

    private val handler = Handler(Looper.getMainLooper())
    private val scheduledRead = Runnable {
        readScheduled = false
        readBoard()
    }
    private var readScheduled = false

    /** [SystemClock.uptimeMillis] the scheduled read is due at; only valid while [readScheduled]. */
    private var scheduledReadAt = 0L

    /** [SystemClock.uptimeMillis] of the last read. */
    private var lastReadTime = 0L

    /** [SystemClock.uptimeMillis] of the last read that produced positions (non-null). */
    private var lastBoardReadAt = 0L

    /** Last parsed tree and its result. An identical tree is not parsed again. */
    private var lastNodes: List<ViewTreeReader.NodeData>? = null
    private var lastResult: BoardPositionParser.ParseResult? = null

    /** Last known board state (null until a board was read), and how many reads in a row saw it. */
    private var lastPositions: Map<String, Char>? = null
    private var identicalReads = 0

    /** Orientation seen by the last read (true = white at the bottom), and how many reads in a row saw it. */
    private var lastOrientation: Boolean? = null
    private var identicalOrientations = 0

    /** Incremental game tracker: reconstructs the position from the accessible move list. */
    private val game = ChessGame()
    private var lastMoveCount = 0
    private var moveTrackingActive = false

    /** Deferred target-left reset: gives transient system UI time to dismiss before wiping the game. */
    private var targetLeftPending = false
    private val targetLeftRunnable = Runnable {
        if (targetLeftPending) {
            targetLeftPending = false
            DebugLog.d(TAG, "targetLeftRunnable: checking if target really left " +
                "(targetVisible=${AccessibilityData.targetPackageVisible}, onScreen=${isTargetOnScreen()})")
            // Another package's window event followed by two quiet seconds does not prove the
            // chess app is gone: launchers and system UI send such events while it stays in
            // front (gesture bar, taskbar, edge panels), and a board nobody touches is quiet.
            // Only reset when its window really is off the screen.
            if (isTargetOnScreen()) {
                AccessibilityData.targetPackageVisible = true
                DebugLog.d(TAG, "Chess app still on screen; not resetting")
                readBoard()
            } else {
                DebugLog.i(TAG, "targetLeftRunnable: target confirmed gone, resetting")
                doTargetLeft()
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        AccessibilityData.serviceConnected = true
        // Needed for [getWindows], which finds the chess app when another window is the active
        // one. Also declared in the XML config; set here too in case that was cached without it.
        try {
            val info = serviceInfo
            val flag = AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
            if (info != null && info.flags and flag == 0) {
                info.flags = info.flags or flag
                serviceInfo = info
            }
        } catch (e: RuntimeException) {
            DebugLog.w(TAG, "Could not enable window retrieval", e)
        }
        DebugLog.i(TAG, "Accessibility service connected")
        // Trigger an initial read: if the target app is already on screen (the user enabled the
        // service while a game was open, or the service restarted), the board is read right away
        // instead of waiting for the next accessibility event from the app.
        handler.postDelayed({
            if (isTargetOnScreen()) {
                AccessibilityData.targetPackageVisible = true
                DebugLog.i(TAG, "Target app already on screen at service start")
            }
            readBoard()
        }, 500L)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        try {
            if (event == null) return
            val pkg = event.packageName?.toString() ?: return
            // Our own overlay's events say nothing about the chess app.
            if (pkg == packageName) return

            val type = event.eventType
            if (type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
                type != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
            ) return

            if (pkg != MONITORED_APP) {
                // Another window came to the front. Content changes elsewhere (such as the status
                // bar clock) do not mean the chess app is gone.
                if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
                    // Transient system UI (notification shade, keyboard, volume, dialogs) should
                    // not wipe the game tracker.  Only schedule a deferred reset for real app switches.
                    val isTransient = pkg in TRANSIENT_SYSTEM_PACKAGES ||
                        TRANSIENT_SYSTEM_PREFIXES.any { prefix -> pkg.startsWith(prefix) }
                    if (!isTransient) {
                        DebugLog.d(TAG, "Non-target window state change: pkg=$pkg, scheduling target-left check")
                        // Defer the reset — if chess.com reappears within TARGET_LEFT_DELAY_MS the
                        // pending reset is cancelled and the game tracker survives.
                        if (!targetLeftPending) {
                            targetLeftPending = true
                            handler.postDelayed(targetLeftRunnable, TARGET_LEFT_DELAY_MS)
                        }
                    }
                }
                return
            }

            // Chess.com is visible — cancel any pending target-left reset.
            if (targetLeftPending) {
                DebugLog.d(TAG, "Target app back; cancelling pending target-left reset")
                targetLeftPending = false
                handler.removeCallbacks(targetLeftRunnable)
            }

            AccessibilityData.targetPackageVisible = true
            val wait = lastReadTime + MIN_INTERVAL_MS - SystemClock.uptimeMillis()
            if (wait > 0) {
                DebugLog.d(TAG, "Event throttled: scheduling read in ${wait}ms")
                scheduleRead(wait)
            } else readBoard()
        } catch (e: RuntimeException) {
            DebugLog.e(TAG, "Accessibility event handling failed", e)
        }
    }

    private fun readBoard() {
        cancelScheduledRead()
        lastReadTime = SystemClock.uptimeMillis()
        try {
            readBoardNow()
        } catch (e: RuntimeException) {
            // This runs on the main thread, from an accessibility event or a handler callback.
            // Anything thrown by the parsers or the move tracker would otherwise kill the whole
            // process, and with a read every [HEARTBEAT_MS] it would do so again right after
            // the restart, until the system stops rebinding the service (enabled in settings,
            // but never connected).
            DebugLog.e(TAG, "Board read failed", e)
            AccessibilityData.lastRejectReason = "Board read failed: ${e.javaClass.simpleName}: ${e.message}"
        } finally {
            // Heartbeat: always schedule the next read so the chain never dies.
            // When the target is not visible use a longer interval to save CPU.
            if (AccessibilityData.targetPackageVisible) {
                scheduleRead(HEARTBEAT_MS)
            } else {
                scheduleRead(HEARTBEAT_MS * 3)
            }
        }
    }

    private fun readBoardNow() {
        val nodes = readTree()
        if (nodes == null) {
            DebugLog.d(TAG, "readBoardNow: readTree returned null (target not on screen or empty tree)")
            return
        }
        // A successful tree read is proof the chess app is on screen. Setting this here
        // means the heartbeat itself keeps the flag alive, so a false target-left trigger
        // from a Samsung system package is immediately corrected.
        if (!AccessibilityData.targetPackageVisible) {
            AccessibilityData.targetPackageVisible = true
            DebugLog.d(TAG, "readBoardNow: set targetPackageVisible=true from successful tree read")
        }
        if (targetLeftPending) {
            targetLeftPending = false
            handler.removeCallbacks(targetLeftRunnable)
            DebugLog.d(TAG, "readBoardNow: cancelled pending target-left (board found)")
        }
        DebugLog.d(TAG, "readBoardNow: got ${nodes.size} nodes from view tree")
        // The user's clock, for time pressure detection in AnalysisCoordinator. Null when the
        // tree shows no clock (untimed game, or not on a game screen).
        AccessibilityData.userTimeSeconds = ClockReader.userTimeSeconds(nodes)
        val result = parse(nodes)
        if (result.positions != null) {
            DebugLog.d(TAG, "readBoardNow: board parser found ${result.positions.size} pieces from ${result.boardNodesFound} board nodes")
            moveTrackingActive = false
            AccessibilityData.trackedFen = null
            // Board pixel rect for arrow overlay positioning (accessibility-only path).
            result.boardScreenRect?.let { AccessibilityData.boardScreenRect = it }
            // Side to move from the move list — read BEFORE publish so the coordinator sees
            // the correct whiteToMove as soon as it polls the new positions.
            val moves = MoveListReader.extract(nodes)
            if (moves.isNotEmpty()) {
                AccessibilityData.whiteToMove = !moves.last().isWhite
                DebugLog.d(TAG, "readBoardNow: side-to-move from move list (${moves.size} moves): ${if (!moves.last().isWhite) "white" else "black"}")
            } else {
                DebugLog.d(TAG, "readBoardNow: move list reader found no moves in ${nodes.size} nodes")
            }
            publish(result)
        } else {
            DebugLog.d(TAG, "readBoardNow: board parser found no positions (reject: ${result.rejectReason}), trying move list fallback")
            publishFromMoveList(nodes, result)
            // publishFromMoveList sets whiteToMove from game.white — do not overwrite it here.
        }
    }

    /**
     * Root node of the chess app's window, or null if it has none on screen. The active window
     * is tried first. It is not always the chess app's while that is in front: on some devices
     * the launcher (gesture bar, taskbar) or another system window is reported instead, which
     * used to reject every read. The other windows on screen are therefore searched as well,
     * taking the largest one of the chess app (the board's, not a popup's). The caller recycles
     * the returned node. Sets [AccessibilityData.lastRejectReason] when returning null.
     */
    private fun findTargetRoot(): AccessibilityNodeInfo? {
        var activePackage: String? = null
        try {
            val active = rootInActiveWindow
            if (active != null) {
                var returned = false
                try {
                    activePackage = active.packageName?.toString()
                    if (activePackage == MONITORED_APP) {
                        DebugLog.d(TAG, "findTargetRoot: found target in active window")
                        returned = true
                        return active
                    }
                } finally {
                    if (!returned) active.recycle()
                }
            } else {
                DebugLog.d(TAG, "findTargetRoot: rootInActiveWindow is null")
            }
        } catch (e: RuntimeException) {
            DebugLog.w(TAG, "Could not read the active window", e)
        }

        var best: AccessibilityNodeInfo? = null
        var bestArea = -1L
        var windowCount = 0
        val bounds = Rect()
        for (window in windows.orEmpty()) {
            windowCount++
            // Skip our own overlay — it is never the chess app.
            if (window.type == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY) continue
            try {
                val root = window.root ?: continue
                var kept = false
                try {
                    if (root.packageName?.toString() != MONITORED_APP) continue
                    window.getBoundsInScreen(bounds)
                    val area = bounds.width().toLong() * bounds.height()
                    if (area > bestArea) {
                        best?.recycle()
                        best = root
                        kept = true
                        bestArea = area
                    }
                } finally {
                    if (!kept) root.recycle()
                }
            } catch (e: RuntimeException) {
                DebugLog.w(TAG, "Could not read window #$windowCount", e)
            }
        }
        if (best == null) {
            AccessibilityData.lastRejectReason = if (activePackage == null && windowCount == 0) {
                "No active window"
            } else {
                "Active package: $activePackage, no $MONITORED_APP window among $windowCount windows"
            }
        }
        return best
    }

    /** Whether the chess app has a window on screen right now. */
    private fun isTargetOnScreen(): Boolean {
        val root = findTargetRoot() ?: return false
        root.recycle()
        return true
    }

    /** The chess app's view tree, or null if it is not on screen or cannot be read. */
    private fun readTree(): List<ViewTreeReader.NodeData>? {
        val root = findTargetRoot() ?: return null
        return try {
            val nodes = ViewTreeReader.traverse(root)
            if (nodes.isEmpty()) {
                AccessibilityData.lastNodeCount = 0
                AccessibilityData.lastRejectReason = "Empty view tree"
                null
            } else nodes
        } catch (e: RuntimeException) {
            DebugLog.w(TAG, "Error reading view tree", e)
            AccessibilityData.lastRejectReason = "Error reading view tree: ${e.javaClass.simpleName}"
            null
        } finally {
            root.recycle()
        }
    }

    /** Parses [nodes], reusing the last result if the tree has not changed since. */
    private fun parse(nodes: List<ViewTreeReader.NodeData>): BoardPositionParser.ParseResult {
        val cached = lastResult
        if (cached != null && nodes == lastNodes) return cached

        AccessibilityData.lastViewDump = dump(nodes)
        val result = BoardPositionParser.parse(nodes)
        lastNodes = nodes
        lastResult = result
        return result
    }

    private fun publish(result: BoardPositionParser.ParseResult) {
        AccessibilityData.lastNodeCount = result.nodeCount
        AccessibilityData.lastRejectReason = result.rejectReason

        val positions = result.positions
        if (positions == null) {
            DebugLog.d(TAG, result.rejectReason?.let { "Board read rejected: $it" }
                ?: "No board data in ${result.nodeCount} nodes")
            // The view tree did not produce a position this time, but the target app is still
            // in front and we have valid positions from a recent successful read. Keep them
            // fresh so the coordinator does not treat them as stale and clear the overlay.
            // Do NOT call trackOrientation(null) here: chess.com's tree intermittently drops to
            // a minimal set of nodes (no board squares), and wiping the confirmed orientation
            // on every such glitch makes the arrows twitch.
            val sinceLastBoard = SystemClock.uptimeMillis() - lastBoardReadAt
            if (lastPositions != null && AccessibilityData.detectedPositions != null && sinceLastBoard < 3000) {
                DebugLog.d(TAG, "publish: no positions this read but prior data exists (${sinceLastBoard}ms ago); refreshing timestamp (keeping orientation)")
                AccessibilityData.confirm(AccessibilityData.detectedWhiteAtBottom)
            } else {
                trackOrientation(result.whiteAtBottom)
                DebugLog.d(TAG, "publish: no positions and no prior data to keep fresh " +
                    "(lastPositions=${lastPositions != null}, detectedPositions=${AccessibilityData.detectedPositions != null})")
            }
        } else if (positions == lastPositions) {
            // Same position: nothing to re-process, only keep it fresh for the coordinator.
            trackOrientation(result.whiteAtBottom)
            identicalReads++
            lastBoardReadAt = SystemClock.uptimeMillis()
            DebugLog.d(TAG, "publish: same position, identicalReads=$identicalReads")
            AccessibilityData.confirm(result.whiteAtBottom)
        } else {
            trackOrientation(result.whiteAtBottom)
            identicalReads = 1
            lastBoardReadAt = SystemClock.uptimeMillis()
            lastPositions = positions
            AccessibilityData.update(positions, result.whiteAtBottom)
            DebugLog.i(
                TAG,
                "Position change #${AccessibilityData.positionChangeCount}: " +
                    "${positions.size} pieces from ${result.boardNodesFound} nodes, " +
                    "white at bottom = ${result.whiteAtBottom}, " +
                    BoardPositionParser.positionsToFen(positions),
            )
        }
        if (positions != null && identicalReads == STABLE_READS) {
            AccessibilityData.markStable(positions)
        }

        val positionUnconfirmed = positions != null && identicalReads < STABLE_READS
        val orientationUnconfirmed = lastOrientation != null && identicalOrientations < STABLE_READS
        if (positionUnconfirmed || orientationUnconfirmed) scheduleRead(MIN_INTERVAL_MS)
    }

    /**
     * Publishes the side the user plays ([AccessibilityData.userPlaysWhite]) once the tree has
     * shown the same orientation on [STABLE_READS] reads in a row. It assumes the user's side is
     * at the bottom. A read that cannot tell the orientation clears it right away, because
     * [AnalysisCoordinator] trusts a non-null value over its own detection.
     */
    private fun trackOrientation(whiteAtBottom: Boolean?) {
        identicalOrientations =
            if (whiteAtBottom != null && whiteAtBottom == lastOrientation) identicalOrientations + 1 else 1
        lastOrientation = whiteAtBottom

        // Fast-path: when orientation is completely unknown, accept the first reading
        // (it needs only one confirmation instead of two).  This gets the arrows showing
        // sooner when joining a game in progress.
        val needed = if (AccessibilityData.userPlaysWhite == null) 1 else STABLE_READS
        val confirmed = whiteAtBottom?.takeIf { identicalOrientations >= needed }
        if (AccessibilityData.userPlaysWhite != confirmed) {
            AccessibilityData.userPlaysWhite = confirmed
            DebugLog.i(TAG, "User plays " + when (confirmed) {
                true -> "white"
                false -> "black"
                null -> "unknown colour (orientation not readable)"
            })
        }
    }

    /**
     * Fallback: when the board parser finds no piece nodes, extract moves from chess.com's
     * move list bar and replay them to reconstruct the position.
     */
    private fun publishFromMoveList(nodes: List<ViewTreeReader.NodeData>, parseResult: BoardPositionParser.ParseResult) {
        AccessibilityData.lastNodeCount = parseResult.nodeCount

        val extracted = MoveListReader.extract(nodes)
        if (extracted.isEmpty()) {
            DebugLog.d(TAG, "publishFromMoveList: no moves found in tree either — no board data at all")
            AccessibilityData.lastRejectReason = "No board nodes and no moves in tree"
            publish(parseResult)
            return
        }
        DebugLog.d(TAG, "publishFromMoveList: extracted ${extracted.size} moves, " +
            "first=${extracted.first().let { "${it.moveNumber}${if (it.isWhite) "." else "..."} ${it.san}" }}, " +
            "last=${extracted.last().let { "${it.moveNumber}${if (it.isWhite) "." else "..."} ${it.san}" }}, " +
            "gameTracked=${game.appliedSan.size} moves")

        // Detect new game: compare the entire overlapping prefix of extracted moves against
        // appliedSan.  A rematch with the same opening move must still be caught.
        val firstExtracted = extracted.first()
        if (firstExtracted.moveNumber == 1 && firstExtracted.isWhite && game.appliedSan.isNotEmpty()) {
            var needsReset = false

            // 1. If the extracted list is significantly shorter than what we tracked,
            //    the game went backwards — almost certainly a new game.
            if (game.appliedSan.size > extracted.size + 2) {
                needsReset = true
                DebugLog.i(TAG, "New game detected: tracked ${game.appliedSan.size} moves but only ${extracted.size} extracted")
            }

            // 2. Compare every overlapping move; any mismatch means a new game.
            if (!needsReset) {
                val overlapSize = minOf(extracted.size, game.appliedSan.size)
                for (i in 0 until overlapSize) {
                    if (extracted[i].san.lowercase() != game.appliedSan[i].lowercase()) {
                        needsReset = true
                        DebugLog.i(TAG, "New game detected: move ${i + 1} differs ('${extracted[i].san}' vs '${game.appliedSan[i]}')")
                        break
                    }
                }
            }

            if (needsReset) {
                game.reset()
                lastMoveCount = 0
            }
        }

        // If game hasn't started tracking yet and we don't see move 1,
        // we can't reconstruct from moves alone.  Skip the move-tracking
        // loop so the board parser's piece-based output flows through
        // naturally via the else branch at the bottom.
        val canTrackMoves = !(game.appliedSan.isEmpty() &&
            !(firstExtracted.moveNumber == 1 && firstExtracted.isWhite))
        if (!canTrackMoves) {
            DebugLog.d(TAG, "Move tracking: visible moves start at ${firstExtracted.moveNumber}, " +
                "skipping move replay (board parser will handle the position)")
        }

        // Apply any new moves we haven't seen yet
        var applied = false
        if (canTrackMoves) {
            for (move in extracted) {
                val expectedMoveNum = (game.appliedSan.size / 2) + 1
                val expectedWhite = game.appliedSan.size % 2 == 0
                // Skip moves we've already applied
                if (move.moveNumber < expectedMoveNum) continue
                if (move.moveNumber == expectedMoveNum && move.isWhite == expectedWhite) {
                    // This is the next move to apply
                    if (game.applySan(move.san)) {
                        applied = true
                        DebugLog.i(TAG, "Move tracked: ${move.moveNumber}${if (move.isWhite) "." else "..."} ${move.san}")
                    } else {
                        DebugLog.w(TAG, "Failed to apply move: ${move.san}, attempting full replay")
                        applied = attemptFullReplay(extracted, parseResult) || applied
                        break
                    }
                } else if (move.moveNumber == expectedMoveNum && !move.isWhite && expectedWhite) {
                    // We expected white but got black — might have missed white's move
                    // This can happen if we started tracking mid-turn
                    continue
                } else if (move.moveNumber > expectedMoveNum) {
                    // We missed a move. Try a full replay from scratch.
                    DebugLog.w(TAG, "Missed move(s): expected $expectedMoveNum, saw ${move.moveNumber}. Attempting full replay")
                    applied = attemptFullReplay(extracted, parseResult) || applied
                    break
                }
            }
        }

        // If we have a position from move tracking, publish it
        if (game.appliedSan.isNotEmpty()) {
            moveTrackingActive = true
            val positions = game.toPositions()
            val fen = game.toFen()
            AccessibilityData.lastRejectReason = null
            AccessibilityData.whiteToMove = game.white
            AccessibilityData.trackedFen = fen

            if (positions == lastPositions && !applied) {
                identicalReads++
                AccessibilityData.confirm(null)
            } else {
                identicalReads = 1
                lastPositions = positions
                AccessibilityData.update(positions, null)
                DebugLog.i(TAG, "Move-tracked position: ${game.appliedSan.size} moves, $fen")
            }
            if (identicalReads == STABLE_READS) {
                AccessibilityData.markStable(positions)
            }

            // Infer user's color: in move 1, the player at the bottom made the first move.
            // We can't know for sure from moves alone, but chess.com defaults to user at bottom.
            // For now, leave orientation detection to the coordinator's vision fallback.

            // Schedule another read only when a new move was applied; otherwise use a slower poll.
            if (applied) {
                scheduleRead(MIN_INTERVAL_MS)
            } else {
                scheduleRead(1000L)
            }
        } else {
            publish(parseResult)
        }
    }

    /**
     * Resets the game tracker and replays ALL extracted moves from scratch.
     * Returns true if the replay produced a valid game state; false if it failed
     * (the tracker is left reset so the next read can try again).
     */
    private fun attemptFullReplay(
        extracted: List<MoveListReader.ExtractedMove>,
        parseResult: BoardPositionParser.ParseResult,
    ): Boolean {
        game.reset()
        lastMoveCount = 0
        for (m in extracted) {
            if (!game.applySan(m.san)) {
                DebugLog.w(TAG, "Full replay failed at ${m.moveNumber}${if (m.isWhite) "." else "..."} ${m.san}")
                game.reset()
                lastMoveCount = 0
                AccessibilityData.lastRejectReason = "Move tracking: cannot replay game"
                publish(parseResult)
                return false
            }
        }
        DebugLog.i(TAG, "Full replay succeeded with ${extracted.size} moves")
        return true
    }

    private fun onTargetLeft() {
        // Cancel any deferred target-left as well.
        targetLeftPending = false
        handler.removeCallbacks(targetLeftRunnable)
        doTargetLeft()
    }

    private fun doTargetLeft() {
        DebugLog.i(TAG, "doTargetLeft: resetting all state — game tracker, orientation, positions")
        DebugLog.d(TAG, "doTargetLeft: prior state — moveTrackingActive=$moveTrackingActive, " +
            "lastPositions=${lastPositions != null}, orientation=${lastOrientation}, " +
            "gameMoves=${game.appliedSan.size}, targetVisible=${AccessibilityData.targetPackageVisible}")
        lastOrientation = null
        identicalOrientations = 0
        lastBoardReadAt = 0L
        lastPositions = null
        lastNodes = null
        lastResult = null
        identicalReads = 0
        moveTrackingActive = false
        game.reset()
        lastMoveCount = 0
        if (AccessibilityData.userPlaysWhite != null) DebugLog.i(TAG, "Chess app left, user's colour unknown")
        AccessibilityData.onTargetLeft()
        DebugLog.i(TAG, "doTargetLeft: complete, all state cleared")
        // Re-arm with an idle poll so the heartbeat chain stays alive. Without this,
        // returning to the chess app when the board is idle (no accessibility events)
        // would leave the service silent forever.
        scheduleRead(HEARTBEAT_MS * 3)
    }

    /**
     * Schedules a read in [delayMs]. A read already scheduled for sooner is kept; a later one
     * (the heartbeat, the slow move-list poll) is brought forward, so an event's read never
     * waits behind it.
     */
    private fun scheduleRead(delayMs: Long) {
        val at = SystemClock.uptimeMillis() + delayMs
        if (readScheduled && scheduledReadAt <= at) return
        handler.removeCallbacks(scheduledRead)
        readScheduled = true
        scheduledReadAt = at
        handler.postAtTime(scheduledRead, at)
    }

    private fun cancelScheduledRead() {
        handler.removeCallbacks(scheduledRead)
        readScheduled = false
    }

    /** Indented node listing for debugging. */
    private fun dump(nodes: List<ViewTreeReader.NodeData>): String = buildString(
        minOf(nodes.size, DUMP_NODES) * 80
    ) {
        for (n in nodes.take(DUMP_NODES)) {
            append("  ".repeat(n.depth.coerceAtMost(20)))
            append(n.className)
            if (n.text != null) append(" text=\"${n.text.take(80)}\"")
            if (n.contentDescription != null) append(" desc=\"${n.contentDescription.toString().take(80)}\"")
            if (n.viewId != null) append(" id=${n.viewId}")
            append(" [${n.boundsLeft},${n.boundsTop}-${n.boundsRight},${n.boundsBottom}]")
            appendLine()
        }
    }

    override fun onInterrupt() {
        DebugLog.w(TAG, "Accessibility service interrupted — system may be killing the service")
    }

    override fun onUnbind(intent: Intent?): Boolean {
        DebugLog.w(TAG, "Accessibility service unbound — service being disconnected by system")
        handler.removeCallbacksAndMessages(null)
        readScheduled = false
        targetLeftPending = false
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        DebugLog.w(TAG, "Accessibility service being destroyed — will no longer read the board")
        handler.removeCallbacksAndMessages(null)
        readScheduled = false
        targetLeftPending = false
        instance = null
        AccessibilityData.serviceConnected = false
        AccessibilityData.clear()
        super.onDestroy()
        DebugLog.i(TAG, "Accessibility service destroyed")
    }
}
