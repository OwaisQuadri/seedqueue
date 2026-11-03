package me.contaria.seedqueue.filter;

import net.minecraft.datafixer.Schemas;
import net.minecraft.resource.DefaultResourcePack;
import net.minecraft.resource.ReloadableResourceManagerImpl;
import net.minecraft.resource.ResourceType;
import net.minecraft.structure.EndCityGenerator;
import net.minecraft.structure.StructureManager;
import net.minecraft.structure.StructurePiece;
import net.minecraft.structure.StructureStart;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.registry.SimpleRegistry;
import net.minecraft.world.Heightmap;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.biome.source.BiomeSource;
import net.minecraft.world.dimension.DimensionOptions;
import net.minecraft.world.gen.ChunkRandom;
import net.minecraft.world.gen.GeneratorOptions;
import net.minecraft.world.gen.chunk.ChunkGenerator;
import net.minecraft.world.gen.chunk.StructureConfig;
import net.minecraft.world.gen.feature.ConfiguredStructureFeature;
import net.minecraft.world.gen.feature.FeatureConfig;
import net.minecraft.world.gen.feature.StructureFeature;
import net.minecraft.world.level.storage.LevelStorage;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import java.util.stream.Stream;

/**
 * Decides whether a seed is good for All Advancements, without generating any chunks.
 * <p>
 * Uses the game's own structure placement code, so a seed passes only if the structures will really be there:
 * <ul>
 *     <li>a desert temple and a village near the overworld spawn</li>
 *     <li>a bastion and a fortress near the nether point you reach from a portal at spawn (spawn / 8)</li>
 *     <li>an end city with a ship near where the first end gateway sends you</li>
 * </ul>
 * Not thread safe: use one instance per thread.
 */
public class AASeedFilter {
    /**
     * Calls the protected {@code StructureFeature#shouldStartAt}. In game this goes through a mixin invoker.
     */
    public interface StartChecker {
        boolean shouldStartAt(StructureFeature<?> feature, ChunkGenerator generator, BiomeSource biomeSource, long seed, ChunkRandom random, int chunkX, int chunkZ, Biome biome, ChunkPos pos, FeatureConfig config);
    }

    /**
     * Reads a piece's template name. In game this goes through a mixin accessor.
     */
    public interface TemplateReader {
        String template(EndCityGenerator.Piece piece);
    }

    /**
     * Where the vanilla end city code is run. The ship decision uses static state in {@link EndCityGenerator},
     * so in game this must hold the same lock that real end city generation holds.
     */
    public interface EndCityLock {
        <T> T run(java.util.function.Supplier<T> action);
    }

    public static class Settings {
        public int overworldRadius;
        public int netherRadius;
        public int endRadius;

        public Settings(int overworldRadius, int netherRadius, int endRadius) {
            this.overworldRadius = overworldRadius;
            this.netherRadius = netherRadius;
            this.endRadius = endRadius;
        }
    }

    public static class Result {
        public final boolean passed;
        public final String reason;
        public BlockPos spawn, temple, village, bastion, fortress, endExit, endCity;

        Result(boolean passed, String reason) {
            this.passed = passed;
            this.reason = reason;
        }

        @Override
        public String toString() {
            if (!this.passed) {
                return "rejected (" + this.reason + ")";
            }
            return "spawn " + str(this.spawn) + ", temple " + str(this.temple) + ", village " + str(this.village)
                    + ", bastion " + str(this.bastion) + ", fortress " + str(this.fortress)
                    + ", end exit " + str(this.endExit) + ", ship city " + str(this.endCity);
        }

        private static String str(BlockPos pos) {
            return pos == null ? "?" : pos.getX() + " " + pos.getZ();
        }
    }

    private final StartChecker startChecker;
    private final TemplateReader templateReader;
    private final EndCityLock endCityLock;
    private final ChunkRandom random = new ChunkRandom();
    private StructureManager structureManager;
    private LevelStorage.Session session;
    private Path tempDir;

    public AASeedFilter(StartChecker startChecker, TemplateReader templateReader, EndCityLock endCityLock) {
        this.startChecker = startChecker;
        this.templateReader = templateReader;
        this.endCityLock = endCityLock;
    }

