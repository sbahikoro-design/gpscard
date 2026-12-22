package com.bsinaly.bsiptv;

import android.content.Context;

import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.datasource.DefaultDataSource;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.DefaultRenderersFactory;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.exoplayer.source.MediaSource;
import androidx.media3.extractor.DefaultExtractorsFactory;
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory;

import java.util.HashMap;
import java.util.Locale;

/** Ouverture d'un flux, commune au lecteur et à l'aperçu de l'accueil. */
final class Streams {
    private Streams() {}

    /** Décodeurs de l'appareil d'abord, puis FFmpeg pour les sons qu'il ne sait pas lire (AC3, E-AC3, DTS…). */
    static DefaultRenderersFactory renderers(Context c) {
        return new DefaultRenderersFactory(c)
                .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
                .setEnableDecoderFallback(true);
    }

    static MediaSource source(Context ctx, Channel c) {
        DefaultHttpDataSource.Factory http = new DefaultHttpDataSource.Factory()
                .setUserAgent(c.userAgent != null && !c.userAgent.isEmpty() ? c.userAgent : Epg.UA)
                .setAllowCrossProtocolRedirects(true)
                .setConnectTimeoutMs(10000)
                .setReadTimeoutMs(15000);
        if (c.referer != null && !c.referer.isEmpty()) {
            HashMap<String, String> h = new HashMap<>();
            h.put("Referer", c.referer);
            h.put("Origin", c.referer.replaceAll("^(https?://[^/]+).*$", "$1"));
            http.setDefaultRequestProperties(h);
        }
        MediaItem.Builder m = new MediaItem.Builder().setUri(c.url);
        String low = c.url.toLowerCase(Locale.ROOT);
        if (low.contains("m3u8")) m.setMimeType(MimeTypes.APPLICATION_M3U8);
        else if (low.contains(".mpd")) m.setMimeType(MimeTypes.APPLICATION_MPD);
        DefaultExtractorsFactory ex = new DefaultExtractorsFactory()
                .setTsExtractorFlags(DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES
                        | DefaultTsPayloadReaderFactory.FLAG_DETECT_ACCESS_UNITS)
                .setConstantBitrateSeekingEnabled(true);
        return new DefaultMediaSourceFactory(new DefaultDataSource.Factory(ctx, http), ex).createMediaSource(m.build());
    }
}
