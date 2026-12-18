package me.contaria.seedqueue.filter;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

public class AASeedHistoryTest {
    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void newPassTakesPriorityWithoutResettingRotation() {
        AASeedHistory history = new AASeedHistory();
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
    public void restartResumesAtNextDistinctSeedDespiteMalformedLines() throws IOException {
        Path file = this.folder.newFile().toPath();
        Files.write(file, Arrays.asList("-8", "bad", "-8", "0", "9223372036854775807"));
        AASeedHistory history = new AASeedHistory();
        history.load(file);
        assertEquals(-8, history.next());
        history.save(file);

        AASeedHistory restored = new AASeedHistory();
        restored.load(file);
        assertEquals(0, restored.next());
        assertEquals(Long.MAX_VALUE, restored.next());
        assertEquals(-8, restored.next());
    }
}