    /**
     * The spawn search looks up to 256 blocks from 0 0 and then nudges by a chunk or so.
     */
    private static final int SPAWN_SLACK = 272;

    /**
     * Checks a seed with the world settings of options. Only cheap biome lookups run until a seed looks promising,
     * so most seeds are rejected in well under a millisecond.
     */
    public Result check(GeneratorOptions options, long seed, Settings settings) {
        SimpleRegistry<DimensionOptions> dimensions = options.getDimensionMap();
        DimensionOptions overworldOptions = dimensions.get(DimensionOptions.OVERWORLD);
        DimensionOptions netherOptions = dimensions.get(DimensionOptions.NETHER);
        DimensionOptions endOptions = dimensions.get(DimensionOptions.END);
        if (overworldOptions == null || netherOptions == null || endOptions == null) {
            return new Result(false, "missing dimension");
        }
        // temple, village, bastion and fortress start checks don't read the generator, only the biomes,
        // so the unseeded generators are fine to pass along for those
        ChunkGenerator overworld = overworldOptions.getChunkGenerator();
        ChunkGenerator nether = netherOptions.getChunkGenerator();
        BiomeSource overworldBiomes = overworld.getBiomeSource().withSeed(seed);

        // quick pass around 0 0, wide enough to cover wherever spawn can land
        if (this.findStructure(overworld, overworldBiomes, StructureFeature.DESERT_PYRAMID, seed, 0, 0, settings.overworldRadius + SPAWN_SLACK) == null) {
            return new Result(false, "no desert temple");
        }
        if (this.findStructure(overworld, overworldBiomes, StructureFeature.VILLAGE, seed, 0, 0, settings.overworldRadius + SPAWN_SLACK) == null) {
            return new Result(false, "no village");
        }
        BiomeSource netherBiomes = nether.getBiomeSource().withSeed(seed);
        if (this.findStructure(nether, netherBiomes, StructureFeature.BASTION_REMNANT, seed, 0, 0, settings.netherRadius + SPAWN_SLACK / 8) == null) {
            return new Result(false, "no bastion");
        }
        if (this.findStructure(nether, netherBiomes, StructureFeature.FORTRESS, seed, 0, 0, settings.netherRadius + SPAWN_SLACK / 8) == null) {
            return new Result(false, "no fortress");
        }

        // same first step as MinecraftServer#setupSpawn; the real spawn ends up within a chunk or two of this
        BlockPos spawn = overworldBiomes.locateBiome(0, overworld.getSeaLevel(), 0, 256, overworldBiomes.getSpawnBiomes(), new Random(seed));
        if (spawn == null) {
            // no land biome near 0 0: the game falls back to an ocean spawn
            return new Result(false, "ocean spawn");
        }
        BlockPos temple = this.findStructure(overworld, overworldBiomes, StructureFeature.DESERT_PYRAMID, seed, spawn.getX(), spawn.getZ(), settings.overworldRadius);
        if (temple == null) {
            return new Result(false, "no desert temple");
        }
        BlockPos village = this.findStructure(overworld, overworldBiomes, StructureFeature.VILLAGE, seed, spawn.getX(), spawn.getZ(), settings.overworldRadius);
        if (village == null) {
            return new Result(false, "no village");
        }
        int netherX = spawn.getX() >> 3;
        int netherZ = spawn.getZ() >> 3;
        BlockPos bastion = this.findStructure(nether, netherBiomes, StructureFeature.BASTION_REMNANT, seed, netherX, netherZ, settings.netherRadius);
        if (bastion == null) {
            return new Result(false, "no bastion");
        }
        BlockPos fortress = this.findStructure(nether, netherBiomes, StructureFeature.FORTRESS, seed, netherX, netherZ, settings.netherRadius);
        if (fortress == null) {
            return new Result(false, "no fortress");
        }

        // end cities check terrain height, so this one needs a real seeded generator
        ChunkGenerator end = endOptions.getChunkGenerator().withSeed(seed);
        BlockPos exit = findGatewayExit(end, seed);
        BlockPos city = this.findEndCityWithShip(end, seed, exit.getX(), exit.getZ(), settings.endRadius);
        if (city == null) {
            return new Result(false, "no end ship");
        }

        Result result = new Result(true, null);
        result.spawn = spawn;
        result.temple = temple;
        result.village = village;
        result.bastion = bastion;
        result.fortress = fortress;
        result.endExit = exit;
        result.endCity = city;
        return result;
    }

