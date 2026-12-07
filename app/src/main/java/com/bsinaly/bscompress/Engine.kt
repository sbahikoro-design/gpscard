package com.bsinaly.bscompress

import android.content.Context
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.effect.FrameDropEffect
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import java.io.File

/** Réglages choisis par l'utilisateur. limitMo = 0 : pas de plafond. */
data class Settings(val mode: Int, val limitMo: Int, val hevc: Boolean)

data class Info(
    val name: String, val size: Long, val video: Boolean,
    val durationMs: Long = 0, val w: Int = 0, val h: Int = 0, val fps: Float = 30f,
    val audioBps: Int = 0, val hdr: Boolean = false,
)

data class Plan(val w: Int, val h: Int, val bitrate: Int, val fps: Float, val estimate: Long)

object Engine {
    const val QUALITE = 0
    const val EQUILIBRE = 1
    const val MINI = 2

    fun hasHevc(): Boolean = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.any { c: MediaCodecInfo ->
        c.isEncoder && c.supportedTypes.any { it.equals("video/hevc", true) } &&
            (if (Build.VERSION.SDK_INT >= 29) c.isHardwareAccelerated
            else !c.name.startsWith("OMX.google.") && !c.name.startsWith("c2.android.")) &&
            // Doit gérer le Full HD, sinon l'image serait réduite en silence
            try { c.getCapabilitiesForType("video/hevc").videoCapabilities.isSizeSupported(1920, 1080) } catch (_: Exception) { false }
    }

    fun probe(ctx: Context, uri: Uri): Info {
        var name = uri.lastPathSegment?.substringAfterLast('/') ?: "fichier"
        var size = -1L
        if (uri.scheme == "content") ctx.contentResolver.query(uri, null, null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                c.getColumnIndex(OpenableColumns.DISPLAY_NAME).let { if (it >= 0) c.getString(it)?.let { n -> name = n } }
                c.getColumnIndex(OpenableColumns.SIZE).let { if (it >= 0 && !c.isNull(it)) size = c.getLong(it) }
            }
        }
        if (size <= 0) ctx.contentResolver.openAssetFileDescriptor(uri, "r")?.use { size = it.length }
        val mime = ctx.contentResolver.getType(uri) ?: ""
        val ext = name.substringAfterLast('.', "").lowercase()
        val maybeVideo = mime.startsWith("video/") ||
            ext in setOf("mp4", "mov", "mkv", "3gp", "webm", "m4v", "ts", "avi", "mpg", "mpeg", "mts", "m2ts")
        if (!maybeVideo) return Info(name, size, false)

