package io.github.yiaex.multiblockviewer.mixin;

import appeng.api.config.Actionable;
import appeng.api.crafting.IPatternDetails;
import appeng.api.networking.crafting.ICraftingProvider;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.KeyCounter;
import appeng.me.cluster.implementations.CraftingCPUCluster;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.yiaex.multiblockviewer.adapters.ae2.DirectDispatchProvider;
import io.github.yiaex.multiblockviewer.adapters.ae2.DispatchCpu;
import io.github.yiaex.multiblockviewer.adapters.ae2.DispatchJobs;
import net.minecraft.core.GlobalPos;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "appeng.crafting.execution.CraftingCpuLogic", remap = false)
abstract class CraftingCpuLogicMixin implements DispatchCpu {
    @Shadow @Final private CraftingCPUCluster cluster;

    @WrapOperation(method = "executeCrafting", at = @At(value = "INVOKE",
            target = "Lappeng/api/networking/crafting/ICraftingProvider;pushPattern(Lappeng/api/crafting/IPatternDetails;[Lappeng/api/stacks/KeyCounter;)Z"))
    private boolean mbv$trackDispatch(ICraftingProvider provider, IPatternDetails pattern, KeyCounter[] inputs,
                                      Operation<Boolean> original) {
        if (!DispatchJobs.isRequest(pattern.getPrimaryOutput().what())) {
            return original.call(provider, pattern, inputs);
        }
        var parts = cluster.getBlockEntities();
        return provider instanceof DirectDispatchProvider direct && parts.hasNext()
                && DispatchJobs.push(GlobalPos.of(cluster.getLevel().dimension(), parts.next().getBlockPos()),
                        this, direct, pattern, inputs);
    }

    @Inject(method = "insert", at = @At("HEAD"), cancellable = true)
    private void mbv$requireDeliveredMaterials(AEKey key, long amount, Actionable mode, CallbackInfoReturnable<Long> callback) {
        if (DispatchJobs.isRequest(key) && !DispatchJobs.ownsCredit(this, key)) {
            callback.setReturnValue(0L);
        }
    }
}
