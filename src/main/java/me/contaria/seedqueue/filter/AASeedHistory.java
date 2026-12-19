package me.contaria.seedqueue.filter;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.Set;

final class AASeedHistory {
    private static final String ROTATION = "[rotation]";
    private final int maxSavedSeeds;
    private final Set<Long> discoveryOrder = new LinkedHashSet<>();
    private final Deque<Long> rotation = new ArrayDeque<>();
    private boolean isSaveDisabled;

    AASeedHistory(int maxSavedSeeds) {
        this.maxSavedSeeds = Math.max(1, maxSavedSeeds);
    }

    boolean isEmpty() {
        return this.rotation.isEmpty();
    }

    boolean add(long seed) {
        if (!this.discoveryOrder.add(seed)) {
            return false;
        }
        this.evictOldestIfOverLimit();
        this.rotation.addFirst(seed);
        return true;
    }

    private boolean evictOldestIfOverLimit() {
        if (this.discoveryOrder.size() <= this.maxSavedSeeds) {
            return false;
        }
        long oldest = this.discoveryOrder.iterator().next();
        this.discoveryOrder.remove(oldest);
        this.rotation.remove(oldest);
        return true;
    }

    long next() {
        long seed = this.rotation.removeFirst();
        this.rotation.addLast(seed);
        return seed;
    }

    boolean load(Path file) throws IOException {
        if (Files.notExists(file)) {
            return false;
        }
        Set<Long> replay = new LinkedHashSet<>();
        boolean isRotation = false;
        boolean isTrimmed = false;
        try (BufferedReader reader = Files.newBufferedReader(file)) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (ROTATION.equals(line)) {
                    isRotation = true;
                    continue;
                }
                try {
                    long seed = Long.parseLong(line);
                    if (!isRotation) {
                        this.discoveryOrder.add(seed);
                        isTrimmed |= this.evictOldestIfOverLimit();
                    } else if (this.discoveryOrder.contains(seed)) {
                        replay.add(seed);
                    }
                } catch (NumberFormatException ignored) {
                }
            }
        } catch (IOException e) {
            this.rotation.clear();
            this.discoveryOrder.clear();
            this.isSaveDisabled = true;
            throw e;
        }
        replay.addAll(this.discoveryOrder);
        this.rotation.addAll(replay);
        return isTrimmed;
    }

    void save(Path file) throws IOException {
        if (this.isSaveDisabled) {
            return;
        }
        Files.createDirectories(file.getParent());
        Path temp = Files.createTempFile(file.getParent(), "aa-seeds", ".tmp");
        try {
            try (BufferedWriter writer = Files.newBufferedWriter(temp)) {
                for (long seed : this.discoveryOrder) {
                    writer.write(Long.toString(seed));
                    writer.newLine();
                }
                writer.write(ROTATION);
                writer.newLine();
                for (long seed : this.rotation) {
                    writer.write(Long.toString(seed));
                    writer.newLine();
                }
            }
            try {
                Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }
}