        var dur = 0L; var w = 0; var h = 0; var frames = 0L
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(ctx, uri)
            fun meta(k: Int) = r.extractMetadata(k)?.toLongOrNull() ?: 0L
            dur = meta(MediaMetadataRetriever.METADATA_KEY_DURATION)
            w = meta(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH).toInt()
            h = meta(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT).toInt()
            if (meta(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION) % 180L != 0L) { val t = w; w = h; h = t }
            if (Build.VERSION.SDK_INT >= 28) frames = meta(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT)
        } catch (_: Exception) {
        } finally { try { r.release() } catch (_: Exception) {} }
        // Vidéo illisible par ce téléphone : traitée comme un fichier ordinaire (découpage)
        if (dur <= 0 || w <= 0 || h <= 0) return Info(name, size, false)

        var fps = if (frames > 0) frames * 1000f / dur else 0f
        var audio = 0; var hdr = false
        val x = MediaExtractor()
        try {
            x.setDataSource(ctx, uri, null)
            for (i in 0 until x.trackCount) {
                val f = x.getTrackFormat(i)
                val m = f.getString(MediaFormat.KEY_MIME) ?: ""
                fun int(k: String) = try { if (f.containsKey(k)) f.getInteger(k) else 0 } catch (_: Exception) { 0 }
                if (m.startsWith("audio/")) audio = if (m == "audio/mp4a-latm") int(MediaFormat.KEY_BIT_RATE).let { if (it > 0) it else 160_000 } else 136_000
                if (m.startsWith("video/")) {
                    if (fps <= 0f) fps = int(MediaFormat.KEY_FRAME_RATE).toFloat()
                    val t = int(MediaFormat.KEY_COLOR_TRANSFER)
                    if (t == MediaFormat.COLOR_TRANSFER_ST2084 || t == MediaFormat.COLOR_TRANSFER_HLG) hdr = true
                }
            }
        } catch (_: Exception) {
        } finally { x.release() }
        if (fps < 5f || fps > 480f) fps = 30f
        return Info(name, size, true, dur, w, h, fps, audio, hdr)
    }

    private fun even(v: Double) = (Math.round(v / 2) * 2).toInt().coerceAtLeast(2)

    fun plan(i: Info, s: Settings): Plan {
        val srcShort = minOf(i.w, i.h)
        var short = minOf(srcShort, when (s.mode) { QUALITE -> 1080; EQUILIBRE -> 720; else -> 480 })
        val fps = minOf(i.fps, 30f)
        // Bits par pixel : seuil où l'œil ne voit presque plus de différence, selon le codec
        val bpp = when (s.mode) { QUALITE -> 0.065; EQUILIBRE -> 0.055; else -> 0.05 } * (if (s.hevc) 1.0 else 1.6)
        fun px(sh: Int): Double { val k = sh.toDouble() / srcShort; return i.w * k * i.h * k }
        val sec = i.durationMs / 1000.0
        var br = px(short) * fps * bpp
        // Ne jamais dépenser plus que 70 % du débit d'origine
        val src = if (i.size > 0) i.size * 8 / sec - i.audioBps else 0.0
        if (src > 150_000) br = minOf(br, src * 0.7)
        if (s.limitMo > 0) {
            val maxV = s.limitMo * 1_000_000.0 * 0.93 * 8 / sec - i.audioBps
            if (maxV < br) {
                br = maxV
                val floor = if (s.hevc) 0.028 else 0.045
                for (step in intArrayOf(720, 540, 480, 360)) if (step < short && br / (px(short) * fps) < floor) short = step
            }
        }
        br = br.coerceAtLeast(120_000.0)
        val k = short.toDouble() / srcShort
        return Plan(even(i.w * k), even(i.h * k), br.toInt(), fps, ((br + i.audioBps) * sec / 8).toLong())
    }

    /** Une compression en cours ; à utiliser depuis le fil principal. */
    class Run(
        private val ctx: Context, private val uri: Uri, private val info: Info, private val settings: Settings,
        private val out: File, private val onProgress: (Int, String) -> Unit, private val onEnd: (String?) -> Unit,
    ) {
        private val ui = Handler(Looper.getMainLooper())
        private var t: Transformer? = null
        private var tries = 0
        private var over = false
        private var hevc = settings.hevc

        fun start() = attempt(plan(info, settings.copy(hevc = hevc)))

        fun cancel() { over = true; t?.cancel(); ui.removeCallbacksAndMessages(null); out.delete() }

        private fun end(err: String?) { if (over) return; over = true; ui.removeCallbacksAndMessages(null); if (err != null) out.delete(); onEnd(err) }

        private fun attempt(p: Plan) {
            tries++
            out.delete()
            val fx = mutableListOf<Effect>()
            if (info.fps > 33f) fx += FrameDropEffect.createDefaultFrameDropEffect(30f)
            if (minOf(p.w, p.h) < minOf(info.w, info.h))
                fx += Presentation.createForWidthAndHeight(p.w, p.h, Presentation.LAYOUT_SCALE_TO_FIT)
            val item = EditedMediaItem.Builder(MediaItem.fromUri(uri)).setEffects(Effects(listOf(), fx)).build()
            val comp = Composition.Builder(listOf(EditedMediaItemSequence(listOf(item))))
            if (info.hdr && Build.VERSION.SDK_INT >= 29) comp.setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL)
            val tr = Transformer.Builder(ctx)
                .setVideoMimeType(if (hevc) MimeTypes.VIDEO_H265 else MimeTypes.VIDEO_H264)
                .setAudioMimeType(MimeTypes.AUDIO_AAC)
                .setMaxDelayBetweenMuxerSamplesMs(60_000)
                .setEncoderFactory(
                    DefaultEncoderFactory.Builder(ctx)
                        .setRequestedVideoEncoderSettings(VideoEncoderSettings.Builder().setBitrate(p.bitrate).build())
                        .build()
                )
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, result: ExportResult) { check(p) }
                    override fun onError(composition: Composition, result: ExportResult, e: ExportException) {
                        if (over) return
                        if (hevc && tries < 4) { hevc = false; attempt(plan(info, settings.copy(hevc = false))) }
                        else end(explain(e))
                    }
                }).build()
            t = tr
            try { tr.start(comp.build(), out.absolutePath) } catch (e: Exception) { end(e.message ?: "Erreur"); return }
            poll()
        }

        private fun poll() {
            ui.removeCallbacksAndMessages(null)
            ui.postDelayed({
                if (!over) {
                    val h = ProgressHolder()
                    val st = t?.getProgress(h)
                    if (st == Transformer.PROGRESS_STATE_AVAILABLE) onProgress(h.progress, if (tries > 1) "Ajustement (passage $tries)" else "")
                    poll()
                }
            }, 500)
        }

        /** L'encodeur dépasse parfois le débit demandé : on refait un passage plus serré si le plafond est dépassé. */
        private fun check(p: Plan) {
            if (over) return
            val max = settings.limitMo * 1_000_000L
            if (max > 0 && out.length() > max) {
                if (tries < 6) {
                    val sec = info.durationMs / 1000.0
                    val real = (out.length() * 8 / sec - info.audioBps).coerceAtLeast(1.0)
                    val want = (max * 0.92 * 8 / sec - info.audioBps).coerceAtLeast(60_000.0)
                    // Au-delà du 1er réessai, baisser le débit ne suffit plus : on réduit aussi l'image
                    val k = if (tries >= 2 && minOf(p.w, p.h) > 240) 0.7 else 1.0
                    attempt(p.copy(w = even(p.w * k), h = even(p.h * k), bitrate = (p.bitrate * want / real).toInt().coerceAtLeast(60_000)))
                } else end("Impossible de passer sous ${settings.limitMo} Mo : vidéo trop longue pour ce plafond.")
                return
            }
            if (info.size > 0 && out.length() >= info.size) { end("Déjà optimisée : impossible de faire plus petit avec ce réglage."); return }
            end(null)
        }

        private fun explain(e: ExportException) = when (e.errorCode) {
            ExportException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED, ExportException.ERROR_CODE_DECODER_INIT_FAILED ->
                "Ce téléphone ne sait pas lire ce format de vidéo."
            ExportException.ERROR_CODE_IO_FILE_NOT_FOUND, ExportException.ERROR_CODE_IO_NO_PERMISSION ->
                "Fichier inaccessible : choisissez-le à nouveau."
            else -> "Échec (${e.errorCodeName})"
        }
    }
}
