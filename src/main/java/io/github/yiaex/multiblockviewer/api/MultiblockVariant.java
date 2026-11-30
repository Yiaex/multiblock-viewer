package io.github.yiaex.multiblockviewer.api;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

public record MultiblockVariant(String id, Component name, MultiblockController controller,
                                List<MultiblockCell> cells, Component stage, List<Component> details) {
    public MultiblockVariant {
        Objects.requireNonNull(id);
        Objects.requireNonNull(name);
        Objects.requireNonNull(controller);
        Objects.requireNonNull(stage);
        cells = List.copyOf(cells);
        details = List.copyOf(details);
        var positions = new HashSet<BlockPos>();
        boolean foundController = false;
        for (var cell : cells) {
            if (!positions.add(cell.position())) {
                throw new IllegalArgumentException("Duplicate position " + cell.position());
            }
            if (cell.role() == MultiblockCell.Role.CONTROLLER) {
                if (!controller.position().equals(cell.position()) || cell.state().isAir()) {
                    throw new IllegalArgumentException("Invalid controller position or state");
                }
                foundController = true;
            }
        }
        if (!foundController) {
            throw new IllegalArgumentException("No controller cell");
        }
    }
}
