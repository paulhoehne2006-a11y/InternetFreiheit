package com.example.internet_freiheit.domain

import com.example.internet_freiheit.data.security.Totp
import com.example.internet_freiheit.data.session.ParentSessionRepositoryImpl
import com.example.internet_freiheit.domain.engine.AccessContext
import com.example.internet_freiheit.domain.engine.AccessPolicyEngine
import com.example.internet_freiheit.domain.model.AccessDecision
import com.example.internet_freiheit.domain.model.AccessMode
import com.example.internet_freiheit.domain.model.AppCategory
import com.example.internet_freiheit.domain.model.AppRule
import com.example.internet_freiheit.domain.model.BlockReason
import com.example.internet_freiheit.domain.model.QuickMode
import com.example.internet_freiheit.domain.model.QuickModeState
import com.example.internet_freiheit.domain.model.RejectionThrottle
import com.example.internet_freiheit.domain.model.RemoteCommand
import com.example.internet_freiheit.domain.model.RemoteCommandCodec
import com.example.internet_freiheit.domain.model.RemoteConfig
import com.example.internet_freiheit.domain.model.RemoteControlPolicy
import com.example.internet_freiheit.domain.model.RemoteParseResult
import com.example.internet_freiheit.domain.model.TamperEventType
import com.example.internet_freiheit.domain.model.TamperLogEntry
import com.example.internet_freiheit.domain.repository.ClockIntegrityRepository
import com.example.internet_freiheit.domain.repository.EnforcementController
import com.example.internet_freiheit.domain.repository.QuickModeRepository
import com.example.internet_freiheit.domain.repository.RemoteControlRepository
import com.example.internet_freiheit.domain.repository.TamperLogRepository
import com.example.internet_freiheit.domain.time.ClockSource
import com.example.internet_freiheit.domain.time.evaluationTime
import com.example.internet_freiheit.domain.usecase.ActivateQuickModeUseCase
import com.example.internet_freiheit.domain.usecase.DeactivateQuickModeUseCase
import com.example.internet_freiheit.domain.usecase.HandleRemoteMessageUseCase
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.security.SecureRandom
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class RemoteControlEndToEndTest {

    private val gameRule = AppRule(
        packageName = "com.supercell.brawlstars",
        category = AppCategory.GAME,
        accessMode = AccessMode.ALLOWED,
        weekdayWindow = null,
        weekendWindow = null,
        dailyLimitMinutes = 60,
        alwaysAllowed = false,
        internetBlocked = false,
        updatedAtMillis = 0L,
    )

    private val learningRule = AppRule.default(
        packageName = "com.duolingo",
        category = AppCategory.LEARNING,
        nowMillis = 0L,
    )

    @Test
    fun iphoneShortcutCommandsDrivePolicyEngineAndEnforcementImmediately() = runTest {
        val harness = Harness(nowSeconds = 1_796_380_000L)

        // 1. TEST command succeeds without changing state and triggers refresh
        val testPayload = harness.iphoneSign("TEST", "30,0", OffsetDateTime.ofInstant(Instant.ofEpochSecond(harness.nowSeconds), ZoneOffset.ofHours(1)))
        assertEquals(RemoteCommand.Test, harness.handle(testPayload))
        assertEquals(1, harness.refreshCount)
        assertEquals(AccessDecision.Allowed, harness.evaluate(gameRule, usedTodayMillis = 0L))

        // 2. Game hits daily limit, then iPhone sends FREI;15 -> game becomes allowed
        harness.advanceSeconds(5)
        assertEquals(
            AccessDecision.Blocked(BlockReason.DailyLimitReached(60)),
            harness.evaluate(gameRule, usedTodayMillis = 60 * 60_000L),
        )
        val allowPayload = harness.iphoneSign("FREI", "15", OffsetDateTime.ofInstant(Instant.ofEpochSecond(harness.nowSeconds), ZoneOffset.UTC))
        assertEquals(RemoteCommand.Allow(15), harness.handle(allowPayload))
        assertEquals(AccessDecision.Allowed, harness.evaluate(gameRule, usedTodayMillis = 60 * 60_000L))
        assertTrue(harness.session.deviceAllowanceRemainingMillis() > 0L)

        // Also grant a single-app allowance to verify SPERRE beats both device AND per-app allowances
        harness.session.grantAppAllowance(gameRule.packageName, 20 * 60_000L)

        // 3. iPhone sends SPERRE;45 -> immediately ends allowances and locks even with active allowances
        harness.advanceSeconds(5)
        val lockPayload = harness.iphoneSign("SPERRE", "45.0", OffsetDateTime.ofInstant(Instant.ofEpochSecond(harness.nowSeconds), ZoneOffset.ofHours(1)), uppercaseSig = true)
        assertEquals(RemoteCommand.Lock(45), harness.handle(lockPayload))
        assertEquals(0L, harness.session.deviceAllowanceRemainingMillis())
        assertEquals(0L, harness.session.appAllowanceRemainingMillis(gameRule.packageName))
        val lockDecision = harness.evaluate(gameRule) as AccessDecision.Blocked
        assertTrue(lockDecision.reason is BlockReason.Punishment)

        // 4. iPhone sends SPERRE-ENDE -> unlocks
        harness.advanceSeconds(5)
        val unlockPayload = harness.iphoneSign("SPERRE-ENDE", "0", OffsetDateTime.ofInstant(Instant.ofEpochSecond(harness.nowSeconds), ZoneOffset.UTC))
        assertEquals(RemoteCommand.Unlock, harness.handle(unlockPayload))
        assertEquals(AccessDecision.Allowed, harness.evaluate(gameRule))

        // 5. iPhone sends LERNEN;30 -> blocks games, keeps learning apps open
        harness.advanceSeconds(5)
        val learnPayload = harness.iphoneSign("LERNEN", "30", OffsetDateTime.ofInstant(Instant.ofEpochSecond(harness.nowSeconds), ZoneOffset.UTC))
        assertEquals(RemoteCommand.Learn(30), harness.handle(learnPayload))
        val learnDecision = harness.evaluate(gameRule) as AccessDecision.Blocked
        assertTrue(learnDecision.reason is BlockReason.LearningMode)
        assertEquals(AccessDecision.Allowed, harness.evaluate(learningRule))

        // 6. iPhone sends LERNEN-ENDE -> games allowed again
        harness.advanceSeconds(5)
        val endLearnPayload = harness.iphoneSign("LERNEN-ENDE", "0", OffsetDateTime.ofInstant(Instant.ofEpochSecond(harness.nowSeconds), ZoneOffset.UTC))
        assertEquals(RemoteCommand.EndLearning, harness.handle(endLearnPayload))
        assertEquals(AccessDecision.Allowed, harness.evaluate(gameRule))
    }

    @Test
    fun remoteLockStillWorksWhenChildManipulatedDeviceClock() = runTest {
        val realTimeSeconds = 1_796_380_000L
        // Child shifted device clock 6 hours backwards and clockChanged flag is set
        val harness = Harness(nowSeconds = realTimeSeconds - 6 * 3_600L)
        harness.clockIntegrity.markChanged()

        val payload = harness.iphoneSign("SPERRE", "60", OffsetDateTime.ofInstant(Instant.ofEpochSecond(realTimeSeconds), ZoneOffset.UTC))
        val command = harness.handle(payload, serverTimeEpochSeconds = realTimeSeconds)

        assertEquals(RemoteCommand.Lock(60), command)
        val decision = harness.evaluate(gameRule) as AccessDecision.Blocked
        assertTrue(decision.reason is BlockReason.Punishment)
    }

    @Test
    fun replayAndTamperedFloodAreRejectedAndThrottled() = runTest {
        val harness = Harness(nowSeconds = 1_796_380_000L)
        val valid = harness.iphoneSign("TEST", "30", OffsetDateTime.ofInstant(Instant.ofEpochSecond(harness.nowSeconds), ZoneOffset.UTC))
        assertEquals(RemoteCommand.Test, harness.handle(valid))

        // Replay of exact same signed payload is rejected
        assertNull(harness.handle(valid))

        // 50 forged messages within seconds only create 1 throttled TamperLog entry total
        repeat(50) { i ->
            val forged = "v1;SPERRE;30;${Instant.ofEpochSecond(harness.nowSeconds + i)};${"0".repeat(64)}"
            assertNull(harness.handle(forged))
        }
        val rejectedLogs = harness.tamperLog.entries.filter { it.type == TamperEventType.REMOTE_COMMAND_REJECTED }
        assertEquals(1, rejectedLogs.size)
    }

    /**
     * Opt-in live end-to-end test against real https://ntfy.sh (enable with LIVE_NTFY_TEST=true).
     * Verifies offline catch-up (?since=15m), live streaming, iOS Shortcut signing formats,
     * HandleRemoteMessageUseCase execution, and AccessPolicyEngine lock/unlock transitions.
     */
    @Test
    fun liveIphoneShortcutRoundtripOverNtfySh() = runTest {
        val enabled = System.getProperty("liveNtfyTest") == "true" || System.getenv("LIVE_NTFY_TEST") == "true"
        assumeTrue("Run with LIVE_NTFY_TEST=true for live ntfy.sh E2E verification", enabled)

        val random = SecureRandom()
        val topicBytes = ByteArray(13).also(random::nextBytes)
        val secretBytes = ByteArray(15).also(random::nextBytes)
        val topic = "if-e2e-" + Totp.base32(topicBytes).lowercase()
        val secret = Totp.base32(secretBytes)
        val config = RemoteConfig(topic = topic, secret = secret)
        val json = Json { ignoreUnknownKeys = true }

        val realNow = Instant.now().epochSecond
        val harness = Harness(nowSeconds = realNow, secret = secret)

        // Step A: Post TEST command BEFORE opening stream (verifies ?since=15m first-connect catch-up!)
        val offlineTestPayload = harness.iphoneSign("TEST", "30,0", OffsetDateTime.ofInstant(Instant.ofEpochSecond(realNow), ZoneOffset.ofHours(1)))
        postToNtfy(config.publishUrl, offlineTestPayload, "text/plain; charset=utf-8")
        Thread.sleep(1_500L)

        // Step B: Open real streaming connection exactly like RemoteControlClient.stream()
        val receivedEvents = mutableListOf<LiveNtfyEvent>()
        val streamOpened = CountDownLatch(1)
        val doneLatch = CountDownLatch(1)
        val expectedMessageCount = 5 // offline TEST + live SPERRE + SPERRE-ENDE + FREI + bad-sig

        val listener = Thread {
            val conn = URL("${config.publishUrl}/json?since=15m").openConnection() as HttpURLConnection
            conn.connectTimeout = 15_000
            conn.readTimeout = 30_000
            conn.setRequestProperty("User-Agent", "InternetFreiheit")
            try {
                BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { reader ->
                    while (true) {
                        val line = reader.readLine() ?: break
                        val evt = json.decodeFromString<LiveNtfyEvent>(line)
                        synchronized(receivedEvents) {
                            receivedEvents += evt
                            if (evt.event == "open") streamOpened.countDown()
                            if (receivedEvents.count { it.event == "message" } >= expectedMessageCount) {
                                doneLatch.countDown()
                                return@use
                            }
                        }
                    }
                }
            } finally {
                conn.disconnect()
            }
        }
        listener.isDaemon = true
        listener.start()
        assertTrue("ntfy.sh stream did not open in time", streamOpened.await(15, TimeUnit.SECONDS))

        // Step C: Send live iPhone Shortcut commands (application/octet-stream, trailing newline, bad sig)
        val t1 = Instant.now().epochSecond.coerceAtLeast(realNow + 2)
        postToNtfy(
            config.publishUrl,
            harness.iphoneSign("SPERRE", "45", OffsetDateTime.ofInstant(Instant.ofEpochSecond(t1), ZoneOffset.UTC)),
            "application/octet-stream",
        )
        Thread.sleep(1_100L)

        val t2 = Instant.now().epochSecond.coerceAtLeast(t1 + 1)
        postToNtfy(
            config.publishUrl,
            harness.iphoneSign("SPERRE-ENDE", "0", OffsetDateTime.ofInstant(Instant.ofEpochSecond(t2), ZoneOffset.UTC)) + "\n",
            "text/plain",
        )
        Thread.sleep(1_100L)

        val t3 = Instant.now().epochSecond.coerceAtLeast(t2 + 1)
        postToNtfy(
            config.publishUrl,
            harness.iphoneSign("FREI", "20", OffsetDateTime.ofInstant(Instant.ofEpochSecond(t3), ZoneOffset.ofHours(1))),
            "text/plain",
        )
        Thread.sleep(1_100L)

        val t4 = Instant.now().epochSecond.coerceAtLeast(t3 + 1)
        postToNtfy(
            config.publishUrl,
            "v1;SPERRE;60;${OffsetDateTime.ofInstant(Instant.ofEpochSecond(t4), ZoneOffset.UTC).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)};${"f".repeat(64)}",
            "text/plain",
        )

        assertTrue("Did not receive all 5 ntfy messages in time", doneLatch.await(20, TimeUnit.SECONDS))

        val messages = synchronized(receivedEvents) { receivedEvents.filter { it.event == "message" } }
        assertEquals(expectedMessageCount, messages.size)

        // Step D: Feed every live ntfy.sh message through HandleRemoteMessageUseCase + AccessPolicyEngine
        var latestServerTime: Long? = null
        val executed = mutableListOf<RemoteCommand?>()
        for (evt in messages) {
            latestServerTime = listOfNotNull(latestServerTime, evt.time?.takeIf { it > 0L }).maxOrNull()
            harness.nowSeconds = latestServerTime ?: Instant.now().epochSecond
            executed += harness.handle(evt.message.orEmpty(), serverTimeEpochSeconds = latestServerTime)
        }

        assertEquals(
            listOf(
                RemoteCommand.Test,
                RemoteCommand.Lock(45),
                RemoteCommand.Unlock,
                RemoteCommand.Allow(20),
                null, // bad signature rejected
            ),
            executed,
        )
        // Final state after TEST -> SPERRE -> SPERRE-ENDE -> FREI;20 -> bad-sig: device allowance active!
        assertTrue(harness.session.deviceAllowanceRemainingMillis() > 0L)
        assertEquals(AccessDecision.Allowed, harness.evaluate(gameRule, usedTodayMillis = 120 * 60_000L))
        assertEquals(4, harness.refreshCount)
        assertNotNull(harness.tamperLog.entries.firstOrNull { it.type == TamperEventType.REMOTE_COMMAND_REJECTED })
    }

    private fun postToNtfy(url: String, payload: String, contentType: String) {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.doOutput = true
        conn.connectTimeout = 10_000
        conn.readTimeout = 10_000
        conn.setRequestProperty("Content-Type", contentType)
        try {
            conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
            assertEquals("ntfy POST failed", HttpURLConnection.HTTP_OK, conn.responseCode)
        } finally {
            conn.disconnect()
        }
    }

    @Serializable
    private data class LiveNtfyEvent(
        val id: String? = null,
        val time: Long? = null,
        val event: String? = null,
        val message: String? = null,
    )

    private class Harness(
        var nowSeconds: Long,
        private val secret: String = "ABCDEFGH234567ABCDEFGH23",
    ) {
        var elapsedMillis: Long = 100_000L
        var refreshCount: Int = 0

        val clock = object : ClockSource {
            override fun currentTimeMillis(): Long = nowSeconds * 1_000L
            override fun elapsedRealtime(): Long = elapsedMillis
            override fun bootCount(): Int = 3
        }

        val session = ParentSessionRepositoryImpl(clock)
        val clockIntegrity = FakeClockIntegrity()
        val quickModes = FakeQuickModeRepository()
        val tamperLog = FakeTamperLogRepository()
        val enforcement = object : EnforcementController {
            override fun refresh() {
                refreshCount++
            }
        }
        val remoteRepo = FakeRemoteControlRepository(secret)
        val rejections = RejectionThrottle(windowMillis = 10 * 60_000L)

        val handle = HandleRemoteMessageUseCase(
            repository = remoteRepo,
            session = session,
            activateQuickMode = ActivateQuickModeUseCase(quickModes, session, clock),
            deactivateQuickMode = DeactivateQuickModeUseCase(quickModes, clock),
            tamperLog = tamperLog,
            enforcement = enforcement,
            clock = clock,
            clockIntegrity = clockIntegrity,
            rejections = rejections,
        )

        fun advanceSeconds(seconds: Long) {
            nowSeconds += seconds
            elapsedMillis += seconds * 1_000L
        }

        /** Mirrors the exact iPhone Shortcut steps in strings.xml (including uppercase hex option). */
        fun iphoneSign(word: String, minutesText: String, time: OffsetDateTime, uppercaseSig: Boolean = false): String {
            val formattedTime = time.format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)
            val message = "${RemoteControlPolicy.VERSION};$word;$minutesText;$formattedTime"
            val sig = RemoteCommandCodec.sign(secret, message).let { if (uppercaseSig) it.uppercase() else it }
            return "$message;$sig"
        }

        fun evaluate(rule: AppRule, usedTodayMillis: Long = 0L): AccessDecision = AccessPolicyEngine.evaluate(
            AccessContext(
                rule = rule,
                isEssential = false,
                allowanceRemainingMillis = session.appAllowanceRemainingMillis(rule.packageName),
                deviceAllowanceRemainingMillis = session.deviceAllowanceRemainingMillis(),
                clockChanged = clockIntegrity.clockChanged.value,
                quickModes = quickModes.currentStates(),
                usedTodayMillis = usedTodayMillis,
                time = clock.evaluationTime(),
            ),
        )
    }

    private class FakeClockIntegrity : ClockIntegrityRepository {
        private val _clockChanged = MutableStateFlow(false)
        override val clockChanged: StateFlow<Boolean> = _clockChanged.asStateFlow()
        override fun markChanged() { _clockChanged.value = true }
        override fun clear() { _clockChanged.value = false }
    }

    private class FakeQuickModeRepository : QuickModeRepository {
        private val states = MutableStateFlow(QuickMode.entries.associateWith { QuickModeState.default(it) })
        override fun observeStates(): Flow<List<QuickModeState>> = states.map { it.values.toList() }
        override suspend fun getState(mode: QuickMode): QuickModeState = states.value.getValue(mode)
        override suspend fun saveState(state: QuickModeState) {
            states.value = states.value + (state.mode to state)
        }
        override suspend fun updateState(mode: QuickMode, transform: (QuickModeState) -> QuickModeState): QuickModeState {
            val next = transform(getState(mode))
            saveState(next)
            return next
        }
        fun currentStates(): List<QuickModeState> = states.value.values.toList()
    }

    private class FakeTamperLogRepository : TamperLogRepository {
        val entries = mutableListOf<TamperLogEntry>()
        private val flow = MutableStateFlow<List<TamperLogEntry>>(emptyList())
        override fun observeRecent(limit: Int): Flow<List<TamperLogEntry>> = flow
        override suspend fun log(type: TamperEventType, details: String?) {
            entries += TamperLogEntry(
                id = entries.size.toLong() + 1,
                type = type,
                details = details,
                wallClockMillis = 0L,
                elapsedRealtimeMillis = 0L,
                bootCount = 3,
            )
            flow.value = entries.toList()
        }
        override suspend fun entriesSince(fromMillis: Long): List<TamperLogEntry> = entries.toList()
        override suspend fun clear() {
            entries.clear()
            flow.value = emptyList()
        }
    }

    private class FakeRemoteControlRepository(private val secret: String) : RemoteControlRepository {
        private var lastTimestamp = 0L
        private var lastId: String? = null
        override fun observeConfig(): Flow<RemoteConfig?> = MutableStateFlow(RemoteConfig("if-test", secret))
        override suspend fun enable(serverUrl: String): RemoteConfig = RemoteConfig("if-test", secret, serverUrl)
        override suspend fun updateServerUrl(serverUrl: String): RemoteConfig? = RemoteConfig("if-test", secret, serverUrl)
        override suspend fun disable() = Unit
        override suspend fun verify(payload: String, nowEpochSeconds: Long): RemoteParseResult {
            val result = RemoteCommandCodec.parse(payload, secret, nowEpochSeconds, lastTimestamp)
            if (result is RemoteParseResult.Valid) lastTimestamp = result.timestampSeconds
            return result
        }
        override suspend fun lastMessageId(): String? = lastId
        override suspend fun setLastMessageId(id: String) { lastId = id }
    }
}
