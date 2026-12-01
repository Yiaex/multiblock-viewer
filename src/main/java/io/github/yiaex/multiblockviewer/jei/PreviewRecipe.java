package io.github.yiaex.multiblockviewer.jei;

import io.github.yiaex.multiblockviewer.api.MultiblockCell;
import io.github.yiaex.multiblockviewer.api.MultiblockCell.Role;
import io.github.yiaex.multiblockviewer.api.MultiblockDefinition;
import io.github.yiaex.multiblockviewer.api.MultiblockMaterialRule.Alternative;
import io.github.yiaex.multiblockviewer.api.MultiblockVariant;
import io.github.yiaex.multiblockviewer.discovery.Discovery;
import io.github.yiaex.multiblockviewer.materials.MaterialList;
import io.github.yiaex.multiblockviewer.materials.MaterialList.FluidLine;
import io.github.yiaex.multiblockviewer.materials.MaterialList.ItemLine;
import io.github.yiaex.multiblockviewer.materials.PlacementLayout;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackLinkedSet;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.fluids.FluidStack;

final class PreviewRecipe {
    record Pattern(MultiblockVariant variant, AABB bounds, PlacementLayout layout, List<MaterialList.Line> materials) {
        Pattern(MultiblockVariant variant) {
            this(variant, PlacementLayout.resolve(variant.cells()));
        }

        private Pattern(MultiblockVariant variant, PlacementLayout layout) {
            this(variant, boundsOf(variant.cells()), layout, MaterialList.count(layout));
        }

        FluidLine fluidAt(MultiblockCell cell) {
            for (var line : materials) {
                if (line instanceof FluidLine fluid && fluid.cells().contains(cell)) {
                    return fluid;
                }
            }
            return null;
        }

        private static AABB boundsOf(List<MultiblockCell> cells) {
            AABB bounds = new AABB(cells.getFirst().position());
            for (int i = 1; i < cells.size(); i++) {
                bounds = bounds.minmax(new AABB(cells.get(i).position()));
            }
            return bounds;
        }

        MultiblockCell controller() {
            return variant.cells().stream().filter(cell -> cell.role() == Role.CONTROLLER).findFirst().orElseThrow();
        }
    }

    private final Discovery.Entry entry;
    final List<Pattern> patterns;
    final List<ItemStack> inputs;
    final List<FluidStack> fluidInputs;
    int variation;
    int layer;
    float yaw;
    float pitch;
    float zoom;
    boolean layered;
    Role highlight;
    boolean isolate;
    MultiblockCell selected;
    boolean inspector;
    int page;
    private List<MultiblockCell> visible;
    private Map<BlockPos, BlockState> replacements = Map.of();

    PreviewRecipe(Discovery.Entry entry) {
        this.entry = entry;
        patterns = entry.definition().variants().stream().map(Pattern::new).toList();
        Set<ItemStack> ingredients = ItemStackLinkedSet.createTypeAndComponentsSet();
        var fluids = new LinkedHashMap<Fluid, FluidStack>();
        for (var pattern : patterns) {
            for (var line : pattern.materials()) {
                switch (line) {
                    case ItemLine item -> ingredients.add(new ItemStack(item.item()));
                    case FluidLine fluid -> fluids.computeIfAbsent(fluid.fluid(), ignored -> fluid.stack());
                }
            }
            for (var cell : pattern.variant().cells()) {
                for (var alternative : cell.rule().alternatives()) {
                    ingredients.add(alternative.item());
                }
            }
        }
        inputs = List.copyOf(ingredients);
        fluidInputs = List.copyOf(fluids.values());
        reset();
    }

    MultiblockDefinition definition() {
        return entry.definition();
    }

    boolean fromMiAdapter() {
        return entry.fromMiAdapter();
    }

    Pattern pattern() {
        return patterns.get(variation);
    }

    List<MultiblockCell> visible() {
        if (visible == null) {
            visible = pattern().variant().cells().stream().filter(this::isVisible).toList();
        }
        return visible;
    }

    private boolean isVisible(MultiblockCell cell) {
        return (!cell.state().isAir() || !cell.previewFluid().isEmpty() || !cell.rule().alternatives().isEmpty())
                && (!layered || cell.position().getY() == layer)
                && (!isolate || highlight == null || matchesHighlight(cell));
    }

