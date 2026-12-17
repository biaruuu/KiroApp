package com.biaruuu.kiro.data.stream;

import android.content.Context;

import androidx.annotation.NonNull;

import com.biaruuu.kiro.core.NativeCore;
import com.biaruuu.kiro.data.AniListApi;
import com.biaruuu.kiro.data.HttpClientProvider;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/**
 * Asks every provider at the same time, measures how fast each address answers, drops the ones
 * that don't, and orders the rest best first (resolution and speed, scored in Rust). The player
 * plays the first and falls back to the next one if it fails.
 */
public final class StreamResolver {

    private static final ExecutorService POOL = Executors.newCachedThreadPool();
    private static final int PROVIDER_TIMEOUT_S = 32;
    /** Once something playable has arrived, slower providers get this long to beat it. */
    private static final long PROVIDER_GRACE_MS = 2000L;
    /** ...and only this long when the first answer is already sharp (1080p+ and quick). */
    private static final long PROVIDER_GRACE_FAST_MS = 700L;
    /** A download lookup waits this long after the first subbed stream for an English dub to show up. */
    private static final long DUB_WAIT_MS = 12_000L;
    private static final int PROBE_TIMEOUT_S = 5;
    private static final long CACHE_TTL_MS = 4 * 60_000L;

    private static final class Cached {
        final long at;
        final List<StreamSource> sources;

        Cached(long at, List<StreamSource> sources) {
            this.at = at;
            this.sources = sources;
        }
    }

    private static final java.util.concurrent.ConcurrentHashMap<String, Cached> CACHE = new java.util.concurrent.ConcurrentHashMap<>();

    private static String key(StreamRequest r) {
        return r.getAnimeId() + ":" + r.getEpisode();
    }

    private static String thoroughKey(StreamRequest r) {
        return key(r) + ":d";
    }

    /** Throws away the saved answer for this episode (use before retrying a failed one). */
    public static void forget(int animeId, int episode) {
        CACHE.remove(animeId + ":" + episode);
        CACHE.remove(animeId + ":" + episode + ":d");
    }

    private StreamResolver() {
    }

    @NonNull
    public static AniListApi.Cancelable resolve(
            @NonNull Context context,
            @NonNull StreamRequest request,
            boolean languagesOnly,
            @NonNull java.util.function.Consumer<List<StreamSource>> onVerified,
            @NonNull AniListApi.Callback<List<StreamSource>> callback) {
        final AtomicBoolean cancelled = new AtomicBoolean(false);
        Future<?> task = POOL.submit(() -> {
            try {
                String cacheKey = request.isWaitForDubs() ? thoroughKey(request) : key(request);
                Cached hit = CACHE.get(cacheKey);
                if (hit != null && System.currentTimeMillis() - hit.at < CACHE_TTL_MS) {
                    if (!cancelled.get()) callback.onSuccess(hit.sources);
                    return;
                }
                List<StreamSource> ranked = run(request, onVerified);
                if (cancelled.get()) return;
                if (!ranked.isEmpty()) {
                    // Caption files load independently on the player's text loaders.
                    Cached fresh = new Cached(System.currentTimeMillis(), ranked);
                    CACHE.put(key(request), fresh);
                    if (request.isWaitForDubs()) CACHE.put(thoroughKey(request), fresh);
                }
                if (!cancelled.get()) callback.onSuccess(ranked);
            } catch (Exception e) {
                if (!cancelled.get()) {
                    callback.onError(e);
                }
            }
        });
        return () -> {
            cancelled.set(true);
            if (languagesOnly) task.cancel(true);
        };
    }

