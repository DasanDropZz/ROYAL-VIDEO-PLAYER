package com.royal.videoplayer

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteOrder

/**
 * Decodes a supported source audio track to PCM and writes a stereo-widened WAV.
 * This is a virtual spatial/stereo effect, not Dolby Atmos object encoding.
 */
object PcmSpatialExporter {
    fun export(context: Context, input: Uri, output: Uri, width: Float) {
        val extractor = MediaExtractor()
        val raw = File(context.cacheDir, "royal_audio_${System.nanoTime()}.pcm")
        val wav = File(context.cacheDir, "royal_audio_${System.nanoTime()}.wav")
        var decoder: MediaCodec? = null
        try {
            extractor.setDataSource(context, input, null)
            var track = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val candidate = extractor.getTrackFormat(i)
                val mime = candidate.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    track = i
                    format = candidate
                    break
                }
            }
            require(track >= 0 && format != null) { "No supported audio track found" }
            extractor.selectTrack(track)
            val mime = format.getString(MediaFormat.KEY_MIME)!!
            decoder = MediaCodec.createDecoderByType(mime)
            decoder.configure(format, null, null, 0)
            decoder.start()

            var sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            var inputDone = false
            var outputDone = false
            FileOutputStream(raw).use { rawOut ->
                val info = MediaCodec.BufferInfo()
                while (!outputDone) {
                    if (!inputDone) {
                        val inputIndex = decoder.dequeueInputBuffer(10_000)
                        if (inputIndex >= 0) {
                            val buffer = decoder.getInputBuffer(inputIndex)!!
                            val size = extractor.readSampleData(buffer, 0)
                            if (size < 0) {
                                decoder.queueInputBuffer(inputIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                decoder.queueInputBuffer(inputIndex, 0, size, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }
                    when (val outputIndex = decoder.dequeueOutputBuffer(info, 10_000)) {
                        MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            val outFormat = decoder.outputFormat
                            sampleRate = outFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                            channels = outFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        }
                        MediaCodec.INFO_TRY_AGAIN_LATER -> Unit
                        else -> if (outputIndex >= 0) {
                            val buffer = decoder.getOutputBuffer(outputIndex)
                            if (buffer != null && info.size > 0) {
                                buffer.position(info.offset)
                                buffer.limit(info.offset + info.size)
                                val pcm = buffer.slice().order(ByteOrder.LITTLE_ENDIAN)
                                val frameCount = info.size / (channels.coerceAtLeast(1) * 2)
                                val out = java.nio.ByteBuffer.allocate(frameCount * 4).order(ByteOrder.LITTLE_ENDIAN)
                                while (pcm.remaining() >= channels * 2) {
                                    val left = pcm.short / 32768f
                                    val right = if (channels > 1) pcm.short / 32768f else left
                                    repeat((channels - 2).coerceAtLeast(0)) {
                                        if (pcm.remaining() >= 2) pcm.short
                                    }
                                    val mid = (left + right) * 0.5f
                                    val side = (left - right) * 0.5f * (1f + width.coerceIn(0f, 1f))
                                    out.putShort(((mid + side).coerceIn(-1f, 1f) * 32767f).toInt().toShort())
                                    out.putShort(((mid - side).coerceIn(-1f, 1f) * 32767f).toInt().toShort())
                                }
                                rawOut.write(out.array(), 0, out.position())
                            }
                            if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outputDone = true
                            decoder.releaseOutputBuffer(outputIndex, false)
                        }
                    }
                }
            }
            writeWav(raw, wav, sampleRate, 2)
            context.contentResolver.openOutputStream(output, "w")?.use { destination ->
                FileInputStream(wav).use { source -> source.copyTo(destination) }
            } ?: error("Cannot open destination file")
        } finally {
            try { decoder?.stop() } catch (_: Exception) {}
            try { decoder?.release() } catch (_: Exception) {}
            extractor.release()
            raw.delete()
            wav.delete()
        }
    }

    private fun writeWav(pcm: File, wav: File, sampleRate: Int, channels: Int) {
        val dataSize = pcm.length().toInt()
        RandomAccessFile(wav, "rw").use { out ->
            out.writeBytes("RIFF")
            out.writeIntLE(36 + dataSize)
            out.writeBytes("WAVE")
            out.writeBytes("fmt ")
            out.writeIntLE(16)
            out.writeShortLE(1)
            out.writeShortLE(channels)
            out.writeIntLE(sampleRate)
            out.writeIntLE(sampleRate * channels * 2)
            out.writeShortLE(channels * 2)
            out.writeShortLE(16)
            out.writeBytes("data")
            out.writeIntLE(dataSize)
            FileInputStream(pcm).use { source ->
                val buffer = ByteArray(8192)
                while (true) {
                    val count = source.read(buffer)
                    if (count < 0) break
                    out.write(buffer, 0, count)
                }
            }
        }
    }

    private fun RandomAccessFile.writeIntLE(value: Int) {
        write(value and 0xff); write((value ushr 8) and 0xff)
        write((value ushr 16) and 0xff); write((value ushr 24) and 0xff)
    }
    private fun RandomAccessFile.writeShortLE(value: Int) {
        write(value and 0xff); write((value ushr 8) and 0xff)
    }
}
