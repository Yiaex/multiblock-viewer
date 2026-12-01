package io.github.yiaex.multiblockviewer.verification;

import io.github.yiaex.multiblockviewer.MultiblockViewer;
import io.github.yiaex.multiblockviewer.api.MultiblockCell;
import io.github.yiaex.multiblockviewer.api.MultiblockCell.Role;
import io.github.yiaex.multiblockviewer.api.MultiblockController;
import io.github.yiaex.multiblockviewer.api.MultiblockDefinition;
import io.github.yiaex.multiblockviewer.api.MultiblockMaterialRule;
import io.github.yiaex.multiblockviewer.api.MultiblockVariant;
import io.github.yiaex.multiblockviewer.materials.MaterialList;
import io.github.yiaex.multiblockviewer.materials.MaterialList.FluidLine;
import io.github.yiaex.multiblockviewer.materials.MaterialList.ItemLine;
import io.github.yiaex.multiblockviewer.rendering.PreviewRenderer;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.block.state.properties.StairsShape;
import net.minecraft.world.level.block.state.properties.WallSide;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.client.model.data.ModelData;

final class RenderFixtures {
    private static final ResourceLocation PIGMEE = ResourceLocation.fromNamespaceAndPath("ae2lt", "pigmee_fumo");
    static final ResourceLocation CONNECTIONS = id("connections");
    static final ResourceLocation LIQUID = id("liquid");
    static final ResourceLocation WET = id("waterlogged");
    static final ResourceLocation SPECIAL = id("special");
    static final ResourceLocation PLACEMENTS = id("placements");
    private static final int ORIGIN_MARKER_X = -3;

    private RenderFixtures() {}

    static List<MultiblockDefinition> definitions() {
        return List.of(connections(), liquid(), waterlogged(), special(), placements(), WashingTroughFixture.definition());
    }

    private static List<MultiblockCell> base() {
        var cells = new ArrayList<MultiblockCell>();
        cells.add(new MultiblockCell(pos(ORIGIN_MARKER_X, 0, 0), Blocks.CRAFTING_TABLE.defaultBlockState(),
                Role.CONTROLLER, MultiblockMaterialRule.exact()));
        return cells;
    }

    private static void add(List<MultiblockCell> cells, int x, int y, int z, Block block) {
        add(cells, x, y, z, block.defaultBlockState());
    }

    private static void add(List<MultiblockCell> cells, int x, int y, int z, BlockState state) {
        cells.add(new MultiblockCell(pos(x, y, z), state, Role.STRUCTURAL, MultiblockMaterialRule.exact()));
    }

    private static MultiblockDefinition create(ResourceLocation id, String name, List<MultiblockCell> cells) {
        var controller = new MultiblockController(cells.getFirst().position(), Direction.NORTH);
        var variant = new MultiblockVariant("test", Component.literal(name), controller, cells,
                Component.literal("Render check"), List.of());
        return new MultiblockDefinition(id, Component.literal(name), new ItemStack(Blocks.CRAFTING_TABLE), List.of(variant));
    }

