package io.github.yiaex.multiblockviewer.mixin;

import appeng.api.config.Actionable;
import appeng.api.crafting.IPatternDetails;
import appeng.api.networking.crafting.ICraftingProvider;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.KeyCounter;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.yiaex.multiblockviewer.adapters.ae2.DirectDispatchProvider;
import io.github.yiaex.multiblockviewer.adapters.ae2.DispatchCpu;
import io.github.yiaex.multiblockviewer.adapters.ae2.DispatchJobs;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.pedroksl.advanced_ae.common.cluster.AdvCraftingCPU;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "net.pedroksl.advanced_ae.common.logic.AdvCraftingCPULogic", remap = false)
abstract class AdvancedCraftingCpuLogicMixin implements DispatchCpu {
    @Shadow @Final private AdvCraftingCPU cpu;

    @WrapOperation(method = "executeCrafting", at = @At(value = "INVOKE",
            target = "Lappeng/api/networking/crafting/ICraftingProvider;pushPattern(Lappeng/api/crafting/IPatternDetails;[Lappeng/api/stacks/KeyCounter;)Z"))
    private boolean mbv$trackDispatch(ICraftingProvider provider, IPatternDetails pattern, KeyCounter[] inputs,
                                      Operation<Boolean> original) {
        if (!DispatchJobs.isRequest(pattern.getPrimaryOutput().what())) {
            return original.call(provider, pattern, inputs);
        }
        var machine = cpu.getSrc().machine().orElse(null);
        return provider instanceof DirectDispatchProvider direct && machine instanceof BlockEntity core
                && core.getLevel() instanceof ServerLevel level
                && DispatchJobs.push(GlobalPos.of(level.dimension(), core.getBlockPos()), this, direct, pattern, inputs);
    }

    @Inject(method = "insert", at = @At("HEAD"), cancellable = true)
    private void mbv$requireDeliveredMaterials(AEKey key, long amount, Actionable mode, CallbackInfoReturnable<Long> callback) {
        if (DispatchJobs.isRequest(key) && !DispatchJobs.ownsCredit(this, key)) {
            callback.setReturnValue(0L);
        }
    }
}
