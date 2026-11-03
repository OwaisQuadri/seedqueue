package me.contaria.seedqueue.mixin.accessor;

import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.biome.source.BiomeSource;
import net.minecraft.world.gen.ChunkRandom;
import net.minecraft.world.gen.chunk.ChunkGenerator;
import net.minecraft.world.gen.feature.FeatureConfig;
import net.minecraft.world.gen.feature.StructureFeature;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(StructureFeature.class)
public interface StructureFeatureInvoker {
    @Invoker("shouldStartAt")
    boolean seedQueue$shouldStartAt(ChunkGenerator generator, BiomeSource biomeSource, long seed, ChunkRandom random, int chunkX, int chunkZ, Biome biome, ChunkPos pos, FeatureConfig config);
}
