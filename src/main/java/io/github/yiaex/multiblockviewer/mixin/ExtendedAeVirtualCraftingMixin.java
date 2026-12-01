package io.github.yiaex.multiblockviewer.mixin;

import appeng.api.crafting.IPatternDetails;
import appeng.api.networking.IManagedGridNode;
import io.github.yiaex.multiblockviewer.adapters.ae2.DispatchJobs;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "com.extendedae_plus.util.VirtualCraftingHelper", remap = false)
abstract class ExtendedAeVirtualCraftingMixin {
    @Inject(method = "executeVirtualCompletion", at = @At("HEAD"), cancellable = true, require = 0)
    private static void mbv$waitForDelivery(IManagedGridNode node, IPatternDetails pattern, @Coerce Object handler,
                                            CallbackInfo callback) {
        if (DispatchJobs.isRequest(pattern.getPrimaryOutput().what())) {
            callback.cancel();
        }
    }
}
