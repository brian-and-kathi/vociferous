package com.brian.dialbuddy.domain

// Comfort-noise and empty MPEG frames stay under this peak. Real speech does not.
const val AUDIBLE_PEAK = 300
const val AUDIBLE_HOLD_MILLIS = 200

data class PcmLevel(
    val sampleRate: Int,
    val totalFrames: Int,
    val audibleFrames: Int,
    val exhausted: Boolean,
)

class PcmAccumulator(
    var sampleRate: Int,
    var channels: Int = 1,
    private val floor: Int = AUDIBLE_PEAK,
) {
    var totalFrames: Int = 0
        private set
    var audibleFrames: Int = 0
        private set

    fun adoptFormat(sampleRate: Int, channels: Int) {
        if (totalFrames != 0) return
        if (sampleRate > 0) this.sampleRate = sampleRate
        if (channels > 0) this.channels = channels
    }

    fun accept(interleaved: ShortArray) {
        val width = channels.coerceAtLeast(1)
        var index = 0
        while (index + width <= interleaved.size) {
            var framePeak = 0
            for (channel in 0 until width) {
                val magnitude = kotlin.math.abs(interleaved[index + channel].toInt())
                if (magnitude > framePeak) framePeak = magnitude
            }
            if (framePeak >= floor) audibleFrames += 1
            totalFrames += 1
            index += width
        }
    }

    fun level(exhausted: Boolean) = PcmLevel(sampleRate, totalFrames, audibleFrames, exhausted)
}

// Null means the file was not decoded, so the carrier length still stands.
// False means the payload is empty or only comfort noise.
fun PcmLevel.hasAudibleAudio(): Boolean? {
    if (sampleRate <= 0) {
        return if (exhausted && totalFrames == 0) false else null
    }
    val heard = audibleFrames.toLong() * 1000L / sampleRate >= AUDIBLE_HOLD_MILLIS
    if (heard) return true
    if (!exhausted) return null
    return false
}

enum class VoicemailPlay {
    Play,
    Download,
    Unavailable,
}

// A missing file still has to be fetched. A file that is present plays, quiet or not.
fun voicemailPlay(hasContent: Boolean?): VoicemailPlay = when (hasContent) {
    null -> VoicemailPlay.Unavailable
    false -> VoicemailPlay.Download
    true -> VoicemailPlay.Play
}

// A positive carrier length is how long the message is, including a quiet recording.
// Otherwise a fully decoded file supplies the length. Unknown stays unknown, not zero.
fun shownDurationSeconds(carrierSeconds: Int?, level: PcmLevel?, hasContent: Boolean = true): Int? {
    if (!hasContent) return knownLength(carrierSeconds)
    knownLength(carrierSeconds)?.let { return it }
    val measured = level ?: return null
    if (!measured.exhausted || measured.sampleRate <= 0 || measured.totalFrames <= 0) return null
    val millis = measured.totalFrames.toLong() * 1000L / measured.sampleRate
    return ((millis + 500L) / 1000L).toInt().takeIf { it > 0 }
}

private fun knownLength(seconds: Int?): Int? = seconds?.takeIf { it > 0 }
