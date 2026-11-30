package io.github.yiaex.multiblockviewer.materials;

import io.github.yiaex.multiblockviewer.api.MultiblockCell;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.PitcherCropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.BED_PART;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.DOUBLE_BLOCK_HALF;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;

/** A material placement can occupy several cells. Every cell keeps its own geometry and coordinates. */
public final class PlacementLayout {
    public record Placement(MultiblockCell anchor, List<MultiblockCell> cells) {}

    private record BedPair(MultiblockCell foot, MultiblockCell head, Direction facing, int priority) {}

    private final List<MultiblockCell> cells;
    private final Map<BlockPos, BlockState> visualStates = new HashMap<>();
    private final Map<BlockPos, Placement> placementsByPosition = new HashMap<>();
    private final List<Placement> placements = new ArrayList<>();

    private PlacementLayout(List<MultiblockCell> cells) {
        this.cells = List.copyOf(cells);
    }

    public static PlacementLayout resolve(List<MultiblockCell> cells) {
        var layout = new PlacementLayout(cells);
        Map<BlockPos, MultiblockCell> positions = new HashMap<>();
        cells.forEach(cell -> positions.put(cell.position(), cell));
        layout.groupDeclared(cells, positions);
        layout.groupBeds(cells, positions);
        layout.groupVertical(cells, positions);
        for (var cell : cells) {
            if (layout.available(cell)) {
                layout.group(cell, List.of(cell));
            }
        }
        return layout;
    }

    public List<MultiblockCell> cells() {
        return cells;
    }

    public List<Placement> placements() {
        return List.copyOf(placements);
    }

    public Placement placement(BlockPos pos) {
        return placementsByPosition.get(pos);
    }

    public BlockState visualState(MultiblockCell cell) {
        return visualStates.getOrDefault(cell.position(), cell.state());
    }

    private void groupDeclared(List<MultiblockCell> cells, Map<BlockPos, MultiblockCell> positions) {
        var byAnchor = new LinkedHashMap<BlockPos, List<MultiblockCell>>();
        for (var cell : cells) {
            var key = cell.placementAnchor();
            if (key != null && positions.containsKey(key)) {
                byAnchor.computeIfAbsent(key, ignored -> new ArrayList<>()).add(cell);
            }
        }
        // An anchor may name itself or omit its own metadata. Chained/conflicting anchors stay independent.
        byAnchor.forEach((pos, members) -> {
            var anchor = positions.get(pos);
            if (available(anchor) && (anchor.placementAnchor() == null || pos.equals(anchor.placementAnchor()))) {
                var group = new ArrayList<MultiblockCell>();
                group.add(anchor);
                members.stream().filter(member -> member != anchor && available(member)).forEach(group::add);
                group(anchor, group);
            }
        });
    }

    private void groupBeds(List<MultiblockCell> cells, Map<BlockPos, MultiblockCell> positions) {
        var candidates = new ArrayList<BedPair>();
        for (var foot : cells) {
            var state = foot.state();
            if (!available(foot) || !isBed(state)) {
                continue;
            }
            for (var facing : Direction.Plane.HORIZONTAL) {
                var head = positions.get(foot.position().relative(facing));
                if (!compatible(foot, head)) {
                    continue;
                }
                var other = head.state();
                int facingMatches = (state.getValue(HORIZONTAL_FACING) == facing ? 1 : 0)
                        + (other.getValue(HORIZONTAL_FACING) == facing ? 1 : 0);
                if (state.getValue(BED_PART) == BedPart.FOOT && other.getValue(BED_PART) == BedPart.HEAD
                        && facingMatches > 0) {
                    candidates.add(new BedPair(foot, head, facing, 2 - facingMatches));
                } else if (state.getValue(BED_PART) == other.getValue(BED_PART) && facingMatches == 2) {
                    candidates.add(new BedPair(foot, head, facing, 2));
                }
            }
        }
        candidates.sort(Comparator.comparingInt(BedPair::priority)
                .thenComparing(pair -> pair.facing().getAxisDirection() == Direction.AxisDirection.NEGATIVE
                        ? pair.head().position() : pair.foot().position()));
        for (var pair : candidates) {
            if (available(pair.foot()) && available(pair.head())) {
                bed(pair.foot(), pair.head(), pair.facing());
            }
        }

        // Default states can face across the footprint. In the remaining groups,
        // only apply pairings forced by adjacency when the entire group can be paired.
        var pending = new LinkedHashSet<>(cells.stream()
                .filter(cell -> available(cell) && isBed(cell.state())).toList());
        while (!pending.isEmpty()) {
            var component = new ArrayList<MultiblockCell>();
            var start = pending.getFirst();
            pending.remove(start);
            component.add(start);
            for (int index = 0; index < component.size(); index++) {
                for (var neighbor : bedNeighbors(component.get(index), positions)) {
                    if (pending.remove(neighbor)) {
                        component.add(neighbor);
                    }
                }
            }
            var unmatched = new LinkedHashSet<>(component);
            var forced = new ArrayList<BedPair>();
            // An interior cell can become an endpoint after a later cell was paired.
            int previousSize;
            do {
                previousSize = unmatched.size();
                for (var cell : component) {
                    if (!unmatched.contains(cell)) {
                        continue;
                    }
                    var neighbors = bedNeighbors(cell, positions).stream().filter(unmatched::contains).toList();
                    if (neighbors.size() == 1) {
                        var other = neighbors.getFirst();
                        unmatched.remove(cell);
                        unmatched.remove(other);
                        forced.add(inferBed(cell, other));
                    }
                }
            } while (unmatched.size() < previousSize);
            if (unmatched.isEmpty()) {
                forced.forEach(pair -> bed(pair.foot(), pair.head(), pair.facing()));
            }
        }
    }

