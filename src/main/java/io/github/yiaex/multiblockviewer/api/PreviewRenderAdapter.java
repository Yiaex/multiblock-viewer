package io.github.yiaex.multiblockviewer.api;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;

/** A client renderer for one registered block. All inputs describe a detached preview. */
public interface PreviewRenderAdapter {
    /** Resolve visual properties after ordinary neighbor connections have been computed. */
    default BlockState resolveState(BlockAndTintGetter view, BlockPos pos, BlockState state) {
        return state;
    }

    /** Supply a visual fluid state when it lives outside of the block's state. */
    default FluidState resolveFluid(BlockAndTintGetter view, BlockPos pos, BlockState state, FluidState fluid) {
        return fluid;
    }

    default BlockEntity createBlockEntity(BlockAndTintGetter view, BlockPos pos, BlockState state) {
        return state.hasBlockEntity() && state.getBlock() instanceof EntityBlock factory
                ? factory.newBlockEntity(pos, state) : null;
    }

    /** A successful draw returns true. Returning false continues with the normal fallback chain. */
    default boolean renderSpecial(BlockAndTintGetter view, BlockPos pos, BlockState state, BlockEntity entity,
                                  PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        return false;
    }
}
