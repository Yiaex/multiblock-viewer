package io.github.yiaex.multiblockviewer.mixin;

import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.material.FlowingFluid;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(FlowingFluid.class)
public interface PreviewFlowingFluidAccessor {
    @Invoker("getDropOff")
    int multiblockViewer$getDropOff(LevelReader level);
}
