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
import java.util.HashSet;
import java.util.Set;

final class AASeedHistory {
    private final Deque<Long> rotation = new ArrayDeque<>();
    private final Set<Long> known = new HashSet<>();
    private boolean isSaveDisabled;

    boolean isEmpty() {
        return this.rotation.isEmpty();
    }

    boolean add(long seed) {
        if (!this.known.add(seed)) {
            return false;
        }
        this.rotation.addFirst(seed);
        return true;
    }

    long next() {
        long seed = this.rotation.removeFirst();
        this.rotation.addLast(seed);
        return seed;
    }

    void load(Path file) throws IOException {
        if (Files.notExists(file)) {
            return;
        }
        try (BufferedReader reader = Files.newBufferedReader(file)) {
            String line;
            while ((line = reader.readLine()) != null) {
                try {
                    long seed = Long.parseLong(line);
                    if (this.known.add(seed)) {
                        this.rotation.addLast(seed);
                    }
                } catch (NumberFormatException ignored) {
                }
            }
        } catch (IOException e) {
            this.rotation.clear();
            this.known.clear();
            this.isSaveDisabled = true;
            throw e;
        }
    }

    void save(Path file) throws IOException {
        if (this.isSaveDisabled) {
            return;
        }
        Files.createDirectories(file.getParent());
        Path temp = Files.createTempFile(file.getParent(), "aa-seeds", ".tmp");
        try {
            try (BufferedWriter writer = Files.newBufferedWriter(temp)) {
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
