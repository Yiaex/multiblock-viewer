package io.github.yiaex.multiblockviewer.adapters.ae2;

import appeng.api.config.Actionable;
import appeng.api.crafting.IPatternDetails;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.blockentity.crafting.CraftingBlockEntity;
import appeng.crafting.execution.CraftingCpuLogic;
import appeng.me.cluster.implementations.CraftingCPUCluster;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import net.minecraft.core.GlobalPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.level.ServerLevel;

/** Associates a physical delivery with the exact AE2 crafting job that started it. */
public final class DispatchJobs {
    record Ticket(GlobalPos cpu, UUID jobId) {
        CompoundTag save() {
            var tag = new CompoundTag();
            tag.putUUID("id", jobId);
            tag.put("cpu", GlobalPos.CODEC.encodeStart(NbtOps.INSTANCE, cpu).getOrThrow());
            return tag;
        }

        static Ticket load(CompoundTag tag) {
            if (!tag.hasUUID("id") || !tag.contains("cpu")) {
                return null;
            }
            return GlobalPos.CODEC.parse(NbtOps.INSTANCE, tag.get("cpu")).result()
                    .map(cpu -> new Ticket(cpu, tag.getUUID("id"))).orElse(null);
        }
    }

    private record Credit(CraftingCpuLogic cpu, AEItemKey request) {}

    private static final ThreadLocal<Ticket> PUSH = new ThreadLocal<>();
    private static final ThreadLocal<Credit> CREDIT = new ThreadLocal<>();

    private DispatchJobs() {}

    public static boolean isRequest(AEKey key) {
        return key instanceof AEItemKey item && Ae2Integration.RECEIPT.isBound()
                && item.is(Ae2Integration.RECEIPT.get());
    }

    public static boolean push(CraftingCPUCluster cpu, IPatternDetails pattern, BooleanSupplier provider) {
        var output = pattern.getPrimaryOutput();
        if (!isRequest(output.what())) {
            return provider.getAsBoolean();
        }
        var logic = cpu.craftingLogic;
        var link = logic.getLastLink();
        var finalOutput = logic.getFinalJobOutput();
        var parts = cpu.getBlockEntities();
        // A virtual completion is a terminal order. It cannot supply an input to another pattern or requester.
        if (link == null || !link.isStandalone() || finalOutput == null || !output.what().equals(finalOutput.what())
                || !parts.hasNext()) {
            return false;
        }
        var part = parts.next();
        var previous = PUSH.get();
        PUSH.set(new Ticket(GlobalPos.of(cpu.getLevel().dimension(), part.getBlockPos()), link.getCraftingID()));
        try {
            return provider.getAsBoolean();
        } finally {
            if (previous == null) {
                PUSH.remove();
            } else {
                PUSH.set(previous);
            }
        }
    }

    static Ticket currentPush() {
        return PUSH.get();
    }

    public static boolean isTrackingDispatch() {
        return currentPush() != null;
    }

    public static boolean ownsCredit(CraftingCpuLogic cpu, AEKey request) {
        var credit = CREDIT.get();
        return credit != null && credit.cpu() == cpu && credit.request().equals(request);
    }

    static boolean acknowledge(ServerLevel level, Ticket ticket) {
        var cpuLevel = level.getServer().getLevel(ticket.cpu().dimension());
        var pos = ticket.cpu().pos();
        if (cpuLevel == null || !cpuLevel.hasChunkAt(pos)) {
            return false;
        }
        if (!(cpuLevel.getBlockEntity(pos) instanceof CraftingBlockEntity part)) {
            return true;
        }
        var cpu = part.getCluster();
        if (cpu == null || cpu.getGrid() == null) {
            return false;
        }
        var logic = cpu.craftingLogic;
        var link = logic.getLastLink();
        if (link == null || !link.getCraftingID().equals(ticket.jobId()) || link.isCanceled() || link.isDone()) {
            return true;
        }
        var output = logic.getFinalJobOutput();
        // Use the CPU's live key. Display-name components can normalize during saved-data decoding.
        if (!link.isStandalone() || output == null || !(output.what() instanceof AEItemKey request) || !isRequest(request)) {
            return true;
        }
        long waiting = logic.getWaitingFor(request);
        if (waiting == 0) {
            return false;
        }
        // Standalone links have no item recipient. AE2 updates the job and its display
        // directly even though insert() returns zero items accepted by a recipient.
        var previous = CREDIT.get();
        CREDIT.set(new Credit(logic, request));
        try {
            logic.insert(request, 1, Actionable.MODULATE);
            return logic.getWaitingFor(request) < waiting;
        } finally {
            if (previous == null) {
                CREDIT.remove();
            } else {
                CREDIT.set(previous);
            }
        }
    }
}
