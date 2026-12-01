package io.github.yiaex.multiblockviewer.mixin;

import appeng.parts.CableBusContainer;
import io.github.yiaex.multiblockviewer.adapters.ae2.DispatchRemoval;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "appeng.parts.CableBusContainer", remap = false)
abstract class ProviderPartRemovalMixin {
    @Inject(method = "removePartWithoutUpdates", at = @At("HEAD"))
    private void mbv$settleRemovedPart(Direction side, CallbackInfo callback) {
        var bus = (CableBusContainer) (Object) this;
        if (side != null && bus.isInWorld() && bus.getBlockEntity().getLevel() instanceof ServerLevel level) {
            DispatchRemoval.notifyHolder(level, bus.getPart(side));
        }
    }
}
