package me.contaria.seedqueue.filter;

import com.google.common.util.concurrent.Uninterruptibles;
import com.mojang.serialization.JsonOps;
import me.contaria.seedqueue.SeedQueue;
import me.contaria.seedqueue.SeedQueueThread;
import me.contaria.seedqueue.mixin.accessor.EndCityPieceAccessor;
import me.contaria.seedqueue.mixin.accessor.StructureFeatureInvoker;
import me.voidxwalker.autoreset.Atum;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.world.gen.GeneratorOptions;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.OptionalLong;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

public final class AASeedFilters {
    public static final Object END_CITY_LOCK = new Object();

    /**
     * Give up after this many seeds so bad settings can't stall the queue forever.
     */
    private static final long MAX_ATTEMPTS = 50_000_000L;
    private static AASeedFilters current;

    private final SeedQueueThread owner;
    private final Path file;
    private final int threads;
    private final CountDownLatch workersDone;
    private final AASeedHistory history = new AASeedHistory(SeedQueue.config.aaMaxSavedSeeds);
    private final AtomicLong attempts = new AtomicLong();
    private volatile boolean isRunning = true;

    private AASeedFilters(SeedQueueThread owner, @Nullable Path file, int threads) {
        this.owner = owner;
        this.file = file;
        this.threads = threads;
        this.workersDone = new CountDownLatch(threads);
        if (file != null) {
            try {
                if (this.history.load(file)) {
                    this.save();
                }
            } catch (IOException e) {
                SeedQueue.LOGGER.warn("Failed to read AA seed history {}", file, e);
            }
        }
    }

    public static boolean isEnabled() {
        if (!SeedQueue.inQueue()) {
            return false;
        }
        if (!SeedQueue.config.aaFilter || Atum.isSetSeed()) {
            close();
            return false;
        }
        return true;
    }

    public static GeneratorOptions filter(GeneratorOptions options, boolean isHardcore) {
        AASeedFilter.Settings settings = new AASeedFilter.Settings(
                SeedQueue.config.aaOverworldRadius,
                SeedQueue.config.aaNetherRadius,
                SeedQueue.config.aaEndRadius
        );
        int threads = Math.max(1, SeedQueue.config.aaFilterThreads);
        GeneratorOptions normalized = options.withHardcore(isHardcore, OptionalLong.of(0));
        Path file = historyFile(normalized, settings);
        if (current == null || !current.isRunning || current.threads != threads || file == null || !file.equals(current.file)) {
            close();
            current = new AASeedFilters((SeedQueueThread) Thread.currentThread(), file, threads);
            current.start(normalized, settings);
        }
        try {
            OptionalLong seed = current.next();
            return seed.isPresent() ? options.withHardcore(isHardcore, seed) : options;
        } catch (InterruptedException e) {
            close();
            Thread.currentThread().interrupt();
            return options;
        }
    }

    @Nullable
    private static Path historyFile(GeneratorOptions normalized, AASeedFilter.Settings settings) {
        try {
            String name = historyName(normalized, settings);
            return FabricLoader.getInstance().getConfigDir().resolve("seedqueue-aa").resolve(name);
        } catch (RuntimeException e) {
            SeedQueue.LOGGER.warn("Cannot identify world settings, skipping AA seed history", e);
            return null;
        }
    }

    static String historyName(GeneratorOptions normalized, AASeedFilter.Settings settings) {
        String json = GeneratorOptions.CODEC.encodeStart(JsonOps.INSTANCE, normalized).getOrThrow(false, error -> SeedQueue.LOGGER.warn(error)).toString();
        UUID generator = UUID.nameUUIDFromBytes(json.getBytes(StandardCharsets.UTF_8));
        return settings.overworldRadius + "-" + settings.netherRadius + "-" + settings.endRadius + "-" + generator + ".txt";
    }

    private synchronized OptionalLong next() throws InterruptedException {
        while (this.owner.isRunning() && this.history.isEmpty() && this.isRunning) {
            this.wait(50);
        }
        if (!this.owner.isRunning() || this.history.isEmpty()) {
            return OptionalLong.empty();
        }
        return OptionalLong.of(this.history.next());
    }

    private void start(GeneratorOptions options, AASeedFilter.Settings settings) {
        for (int i = 1; i <= this.threads; i++) {
            Thread worker = new Thread(() -> this.search(options, settings), "SeedQueue AA Filter " + i);
            worker.setDaemon(true);
            worker.setPriority(Thread.MIN_PRIORITY);
            worker.start();
        }
    }

    private void search(GeneratorOptions options, AASeedFilter.Settings settings) {
        try {
            AASeedFilter filter = createFilter();
            try {
                while (this.isRunning && this.owner.isRunning()) {
                    this.waitWhilePlaying();
                    if (this.attempts.incrementAndGet() > MAX_ATTEMPTS) {
                        this.checkLimit();
                        continue;
                    }
                    long seed = ThreadLocalRandom.current().nextLong();
                    AASeedFilter.Result result = filter.check(options, seed, settings);
                    if (result.passed) {
                        this.found(seed, result);
                    }
                }
            } finally {
                filter.close();
            }
        } catch (InterruptedException e) {
            this.stop();
        } catch (Throwable t) {
            SeedQueue.LOGGER.error("SeedQueue AA filter crashed", t);
            this.stop();
        } finally {
            this.workersDone.countDown();
        }
    }

    private synchronized void waitWhilePlaying() throws InterruptedException {
        while (this.isRunning && this.owner.isRunning() && !this.history.isEmpty() && MinecraftClient.getInstance().getServer() != null) {
            this.wait(1000);
        }
    }

    private synchronized void checkLimit() {
        if (this.isRunning && this.history.isEmpty()) {
            SeedQueue.LOGGER.warn("SeedQueue AA filter: no seed passed in {} tries, using an unfiltered seed. Try larger radii.", MAX_ATTEMPTS);
            this.stop();
        } else {
            this.attempts.set(0);
        }
    }

    private synchronized void found(long seed, AASeedFilter.Result result) {
        if (this.isRunning && this.owner.isRunning() && this.history.add(seed)) {
            SeedQueue.LOGGER.info("SeedQueue AA filter: seed {} passed after {} tries: {}", seed, this.attempts.getAndSet(0), result);
            this.save();
            this.notifyAll();
        }
    }

    private void save() {
        if (this.file != null && !this.history.isEmpty()) {
            try {
                this.history.save(this.file);
            } catch (IOException e) {
                SeedQueue.LOGGER.warn("Failed to save AA seed history {}", this.file, e);
            }
        }
    }

    private synchronized void stop() {
        this.isRunning = false;
        this.notifyAll();
    }

    public static void close() {
        if (current != null) {
            current.stop();
            current.save();
            if (!Uninterruptibles.awaitUninterruptibly(current.workersDone, 5, TimeUnit.SECONDS)) {
                SeedQueue.LOGGER.warn("Timed out waiting for AA filter workers to stop");
            }
            current = null;
        }
    }

    private static AASeedFilter createFilter() {
        return new AASeedFilter(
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
    }
}
