package com.soundboard.protocol

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.JsonSyntaxException
import com.soundboard.Msg

data class SoundInfo(
    val id: String,
    val name: String,
    val durationMs: Long,
    val loop: Boolean,
    val loopStartMs: Long,
    val loopEndMs: Long,
    val defaultVolume: Int,
)

/** Region of interest in normalised image coordinates, top-left origin (SPEC §19.7.4). */
data class Roi(val x: Double, val y: Double, val w: Double, val h: Double) {
    fun isValid(): Boolean = x >= 0.0 && y >= 0.0 && w > 0.0 && h > 0.0 && x + w <= 1.0 && y + h <= 1.0
}

data class ProbeApplied(val exposureUs: Long, val iso: Int, val awbLocked: Boolean, val fps: Int)

data class ProbeRanges(val exposureUsMin: Long, val exposureUsMax: Long, val isoMin: Int, val isoMax: Int, val maxFps: Int)

/** One sampled frame: time in the phone's elapsedRealtimeNanos timebase, 0-255 gamma-encoded RGB, and what the camera really used. */
data class ProbeFrame(val tNs: Long, val r: Double, val g: Double, val b: Double, val exposureUs: Long, val iso: Int)

sealed class SoundboardMessage {
    abstract val type: String

    data class Play(val soundId: String, val volume: Int, val handle: String) : SoundboardMessage() {
        override val type = Msg.PLAY
    }
    data class Stop(val handle: String) : SoundboardMessage() {
        override val type = Msg.STOP
    }
    object StopAll : SoundboardMessage() {
        override val type = Msg.STOP_ALL
    }
    data class Hello(val version: String) : SoundboardMessage() {
        override val type = Msg.HELLO
    }
    data class HelloAck(val deviceName: String, val version: String, val sounds: List<SoundInfo>, val muted: Boolean = false) : SoundboardMessage() {
        override val type = Msg.HELLO_ACK
    }
    data class LibraryUpdate(val sounds: List<SoundInfo>) : SoundboardMessage() {
        override val type = Msg.LIBRARY_UPDATE
    }
    data class Started(val handle: String, val soundId: String, val soundName: String, val durationMs: Long) : SoundboardMessage() {
        override val type = Msg.STARTED
    }
    data class Done(val handle: String, val soundName: String, val reason: String) : SoundboardMessage() {
        override val type = Msg.DONE
    }
    object Mute : SoundboardMessage() {
        override val type = Msg.MUTE
    }
    object Unmute : SoundboardMessage() {
        override val type = Msg.UNMUTE
    }
    data class MuteState(val muted: Boolean) : SoundboardMessage() {
        override val type = Msg.MUTE_STATE
    }
    object Ping : SoundboardMessage() {
        override val type = Msg.PING
    }
    object Pong : SoundboardMessage() {
        override val type = Msg.PONG
    }
    data class Error(val handle: String?, val code: String, val message: String) : SoundboardMessage() {
        override val type = Msg.ERROR
    }
    data class TimeSync(val id: Int) : SoundboardMessage() {
        override val type = Msg.TIME_SYNC
    }
    data class TimeSyncAck(val id: Int, val phoneNs: Long) : SoundboardMessage() {
        override val type = Msg.TIME_SYNC_ACK
    }
    data class ProbeStart(val sessionId: String, val roi: Roi, val exposureUs: Long, val iso: Int, val fps: Int) : SoundboardMessage() {
        override val type = Msg.PROBE_START
    }
    data class ProbeStop(val sessionId: String) : SoundboardMessage() {
        override val type = Msg.PROBE_STOP
    }
    data class ProbeReady(
        val sessionId: String,
        val lockMode: String,
        val timestampSource: String,
        val applied: ProbeApplied,
        val ranges: ProbeRanges,
    ) : SoundboardMessage() {
        override val type = Msg.PROBE_READY
    }
    data class ProbeSamples(val sessionId: String, val seq: Int, val locked: Boolean, val frames: List<ProbeFrame>) : SoundboardMessage() {
        override val type = Msg.PROBE_SAMPLES
    }
    data class ProbeEnd(
        val sessionId: String,
        val reason: String,
        val frames: Int,
        val achievedFps: Double,
        val droppedFrames: Int,
    ) : SoundboardMessage() {
        override val type = Msg.PROBE_END
    }
}

data class ValidationResult(val valid: Boolean, val errors: List<String>)

