package io.github.yiaex.multiblockviewer.mixin;

import appeng.api.crafting.IPatternDetails;
import appeng.api.stacks.GenericStack;
import appeng.api.stacks.KeyCounter;
import appeng.blockentity.grid.AENetworkedBlockEntity;
import appeng.api.implementations.blockentities.ICraftingMachine;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import io.github.yiaex.multiblockviewer.adapters.ae2.DirectDispatchProvider;
import io.github.yiaex.multiblockviewer.adapters.ae2.DispatchJobs;
import io.github.yiaex.multiblockviewer.adapters.ae2.DispatchRemoval;
import io.github.yiaex.multiblockviewer.adapters.ae2.RemovedDispatches;
import java.util.EnumSet;
import java.util.List;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "com.moakiee.ae2lt.blockentity.PigmeePatternProviderBlockEntity", remap = false)
abstract class PigmeePatternProviderMixin implements DirectDispatchProvider, DispatchRemoval {
    @Shadow @Final private List<GenericStack> pendingDispatch;
    @Shadow public abstract boolean pushPattern(IPatternDetails pattern, KeyCounter[] inputs);

    @Unique private DispatchJobs.Ticket mbv$dispatch;

    @Override
    public boolean mbv$queueDispatch(IPatternDetails pattern, KeyCounter[] inputs, DispatchJobs.Ticket ticket) {
        var provider = (AENetworkedBlockEntity) (Object) this;
        if (mbv$dispatch != null || !pushPattern(pattern, inputs)) {
            return false;
        }
        mbv$dispatch = ticket;
        provider.saveChanges();
        return true;
    }

    @Override
    public boolean mbv$hasDirectTicket() {
        return mbv$dispatch != null;
    }

    @Override
    public void mbv$onRemoved(ServerLevel level) {
        if (mbv$dispatch != null) {
            RemovedDispatches.settle(level, mbv$dispatch, pendingDispatch.isEmpty());
            mbv$dispatch = null;
        }
    }

    @ModifyExpressionValue(method = "pushPattern", at = @At(value = "INVOKE",
            target = "Lcom/moakiee/ae2lt/blockentity/PigmeePatternProviderBlockEntity;getActiveTargetDirections()Ljava/util/EnumSet;"))
    private EnumSet<Direction> mbv$loadedTargets(EnumSet<Direction> sides, @Local(argsOnly = true) IPatternDetails pattern) {
        return mbv$isPushingDirect(pattern) ? DispatchJobs.loadedSides((AENetworkedBlockEntity) (Object) this, sides) : sides;
    }

    @ModifyExpressionValue(method = "pushPattern", at = @At(value = "INVOKE",
            target = "Lappeng/api/implementations/blockentities/ICraftingMachine;of(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;)Lappeng/api/implementations/blockentities/ICraftingMachine;"))
    private ICraftingMachine mbv$useInventory(ICraftingMachine machine, @Local(argsOnly = true) IPatternDetails pattern) {
        return mbv$isPushingDirect(pattern) ? null : machine;
    }

    @Inject(method = "pushPattern", at = @At("HEAD"), cancellable = true)
    private void mbv$guardDispatch(IPatternDetails pattern, KeyCounter[] inputs, CallbackInfoReturnable<Boolean> result) {
        if (mbv$dispatch != null || (DispatchJobs.isRequest(pattern.getPrimaryOutput().what()) && !mbv$isPushingDirect(pattern))) {
            result.setReturnValue(false);
        }
    }

    @Inject(method = "isBusy", at = @At("HEAD"), cancellable = true)
    private void mbv$keepDispatchActive(CallbackInfoReturnable<Boolean> result) {
        if (mbv$dispatch != null) {
            result.setReturnValue(true);
        }
    }

    @Inject(method = "flushPendingDispatch", at = @At("RETURN"))
    private void mbv$completeDelivery(CallbackInfo callback) {
        var provider = (AENetworkedBlockEntity) (Object) this;
        if (mbv$dispatch != null && pendingDispatch.isEmpty() && provider.getLevel() instanceof ServerLevel level
                && DispatchJobs.acknowledge(level, mbv$dispatch)) {
            mbv$dispatch = null;
            provider.saveChanges();
        }
    }

    @Inject(method = "saveAdditional", at = @At("RETURN"))
    private void mbv$saveTicket(CompoundTag tag, HolderLookup.Provider registries, CallbackInfo callback) {
        if (mbv$dispatch != null) {
            tag.put(TICKET_TAG, mbv$dispatch.save());
        }
    }

    @Inject(method = "loadTag", at = @At("RETURN"))
    private void mbv$loadTicket(CompoundTag tag, HolderLookup.Provider registries, CallbackInfo callback) {
        mbv$dispatch = DispatchJobs.Ticket.load(tag.getCompound(TICKET_TAG));
    }

    @Inject(method = "clearContent", at = @At("HEAD"))
    private void mbv$clearTicket(CallbackInfo callback) {
        if (((AENetworkedBlockEntity) (Object) this).getLevel() instanceof ServerLevel level) {
            mbv$onRemoved(level);
        } else {
            mbv$dispatch = null;
        }
    }
}
