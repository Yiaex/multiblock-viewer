package io.github.yiaex.multiblockviewer.mixin;

import appeng.api.config.Actionable;
import appeng.api.networking.crafting.ICraftingLink;
import appeng.api.networking.crafting.ICraftingProvider;
import appeng.api.stacks.AEKey;
import cn.dancingsnow.neoecoae.api.me.output.ECOCraftingOutputClaimRequest;
import cn.dancingsnow.neoecoae.grid.crafting.execution.cpu.ECOCraftingCPU;
import cn.dancingsnow.neoecoae.grid.crafting.execution.dispatch.ECOCraftingDispatchRequest;
import cn.dancingsnow.neoecoae.grid.crafting.execution.output.ECOCraftingOutputDelivery;
import io.github.yiaex.multiblockviewer.adapters.ae2.DirectDispatchProvider;
import io.github.yiaex.multiblockviewer.adapters.ae2.DispatchCpu;
import io.github.yiaex.multiblockviewer.adapters.ae2.DispatchJobs;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "cn.dancingsnow.neoecoae.grid.crafting.execution.cpu.ECOCraftingCPULogic", remap = false)
abstract class EcoCraftingCpuLogicMixin implements DispatchCpu {
    @Shadow @Final public ECOCraftingCPU cpu;
    @Shadow @Final private ECOCraftingOutputDelivery outputDelivery;
    @Shadow public abstract ICraftingLink getLastLink();

    @Inject(method = "invokeNormalProvider", at = @At("HEAD"), cancellable = true)
    private void mbv$trackDispatch(ECOCraftingDispatchRequest dispatch, ICraftingProvider provider,
                                   CallbackInfoReturnable<Boolean> result) {
        var pattern = dispatch.pattern();
        if (DispatchJobs.isRequest(pattern.getPrimaryOutput().what())) {
            var owner = cpu.getOwner();
            result.setReturnValue(provider instanceof DirectDispatchProvider direct && owner != null
                    && owner.getLevel() instanceof ServerLevel level
                    && DispatchJobs.push(GlobalPos.of(level.dimension(), owner.getBlockPos()), this, direct, pattern,
                            dispatch.inputs()));
        }
    }

    @Inject(method = "insert", at = @At("HEAD"), cancellable = true)
    private void mbv$acknowledgeDispatch(AEKey key, long amount, Actionable mode, CallbackInfoReturnable<Long> result) {
        if (!DispatchJobs.isRequest(key)) {
            return;
        }
        var link = getLastLink();
        if (link == null || !DispatchJobs.ownsCredit(this, key)) {
            result.setReturnValue(0L);
            return;
        }
        // A direct claim updates the native waiting and completion state without buffering an item.
        var claim = new ECOCraftingOutputClaimRequest(link.getCraftingID(), key, key, amount, mode);
        result.setReturnValue(outputDelivery.claimCraftingOutput(claim).claimedAmount());
    }
}
