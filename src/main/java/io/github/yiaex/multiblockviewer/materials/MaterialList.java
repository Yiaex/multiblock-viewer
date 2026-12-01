package io.github.yiaex.multiblockviewer.materials;

import io.github.yiaex.multiblockviewer.api.MultiblockCell;
import io.github.yiaex.multiblockviewer.api.MultiblockCell.Role;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.CandleBlock;
import net.minecraft.world.level.block.PinkPetalsBlock;
import net.minecraft.world.level.block.SeaPickleBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.TurtleEggBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.FluidType;

public final class MaterialList {
    public sealed interface Line permits ItemLine, FluidLine {
        List<MultiblockCell> cells();
    }

    public record ItemLine(Item item, int count, int flexible, List<MultiblockCell> cells) implements Line {}

    public record FluidLine(Fluid fluid, int sources, int flowing, List<MultiblockCell> cells) implements Line {
        public FluidStack stack() {
            return new FluidStack(fluid, FluidType.BUCKET_VOLUME);
        }
    }

    private static final class ItemTotal {
        final List<MultiblockCell> anchors = new ArrayList<>();
        int count;
        int flexible;

        void add(PlacementLayout.Placement placement) {
            anchors.add(placement.anchor());
            int quantity = placementQuantity(placement.anchor().state());
            count += quantity;
            if (placement.anchor().rule().alternatives().stream()
                    .anyMatch(alternative -> placement.cells().stream().allMatch(cell -> cell.rule().alternatives().stream()
                            .anyMatch(candidate -> ItemStack.isSameItemSameComponents(candidate.item(), alternative.item()))))) {
                flexible += quantity;
            }
        }
    }

    private static final class FluidTotal {
        final List<MultiblockCell> cells = new ArrayList<>();
        int sources;
    }

    private MaterialList() {}

    private static int placementQuantity(BlockState state) {
        return switch (state.getBlock()) {
            case CandleBlock candle -> state.getValue(CandleBlock.CANDLES);
            case SeaPickleBlock pickle -> state.getValue(SeaPickleBlock.PICKLES);
            case TurtleEggBlock egg -> state.getValue(TurtleEggBlock.EGGS);
            case PinkPetalsBlock petals -> state.getValue(PinkPetalsBlock.AMOUNT);
            case SnowLayerBlock snow -> state.getValue(SnowLayerBlock.LAYERS);
            default -> state.hasProperty(BlockStateProperties.SLAB_TYPE)
                    && state.getValue(BlockStateProperties.SLAB_TYPE) == SlabType.DOUBLE ? 2 : 1;
        };
    }

    public static List<Line> count(List<MultiblockCell> cells) {
        return count(PlacementLayout.resolve(cells));
    }

    public static List<Line> count(PlacementLayout layout) {
        var byItem = new LinkedHashMap<Item, ItemTotal>();
        for (var placement : layout.placements()) {
            var state = placement.anchor().state();
            Item item = state.getBlock().asItem();
            if (!state.isAir() && item != Items.AIR) {
                byItem.computeIfAbsent(item, ignored -> new ItemTotal()).add(placement);
            }
        }

        var byFluid = new LinkedHashMap<Fluid, FluidTotal>();
        for (var cell : layout.cells()) {
            var fluid = cell.fluidOverride() == null ? layout.visualState(cell).getFluidState() : cell.fluidOverride();
            if (!fluid.isEmpty()) {
                var total = byFluid.computeIfAbsent(sourceType(fluid.getType()), ignored -> new FluidTotal());
                total.cells.add(cell);
                if (fluid.isSource()) {
                    total.sources++;
                }
            }
        }

        var lines = new ArrayList<Line>();
        byItem.entrySet().stream().map(entry -> {
            var total = entry.getValue();
            return new ItemLine(entry.getKey(), total.count, total.flexible, List.copyOf(total.anchors));
        }).sorted(Comparator.comparing((ItemLine line) -> line.cells().stream()
                .noneMatch(cell -> cell.role() == Role.CONTROLLER)).thenComparing(ItemLine::count, Comparator.reverseOrder()))
                .forEach(lines::add);
        byFluid.forEach((fluid, total) ->
                lines.add(new FluidLine(fluid, total.sources, total.cells.size() - total.sources, List.copyOf(total.cells))));
        return List.copyOf(lines);
    }

    private static Fluid sourceType(Fluid fluid) {
        return fluid instanceof FlowingFluid flowing ? flowing.getSource() : fluid;
    }
}
