package com.soundboard.protocol

import com.google.gson.JsonParser
import org.junit.Assert.*
import org.junit.Test

class ProbeProtocolTest {

    private fun roundTrip(msg: SoundboardMessage) = MessageProtocol.deserialize(MessageProtocol.serialize(msg))

    @Test
    fun `time_sync and its ack round trip with a large nanosecond value`() {
        assertEquals(SoundboardMessage.TimeSync(7), roundTrip(SoundboardMessage.TimeSync(7)))
        val ack = SoundboardMessage.TimeSyncAck(7, 123_456_789_012_345L)
        assertEquals(ack, roundTrip(ack))
    }

    @Test
    fun `probe_start round trips and serialises roi as a nested object`() {
        val msg = SoundboardMessage.ProbeStart("s1", Roi(0.4, 0.4, 0.2, 0.2), 8000L, 400, 60)
        assertEquals(msg, roundTrip(msg))
        val roi = JsonParser.parseString(MessageProtocol.serialize(msg)).asJsonObject.get("roi").asJsonObject
        assertEquals(0.4, roi.get("x").asDouble, 1e-9)
        assertEquals(0.2, roi.get("h").asDouble, 1e-9)
    }

    @Test
    fun `probe_ready round trips with ranges as two element arrays`() {
        val msg = SoundboardMessage.ProbeReady(
            "s1", "manual", "realtime",
            ProbeApplied(8000L, 400, true, 60),
            ProbeRanges(100L, 125_000L, 50, 1600, 60),
        )
        assertEquals(msg, roundTrip(msg))
        val ranges = JsonParser.parseString(MessageProtocol.serialize(msg)).asJsonObject.get("ranges").asJsonObject
        assertEquals(listOf(100L, 125_000L), ranges.get("exposureUs").asJsonArray.map { it.asLong })
        assertEquals(listOf(50, 1600), ranges.get("iso").asJsonArray.map { it.asInt })
    }

    @Test
    fun `probe_samples frames are compact six element arrays in the specified order`() {
        val msg = SoundboardMessage.ProbeSamples(
            "s1", 12, true,
            listOf(ProbeFrame(123_456_789_012_345L, 201.4, 198.0, 190.2, 8000L, 400)),
        )
        val frame = JsonParser.parseString(MessageProtocol.serialize(msg)).asJsonObject
            .get("frames").asJsonArray[0].asJsonArray
        assertEquals(6, frame.size())
        assertEquals(123_456_789_012_345L, frame[0].asLong)
        assertEquals(201.4, frame[1].asDouble, 1e-9)
        assertEquals(8000L, frame[4].asLong)
        assertEquals(400, frame[5].asInt)
        assertEquals(msg, roundTrip(msg))
    }

    @Test
    fun `probe_end round trips`() {
        val msg = SoundboardMessage.ProbeEnd("s1", "stopped", 1802, 59.8, 3)
        assertEquals(msg, roundTrip(msg))
    }

    @Test
    fun `probe_stop round trips`() {
        assertEquals(SoundboardMessage.ProbeStop("s1"), roundTrip(SoundboardMessage.ProbeStop("s1")))
    }

    @Test
    fun `validate reports every missing probe_start field`() {
        val result = MessageProtocol.validate("""{"type":"probe_start"}""")
        assertFalse(result.valid)
        assertEquals(5, result.errors.size)
    }

    @Test
    fun `validate accepts a complete time_sync`() {
        assertTrue(MessageProtocol.validate("""{"type":"time_sync","id":1}""").valid)
    }

    @Test
    fun `roi validity rejects empty and out of range rectangles`() {
        assertTrue(Roi(0.0, 0.0, 1.0, 1.0).isValid())
        assertFalse(Roi(0.5, 0.5, 0.6, 0.2).isValid())
        assertFalse(Roi(0.1, 0.1, 0.0, 0.2).isValid())
        assertFalse(Roi(-0.1, 0.1, 0.2, 0.2).isValid())
    }
}