private val REQUIRED_FIELDS = mapOf(
    Msg.PLAY to listOf("soundId", "volume", "handle"),
    Msg.STOP to listOf("handle"),
    Msg.STOP_ALL to emptyList(),
    Msg.HELLO to listOf("version"),
    Msg.HELLO_ACK to listOf("deviceName", "version", "sounds"),
    Msg.LIBRARY_UPDATE to listOf("sounds"),
    Msg.STARTED to listOf("handle", "soundId", "soundName", "durationMs"),
    Msg.DONE to listOf("handle", "soundName", "reason"),
    Msg.MUTE to emptyList(),
    Msg.UNMUTE to emptyList(),
    Msg.MUTE_STATE to listOf("muted"),
    Msg.PING to emptyList(),
    Msg.PONG to emptyList(),
    Msg.ERROR to listOf("code", "message"),
    Msg.TIME_SYNC to listOf("id"),
    Msg.TIME_SYNC_ACK to listOf("id", "phoneNs"),
    Msg.PROBE_START to listOf("sessionId", "roi", "exposureUs", "iso", "fps"),
    Msg.PROBE_STOP to listOf("sessionId"),
    Msg.PROBE_READY to listOf("sessionId", "lockMode", "timestampSource", "applied", "ranges"),
    Msg.PROBE_SAMPLES to listOf("sessionId", "seq", "locked", "frames"),
    Msg.PROBE_END to listOf("sessionId", "reason", "frames", "achievedFps", "droppedFrames"),
)

object MessageProtocol {

    fun serialize(msg: SoundboardMessage): String = JsonObject().apply {
        addProperty("type", msg.type)
        when (msg) {
            is SoundboardMessage.Play -> {
                addProperty("soundId", msg.soundId)
                addProperty("volume", msg.volume)
                addProperty("handle", msg.handle)
            }
            is SoundboardMessage.Stop -> addProperty("handle", msg.handle)
            is SoundboardMessage.StopAll -> Unit
            is SoundboardMessage.Hello -> addProperty("version", msg.version)
            is SoundboardMessage.HelloAck -> {
                addProperty("deviceName", msg.deviceName)
                addProperty("version", msg.version)
                add("sounds", soundListToJson(msg.sounds))
                addProperty("muted", msg.muted)
            }
            is SoundboardMessage.LibraryUpdate -> add("sounds", soundListToJson(msg.sounds))
            is SoundboardMessage.Started -> {
                addProperty("handle", msg.handle)
                addProperty("soundId", msg.soundId)
                addProperty("soundName", msg.soundName)
                addProperty("durationMs", msg.durationMs)
            }
            is SoundboardMessage.Done -> {
                addProperty("handle", msg.handle)
                addProperty("soundName", msg.soundName)
                addProperty("reason", msg.reason)
            }
            is SoundboardMessage.Mute -> Unit
            is SoundboardMessage.Unmute -> Unit
            is SoundboardMessage.MuteState -> addProperty("muted", msg.muted)
            is SoundboardMessage.Ping -> Unit
            is SoundboardMessage.Pong -> Unit
            is SoundboardMessage.Error -> {
                if (msg.handle != null) addProperty("handle", msg.handle) else add("handle", com.google.gson.JsonNull.INSTANCE)
                addProperty("code", msg.code)
                addProperty("message", msg.message)
            }
            is SoundboardMessage.TimeSync -> addProperty("id", msg.id)
            is SoundboardMessage.TimeSyncAck -> {
                addProperty("id", msg.id)
                addProperty("phoneNs", msg.phoneNs)
            }
            is SoundboardMessage.ProbeStart -> {
                addProperty("sessionId", msg.sessionId)
                add("roi", JsonObject().apply {
                    addProperty("x", msg.roi.x)
                    addProperty("y", msg.roi.y)
                    addProperty("w", msg.roi.w)
                    addProperty("h", msg.roi.h)
                })
                addProperty("exposureUs", msg.exposureUs)
                addProperty("iso", msg.iso)
                addProperty("fps", msg.fps)
            }
            is SoundboardMessage.ProbeStop -> addProperty("sessionId", msg.sessionId)
            is SoundboardMessage.ProbeReady -> {
                addProperty("sessionId", msg.sessionId)
                addProperty("lockMode", msg.lockMode)
                addProperty("timestampSource", msg.timestampSource)
                add("applied", JsonObject().apply {
                    addProperty("exposureUs", msg.applied.exposureUs)
                    addProperty("iso", msg.applied.iso)
                    addProperty("awbLocked", msg.applied.awbLocked)
                    addProperty("fps", msg.applied.fps)
                })
                add("ranges", JsonObject().apply {
                    add("exposureUs", JsonArray().apply { add(msg.ranges.exposureUsMin); add(msg.ranges.exposureUsMax) })
                    add("iso", JsonArray().apply { add(msg.ranges.isoMin); add(msg.ranges.isoMax) })
                    addProperty("maxFps", msg.ranges.maxFps)
                })
            }
            is SoundboardMessage.ProbeSamples -> {
                addProperty("sessionId", msg.sessionId)
                addProperty("seq", msg.seq)
                addProperty("locked", msg.locked)
                add("frames", JsonArray().also { arr ->
                    msg.frames.forEach { f ->
                        arr.add(JsonArray().apply {
                            add(f.tNs); add(f.r); add(f.g); add(f.b); add(f.exposureUs); add(f.iso)
                        })
                    }
                })
            }
            is SoundboardMessage.ProbeEnd -> {
                addProperty("sessionId", msg.sessionId)
                addProperty("reason", msg.reason)
                addProperty("frames", msg.frames)
                addProperty("achievedFps", msg.achievedFps)
                addProperty("droppedFrames", msg.droppedFrames)
            }
        }
    }.toString()

