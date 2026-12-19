package me.contaria.seedqueue.filter;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public class AASeedHistoryTest {
    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void newPassTakesPriorityWithoutResettingRotation() {
        AASeedHistory history = new AASeedHistory(3);
        history.add(1);
        history.add(2);
        assertEquals(2, history.next());
        assertFalse(history.add(2));
        history.add(3);
        assertEquals(3, history.next());
        assertEquals(1, history.next());
        assertEquals(2, history.next());
        assertEquals(3, history.next());
    }

    @Test
    public void replayAndRestartDoNotProtectOldestDiscoveryFromEviction() throws IOException {
        Path file = this.folder.newFile().toPath();
        AASeedHistory history = new AASeedHistory(3);
        history.add(1);
        history.add(2);
        history.add(3);
        assertEquals(3, history.next());
        assertFalse(history.add(1));
        history.save(file);

        AASeedHistory restored = new AASeedHistory(3);
        restored.load(file);
        assertTrue(restored.add(4));
        assertEquals(4, restored.next());
        assertEquals(2, restored.next());
        assertEquals(3, restored.next());
        assertEquals(4, restored.next());
    }

    @Test
    public void smallerLimitDropsOldestDiscoveriesAndKeepsAcceptingMatches() throws IOException {
        Path file = this.folder.newFile().toPath();
        AASeedHistory history = new AASeedHistory(3);
        history.add(1);
        history.add(2);
        history.add(3);
        history.save(file);

        AASeedHistory restored = new AASeedHistory(1);
        assertTrue(restored.load(file));
        assertEquals(3, restored.next());
        assertTrue(restored.add(1));
        assertEquals(1, restored.next());
        assertEquals(1, restored.next());
    }

    @Test
    public void malformedUtf8DiscardsPartialSeedsAndPreventsOverwriteAfterDiscovery() throws IOException {
        Path file = this.folder.newFile().toPath();
        byte[] original = new byte[16385];
        Arrays.fill(original, (byte) '\n');
        original[0] = '1';
        original[original.length - 1] = (byte) 0xff;
        Files.write(file, original);

        AASeedHistory history = new AASeedHistory(3);
        assertThrows(IOException.class, () -> history.load(file));
        assertTrue(history.isEmpty());
        assertTrue(history.add(1));
        assertEquals(1, history.next());
        history.save(file);
        assertArrayEquals(original, Files.readAllBytes(file));
    }

    @Test
    public void restartResumesAtNextDistinctSeedDespiteMalformedLines() throws IOException {
        Path file = this.folder.newFile().toPath();
        Files.write(file, Arrays.asList("-8", "bad", "-8", "0", "9223372036854775807"));
        AASeedHistory history = new AASeedHistory(3);
        history.load(file);
        assertEquals(-8, history.next());
        history.save(file);

        AASeedHistory restored = new AASeedHistory(3);
        restored.load(file);
        assertEquals(0, restored.next());
        assertEquals(Long.MAX_VALUE, restored.next());
        assertEquals(-8, restored.next());
    }
}
