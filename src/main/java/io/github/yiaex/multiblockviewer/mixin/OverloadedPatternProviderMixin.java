package io.github.yiaex.multiblockviewer.mixin;

import appeng.api.config.LockCraftingMode;
import appeng.api.crafting.IPatternDetails;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.KeyCounter;
import appeng.helpers.patternprovider.PatternProviderLogic;
import com.moakiee.ae2lt.blockentity.OverloadedPatternProviderBlockEntity;
import io.github.yiaex.multiblockviewer.adapters.ae2.DirectDispatchProvider;
import io.github.yiaex.multiblockviewer.adapters.ae2.DispatchJobs;
import io.github.yiaex.multiblockviewer.adapters.ae2.RemovedDispatches;
import io.github.yiaex.multiblockviewer.adapters.ae2.WirelessDispatchProvider;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "com.moakiee.ae2lt.logic.provider.OverloadedPatternProviderLogic", remap = false)
abstract class OverloadedPatternProviderMixin implements WirelessDispatchProvider {
    @Shadow protected abstract OverloadedPatternProviderBlockEntity getOverloadedHost();
    @Shadow public abstract boolean pushPattern(IPatternDetails pattern, KeyCounter[] inputs);
    @Shadow private boolean hasLocalDirectionalOverflow() { throw new AssertionError(); }

    @Unique private DispatchJobs.Ticket mbv$wirelessTicket;
    @Unique private boolean mbv$waitingForOverflow;
    @Unique private boolean mbv$returnedOverflow;
    @Unique private boolean mbv$startingWireless;

    @Override
    public boolean mbv$isWireless() {
        return mbv$wirelessTicket != null || getOverloadedHost().isWirelessProvider();
    }

    @Override
    public boolean mbv$hasLocalRemainder() {
        return hasLocalDirectionalOverflow();
    }

    @Override
    public void mbv$onWirelessRemoved(ServerLevel level) {
        if (mbv$wirelessTicket != null) {
            RemovedDispatches.settle(level, mbv$wirelessTicket, !mbv$waitingForOverflow && !mbv$returnedOverflow);
            mbv$wirelessTicket = null;
        }
    }

    @Override
    public boolean mbv$pushWireless(IPatternDetails pattern, KeyCounter[] inputs, DispatchJobs.Ticket ticket) {
        if (mbv$wirelessTicket != null || mbv$startingWireless || ((DirectDispatchProvider) this).mbv$hasDirectTicket()) {
            return false;
        }
        mbv$waitingForOverflow = false;
        mbv$returnedOverflow = false;
        mbv$startingWireless = true;
        try {
            if (!pushPattern(pattern, inputs)) {
                return false;
            }
            mbv$wirelessTicket = ticket;
            getOverloadedHost().saveChanges();
            return true;
        } finally {
            mbv$startingWireless = false;
        }
    }

    @Inject(method = "pushPattern", at = @At("HEAD"), cancellable = true)
    private void mbv$guardWirelessPush(IPatternDetails pattern, KeyCounter[] inputs, CallbackInfoReturnable<Boolean> result) {
        var direct = (DirectDispatchProvider) this;
        if (mbv$wirelessTicket != null || direct.mbv$hasDirectTicket()
                || (!mbv$startingWireless && !direct.mbv$isPushingDirect(pattern)
                && DispatchJobs.isRequest(pattern.getPrimaryOutput().what()))) {
            result.setReturnValue(false);
        }
    }

    @Inject(method = "getBatchCapacity", at = @At("HEAD"), cancellable = true)
    private void mbv$guardBatchCapacity(IPatternDetails pattern, CallbackInfoReturnable<Long> result) {
        if (mbv$wirelessTicket != null || ((DirectDispatchProvider) this).mbv$hasDirectTicket()
                || DispatchJobs.isRequest(pattern.getPrimaryOutput().what())) {
            result.setReturnValue(0L);
        }
    }

    @Inject(method = "pushBatch", at = @At("HEAD"), cancellable = true)
    private void mbv$guardBatchPush(IPatternDetails pattern, KeyCounter[] inputs, long copies, CallbackInfoReturnable<Long> result) {
        if (mbv$wirelessTicket != null || ((DirectDispatchProvider) this).mbv$hasDirectTicket()
                || DispatchJobs.isRequest(pattern.getPrimaryOutput().what())) {
            result.setReturnValue(0L);
        }
    }

    @Inject(method = "isBusy", at = @At("HEAD"), cancellable = true)
    private void mbv$holdProviderUntilSettled(CallbackInfoReturnable<Boolean> result) {
        if (mbv$wirelessTicket != null || ((DirectDispatchProvider) this).mbv$hasDirectTicket()) {
            result.setReturnValue(true);
        }
    }

    @Inject(method = "pushPattern", at = @At(value = "INVOKE",
            target = "Lcom/moakiee/ae2lt/logic/provider/OverloadedPatternProviderLogic;flushWirelessSends()V"), cancellable = true)
    private void mbv$waitForPreviousOverflow(CallbackInfoReturnable<Boolean> result) {
        // Keep the tracked batch separate from the provider's existing sends.
        if (mbv$startingWireless) {
            result.setReturnValue(false);
        }
    }