    fun deserialize(json: String): SoundboardMessage {
        val obj = try {
            JsonParser.parseString(json).asJsonObject
        } catch (e: Exception) {
            throw IllegalArgumentException("Invalid JSON: ${e.message}", e)
        }

        val typeEl = obj.get("type")
        if (typeEl == null || typeEl.isJsonNull || !typeEl.isJsonPrimitive) {
            throw IllegalArgumentException("Message missing required field: type")
        }
        val type = typeEl.asString

        return when (type) {
            Msg.PLAY -> SoundboardMessage.Play(
                soundId = obj.get("soundId").asString,
                volume = obj.get("volume").asInt,
                handle = obj.get("handle").asString,
            )
            Msg.STOP -> SoundboardMessage.Stop(handle = obj.get("handle").asString)
            Msg.STOP_ALL -> SoundboardMessage.StopAll
            Msg.HELLO -> SoundboardMessage.Hello(version = obj.get("version").asString)
            Msg.HELLO_ACK -> SoundboardMessage.HelloAck(
                deviceName = obj.get("deviceName").asString,
                version = obj.get("version").asString,
                sounds = jsonToSoundList(obj.get("sounds").asJsonArray),
                muted = obj.get("muted")?.takeIf { !it.isJsonNull }?.asBoolean ?: false,
            )
            Msg.LIBRARY_UPDATE -> SoundboardMessage.LibraryUpdate(
                sounds = jsonToSoundList(obj.get("sounds").asJsonArray),
            )
            Msg.STARTED -> SoundboardMessage.Started(
                handle = obj.get("handle").asString,
                soundId = obj.get("soundId").asString,
                soundName = obj.get("soundName").asString,
                durationMs = obj.get("durationMs").asLong,
            )
            Msg.DONE -> SoundboardMessage.Done(
                handle = obj.get("handle").asString,
                soundName = obj.get("soundName").asString,
                reason = obj.get("reason").asString,
            )
            Msg.MUTE -> SoundboardMessage.Mute
            Msg.UNMUTE -> SoundboardMessage.Unmute
            Msg.MUTE_STATE -> SoundboardMessage.MuteState(
                muted = obj.get("muted").asBoolean,
            )
            Msg.PING -> SoundboardMessage.Ping
            Msg.PONG -> SoundboardMessage.Pong
            Msg.ERROR -> SoundboardMessage.Error(
                handle = obj.get("handle")?.takeIf { !it.isJsonNull }?.asString,
                code = obj.get("code").asString,
                message = obj.get("message").asString,
            )
            Msg.TIME_SYNC -> SoundboardMessage.TimeSync(id = obj.get("id").asInt)
            Msg.TIME_SYNC_ACK -> SoundboardMessage.TimeSyncAck(id = obj.get("id").asInt, phoneNs = obj.get("phoneNs").asLong)
            Msg.PROBE_START -> {
                val roi = obj.get("roi").asJsonObject
                SoundboardMessage.ProbeStart(
                    sessionId = obj.get("sessionId").asString,
                    roi = Roi(roi.get("x").asDouble, roi.get("y").asDouble, roi.get("w").asDouble, roi.get("h").asDouble),
                    exposureUs = obj.get("exposureUs").asLong,
                    iso = obj.get("iso").asInt,
                    fps = obj.get("fps").asInt,
                )
            }
            Msg.PROBE_STOP -> SoundboardMessage.ProbeStop(sessionId = obj.get("sessionId").asString)
            Msg.PROBE_READY -> {
                val applied = obj.get("applied").asJsonObject
                val ranges = obj.get("ranges").asJsonObject
                val exp = ranges.get("exposureUs").asJsonArray
                val iso = ranges.get("iso").asJsonArray
                SoundboardMessage.ProbeReady(
                    sessionId = obj.get("sessionId").asString,
                    lockMode = obj.get("lockMode").asString,
                    timestampSource = obj.get("timestampSource").asString,
                    applied = ProbeApplied(
                        exposureUs = applied.get("exposureUs").asLong,
                        iso = applied.get("iso").asInt,
                        awbLocked = applied.get("awbLocked").asBoolean,
                        fps = applied.get("fps").asInt,
                    ),
                    ranges = ProbeRanges(exp[0].asLong, exp[1].asLong, iso[0].asInt, iso[1].asInt, ranges.get("maxFps").asInt),
                )
            }
            Msg.PROBE_SAMPLES -> SoundboardMessage.ProbeSamples(
                sessionId = obj.get("sessionId").asString,
                seq = obj.get("seq").asInt,
                locked = obj.get("locked").asBoolean,
                frames = obj.get("frames").asJsonArray.map { el ->
                    val a = el.asJsonArray
                    ProbeFrame(a[0].asLong, a[1].asDouble, a[2].asDouble, a[3].asDouble, a[4].asLong, a[5].asInt)
                },
            )
            Msg.PROBE_END -> SoundboardMessage.ProbeEnd(
                sessionId = obj.get("sessionId").asString,
                reason = obj.get("reason").asString,
                frames = obj.get("frames").asInt,
                achievedFps = obj.get("achievedFps").asDouble,
                droppedFrames = obj.get("droppedFrames").asInt,
            )
            else -> throw IllegalArgumentException("Unknown message type: $type")
        }
    }

