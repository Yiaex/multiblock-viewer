package io.github.yiaex.multiblockviewer.mixin;

import appeng.api.config.Actionable;
import appeng.api.crafting.IPatternDetails;
import appeng.api.networking.crafting.ICraftingProvider;
import appeng.api.networking.energy.IEnergyService;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.KeyCounter;
import appeng.crafting.CraftingLink;
import appeng.me.service.CraftingService;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.moakiee.ae2lt.blockentity.TianshuSupercomputerControllerBlockEntity;
import com.moakiee.ae2lt.crafting.runtime.api.DeferredCraftingProvider;
import com.moakiee.ae2lt.crafting.timewheel.TimeWheelCraftingCPU;
import com.moakiee.thunderbolt.core.crafting.batch.BatchExecutor.BatchRunResult;
import com.moakiee.thunderbolt.core.crafting.batch.TickProviderDispatchSchedule;
import io.github.yiaex.multiblockviewer.adapters.ae2.DirectDispatchProvider;
import io.github.yiaex.multiblockviewer.adapters.ae2.DispatchCpu;
import io.github.yiaex.multiblockviewer.adapters.ae2.DispatchJobs;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "com.moakiee.ae2lt.crafting.timewheel.Ae2LtTimeWheelCraftingCpuLogic", remap = false)
abstract class TianshuCraftingCpuLogicMixin implements DispatchCpu {
    @Shadow @Final private TimeWheelCraftingCPU cpu;

    @Inject(method = "runBatchForTask", at = @At("HEAD"), cancellable = true)
    private void mbv$useTrackedPushes(IPatternDetails pattern, int operations, long copyBudget, CraftingService crafting,
                                     IEnergyService energy, TickProviderDispatchSchedule schedule,
                                     CallbackInfoReturnable<BatchRunResult> result) {
        if (DispatchJobs.isRequest(pattern.getPrimaryOutput().what())) {
            // The time wheel's single-provider loop records each accepted copy separately.
            result.setReturnValue(BatchRunResult.EMPTY);
        }
    }

    @WrapOperation(method = "tryPushPattern", at = @At(value = "INVOKE",
            target = "Lappeng/api/networking/crafting/ICraftingProvider;pushPattern(Lappeng/api/crafting/IPatternDetails;[Lappeng/api/stacks/KeyCounter;)Z"))
    private boolean mbv$pushDispatch(ICraftingProvider provider, IPatternDetails pattern, KeyCounter[] inputs,
                                     Operation<Boolean> original) {
        return DispatchJobs.isRequest(pattern.getPrimaryOutput().what())
                ? mbv$queueDispatch(provider, pattern, inputs) : original.call(provider, pattern, inputs);
    }

    @WrapOperation(method = "tryPushPattern", at = @At(value = "INVOKE",
            target = "Lcom/moakiee/ae2lt/crafting/runtime/api/DeferredCraftingProvider;pushPattern(Lappeng/api/crafting/IPatternDetails;[Lappeng/api/stacks/KeyCounter;Lcom/moakiee/ae2lt/crafting/runtime/api/DeferredCraftingProvider$OutputSink;)Z"))
    private boolean mbv$pushDeferredDispatch(DeferredCraftingProvider provider, IPatternDetails pattern,
                                             KeyCounter[] inputs, DeferredCraftingProvider.OutputSink output,
                                             Operation<Boolean> original) {
        return DispatchJobs.isRequest(pattern.getPrimaryOutput().what())
                ? mbv$queueDispatch(provider, pattern, inputs) : original.call(provider, pattern, inputs, output);
    }

    @Unique
    private boolean mbv$queueDispatch(ICraftingProvider provider, IPatternDetails pattern, KeyCounter[] inputs) {
        return provider instanceof DirectDispatchProvider direct
                && cpu.getHost() instanceof TianshuSupercomputerControllerBlockEntity controller
                && controller.getLevel() instanceof ServerLevel level
                && DispatchJobs.push(GlobalPos.of(level.dimension(), controller.getBlockPos()), this, direct, pattern, inputs);
    }

    @Inject(method = "insert", at = @At("HEAD"), cancellable = true)
    private void mbv$requireDeliveredMaterials(AEKey key, long amount, Actionable mode, CallbackInfoReturnable<Long> result) {
        if (DispatchJobs.isRequest(key) && !DispatchJobs.ownsCredit(this, key)) {
            result.setReturnValue(0L);
        }
    }

    @WrapOperation(method = "offerToRequester", at = @At(value = "INVOKE",
            target = "Lappeng/crafting/CraftingLink;insert(Lappeng/api/stacks/AEKey;JLappeng/api/config/Actionable;)J"))
    private long mbv$consumeVirtualOutput(CraftingLink link, AEKey key, long amount, Actionable mode,
                                         Operation<Long> original) {
        // Treat an acknowledged delivery as consumed before the time wheel can retain an item.
        return DispatchJobs.ownsCredit(this, key) ? amount : original.call(link, key, amount, mode);
    }
}
