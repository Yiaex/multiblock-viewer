package io.github.yiaex.multiblockviewer.mixin;

import appeng.api.config.Actionable;
import appeng.api.crafting.IPatternDetails;
import appeng.api.networking.crafting.ICraftingProvider;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.KeyCounter;
import appeng.crafting.execution.CraftingCpuLogic;
import appeng.me.cluster.implementations.CraftingCPUCluster;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.yiaex.multiblockviewer.adapters.ae2.DispatchJobs;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "appeng.crafting.execution.CraftingCpuLogic", remap = false)
abstract class CraftingCpuLogicMixin {
    @Shadow @Final private CraftingCPUCluster cluster;

    @WrapOperation(method = "executeCrafting", at = @At(value = "INVOKE",
            target = "Lappeng/api/networking/crafting/ICraftingProvider;pushPattern(Lappeng/api/crafting/IPatternDetails;[Lappeng/api/stacks/KeyCounter;)Z"))
    private boolean mbv$trackDispatch(ICraftingProvider provider, IPatternDetails pattern, KeyCounter[] inputs,
                                      Operation<Boolean> original) {
        return DispatchJobs.push(cluster, pattern, () -> original.call(provider, pattern, inputs));
    }

    @Inject(method = "insert", at = @At("HEAD"), cancellable = true)
    private void mbv$requireDeliveredMaterials(AEKey key, long amount, Actionable mode, CallbackInfoReturnable<Long> callback) {
        if (DispatchJobs.isRequest(key) && !DispatchJobs.ownsCredit((CraftingCpuLogic) (Object) this, key)) {
            callback.setReturnValue(0L);
        }
    }
}