    fun validate(json: String): ValidationResult {
        val errors = mutableListOf<String>()
        val obj = try {
            JsonParser.parseString(json).asJsonObject
        } catch (e: Exception) {
            return ValidationResult(valid = false, errors = listOf("Invalid JSON: ${e.message}"))
        }

        val typeEl = obj.get("type")
        if (typeEl == null || typeEl.isJsonNull || !typeEl.isJsonPrimitive) {
            return ValidationResult(valid = false, errors = listOf("Missing required field: type"))
        }
        val type = typeEl.asString

        val required = REQUIRED_FIELDS[type]
            ?: run {
                errors.add("Unknown message type: $type")
                return ValidationResult(valid = false, errors = errors)
            }

        for (field in required) {
            val el = obj.get(field)
            if (el == null || el.isJsonNull) {
                errors.add("Missing required field: $field")
            }
        }
        return ValidationResult(valid = errors.isEmpty(), errors = errors)
    }

    private fun soundListToJson(sounds: List<SoundInfo>): JsonArray = JsonArray().also { arr ->
        sounds.forEach { s ->
            arr.add(JsonObject().apply {
                addProperty("id", s.id)
                addProperty("name", s.name)
                addProperty("durationMs", s.durationMs)
                addProperty("loop", s.loop)
                addProperty("loopStartMs", s.loopStartMs)
                addProperty("loopEndMs", s.loopEndMs)
                addProperty("defaultVolume", s.defaultVolume)
            })
        }
    }

    private fun jsonToSoundList(arr: JsonArray): List<SoundInfo> = arr.map { el ->
        val s = el.asJsonObject
        SoundInfo(
            id = s.get("id").asString,
            name = s.get("name").asString,
            durationMs = s.get("durationMs").asLong,
            loop = s.get("loop").asBoolean,
            loopStartMs = s.get("loopStartMs").asLong,
            loopEndMs = s.get("loopEndMs").asLong,
            defaultVolume = s.get("defaultVolume").asInt,
        )
    }
}
