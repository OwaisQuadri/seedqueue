package me.contaria.seedqueue.filter;

import me.contaria.seedqueue.SeedQueue;
import me.contaria.seedqueue.SeedQueueThread;
import me.contaria.seedqueue.mixin.accessor.EndCityPieceAccessor;
import me.contaria.seedqueue.mixin.accessor.StructureFeatureInvoker;
import me.voidxwalker.autoreset.Atum;
import net.minecraft.world.gen.GeneratorOptions;

import java.util.List;
import java.util.OptionalLong;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

/**
 * Hooks the AA seed filter into SeedQueue's world creation.
 * Random seeds are checked on a few worker threads until one passes.
 */
public final class AASeedFilters {
    public static final Object END_CITY_LOCK = new Object();

    /**
     * Give up after this many seeds so bad settings can't stall the queue forever.
     */
    private static final long MAX_ATTEMPTS = 50_000_000L;

    private static final List<AASeedFilter> FILTERS = new CopyOnWriteArrayList<>();
    private static final ThreadLocal<AASeedFilter> LOCAL_FILTER = ThreadLocal.withInitial(AASeedFilters::createFilter);
    private static ExecutorService workers;
    private static int workerCount;

    private AASeedFilters() {
    }

    public static boolean isEnabled() {
        return SeedQueue.config.aaFilter && SeedQueue.inQueue() && !Atum.isSetSeed();
    }

    /**
     * Returns options with a seed that passes the filter. Runs on the SeedQueue thread and blocks until a seed is found.
     */
    public static GeneratorOptions filter(GeneratorOptions options, boolean hardcore) {
        AASeedFilter.Settings settings = new AASeedFilter.Settings(
                SeedQueue.config.aaOverworldRadius,
                SeedQueue.config.aaNetherRadius,
                SeedQueue.config.aaEndRadius
        );
        int threads = Math.max(1, SeedQueue.config.aaFilterThreads);
        ExecutorService executor = getWorkers(threads);

        AtomicBoolean done = new AtomicBoolean();
        AtomicLong attempts = new AtomicLong();
        AtomicReference<AASeedFilter.Result> winner = new AtomicReference<>();
        AtomicLong winningSeed = new AtomicLong();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        CountDownLatch finished = new CountDownLatch(1);
        long start = System.nanoTime();

        for (int i = 0; i < threads; i++) {
            executor.execute(() -> {
                try {
                    AASeedFilter filter = LOCAL_FILTER.get();
                    while (!done.get()) {
                        if (attempts.incrementAndGet() > MAX_ATTEMPTS) {
                            if (done.compareAndSet(false, true)) {
                                finished.countDown();
                            }
                            return;
                        }
                        long seed = ThreadLocalRandom.current().nextLong();
                        AASeedFilter.Result result = filter.check(options, seed, settings);
                        if (result.passed && done.compareAndSet(false, true)) {
                            winningSeed.set(seed);
                            winner.set(result);
                            finished.countDown();
                        }
                    }
                } catch (Throwable t) {
                    failure.compareAndSet(null, t);
                    if (done.compareAndSet(false, true)) {
                        finished.countDown();
                    }
                }
            });
        }

        try {
            while (!finished.await(50, TimeUnit.MILLISECONDS)) {
                Thread thread = Thread.currentThread();
                if (thread instanceof SeedQueueThread && !((SeedQueueThread) thread).isRunning()) {
                    // SeedQueue is stopping and waits for this thread; this world gets thrown away anyway
                    done.set(true);
                    return options;
                }
            }
        } catch (InterruptedException e) {
            done.set(true);
            Thread.currentThread().interrupt();
            return options;
        }

        if (failure.get() != null) {
            SeedQueue.LOGGER.error("SeedQueue AA filter crashed, using an unfiltered seed.", failure.get());
            return options;
        }
        AASeedFilter.Result result = winner.get();
        if (result == null) {
            SeedQueue.LOGGER.warn("SeedQueue AA filter: no seed passed in {} tries, using an unfiltered seed. Try larger radii.", MAX_ATTEMPTS);
            return options;
        }
        long seed = winningSeed.get();
        SeedQueue.LOGGER.info("SeedQueue AA filter: seed {} passed after {} tries in {} ms: {}",
                seed, Math.min(attempts.get(), MAX_ATTEMPTS), (System.nanoTime() - start) / 1_000_000, result);
        return options.withHardcore(hardcore, OptionalLong.of(seed));
    }

    private static synchronized ExecutorService getWorkers(int threads) {
        if (workers == null || workerCount != threads) {
            if (workers != null) {
                workers.shutdown();
            }
            AtomicInteger id = new AtomicInteger();
            workers = Executors.newFixedThreadPool(threads, runnable -> {
                Thread thread = new Thread(runnable, "SeedQueue AA Filter " + id.incrementAndGet());
                thread.setDaemon(true);
                thread.setPriority(Thread.MIN_PRIORITY);
                return thread;
            });
            workerCount = threads;
        }
        return workers;
    }

    private static AASeedFilter createFilter() {
        AASeedFilter filter = new AASeedFilter(
                (feature, generator, biomeSource, seed, random, chunkX, chunkZ, biome, pos, config) ->
                        ((StructureFeatureInvoker) feature).seedQueue$shouldStartAt(generator, biomeSource, seed, random, chunkX, chunkZ, biome, pos, config),
                piece -> ((EndCityPieceAccessor) piece).seedQueue$getTemplate(),
                new AASeedFilter.EndCityLock() {
                    @Override
                    public <T> T run(Supplier<T> action) {
                        synchronized (END_CITY_LOCK) {
                            return action.get();
                        }
                    }
                }
        );
        FILTERS.add(filter);
        return filter;
    }

    /**
     * Stops the worker threads and deletes their temp folders. Called when SeedQueue stops.
     */
    public static synchronized void close() {
        if (workers != null) {
            workers.shutdownNow();
            try {
                workers.awaitTermination(5, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            workers = null;
        }
        for (AASeedFilter filter : FILTERS) {
            filter.close();
        }
        FILTERS.clear();
    }
}
