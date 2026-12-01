package io.github.yiaex.multiblockviewer.rendering;

import io.github.yiaex.multiblockviewer.materials.PlacementLayout;

import io.github.yiaex.multiblockviewer.api.MultiblockCell;
import io.github.yiaex.multiblockviewer.api.MultiblockViewerApi;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkSource;
import net.minecraft.world.level.chunk.LightChunk;
import net.minecraft.world.level.chunk.LightChunkGetter;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.dimension.BuiltinDimensionTypes;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.storage.LevelData;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.ticks.BlackholeTickAccess;
import net.minecraft.world.ticks.LevelTickAccess;
import net.neoforged.neoforge.client.model.data.ModelData;

/** A local block view with no chunks, entity system, scheduled ticks, or write access. */
public final class PreviewWorld implements LevelAccessor {
    private static final Set<String> CONNECTIONS = Set.of("north", "south", "east", "west", "up", "down");
    private static final Direction[] DIRECTIONS = Direction.values();
    private final Map<BlockPos, BlockState> states = new LinkedHashMap<>();
    private final Map<BlockPos, FluidState> fluids = new HashMap<>();
    private final Map<BlockPos, BlockEntity> entities = new HashMap<>();
    private final Map<BlockPos, ModelData> modelData = new HashMap<>();
    private Set<BlockPos> visibleDuringFluidBake;
    private final RegistryAccess registries;
    private final FeatureFlagSet features;
    private final Holder<Biome> biome;
    private final BiomeManager biomes;
    private final DimensionType dimension;
    private final RandomSource random = RandomSource.create(0L);
    private final WorldBorder border = new WorldBorder();
    private final LevelData data = new ClientLevel.ClientLevelData(Difficulty.NORMAL, false, false);
    private final LevelLightEngine lighting = new LevelLightEngine(new LightChunkGetter() {
        @Override
        public LightChunk getChunkForLighting(int x, int z) {
            return null;
        }

        @Override
        public BlockGetter getLevel() {
            return PreviewWorld.this;
        }
    }, false, false);

    public PreviewWorld(RegistryAccess registries, FeatureFlagSet features, PlacementLayout layout,
                        Map<BlockPos, BlockState> replacements) {
        this.registries = registries;
        this.features = features;
        this.biome = registries.registryOrThrow(Registries.BIOME).getHolderOrThrow(Biomes.PLAINS);
        this.biomes = new BiomeManager((x, y, z) -> biome, 0L);
        this.dimension = registries.registryOrThrow(Registries.DIMENSION_TYPE).getOrThrow(BuiltinDimensionTypes.OVERWORLD);
        var cells = layout.cells();
        for (var cell : cells) {
            states.put(cell.position(), replacements.getOrDefault(cell.position(), layout.visualState(cell)));
            if (cell.fluidOverride() != null && !replacements.containsKey(cell.position())) {
                fluids.put(cell.position(), cell.fluidOverride());
            }
        }
        resolveConnections();
        for (var cell : cells) {
            var pos = cell.position();
            var state = getBlockState(pos);
            var adapter = MultiblockViewerApi.renderAdapter(BuiltInRegistries.BLOCK.getKey(state.getBlock()));
            if (adapter != null) {
                try {
                    BlockState adjusted = adapter.resolveState(this, pos, state);
                    if (adjusted != null && adjusted.is(state.getBlock()) && adjusted.getFluidState() == state.getFluidState()) {
                        states.put(pos, adjusted);
                    }
                } catch (RuntimeException | LinkageError error) {
                    PreviewRenderer.report(state, "state adapter", error);
                }
            }
        }
        for (var cell : cells) {
            var pos = cell.position();
            var state = getBlockState(pos);
            var adapter = MultiblockViewerApi.renderAdapter(BuiltInRegistries.BLOCK.getKey(state.getBlock()));
            if (adapter != null) {
                try {
                    var fluid = adapter.resolveFluid(this, pos, state, getFluidState(pos));
                    if (fluid != null) {
                        fluids.put(pos, fluid);
                    }
                } catch (RuntimeException | LinkageError error) {
                    PreviewRenderer.report(state, "fluid adapter", error);
                }
            }
            if (getBlockState(pos).getBlock() == cell.state().getBlock() && cell.modelData() != ModelData.EMPTY) {
                modelData.put(pos, cell.modelData());
            }
        }
        for (var cell : cells) {
            var pos = cell.position();
            var state = getBlockState(pos);
            var adapter = MultiblockViewerApi.renderAdapter(BuiltInRegistries.BLOCK.getKey(state.getBlock()));
            if (!state.hasBlockEntity() && adapter == null) {
                continue;
            }
            try {
                BlockEntity entity = adapter != null ? adapter.createBlockEntity(this, pos, state)
                        : state.getBlock() instanceof EntityBlock factory ? factory.newBlockEntity(pos, state) : null;
                if (entity != null && !entity.hasLevel()) {
                    entities.put(pos, entity);
                    var entityData = entity.getModelData();
                    var supplied = getModelData(pos);
                    var combined = entityData.derive();
                    for (var property : supplied.getProperties()) {
                        copyProperty(combined, supplied, property);
                    }
                    modelData.put(pos, combined.build());
                }
            } catch (RuntimeException | LinkageError error) {
                PreviewRenderer.report(state, "detached block entity", error);
            }
        }
    }