    /**
     * @return the closest start of the feature within radius blocks of the center, or null.
     */
    @Nullable
    private BlockPos findStructure(ChunkGenerator generator, BiomeSource biomeSource, StructureFeature<?> feature, long seed, int centerX, int centerZ, int radius) {
        List<ChunkPos> starts = this.candidateStarts(generator, biomeSource, feature, seed, centerX, centerZ, radius);
        if (starts.isEmpty()) {
            return null;
        }
        ChunkPos pos = starts.get(0);
        return new BlockPos(pos.getStartX() + 8, 0, pos.getStartZ() + 8);
    }

    /**
     * Every chunk within radius where vanilla would start this structure, closest first.
     * Checks the region grid, the biome and the feature's own start condition.
     */
    private List<ChunkPos> candidateStarts(ChunkGenerator generator, BiomeSource biomeSource, StructureFeature<?> feature, long seed, int centerX, int centerZ, int radius) {
        List<ChunkPos> starts = new ArrayList<>();
        StructureConfig config = generator.getConfig().getStructureConfig(feature);
        if (config == null) {
            return starts;
        }
        int spacing = config.getSpacing();
        int minRegionX = Math.floorDiv((centerX - radius) >> 4, spacing);
        int maxRegionX = Math.floorDiv((centerX + radius) >> 4, spacing);
        int minRegionZ = Math.floorDiv((centerZ - radius) >> 4, spacing);
        int maxRegionZ = Math.floorDiv((centerZ + radius) >> 4, spacing);
        long radiusSq = (long) radius * radius;

        for (int regionX = minRegionX; regionX <= maxRegionX; regionX++) {
            for (int regionZ = minRegionZ; regionZ <= maxRegionZ; regionZ++) {
                ChunkPos pos = feature.getStartChunk(config, seed, this.random, regionX * spacing, regionZ * spacing);
                if (distanceSq(pos, centerX, centerZ) > radiusSq) {
                    continue;
                }
                // same biome lookup as ChunkGenerator#setStructureStarts
                Biome biome = biomeSource.getBiomeForNoiseGen((pos.x << 2) + 2, 0, (pos.z << 2) + 2);
                FeatureConfig featureConfig = configIn(biome, feature);
                if (featureConfig == null) {
                    continue;
                }
                // getStartChunk left the random where vanilla's shouldStartAt expects it
                if (this.startChecker.shouldStartAt(feature, generator, biomeSource, seed, this.random, pos.x, pos.z, biome, pos, featureConfig)) {
                    starts.add(pos);
                }
            }
        }
        starts.sort((a, b) -> Long.compare(distanceSq(a, centerX, centerZ), distanceSq(b, centerX, centerZ)));
        return starts;
    }

    @Nullable
    private BlockPos findEndCityWithShip(ChunkGenerator end, long seed, int centerX, int centerZ, int radius) {
        StructureConfig config = end.getConfig().getStructureConfig(StructureFeature.END_CITY);
        for (ChunkPos pos : this.candidateStarts(end, end.getBiomeSource(), StructureFeature.END_CITY, seed, centerX, centerZ, radius)) {
            Biome biome = end.getBiomeSource().getBiomeForNoiseGen((pos.x << 2) + 2, 0, (pos.z << 2) + 2);
            ConfiguredStructureFeature<?, ?> configured = configuredIn(biome, StructureFeature.END_CITY);
            if (configured == null) {
                continue;
            }
            StructureManager manager = this.getStructureManager();
            boolean hasShip = this.endCityLock.run(() -> {
                StructureStart<?> start = configured.getStructureStart(end, end.getBiomeSource(), manager, seed, pos, biome, 0, config);
                for (StructurePiece piece : start.getChildren()) {
                    if (piece instanceof EndCityGenerator.Piece && "ship".equals(this.templateReader.template((EndCityGenerator.Piece) piece))) {
                        return true;
                    }
                }
                return false;
            });
            if (hasShip) {
                return new BlockPos(pos.getStartX() + 8, 0, pos.getStartZ() + 8);
            }
        }
        return null;
    }