    private static List<StreamSource> run(StreamRequest request,
            java.util.function.Consumer<List<StreamSource>> onVerified) throws Exception {
        // 1. All providers at once.
        List<StreamProvider> providers = new ArrayList<>();
        providers.add(new TagalogDubProvider());
        providers.add(new AnivaultProvider());
        providers.add(new AnimetsuProvider());
        providers.add(new AnimexProvider());
        providers.add(new MiruroProvider());
        providers.add(new AnikotoProvider());
        providers.add(new ReanimeProvider());
        providers.add(new AniHQProvider());
        providers.add(new PahenimeProvider());
        providers.add(new AnimePaheProvider());
        providers.add(new AniZoneProvider());
        providers.add(new GojoProvider());

        // Take answers as they arrive; once one has sources, the others get a short grace period.
        java.util.concurrent.ExecutorCompletionService<List<StreamSource>> done =
                new java.util.concurrent.ExecutorCompletionService<>(POOL);
        List<Future<List<StreamSource>>> pending = new ArrayList<>();
        for (StreamProvider p : providers) {
            pending.add(done.submit(() -> p.resolve(request)));
        }
        List<StreamSource> candidates = new ArrayList<>();
        final long startedAt = System.currentTimeMillis();
        long deadline = startedAt + PROVIDER_TIMEOUT_S * 1000L;
        int remaining = pending.size();
        try {
            while (remaining > 0) {
                long wait = deadline - System.currentTimeMillis();
                if (wait <= 0) {
                    break;
                }
                Future<List<StreamSource>> f = done.poll(wait, TimeUnit.MILLISECONDS);
                if (f == null) {
                    break;
                }
                remaining--;
                try {
                    List<StreamSource> got = f.get();
                    candidates.addAll(got);
                    // Timed sources have already passed the provider's availability check.
                    // Apply the player's caption rules before reporting them, while other
                    // providers are still running. Untimed sources must pass probe() first.
                    if (!got.isEmpty()) {
                        List<StreamSource> verified = new ArrayList<>();
                        for (StreamSource source : got) {
                            if (source.getLatencyMs() >= 0) {
                                verified.add(source.isDub() ? dubCaptions(source) : source);
                            }
                        }
                        if (!verified.isEmpty()) onVerified.accept(verified);
                    }
                    boolean subbed = false;
                    for (StreamSource c : got) {
                        if (!c.isDub()) {
                            subbed = true;
                            break;
                        }
                    }
                    // (The instant Filipino dub does not start the clock: the subbed streams are the default.)
                    if (request.isWaitForDubs()) {
                        // Downloads: give a slower English dub time to arrive before cutting the others off.
                        boolean anySub = false;
                        boolean anyDub = false;
                        for (StreamSource c : candidates) {
                            if (!c.isDub()) {
                                anySub = true;
                            } else if (!c.getProviderName().startsWith("Filipino")) {
                                anyDub = true;
                            }
                        }
                        if (anySub && !anyDub) {
                            deadline = Math.min(deadline, startedAt + DUB_WAIT_MS);
                            continue;
                        }
                        if (anySub && anyDub) {
                            deadline = Math.min(deadline, System.currentTimeMillis() + PROVIDER_GRACE_MS);
                        }
                    }
                    if (subbed) {
                        // Something playable is in: the others get a short chance to beat it, no more.
                        boolean sharp = false;
                        for (StreamSource c : candidates) {
                            if (!c.isDub() && c.getHeight() >= 1080 && c.getLatencyMs() >= 0 && c.getLatencyMs() < 1500) {
                                sharp = true;
                                break;
                            }
                        }
                        long grace = System.currentTimeMillis() + (sharp ? PROVIDER_GRACE_FAST_MS : PROVIDER_GRACE_MS);
                        deadline = Math.min(deadline, grace);
                    }
                } catch (Exception ignored) {
                    // A provider that fails is simply skipped.
                }
            }
        } finally {
            for (Future<List<StreamSource>> f : pending) {
                f.cancel(true);
            }
        }

        // 2. Measure every address at once.
        List<Callable<StreamSource>> probes = new ArrayList<>();
        for (StreamSource s : candidates) {
            probes.add(() -> probe(s));
        }
        List<StreamSource> alive = new ArrayList<>();
        for (Future<StreamSource> f : POOL.invokeAll(probes, PROBE_TIMEOUT_S, TimeUnit.SECONDS)) {
            try {
                StreamSource s = f.get();
                if (s != null) {
                    alive.add(s);
                }
            } catch (Exception ignored) {
                // Unreachable: dropped.
            }
        }

        // 3. Best first.
        int[] heights = new int[alive.size()];
        int[] latencies = new int[alive.size()];
        boolean[] hls = new boolean[alive.size()];
        for (int i = 0; i < alive.size(); i++) {
            heights[i] = alive.get(i).getHeight();
            latencies[i] = alive.get(i).getLatencyMs();
            hls[i] = alive.get(i).isHls();
        }
        int[] order = NativeCore.rankStreams(heights, latencies, hls);
        // Subtitled first (the default), dubbed after; best-first order is kept inside each group.
        List<StreamSource> ranked = new ArrayList<>();
        List<StreamSource> dubs = new ArrayList<>();
        for (int index : order) {
            if (index >= 0 && index < alive.size()) {
                StreamSource s = alive.get(index);
                if (s.isDub()) {
                    dubs.add(dubCaptions(s));
                } else {
                    ranked.add(s);
                }
            }
        }
        ranked.addAll(dubs);
        return ranked;
    }

    // Prefer dub-specific scripts. Keep regular English available for manual selection.
    private static StreamSource dubCaptions(StreamSource source) {
        List<SubtitleTrack> tracks = new ArrayList<>(source.getSubtitles());
        tracks.sort(java.util.Comparator.comparingInt(t -> {
            String label = t.getLabel().toLowerCase(java.util.Locale.ROOT);
            return label.contains("cc") || label.contains("sdh") || label.contains("closed") || label.contains("dub") ? 0 : 1;
        }));
        return source.withSubtitles(tracks);
    }
    /** Time to the first byte. Local files count as instant; unreachable addresses return null. */
    private static StreamSource probe(StreamSource source) throws Exception {
        if (source.getLatencyMs() >= 0) {
            return source; // the provider already timed it
        }
        if (!source.getUrl().startsWith("http")) {
            return source.withLatency(0);
        }
        OkHttpClient client = HttpClientProvider.get().newBuilder()
                .callTimeout(PROBE_TIMEOUT_S - 1, TimeUnit.SECONDS)
                .build();
        Request request = new Request.Builder()
                .url(source.getUrl())
                .header("Range", "bytes=0-1")
                .build();
        long start = System.nanoTime();
        try (Response r = client.newCall(request).execute()) {
            if (!r.isSuccessful()) {
                return trusted(source);
            }
            int ms = (int) ((System.nanoTime() - start) / 1_000_000L);
            return source.withLatency(ms);
        } catch (Exception e) {
            return trusted(source);
        }
    }

    /**
     * Addresses from the Anivault API were already checked by the provider (it read the playlist),
     * so a slow probe only ranks them last instead of dropping them. Other addresses are dropped.
     */
    private static StreamSource trusted(StreamSource source) {
        return source.getProviderName().startsWith("Anivault") || source.getProviderName().startsWith("Filipino") ? source.withLatency(4000) : null;
    }
}
