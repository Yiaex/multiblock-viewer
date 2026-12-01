package io.github.yiaex.multiblockviewer.mixin;

import appeng.api.networking.crafting.ICraftingProvider;
import cn.dancingsnow.neoecoae.grid.crafting.execution.dispatch.ECOCraftingDispatchRequest;
import io.github.yiaex.multiblockviewer.adapters.ae2.DispatchJobs;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "cn.dancingsnow.neoecoae.grid.crafting.execution.dispatch.ECOProcessingPatternDispatcher", remap = false)
abstract class EcoProcessingPatternDispatcherMixin {
    @Inject(method = "supportsScaledDispatchCached", at = @At("HEAD"), cancellable = true)
    private void mbv$requireIndividualDispatch(ECOCraftingDispatchRequest dispatch, ICraftingProvider provider,
                                               CallbackInfoReturnable<Boolean> result) {
        // Neo ECO may still scale an AE2LT provider batch when blocking is enabled.
        if (DispatchJobs.isRequest(dispatch.pattern().getPrimaryOutput().what())) {
            result.setReturnValue(false);
        }
    }
}