    boolean matchesHighlight(MultiblockCell cell) {
        return highlight == null || cell.role() == highlight;
    }

    void invalidateScene() {
        visible = null;
    }

    Map<BlockPos, BlockState> replacements() {
        return replacements;
    }

    private Map<BlockPos, BlockState> alternativeStates(MultiblockCell cell, Alternative alternative) {
        if (alternative.previewState() == null) {
            return Map.of();
        }
        var placement = pattern().layout().placement(cell.position());
        if (placement.cells().size() == 1) {
            return Map.of(cell.position(), alternative.previewState());
        }
        var candidates = new ArrayList<MultiblockCell>();
        for (var part : placement.cells()) {
            var choice = part == cell ? alternative : part.rule().alternatives().stream()
                    .filter(candidate -> candidate.previewState() != null
                            && ItemStack.isSameItemSameComponents(candidate.item(), alternative.item()))
                    .findFirst().orElse(null);
            if (choice == null) {
                return Map.of();
            }
            candidates.add(new MultiblockCell(part.position(), choice.previewState(), part.role(), part.rule()));
        }
        var layout = PlacementLayout.resolve(candidates);
        if (layout.placements().size() != 1) {
            return Map.of();
        }
        var states = new HashMap<BlockPos, BlockState>();
        candidates.forEach(part -> states.put(part.position(), layout.visualState(part)));
        return states;
    }

    boolean canPreview(MultiblockCell cell, Alternative alternative) {
        return !alternativeStates(cell, alternative).isEmpty();
    }

    boolean replace(MultiblockCell cell, Alternative alternative) {
        var states = alternative == null ? Map.<BlockPos, BlockState>of() : alternativeStates(cell, alternative);
        if (alternative != null && states.isEmpty()) {
            return false;
        }
        var changed = new HashMap<>(replacements);
        if (alternative == null || changed.entrySet().containsAll(states.entrySet())) {
            pattern().layout().placement(cell.position()).cells().forEach(part -> changed.remove(part.position()));
        } else {
            changed.putAll(states);
        }
        replacements = Map.copyOf(changed);
        invalidateScene();
        return true;
    }

    boolean selectedPlacement(MultiblockCell cell) {
        var layout = pattern().layout();
        return selected != null && layout.placement(selected.position()) == layout.placement(cell.position());
    }

    void reset() {
        yaw = 145;
        pitch = 28;
        zoom = 1;
        all();
        highlight = null;
        isolate = false;
        invalidateScene();
    }

    void all() {
        layered = false;
        layer = pattern().variant().controller().position().getY();
        invalidateScene();
    }

    void stepLayer(int step) {
        layered = true;
        var bounds = pattern().bounds();
        layer = Mth.clamp(layer + step, (int) bounds.minY, (int) bounds.maxY - 1);
        invalidateScene();
    }

    void toggleLayer() {
        layered = !layered;
        invalidateScene();
    }

    void changeVariant(int delta) {
        variation = Math.floorMod(variation + delta, patterns.size());
        replacements = Map.of();
        selected = inspector ? pattern().controller() : null;
        page = 0;
        reset();
    }

    void changeHighlight(int delta) {
        Role[] choices = { Role.CONTROLLER, Role.HATCH, Role.CASING, Role.SPECIAL, Role.STRUCTURAL };
        int index = java.util.Arrays.asList(choices).indexOf(highlight) + 1;
        int next = Math.floorMod(index + delta, choices.length + 1);
        highlight = next == 0 ? null : choices[next - 1];
        if (highlight == null) {
            isolate = false;
        }
        invalidateScene();
    }

    void scale(double change) {
        zoom = Mth.clamp((float) (zoom * Math.pow(1.14, change)), 0.45f, 4);
    }

    void selectInView(MultiblockCell hit) {
        if (hit == null || selectedPlacement(hit)) {
            selected = null;
            if (inspector) {
                tab(false);
            }
        } else {
            selected = hit;
            tab(true);
        }
    }

    void tab(boolean showInspector) {
        inspector = showInspector;
        page = 0;
        if (inspector && selected == null) {
            selected = pattern().controller();
        }
    }

    void reveal(BlockPos pos) {
        if (layered) {
            layer = pos.getY();
        }
        if (selected != null && !matchesHighlight(selected)) {
            isolate = false;
        }
        invalidateScene();
    }
}
