package io.github.yiaex.multiblockviewer.mixin;

import io.github.yiaex.multiblockviewer.adapters.ae2.DispatchJobs;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "com.extendedae_plus.util.VirtualCraftingHelper", remap = false)
abstract class ExtendedAeVirtualCraftingMixin {
    @Inject(method = "executeVirtualCompletion", at = @At("HEAD"), cancellable = true, require = 0)
    private static void mbv$waitForDelivery(CallbackInfo callback) {
        if (DispatchJobs.isTrackingDispatch()) {
            callback.cancel();
        }
    }
}