    /**
     * Where the first end gateway (the one that opens when the dragon dies) sends you.
     * Mirrors EnderDragonFight#generateNewEndGateway and EndGatewayBlockEntity#createPortal,
     * with terrain heights from the generator instead of real chunks.
     */
    static BlockPos findGatewayExit(ChunkGenerator end, long seed) {
        List<Integer> gateways = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            gateways.add(i);
        }
        Collections.shuffle(gateways, new Random(seed));
        int index = gateways.get(gateways.size() - 1);
        int gatewayX = MathHelper.floor(96.0 * Math.cos(2.0 * (-Math.PI + (Math.PI / 20) * index)));
        int gatewayZ = MathHelper.floor(96.0 * Math.sin(2.0 * (-Math.PI + (Math.PI / 20) * index)));

        Vec3d direction = new Vec3d(gatewayX, 0.0, gatewayZ).normalize();
        Vec3d pos = direction.multiply(1024.0);
        for (int i = 16; hasLand(end, pos) && i-- > 0; pos = pos.add(direction.multiply(-16.0))) {
        }
        for (int i = 16; !hasLand(end, pos) && i-- > 0; pos = pos.add(direction.multiply(16.0))) {
        }
        return new BlockPos(pos.x, 75, pos.z);
    }

    /**
     * Approximates "the chunk has a block at y 16 or higher", which is what the gateway checks.
     */
    private static boolean hasLand(ChunkGenerator end, Vec3d pos) {
        int startX = MathHelper.floor(pos.x / 16.0) << 4;
        int startZ = MathHelper.floor(pos.z / 16.0) << 4;
        for (int dx = 0; dx < 16; dx += 5) {
            for (int dz = 0; dz < 16; dz += 5) {
                if (end.getHeight(startX + dx, startZ + dz, Heightmap.Type.WORLD_SURFACE_WG) > 16) {
                    return true;
                }
            }
        }
        return false;
    }

    @Nullable
    private static FeatureConfig configIn(Biome biome, StructureFeature<?> feature) {
        ConfiguredStructureFeature<?, ?> configured = configuredIn(biome, feature);
        return configured == null ? null : configured.featureConfig;
    }

    @Nullable
    private static ConfiguredStructureFeature<?, ?> configuredIn(Biome biome, StructureFeature<?> feature) {
        for (ConfiguredStructureFeature<?, ?> configured : biome.getStructureFeatures()) {
            if (configured.structureFeature == feature) {
                return configured;
            }
        }
        return null;
    }

    private static long distanceSq(ChunkPos pos, int x, int z) {
        long dx = pos.getStartX() + 8 - x;
        long dz = pos.getStartZ() + 8 - z;
        return dx * dx + dz * dz;
    }

    /**
     * End city pieces need their template sizes, which live in the vanilla data pack inside the game jar.
     */
    private StructureManager getStructureManager() {
        if (this.structureManager == null) {
            try {
                ReloadableResourceManagerImpl resources = new ReloadableResourceManagerImpl(ResourceType.SERVER_DATA);
                resources.addPack(new DefaultResourcePack("minecraft"));
                // StructureManager wants a save folder for player-made structures; give it an empty temp one
                this.tempDir = Files.createTempDirectory("seedqueue-aa-filter");
                this.session = LevelStorage.create(this.tempDir).createSession("filter");
                this.structureManager = new StructureManager(resources, this.session, Schemas.getFixer());
            } catch (IOException e) {
                throw new RuntimeException("Failed to set up end city templates", e);
            }
        }
        return this.structureManager;
    }

    public void close() {
        if (this.session != null) {
            Path dir = this.tempDir;
            try {
                this.session.close();
                try (Stream<Path> paths = Files.walk(dir)) {
                    paths.sorted(Comparator.reverseOrder()).forEach(path -> path.toFile().delete());
                }
            } catch (IOException ignored) {
            }
            this.session = null;
            this.structureManager = null;
        }
    }
}
