package io.github.yiaex.multiblockviewer.mixin;

import appeng.blockentity.networking.CableBusBlockEntity;
import io.github.yiaex.multiblockviewer.adapters.ae2.DispatchRemoval;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "appeng.block.AEBaseEntityBlock", remap = false)
abstract class ProviderBlockRemovalMixin {
    @Inject(method = "onRemove", at = @At("HEAD"))
    private void mbv$settleRemovedProviders(BlockState previous, Level level, BlockPos pos, BlockState next,
                                           boolean movedByPiston, CallbackInfo callback) {
        if (!(level instanceof ServerLevel server) || next.is(previous.getBlock())) {
            return;
        }
        var entity = level.getBlockEntity(pos);
        if (entity instanceof CableBusBlockEntity bus) {
            for (var side : Direction.values()) {
                DispatchRemoval.notifyHolder(server, bus.getPart(side));
            }
        } else {
            DispatchRemoval.notifyHolder(server, entity);
        }
    }
}
