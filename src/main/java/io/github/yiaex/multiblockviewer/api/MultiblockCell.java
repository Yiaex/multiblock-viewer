package io.github.yiaex.multiblockviewer.api;

import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.neoforged.neoforge.client.model.data.ModelData;

public record MultiblockCell(BlockPos position, BlockState state, Role role, MultiblockMaterialRule rule,
                             ModelData modelData, FluidState fluidOverride, BlockPos placementAnchor) {
    public enum Role {
        CONTROLLER(0xfff6c65d),
        HATCH(0xff57dccc),
        CASING(0xff9fb2ff),
        SPECIAL(0xfff387cb),
        STRUCTURAL(0xffa9e390);

        private final int color;

        Role(int color) {
            this.color = color;
        }

        public int color() {
            return color;
        }
    }

    public MultiblockCell {
        position = position.immutable();
        placementAnchor = placementAnchor == null ? null : placementAnchor.immutable();
        Objects.requireNonNull(state);
        Objects.requireNonNull(role);
        Objects.requireNonNull(rule);
        Objects.requireNonNull(modelData);
    }

    public MultiblockCell(BlockPos position, BlockState state, Role role, MultiblockMaterialRule rule) {
        this(position, state, role, rule, ModelData.EMPTY);
    }

    public MultiblockCell(BlockPos position, BlockState state, Role role, MultiblockMaterialRule rule, ModelData modelData) {
        this(position, state, role, rule, modelData, null);
    }

    public MultiblockCell(BlockPos position, BlockState state, Role role, MultiblockMaterialRule rule,
                          ModelData modelData, FluidState fluidOverride) {
        this(position, state, role, rule, modelData, fluidOverride, null);
    }

    public FluidState previewFluid() {
        return fluidOverride == null ? state.getFluidState() : fluidOverride;
    }
}
