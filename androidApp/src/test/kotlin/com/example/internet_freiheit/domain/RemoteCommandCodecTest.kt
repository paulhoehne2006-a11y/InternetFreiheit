package com.example.internet_freiheit.domain

import com.example.internet_freiheit.domain.model.RemoteCommand
import com.example.internet_freiheit.domain.model.RemoteCommandCodec
import com.example.internet_freiheit.domain.model.RemoteParseResult
import com.example.internet_freiheit.domain.model.RemoteRejection
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.OffsetDateTime
import java.time.ZoneOffset

class RemoteCommandCodecTest {
    private val secret = "ABCDEFGHIJKLMNOPQRSTUVWX"
    private val time = OffsetDateTime.of(2026, 12, 3, 15, 4, 5, 0, ZoneOffset.ofHours(1))
    private val now = time.toEpochSecond()

    private fun parse(payload: String, nowSeconds: Long = now, last: Long = 0L) =
        RemoteCommandCodec.parse(payload, secret, nowSeconds, last)

    @Test
    fun acceptsSignedCommands() {
        assertEquals(RemoteParseResult.Valid(RemoteCommand.Allow(30), now), parse(RemoteCommandCodec.encode("FREI", 30, time, secret)))
        assertEquals(RemoteParseResult.Valid(RemoteCommand.Unlock, now), parse(RemoteCommandCodec.encode("SPERRE-ENDE", 0, time, secret)))
        assertEquals(RemoteParseResult.Valid(RemoteCommand.Learn(60), now), parse(RemoteCommandCodec.encode("lernen", 60, time, secret)))
    }

    @Test
    fun matchesTheHashAnIphoneShortcutBuilds() {
        // The shortcut hashes "<secret>;<message>" with SHA-256 and may output upper case hex.
        val message = "v1;FREI;30;2026-12-03T15:04:05+01:00"
        val signature = RemoteCommandCodec.sign(secret, message).uppercase()
        assertEquals(RemoteParseResult.Valid(RemoteCommand.Allow(30), now), parse("$message;$signature"))
        assertEquals(RemoteParseResult.Valid(RemoteCommand.Allow(30), now), parse("v1;FREI;30.0;2026-12-03T15:04:05+01:00;${RemoteCommandCodec.sign(secret, "v1;FREI;30.0;2026-12-03T15:04:05+01:00")}"))
    }

    @Test
    fun rejectsForgedExpiredAndReplayedCommands() {
        val valid = RemoteCommandCodec.encode("FREI", 30, time, secret)
        assertEquals(RemoteParseResult.Rejected(RemoteRejection.BAD_SIGNATURE), parse(valid.replace(";30;", ";240;")))
        assertEquals(RemoteParseResult.Rejected(RemoteRejection.BAD_SIGNATURE), RemoteCommandCodec.parse(valid, "other", now, 0L))
        assertEquals(RemoteParseResult.Rejected(RemoteRejection.EXPIRED), parse(valid, nowSeconds = now + 16 * 60))
        assertEquals(RemoteParseResult.Rejected(RemoteRejection.EXPIRED), parse(valid, nowSeconds = now - 3 * 60))
        assertEquals(RemoteParseResult.Rejected(RemoteRejection.REPLAYED), parse(valid, last = now))
        assertEquals(RemoteParseResult.Rejected(RemoteRejection.MALFORMED), parse("hello"))
        assertEquals(RemoteParseResult.Rejected(RemoteRejection.MALFORMED), parse(RemoteCommandCodec.encode("FREI", 999, time, secret)))
        assertEquals(RemoteParseResult.Rejected(RemoteRejection.MALFORMED), parse(RemoteCommandCodec.encode("BOOM", 5, time, secret)))
    }
}