    @Inject(method = {"bucketOverflow", "bucketRoutedOverflow"}, at = @At("TAIL"))
    private void mbv$waitForRemainder(CallbackInfo callback) {
        if (mbv$startingWireless) {
            mbv$waitingForOverflow = true;
        }
    }

    @Inject(method = "flushWirelessSends", at = @At(value = "INVOKE",
            target = "Lcom/moakiee/ae2lt/logic/provider/WirelessOverflowQueue;remove(Lcom/moakiee/ae2lt/blockentity/OverloadedPatternProviderBlockEntity$WirelessConnection;)Lcom/moakiee/ae2lt/logic/provider/WirelessOverflowQueue$Bucket;"))
    private void mbv$finishedSendingRemainder(CallbackInfo callback) {
        if (mbv$wirelessTicket != null) {
            mbv$waitingForOverflow = false;
        }
    }

    // Both native refund paths return the unaccepted amount. A full ME drive can refuse the entire refund.
    @Inject(method = "insertStackToNetwork", at = @At("RETURN"))
    private void mbv$recordRefund(AEKey key, long amount, CallbackInfoReturnable<Long> result) {
        if (mbv$wirelessTicket != null && mbv$waitingForOverflow && result.getReturnValueJ() < amount) {
            mbv$returnedOverflow = true;
            getOverloadedHost().saveChanges();
        }
    }

    @Inject(method = "prepareInvalidConnectionRemoval", at = @At(value = "INVOKE",
            target = "Lcom/moakiee/ae2lt/logic/provider/WirelessOverflowQueue;remove(Lcom/moakiee/ae2lt/blockentity/OverloadedPatternProviderBlockEntity$WirelessConnection;)Lcom/moakiee/ae2lt/logic/provider/WirelessOverflowQueue$Bucket;"))
    private void mbv$finishedRefund(CallbackInfoReturnable<Boolean> result) {
        if (mbv$wirelessTicket != null && mbv$waitingForOverflow) {
            mbv$waitingForOverflow = false;
            mbv$returnedOverflow = true;
        }
    }

    @Inject(method = "tickOverflowRetries", at = @At("RETURN"))
    private void mbv$settleWirelessOrder(CallbackInfo callback) {
        var host = getOverloadedHost();
        if (mbv$wirelessTicket == null || mbv$waitingForOverflow || !(host.getLevel() instanceof ServerLevel level)) {
            return;
        }
        boolean settled = mbv$returnedOverflow ? DispatchJobs.cancelReturnedBatch(level, mbv$wirelessTicket)
                : DispatchJobs.acknowledge(level, mbv$wirelessTicket);
        if (settled) {
            mbv$wirelessTicket = null;
            var logic = (PatternProviderLogic) (Object) this;
            var unlock = logic.getUnlockStack();
            if (logic.getCraftingLockedReason() == LockCraftingMode.LOCK_UNTIL_RESULT && unlock != null
                    && DispatchJobs.isRequest(unlock.what())) {
                logic.resetCraftingLock();
            }
            host.saveChanges();
        }
    }

    @Inject(method = "writeToNBT", at = @At("RETURN"))
    private void mbv$saveWirelessTicket(CompoundTag tag, HolderLookup.Provider registries, CallbackInfo callback) {
        if (mbv$wirelessTicket != null) {
            var pending = mbv$wirelessTicket.save();
            pending.putBoolean("waiting", mbv$waitingForOverflow);
            pending.putBoolean("refunded", mbv$returnedOverflow);
            tag.put(TICKET_TAG, pending);
        }
    }

    @Inject(method = "readFromNBT", at = @At("RETURN"))
    private void mbv$loadWirelessTicket(CompoundTag tag, HolderLookup.Provider registries, CallbackInfo callback) {
        var pending = tag.getCompound(TICKET_TAG);
        mbv$wirelessTicket = DispatchJobs.Ticket.load(pending);
        mbv$waitingForOverflow = pending.getBoolean("waiting");
        mbv$returnedOverflow = pending.getBoolean("refunded");
        if (pending.getBoolean("returned")) {
            // Old tickets recorded a refund attempt before the native call and kept "waiting" even
            // after the bucket drained. Preserve the cancellation once any saved remainder is resolved.
            mbv$returnedOverflow = true;
            mbv$waitingForOverflow = mbv$waitingForOverflow
                    && (!tag.getCompound("ae2lt:wireless_overflow").getList("buckets", Tag.TAG_COMPOUND).isEmpty()
                    || !tag.getList("WirelessSendList", Tag.TAG_COMPOUND).isEmpty());
        }
    }

    @Inject(method = "clearContent", at = @At("HEAD"))
    private void mbv$clearWirelessTicket(CallbackInfo callback) {
        if (getOverloadedHost().getLevel() instanceof ServerLevel level) {
            mbv$onWirelessRemoved(level);
        }
    }
}