    private static <T> void copyProperty(ModelData.Builder target, ModelData source,
                                        net.neoforged.neoforge.client.model.data.ModelProperty<T> property) {
        T value = source.get(property);
        if (value != null) {
            target.with(property, value);
        }
    }

    private void resolveConnections() {
        // Capture original states so explicit non-default connection properties stay authoritative.
        var seeds = Map.copyOf(states);
        for (int pass = 0; pass < 5; pass++) {
            var changed = new HashMap<BlockPos, BlockState>();
            for (var entry : states.entrySet()) {
                var pos = entry.getKey();
                var current = entry.getValue();
                var seed = seeds.get(pos);
                if (seed.getProperties().stream().noneMatch(PreviewWorld::isConnection)) {
                    continue;
                }
                try {
                    var resolved = current;
                    for (var direction : DIRECTIONS) {
                        var neighbor = pos.relative(direction);
                        var next = resolved.updateShape(direction, getBlockState(neighbor), this, pos, neighbor);
                        if (!next.is(seed.getBlock())) {
                            continue;
                        }
                        for (var property : seed.getProperties()) {
                            if (isConnection(property)) {
                                resolved = copyConnection(resolved, seed, next, property);
                            }
                        }
                    }
                    if (resolved != current) {
                        changed.put(pos, resolved);
                    }
                } catch (RuntimeException | LinkageError error) {
                    PreviewRenderer.report(seed, "neighbor shape", error);
                }
            }
            if (changed.isEmpty()) {
                break;
            }
            states.putAll(changed);
        }
    }

    private static boolean isConnection(Property<?> property) {
        return property == StairBlock.SHAPE || CONNECTIONS.contains(property.getName());
    }

    private static <T extends Comparable<T>> BlockState copyConnection(BlockState current, BlockState seed,
                                                                       BlockState next, Property<T> property) {
        var value = seed.getValue(property);
        return current.setValue(property, value.equals(seed.getBlock().defaultBlockState().getValue(property))
                ? next.getValue(property) : value);
    }

    @Override
    public BlockState getBlockState(BlockPos pos) {
        if (!isVisible(pos)) return Blocks.AIR.defaultBlockState();
        var state = states.getOrDefault(pos, Blocks.AIR.defaultBlockState());
        if (visibleDuringFluidBake != null && state.isAir()) {
            var override = fluids.get(pos);
            if (override != null && !override.isEmpty()) return override.createLegacyBlock();
        }
        return state;
    }

    @Override
    public FluidState getFluidState(BlockPos pos) {
        if (!isVisible(pos)) {
            return Fluids.EMPTY.defaultFluidState();
        }
        var fluid = fluids.get(pos);
        return fluid == null ? getBlockState(pos).getFluidState() : fluid;
    }

    @Override
    public BlockEntity getBlockEntity(BlockPos pos) {
        return isVisible(pos) ? entities.get(pos) : null;
    }

    @Override
    public ModelData getModelData(BlockPos pos) {
        return isVisible(pos) ? modelData.getOrDefault(pos, ModelData.EMPTY) : ModelData.EMPTY;
    }

    // The fluid tessellator must see cut-away neighbors as air. Block models and adapters
    // outside this synchronous pass continue to use the complete, connected structure.
    void withVisibleCells(Set<BlockPos> visible, Runnable bake) {
        var previous = visibleDuringFluidBake;
        visibleDuringFluidBake = visible;
        try {
            bake.run();
        } finally {
            visibleDuringFluidBake = previous;
        }
    }

    private boolean isVisible(BlockPos pos) {
        return visibleDuringFluidBake == null || visibleDuringFluidBake.contains(pos);
    }

