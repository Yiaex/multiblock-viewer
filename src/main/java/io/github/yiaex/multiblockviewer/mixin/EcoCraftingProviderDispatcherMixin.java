package io.github.yiaex.multiblockviewer.mixin;

import cn.dancingsnow.neoecoae.grid.crafting.execution.dispatch.ECOCraftingDispatchRequest;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import io.github.yiaex.multiblockviewer.adapters.ae2.DispatchJobs;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets = "cn.dancingsnow.neoecoae.grid.crafting.execution.dispatch.ECOCraftingProviderDispatcher", remap = false)
abstract class EcoCraftingProviderDispatcherMixin {
    @ModifyExpressionValue(method = "dispatchCandidate", at = @At(value = "INVOKE",
            target = "Lcn/dancingsnow/neoecoae/integration/ae2/ECOExternalProviderBlocking;isEnabled(Lappeng/api/networking/crafting/ICraftingProvider;)Z"))
    private boolean mbv$skipUntrackedBatchDispatch(boolean blocking, @Local(argsOnly = true) ECOCraftingDispatchRequest dispatch) {
        // The blocking path bypasses batches that cannot acknowledge an individual Viewer delivery.
        return blocking || DispatchJobs.isRequest(dispatch.pattern().getPrimaryOutput().what());
    }
}
