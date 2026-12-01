package io.github.yiaex.multiblockviewer.mixin;

import appeng.api.config.LockCraftingMode;
import appeng.api.crafting.IPatternDetails;
import appeng.api.networking.IManagedGridNode;
import appeng.api.stacks.GenericStack;
import appeng.api.stacks.KeyCounter;
import appeng.helpers.patternprovider.PatternProviderLogicHost;
import appeng.api.implementations.blockentities.ICraftingMachine;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import io.github.yiaex.multiblockviewer.adapters.ae2.DirectDispatchProvider;
import io.github.yiaex.multiblockviewer.adapters.ae2.DispatchJobs;
import io.github.yiaex.multiblockviewer.adapters.ae2.DispatchRemoval;
import io.github.yiaex.multiblockviewer.adapters.ae2.RemovedDispatches;
import io.github.yiaex.multiblockviewer.adapters.ae2.WirelessDispatchProvider;
import java.util.List;
import java.util.Set;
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
@Mixin(targets = "appeng.helpers.patternprovider.PatternProviderLogic", remap = false)
abstract class PatternProviderLogicMixin implements DirectDispatchProvider, DispatchRemoval {
    @Shadow @Final private PatternProviderLogicHost host;
    @Shadow @Final private IManagedGridNode mainNode;
    @Shadow @Final private List<GenericStack> sendList;
    @Shadow private Direction sendDirection;
    @Shadow public abstract boolean pushPattern(IPatternDetails pattern, KeyCounter[] inputs);
    @Shadow public abstract LockCraftingMode getCraftingLockedReason();
    @Shadow public abstract GenericStack getUnlockStack();
    @Shadow public abstract void resetCraftingLock();

    @Unique private DispatchJobs.Ticket mbv$dispatch;

    @Override
    public boolean mbv$queueDispatch(IPatternDetails pattern, KeyCounter[] inputs, DispatchJobs.Ticket ticket) {
        if (mbv$dispatch != null || !pushPattern(pattern, inputs)) {
            return false;
        }
        mbv$dispatch = ticket;
        host.saveChanges();
        mainNode.ifPresent((grid, node) -> grid.getTickManager().alertDevice(node));
        return true;
    }

    @Override
    public boolean mbv$hasDirectTicket() {
        return mbv$dispatch != null;
    }

    @Unique
    private boolean mbv$deliveryFinished() {
        return sendList.isEmpty() && !(this instanceof WirelessDispatchProvider overloaded && overloaded.mbv$hasLocalRemainder());
    }

    @Override
    public void mbv$onRemoved(ServerLevel level) {
        if (mbv$dispatch != null) {
            RemovedDispatches.settle(level, mbv$dispatch, mbv$deliveryFinished());
            mbv$dispatch = null;
        }
    }

    @ModifyExpressionValue(method = "pushPattern", at = @At(value = "INVOKE",
            target = "Lappeng/helpers/patternprovider/PatternProviderLogic;getActiveSides()Ljava/util/Set;"))
    private Set<Direction> mbv$loadedTargets(Set<Direction> sides, @Local(argsOnly = true) IPatternDetails pattern) {
        return mbv$isPushingDirect(pattern) ? DispatchJobs.loadedSides(host.getBlockEntity(), sides) : sides;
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

    @Inject(method = {"hasWorkToDo", "isBusy"}, at = @At("HEAD"), cancellable = true)
    private void mbv$keepDispatchActive(CallbackInfoReturnable<Boolean> result) {
        if (mbv$dispatch != null) {
            result.setReturnValue(true);
        }
    }

    @Inject(method = "doWork", at = @At("RETURN"))
    private void mbv$completeDelivery(CallbackInfoReturnable<Boolean> result) {
        if (mbv$dispatch == null) {
            return;
        }
        if (mbv$deliveryFinished() && host.getBlockEntity().getLevel() instanceof ServerLevel level
                && DispatchJobs.acknowledge(level, mbv$dispatch)) {
            mbv$dispatch = null;
            var unlock = getUnlockStack();
            if (getCraftingLockedReason() == LockCraftingMode.LOCK_UNTIL_RESULT && unlock != null
                    && DispatchJobs.isRequest(unlock.what())) {
                resetCraftingLock();
            }
            host.saveChanges();
        } else if (result.getReturnValueZ()) {
            host.saveChanges();
        }
    }

    @Inject(method = "readFromNBT", at = @At("HEAD"))
    private void mbv$replaceSavedQueue(CompoundTag tag, HolderLookup.Provider registries, CallbackInfo callback) {
        if (tag.contains(TICKET_TAG)) {
            // AE2 appends to its queue when loading NBT into an existing provider.
            sendList.clear();
            sendDirection = null;
        }
    }

    @Inject(method = "writeToNBT", at = @At("RETURN"))
    private void mbv$saveTicket(CompoundTag tag, HolderLookup.Provider registries, CallbackInfo callback) {
        if (mbv$dispatch != null) {
            tag.put(TICKET_TAG, mbv$dispatch.save());
        }
    }

    @Inject(method = "readFromNBT", at = @At("RETURN"))
    private void mbv$loadTicket(CompoundTag tag, HolderLookup.Provider registries, CallbackInfo callback) {
        mbv$dispatch = DispatchJobs.Ticket.load(tag.getCompound(TICKET_TAG));
    }

    @Inject(method = "clearContent", at = @At("HEAD"))
    private void mbv$clearTicket(CallbackInfo callback) {
        if (host.getBlockEntity().getLevel() instanceof ServerLevel level) {
            mbv$onRemoved(level);
        } else {
            mbv$dispatch = null;
        }
    }
}
