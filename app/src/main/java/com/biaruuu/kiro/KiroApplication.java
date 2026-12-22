package com.biaruuu.kiro;

import android.app.Application;

import androidx.annotation.NonNull;

import com.biaruuu.kiro.data.HttpClientProvider;

import java.io.File;

import coil.ImageLoader;
import coil.ImageLoaderFactory;
import coil.disk.DiskCache;
import coil.memory.MemoryCache;

/**
 * Application entry point. Provides the app-wide Coil image loader, which shares our OkHttp
 * client and keeps posters in memory and on disk so scrolling never waits on the network
 * for something it has already shown.
 */
public class KiroApplication extends Application implements ImageLoaderFactory {

    @Override
    public void onCreate() {
        super.onCreate();
        com.biaruuu.kiro.data.CrashLog.install(this);
        // iOS-style emoji everywhere in chat, even on Android (vanniktech/Emoji).
        com.biaruuu.kiro.ui.party.EmojiSetupKt.installIosEmoji();
        com.biaruuu.kiro.data.ApiDiskCache.init(this);
        com.biaruuu.kiro.data.Catalog.init(this);
        com.biaruuu.kiro.data.LangFacts.INSTANCE.warm(this);
        // The Filipino dub library stays in sync live, so it is ready the moment a stream is looked up.
        com.biaruuu.kiro.data.TagalogDub.INSTANCE.init(this);
        // The streaming API sleeps when idle; wake it now so the first episode starts fast.
        com.biaruuu.kiro.data.stream.AnivaultProvider.warmUp();
        // Tell the user when a new version is out.
        com.biaruuu.kiro.data.UpdateWorker.schedule(this);
        // Tell the user when an anime they follow has a new episode.
        com.biaruuu.kiro.data.EpisodeAlertWorker.schedule(this);
        // Offline downloads: list finished ones and carry on with unfinished ones.
        com.biaruuu.kiro.data.Downloads.INSTANCE.init(this);
    }

    @NonNull
    @Override
    public ImageLoader newImageLoader() {
        return new ImageLoader.Builder(this)
                .okHttpClient(HttpClientProvider.get())
                .memoryCache(() -> new MemoryCache.Builder(this)
                        .maxSizePercent(0.25)
                        .build())
                .diskCache(() -> new DiskCache.Builder()
                        .directory(new File(getCacheDir(), "images"))
                        .maxSizePercent(0.02)
                        .build())
                // AniList artwork never changes for a given URL, so ignore its cache headers.
                .respectCacheHeaders(false)
                .crossfade(150)
                .build();
    }
}
