package io.github.yiaex.multiblockviewer.api;

import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

public record MultiblockController(BlockPos position, Direction facing) {
    public MultiblockController {
        position = position.immutable();
        Objects.requireNonNull(facing);
    }
}
