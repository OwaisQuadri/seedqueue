package me.contaria.seedqueue.filter;

import net.minecraft.Bootstrap;
import net.minecraft.world.gen.GeneratorOptions;
import org.junit.Test;

import java.util.OptionalLong;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;

public class AASeedFiltersTest {
    @Test
    public void historyTracksWorldSettingsRatherThanRandomSeed() {
        Bootstrap.initialize();
        AASeedFilter.Settings settings = new AASeedFilter.Settings(300, 250, 500);
        GeneratorOptions first = GeneratorOptions.getDefaultOptions().withHardcore(false, OptionalLong.of(0));
        GeneratorOptions second = GeneratorOptions.getDefaultOptions().withHardcore(false, OptionalLong.of(0));
        String name = AASeedFilters.historyName(first, settings);
        assertEquals(name, AASeedFilters.historyName(second, settings));
        assertNotEquals(name, AASeedFilters.historyName(second.toggleGenerateStructures(), settings));
        assertNotEquals(name, AASeedFilters.historyName(second, new AASeedFilter.Settings(301, 250, 500)));
    }
}
