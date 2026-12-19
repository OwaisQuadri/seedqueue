package me.contaria.seedqueue.gui.config;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class SeedQueueNumberEntryTest {
    @Test
    public void outOfRangeIntegersClampToNearestBound() {
        assertEquals(1234, SeedQueueNumberEntry.parseClamped("1234", 16, 2000, 300));
        assertEquals(2000, SeedQueueNumberEntry.parseClamped("5000", 16, 2000, 300));
        assertEquals(16, SeedQueueNumberEntry.parseClamped("0", 16, 2000, 300));
        assertEquals(2000, SeedQueueNumberEntry.parseClamped("99999999999999999999", 16, 2000, 300));
        assertEquals(16, SeedQueueNumberEntry.parseClamped("-99999999999999999999", 16, 2000, 300));
    }

    @Test
    public void nonIntegerEntryRevertsToDefault() {
        assertEquals(300, SeedQueueNumberEntry.parseClamped("", 16, 2000, 300));
        assertEquals(300, SeedQueueNumberEntry.parseClamped("abc", 16, 2000, 300));
        assertEquals(300, SeedQueueNumberEntry.parseClamped("12a", 16, 2000, 300));
        assertEquals(300, SeedQueueNumberEntry.parseClamped("12.5", 16, 2000, 300));
    }
}
