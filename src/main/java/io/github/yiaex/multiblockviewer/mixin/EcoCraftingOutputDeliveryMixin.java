package io.github.yiaex.multiblockviewer.mixin;

import appeng.api.config.Actionable;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEKey;
import appeng.api.storage.MEStorage;
import cn.dancingsnow.neoecoae.api.me.output.ECOCraftingOutputClaimRequest;
import cn.dancingsnow.neoecoae.api.me.output.ECOCraftingOutputClaimResult;
import cn.dancingsnow.neoecoae.grid.crafting.execution.cpu.ECOCraftingCPULogic;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.yiaex.multiblockviewer.adapters.ae2.DispatchCpu;
import io.github.yiaex.multiblockviewer.adapters.ae2.DispatchJobs;
import java.math.BigInteger;
import java.util.UUID;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "cn.dancingsnow.neoecoae.grid.crafting.execution.output.ECOCraftingOutputDelivery", remap = false)
abstract class EcoCraftingOutputDeliveryMixin {
    @Shadow @Final private ECOCraftingCPULogic host;

    @Inject(method = "insertForJob", at = @At("HEAD"), cancellable = true)
    private void mbv$rejectPhysicalReceipt(UUID job, AEKey key, long amount, Actionable mode,
                                           CallbackInfoReturnable<Long> result) {
        if (DispatchJobs.isRequest(key)) {
            result.setReturnValue(0L);
        }
    }

    @Inject(method = "insertExactForJob", at = @At("HEAD"), cancellable = true)
    private void mbv$rejectPhysicalExactReceipt(UUID job, AEKey key, BigInteger amount, Actionable mode,
                                                CallbackInfoReturnable<BigInteger> result) {
        if (DispatchJobs.isRequest(key)) {
            result.setReturnValue(BigInteger.ZERO);
        }
    }

    @Inject(method = "claimCraftingOutput", at = @At("HEAD"), cancellable = true)
    private void mbv$requireDeliveredMaterials(ECOCraftingOutputClaimRequest claim,
                                               CallbackInfoReturnable<ECOCraftingOutputClaimResult> result) {
        if (claim != null && (DispatchJobs.isRequest(claim.expectedKey()) || DispatchJobs.isRequest(claim.actualKey()))
                && (!DispatchJobs.ownsCredit((DispatchCpu) host, claim.expectedKey())
                        || !DispatchJobs.ownsCredit((DispatchCpu) host, claim.actualKey()))) {
            result.setReturnValue(new ECOCraftingOutputClaimResult(
                    ECOCraftingOutputClaimResult.Status.INVALID_REQUEST, claim.amount(), 0, 0, 0, 0, 0, false));
        }
    }

    @WrapOperation(method = "routeClaimedOutput", at = @At(value = "INVOKE",
            target = "Lappeng/api/storage/MEStorage;insert(Lappeng/api/stacks/AEKey;JLappeng/api/config/Actionable;Lappeng/api/networking/security/IActionSource;)J"))
    private long mbv$consumeVirtualOutput(MEStorage storage, AEKey key, long amount, Actionable action,
                                         IActionSource source, Operation<Long> original) {
        return DispatchJobs.ownsCredit((DispatchCpu) host, key)
                ? amount : original.call(storage, key, amount, action, source);
    }
}