    private static MultiblockDefinition connections() {
        var cells = base();
        add(cells, -2, 0, 0, Blocks.GLASS_PANE);
        add(cells, -1, 0, 0, Blocks.GLASS_PANE);
        add(cells, -2, 0, 1, Blocks.GLASS_PANE);
        add(cells, 1, 0, 0, Blocks.IRON_BARS);
        add(cells, 2, 0, 0, Blocks.IRON_BARS);
        add(cells, -2, 0, 3, Blocks.OAK_FENCE);
        add(cells, -1, 0, 3, Blocks.OAK_FENCE);
        add(cells, 1, 0, 3, Blocks.STONE_BRICK_WALL);
        add(cells, 2, 0, 3, Blocks.STONE_BRICK_WALL);
        add(cells, 2, 1, 3, Blocks.STONE_BRICKS);
        var stairs = Blocks.BRICK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.NORTH);
        add(cells, 0, 0, 5, stairs);
        add(cells, 0, 0, 4, stairs.setValue(StairBlock.FACING, Direction.WEST));
        add(cells, 2, 0, 5, stairs);
        add(cells, 2, 0, 6, stairs.setValue(StairBlock.FACING, Direction.EAST));
        var slab = Blocks.STONE_SLAB.defaultBlockState();
        add(cells, -2, 0, 5, slab);
        add(cells, -1, 0, 5, slab.setValue(SlabBlock.TYPE, SlabType.TOP));
        add(cells, -1, 0, 6, slab.setValue(SlabBlock.TYPE, SlabType.DOUBLE));
        add(cells, 0, -1, 7, Blocks.STONE);
        var door = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.EAST);
        add(cells, 0, 0, 7, door);
        add(cells, 0, 1, 7, door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        add(cells, 1, 0, 7, Blocks.OAK_TRAPDOOR.defaultBlockState().setValue(TrapDoorBlock.OPEN, true)
                .setValue(TrapDoorBlock.HALF, Half.TOP).setValue(TrapDoorBlock.FACING, Direction.SOUTH));
        return create(CONNECTIONS, "玻璃板、铁栏杆、栅栏、墙与楼梯", cells);
    }

    private static MultiblockDefinition liquid() {
        var cells = base();
        for (int x = -2; x <= 2; x++) {
            for (int z = 0; z < 3; z++) {
                add(cells, x, -1, z, Blocks.SMOOTH_STONE);
                if (z == 0) {
                    add(cells, x, 0, z, x < 1 ? Blocks.WATER.defaultBlockState()
                            : Blocks.WATER.defaultBlockState().setValue(LiquidBlock.LEVEL, 3 + x));
                } else if (z == 2) {
                    add(cells, x, 0, z, Blocks.LAVA);
                } else {
                    var brine = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("mekanism", "brine"));
                    if (brine != Blocks.AIR) {
                        add(cells, x, 0, z, brine);
                    }
                }
            }
        }
        return create(LIQUID, "连续水面、斜流、熔岩及第三方流体", cells);
    }

    private static MultiblockDefinition waterlogged() {
        var cells = base();
        var pane = Blocks.GLASS_PANE.defaultBlockState().setValue(BlockStateProperties.WATERLOGGED, true);
        var stairs = Blocks.COBBLESTONE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.WEST)
                .setValue(BlockStateProperties.WATERLOGGED, true);
        var slab = Blocks.STONE_SLAB.defaultBlockState().setValue(BlockStateProperties.WATERLOGGED, true);
        add(cells, 0, 0, 1, pane);
        add(cells, 1, 0, 1, pane);
        add(cells, 2, 0, 1, stairs);
        add(cells, 3, 0, 1, slab);
        add(cells, 1, 0, 2, Blocks.WATER);
        add(cells, 2, 0, 2, Blocks.WATER);
        add(cells, 0, 1, 1, Blocks.GLASS);
        add(cells, 3, 1, 1, Blocks.OAK_FENCE);
        return create(WET, "含水玻璃板、楼梯和台阶", cells);
    }

    private static MultiblockDefinition special() {
        var cells = base();
        var fumo = BuiltInRegistries.BLOCK.get(PIGMEE);
        for (int x = -2; x <= 2; x++) {
            add(cells, x, 0, 1, Blocks.BRICKS);
            if (x % 2 == 0) {
                add(cells, x, 1, 1, fumo == Blocks.AIR ? Blocks.DECORATED_POT : fumo);
            } else {
                add(cells, x, 1, 1, Blocks.BRICK_WALL);
            }
        }
        add(cells, 0, 0, 3, Blocks.CHEST);
        return create(SPECIAL, fumo == Blocks.AIR ? "方块实体模型验证" : "AE2 闪电科技猪咪原模型验证", cells);
    }

    private static MultiblockDefinition placements() {
        var cells = base();
        var bed = Blocks.WHITE_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.NORTH);
        add(cells, -2, 0, 2, bed);
        add(cells, -1, 0, 2, bed);
        add(cells, 2, 0, 2, bed);
        add(cells, 2, 0, 1, bed.setValue(BedBlock.PART, BedPart.HEAD));
        add(cells, 0, 0, 0, Blocks.OAK_DOOR);
        add(cells, 0, 1, 0, Blocks.OAK_DOOR);
        add(cells, 1, 0, 0, Blocks.OAK_DOOR);
        add(cells, 1, 1, 0, Blocks.OAK_DOOR);
        add(cells, -1, 0, 0, Blocks.SUNFLOWER);
        add(cells, -1, 1, 0, Blocks.SUNFLOWER);
        add(cells, 0, 0, 3, Blocks.CHEST.defaultBlockState()
                .setValue(BlockStateProperties.CHEST_TYPE, ChestType.LEFT));
        add(cells, 1, 0, 3, Blocks.CHEST.defaultBlockState()
                .setValue(BlockStateProperties.CHEST_TYPE, ChestType.RIGHT));
        var definition = create(PLACEMENTS, "床、门、双格植物与箱子", cells);
        var first = definition.variants().getFirst();
        var substitute = new MultiblockMaterialRule.Alternative(new ItemStack(Items.EMERALD_BLOCK), Component.literal("Test substitute"));
        var otherController = new MultiblockCell(pos(6, 2, 0), Blocks.CRAFTING_TABLE.defaultBlockState(),
                Role.CONTROLLER, new MultiblockMaterialRule(Component.literal("Controller rule"), List.of(), List.of(substitute)));
        var second = new MultiblockVariant("second", Component.literal("Second"), new MultiblockController(
                otherController.position(), Direction.EAST), List.of(otherController), first.stage(), List.of());
        return new MultiblockDefinition(definition.id(), definition.name(), definition.controllerItem(), List.of(first, second));
    }

    static List<FluidLine> verifyMaterials(Map<ResourceLocation, MultiblockDefinition> definitions) {
        var cells = definitions.get(PLACEMENTS).variants().getFirst().cells();
        var scene = PreviewRenderer.bake(cells);
        var left = scene.visualState(pos(-2, 0, 2));
        var right = scene.visualState(pos(-1, 0, 2));
        require(left.getValue(BedBlock.PART) != right.getValue(BedBlock.PART)
                && left.getValue(BedBlock.FACING) == right.getValue(BedBlock.FACING)
                && left.getValue(BedBlock.FACING).getAxis() == Direction.Axis.X, "default bed parts and axis reconstructed");
        require(scene.visualState(pos(2, 0, 1)).getValue(BedBlock.PART) == BedPart.HEAD
                && scene.visualState(pos(2, 0, 2)).getValue(BedBlock.PART) == BedPart.FOOT, "explicit bed parts preserved");
        require(scene.visualState(pos(0, 0, 0)).getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER
                && scene.visualState(pos(0, 1, 0)).getValue(DoorBlock.HALF) == DoubleBlockHalf.UPPER, "door parts reconstructed");
        require(scene.visualState(pos(-1, 1, 0)).getValue(BlockStateProperties.DOUBLE_BLOCK_HALF)
                == DoubleBlockHalf.UPPER, "double plant parts reconstructed");
        var counts = MaterialList.count(cells).stream().filter(ItemLine.class::isInstance).map(ItemLine.class::cast)
                .collect(java.util.stream.Collectors.toMap(ItemLine::item, ItemLine::count));
        require(counts.getOrDefault(Items.WHITE_BED, 0) == 2 && counts.getOrDefault(Items.OAK_DOOR, 0) == 2
                && counts.getOrDefault(Items.SUNFLOWER, 0) == 1 && counts.getOrDefault(Items.CHEST, 0) == 2,
                "two beds, two doors, one sunflower and two individual chest items");

        var stacked = base();
        add(stacked, 0, 0, 0, Blocks.CANDLE.defaultBlockState().setValue(BlockStateProperties.CANDLES, 4));
        add(stacked, 1, 0, 0, Blocks.CANDLE);
        add(stacked, 2, 0, 0, Blocks.SEA_PICKLE.defaultBlockState().setValue(BlockStateProperties.PICKLES, 3)
                .setValue(BlockStateProperties.WATERLOGGED, true));
        add(stacked, 3, 0, 0, Blocks.TURTLE_EGG.defaultBlockState().setValue(BlockStateProperties.EGGS, 2));
        add(stacked, 4, 0, 0, Blocks.PINK_PETALS.defaultBlockState().setValue(BlockStateProperties.FLOWER_AMOUNT, 4));
        add(stacked, 5, 0, 0, Blocks.SNOW.defaultBlockState().setValue(BlockStateProperties.LAYERS, 8));
        var stackedCounts = MaterialList.count(stacked).stream().filter(ItemLine.class::isInstance).map(ItemLine.class::cast)
                .collect(java.util.stream.Collectors.toMap(ItemLine::item, ItemLine::count));
        require(stackedCounts.equals(Map.of(Items.CRAFTING_TABLE, 1, Items.CANDLE, 5, Items.SEA_PICKLE, 3,
                Items.TURTLE_EGG, 2, Items.PINK_PETALS, 4, Items.SNOW, 8)), "stacked placement item counts: " + stackedCounts);
        require(fluidLines(stacked).stream().anyMatch(line -> line.fluid() == Fluids.WATER && line.sources() == 1),
                "a stack of three waterlogged pickles uses a single source");

        var bedRow = base();
        var defaultBed = Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.NORTH);
        for (int x = 0; x < 4; x++) {
            add(bedRow, x, 0, 0, defaultBed);
        }
        add(bedRow, 0, 0, 4, defaultBed);
        var rowScene = PreviewRenderer.bake(bedRow);
        require(rowScene.visualState(pos(0, 0, 0)).getValue(BedBlock.PART) != rowScene.visualState(pos(1, 0, 0)).getValue(BedBlock.PART)
                && rowScene.visualState(pos(2, 0, 0)).getValue(BedBlock.PART) != rowScene.visualState(pos(3, 0, 0)).getValue(BedBlock.PART)
                && rowScene.visualState(pos(0, 0, 4)) == defaultBed, "adjacent beds infer a unique axis and a lone half stays unchanged");
        require(MaterialList.count(bedRow).stream().anyMatch(line -> line instanceof ItemLine item
                && item.item() == Items.RED_BED && item.count() == 3), "two adjacent beds and one incomplete bed");

        var declared = base();
        var anchor = pos(0, 0, 0);
        add(declared, 0, 0, 0, Blocks.IRON_BLOCK);
        for (int x = 1; x < 3; x++) {
            declared.add(new MultiblockCell(pos(x, 0, 0), Blocks.GOLD_BLOCK.defaultBlockState(),
                    Role.STRUCTURAL, MultiblockMaterialRule.exact(), ModelData.EMPTY, null, anchor));
        }
        add(declared, 0, 1, 0, Blocks.STONE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.DOUBLE));
        var declaredCounts = MaterialList.count(declared).stream().filter(ItemLine.class::isInstance).map(ItemLine.class::cast)
                .collect(java.util.stream.Collectors.toMap(ItemLine::item, ItemLine::count));
        require(declaredCounts.getOrDefault(Items.IRON_BLOCK, 0) == 1 && !declaredCounts.containsKey(Items.GOLD_BLOCK)
                && declaredCounts.getOrDefault(Items.STONE_SLAB, 0) == 2, "explicit three-cell footprint and double slab");
        require(PreviewRenderer.bake(declared).visualState(pos(2, 0, 0)).is(Blocks.GOLD_BLOCK), "declared secondary cell still renders");

        var liquidCells = new ArrayList<>(definitions.get(LIQUID).variants().getFirst().cells());
        var fluids = fluidLines(liquidCells);
        require(fluids.stream().anyMatch(line -> line.fluid() == Fluids.WATER && line.sources() == 3 && line.flowing() == 2)
                && fluids.stream().anyMatch(line -> line.fluid() == Fluids.LAVA && line.sources() == 5 && line.flowing() == 0),
                "still and flowing fluids have a single entry per type and separate cell totals");
        if (net.neoforged.fml.ModList.get().isLoaded("mekanism")) {
            require(fluids.stream().anyMatch(line -> BuiltInRegistries.FLUID.getKey(line.fluid()).getNamespace().equals("mekanism")
                    && line.sources() == 5 && line.flowing() == 0), "third-party brine appears in materials");
        }
        liquidCells.add(new MultiblockCell(pos(0, 0, 3), Blocks.AIR.defaultBlockState(),
                Role.SPECIAL, MultiblockMaterialRule.exact(), ModelData.EMPTY, Fluids.WATER.getSource(false)));
        require(fluidLines(liquidCells).stream().anyMatch(line -> line.fluid() == Fluids.WATER && line.sources() == 4),
                "fluid-only provider override enters materials");
        var wet = MaterialList.count(definitions.get(WET).variants().getFirst().cells());
        require(wet.stream().anyMatch(line -> line instanceof FluidLine fluid && fluid.fluid() == Fluids.WATER && fluid.sources() == 6)
                && wet.stream().anyMatch(line -> line instanceof ItemLine item && item.item() == Items.GLASS_PANE && item.count() == 2),
                "waterlogged block counts both water and its block item");
        return fluids;
    }

    private static List<FluidLine> fluidLines(List<MultiblockCell> cells) {
        return MaterialList.count(cells).stream().filter(FluidLine.class::isInstance).map(FluidLine.class::cast).toList();
    }

    static void verify(Map<ResourceLocation, MultiblockDefinition> definitions) {
        verifyWashingTrough(definitions.get(WashingTroughFixture.ID).variants().getFirst());
        WashingTroughFixture.verifyChannelRules();
        var cells = definitions.get(CONNECTIONS).variants().getFirst().cells();
        long start = System.nanoTime();
        var scene = PreviewRenderer.bake(cells);
        require(scene.visualState(pos(-2, 0, 0)).getValue(IronBarsBlock.EAST), "pane east connection");
        require(scene.visualState(pos(-2, 0, 0)).getValue(IronBarsBlock.SOUTH), "pane south connection");
        require(scene.visualState(pos(1, 0, 0)).getValue(IronBarsBlock.EAST), "iron bars connection");
        require(scene.visualState(pos(-2, 0, 3)).getValue(FenceBlock.EAST), "fence connection");
        require(scene.visualState(pos(1, 0, 3)).getValue(WallBlock.EAST_WALL) != WallSide.NONE, "wall connection");
        require(scene.visualState(pos(0, 0, 5)).getValue(StairBlock.SHAPE) == StairsShape.OUTER_LEFT, "outer stair corner");
        require(scene.visualState(pos(2, 0, 5)).getValue(StairBlock.SHAPE) == StairsShape.INNER_RIGHT, "inner stair corner");
        require(scene.visualState(pos(2, 0, 5)).getValue(StairBlock.FACING) == Direction.NORTH, "stairs preserve facing");
        require(scene.visualState(pos(-1, 0, 5)).getValue(SlabBlock.TYPE) == SlabType.TOP
                && scene.visualState(pos(-1, 0, 6)).getValue(SlabBlock.TYPE) == SlabType.DOUBLE, "slab state preservation");
        require(scene.visualState(pos(0, 1, 7)).getValue(DoorBlock.HALF) == DoubleBlockHalf.UPPER
                && scene.visualState(pos(0, 0, 7)).getValue(DoorBlock.FACING) == Direction.EAST, "door state preservation");
        require(scene.visualState(pos(1, 0, 7)).getValue(TrapDoorBlock.OPEN), "trapdoor state preservation");
        var onePane = cells.stream().filter(cell -> cell.position().equals(pos(-2, 0, 0))).toList();
        scene.select(onePane);
        require(scene.visualState(pos(-2, 0, 0)).getValue(IronBarsBlock.EAST), "hidden neighbors retain connection");
        var substituted = PreviewRenderer.bake(cells, Map.of(pos(-1, 0, 0), Blocks.AIR.defaultBlockState()));
        require(!substituted.visualState(pos(-2, 0, 0)).getValue(IronBarsBlock.EAST), "visual substitution updates neighbors");
        require(scene.visualState(pos(-2, 0, 0)).getValue(IronBarsBlock.EAST), "substitution leaves existing scene intact");

        var liquid = definitions.get(LIQUID).variants().getFirst().cells();
        var fluidScene = PreviewRenderer.bake(liquid);
        for (int z : List.of(0, 2)) {
            var origin = pos(-1, 0, z);
            var isolated = PreviewRenderer.bake(liquid.stream().filter(cell -> cell.position().equals(origin)).toList());
            require(fluidScene.fluidFaces(origin) > 0 && fluidScene.fluidFaces(origin) < isolated.fluidFaces(origin),
                    "connected liquid culls shared faces at " + origin);
        }
        require(!fluidScene.visualState(pos(2, 0, 0)).getFluidState().isSource(), "flowing water kept its level");
        if (net.neoforged.fml.ModList.get().isLoaded("mekanism")) {
            var brine = pos(0, 0, 1);
            var isolated = PreviewRenderer.bake(liquid.stream().filter(cell -> cell.position().equals(brine)).toList());
            require(fluidScene.fluidFaces(brine) > 0 && fluidScene.fluidFaces(brine) < isolated.fluidFaces(brine),
                    "Mekanism brine renders and culls internal faces");
        }
        var wet = definitions.get(WET).variants().getFirst().cells();
        var wetScene = PreviewRenderer.bake(wet);
        for (int x = 0; x < 4; x++) {
            require(wetScene.visualState(pos(x, 0, 1)).getValue(BlockStateProperties.WATERLOGGED), "waterlogged property " + x);
        }
        int wetFaces = wetScene.fluidFaces(pos(0, 0, 1));
        require(wetFaces > 0, "waterlogged pane emitted liquid geometry");
        wetScene.select(wet.stream().filter(cell -> cell.position().getY() == 0).toList());
        require(wetScene.fluidFaces(pos(0, 0, 1)) >= wetFaces, "slice kept waterlogged geometry");
        var tank = base();
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) {
                add(tank, x, -1, z, Blocks.STONE);
                add(tank, x, 0, z, Blocks.WATER);
                add(tank, x, 1, z, Blocks.WATER);
            }
        }
        var cutaway = PreviewRenderer.bake(tank);
        var center = pos(0, 0, 0);
        require(cutaway.fluidFaces(center) == 0, "enclosed center water has no exposed faces");
        var lower = tank.stream().filter(cell -> cell.position().getY() <= 0).toList();
        cutaway.select(lower);
        int exposed = cutaway.fluidFaces(center);
        require(exposed > 0 && exposed == PreviewRenderer.bake(lower).fluidFaces(center),
                "hiding only the upper water creates the lower center's top face");
        cutaway.select(tank);
        require(cutaway.fluidFaces(center) == 0, "full tank culls the restored neighbor again");
        cutaway.select(new ArrayList<>(lower));
        require(cutaway.fluidFaces(center) == exposed && cutaway.fluidFaces(center.above()) == 0,
                "returning to the cutaway restores its water surface");
        MultiblockViewer.LOG.info("MBV RENDER CHECK: {} valid fixtures, {} ms for cold bake and assertions",
                4, (System.nanoTime() - start) / 1_000_000);
    }

    private static BlockPos pos(int x, int y, int z) {
        return new BlockPos(x, y, z);
    }

    static void verifyWashingTrough(MultiblockVariant variant) {
        WashingTroughFixture.verify(variant);
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("mbv_verification", path);
    }

    private static void require(boolean condition, String reason) {
        if (!condition) {
            throw new AssertionError(reason);
        }
    }
}