    private List<MultiblockCell> bedNeighbors(MultiblockCell cell, Map<BlockPos, MultiblockCell> positions) {
        var result = new ArrayList<MultiblockCell>(4);
        for (var direction : Direction.Plane.HORIZONTAL) {
            var neighbor = positions.get(cell.position().relative(direction));
            if (compatible(cell, neighbor)) {
                result.add(neighbor);
            }
        }
        return result;
    }

    private static BedPair inferBed(MultiblockCell first, MultiblockCell second) {
        boolean firstIsHead = first.state().getValue(BED_PART) == BedPart.HEAD
                && second.state().getValue(BED_PART) == BedPart.FOOT;
        var foot = firstIsHead ? second : first;
        var head = firstIsHead ? first : second;
        var facing = Direction.fromDelta(head.position().getX() - foot.position().getX(), 0,
                head.position().getZ() - foot.position().getZ());
        return new BedPair(foot, head, facing, 0);
    }

    private static boolean isBed(BlockState state) {
        return state.hasProperty(BED_PART) && state.hasProperty(HORIZONTAL_FACING);
    }

    private void bed(MultiblockCell foot, MultiblockCell head, Direction facing) {
        visualStates.put(foot.position(), foot.state().setValue(BED_PART, BedPart.FOOT).setValue(HORIZONTAL_FACING, facing));
        visualStates.put(head.position(), head.state().setValue(BED_PART, BedPart.HEAD).setValue(HORIZONTAL_FACING, facing));
        group(foot, List.of(foot, head));
    }

    private void groupVertical(List<MultiblockCell> cells, Map<BlockPos, MultiblockCell> positions) {
        var vertical = cells.stream().filter(cell -> isVertical(cell.state()))
                .sorted(Comparator.comparing(MultiblockCell::position)).toList();
        for (var lower : vertical) {
            var upper = positions.get(lower.position().above());
            if (available(lower) && compatible(lower, upper) && isVertical(upper.state())
                    && lower.state().getValue(DOUBLE_BLOCK_HALF) == DoubleBlockHalf.LOWER
                    && upper.state().getValue(DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER) {
                vertical(lower, upper);
            }
        }
        for (var lower : vertical) {
            var upper = positions.get(lower.position().above());
            if (available(lower) && compatible(lower, upper) && isVertical(upper.state())
                    && lower.state().getValue(DOUBLE_BLOCK_HALF) == upper.state().getValue(DOUBLE_BLOCK_HALF)) {
                vertical(lower, upper);
            }
        }
    }

    private static boolean isVertical(BlockState state) {
        // Young pitcher crops occupy one cell even though their block has a half property.
        return state.hasProperty(DOUBLE_BLOCK_HALF)
                && (!(state.getBlock() instanceof PitcherCropBlock) || state.getValue(PitcherCropBlock.AGE) >= 3);
    }

    private void vertical(MultiblockCell lower, MultiblockCell upper) {
        var bottom = lower.state().setValue(DOUBLE_BLOCK_HALF, DoubleBlockHalf.LOWER);
        var top = upper.state().setValue(DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER);
        if (bottom.getBlock() instanceof DoorBlock) {
            top = top.setValue(DoorBlock.FACING, bottom.getValue(DoorBlock.FACING))
                    .setValue(DoorBlock.HINGE, bottom.getValue(DoorBlock.HINGE))
                    .setValue(DoorBlock.OPEN, bottom.getValue(DoorBlock.OPEN))
                    .setValue(DoorBlock.POWERED, bottom.getValue(DoorBlock.POWERED));
        }
        visualStates.put(lower.position(), bottom);
        visualStates.put(upper.position(), top);
        group(lower, List.of(lower, upper));
    }

    private boolean compatible(MultiblockCell first, MultiblockCell second) {
        return second != null && available(second) && second.state().is(first.state().getBlock())
                && second.role() != MultiblockCell.Role.CONTROLLER && first.role() != MultiblockCell.Role.CONTROLLER;
    }

    private boolean available(MultiblockCell cell) {
        return !placementsByPosition.containsKey(cell.position());
    }

    private void group(MultiblockCell anchor, List<MultiblockCell> cells) {
        var placement = new Placement(anchor, List.copyOf(cells));
        placements.add(placement);
        for (var cell : cells) {
            placementsByPosition.put(cell.position(), placement);
        }
    }
}