    void addStream(BlockPos pos, FluidState fluid) {
        fluids.put(pos, fluid);
        try {
            states.put(pos, fluid.createLegacyBlock());
        } catch (RuntimeException | LinkageError error) {
            PreviewRenderer.report(Blocks.AIR.defaultBlockState(), "fluid channel block", error);
        }
    }

    @Override
    public int getBlockTint(BlockPos pos, ColorResolver resolver) {
        return resolver.getColor(biome.value(), pos.getX(), pos.getZ());
    }

    @Override
    public float getShade(Direction direction, boolean shade) {
        return 1;
    }

    @Override
    public LevelLightEngine getLightEngine() {
        return lighting;
    }

    @Override
    public int getBrightness(LightLayer layer, BlockPos pos) {
        return 15;
    }

    @Override
    public int getRawBrightness(BlockPos pos, int amount) {
        return 15;
    }

    @Override
    public RegistryAccess registryAccess() {
        return registries;
    }

    @Override
    public FeatureFlagSet enabledFeatures() {
        return features;
    }

    @Override
    public BiomeManager getBiomeManager() {
        return biomes;
    }

    @Override
    public Holder<Biome> getUncachedNoiseBiome(int x, int y, int z) {
        return biome;
    }

    @Override
    public DimensionType dimensionType() {
        return dimension;
    }

    @Override
    public boolean isClientSide() {
        return true;
    }

    @Override
    public int getSeaLevel() {
        return 63;
    }

    @Override
    public int getSkyDarken() {
        return 0;
    }

    @Override
    public int getHeight(Heightmap.Types type, int x, int z) {
        return states.keySet().stream().filter(pos -> pos.getX() == x && pos.getZ() == z)
                .filter(pos -> !getBlockState(pos).isAir()).mapToInt(BlockPos::getY).max().orElse(getMinBuildHeight() - 1) + 1;
    }

    @Override
    public WorldBorder getWorldBorder() {
        return border;
    }

    @Override
    public boolean hasChunk(int x, int z) {
        return false;
    }

    @Override
    public ChunkAccess getChunk(int x, int z, ChunkStatus status, boolean load) {
        return null;
    }

    @Override
    public ChunkSource getChunkSource() {
        throw new UnsupportedOperationException("A preview has no chunk source");
    }

    @Override
    public LevelData getLevelData() {
        return data;
    }

    @Override
    public MinecraftServer getServer() {
        return null;
    }

    @Override
    public RandomSource getRandom() {
        return random;
    }

    @Override
    public DifficultyInstance getCurrentDifficultyAt(BlockPos pos) {
        return new DifficultyInstance(Difficulty.NORMAL, 0, 0, 0);
    }

    @Override
    public long nextSubTickCount() {
        return 0;
    }

    @Override
    public LevelTickAccess<Block> getBlockTicks() {
        return BlackholeTickAccess.emptyLevelList();
    }

    @Override
    public LevelTickAccess<net.minecraft.world.level.material.Fluid> getFluidTicks() {
        return BlackholeTickAccess.emptyLevelList();
    }

    @Override
    public boolean isStateAtPosition(BlockPos pos, Predicate<BlockState> predicate) {
        return predicate.test(getBlockState(pos));
    }

    @Override
    public boolean isFluidAtPosition(BlockPos pos, Predicate<FluidState> predicate) {
        return predicate.test(getFluidState(pos));
    }

    @Override
    public boolean setBlock(BlockPos pos, BlockState state, int flags, int recursion) {
        return false;
    }

    @Override
    public boolean removeBlock(BlockPos pos, boolean moving) {
        return false;
    }

    @Override
    public boolean destroyBlock(BlockPos pos, boolean drops, Entity source, int recursion) {
        return false;
    }

    @Override
    public List<Entity> getEntities(Entity except, AABB bounds, Predicate<? super Entity> accepts) {
        return List.of();
    }

    @Override
    public <T extends Entity> List<T> getEntities(EntityTypeTest<Entity, T> type, AABB bounds, Predicate<? super T> accepts) {
        return List.of();
    }

    @Override
    public List<? extends Player> players() {
        return List.of();
    }

    @Override
    public void playSound(Player player, BlockPos pos, SoundEvent sound, SoundSource source, float volume, float pitch) {}

    @Override
    public void addParticle(ParticleOptions particle, double x, double y, double z, double vx, double vy, double vz) {}

    @Override
    public void levelEvent(Player player, int event, BlockPos pos, int value) {}

    @Override
    public void gameEvent(Holder<GameEvent> event, Vec3 pos, GameEvent.Context context) {}
}
