package io.github.yiaex.multiblockviewer.adapters.ae2;

import appeng.api.config.Actionable;
import appeng.api.crafting.IPatternDetails;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.GenericStack;
import appeng.api.stacks.KeyCounter;
import appeng.blockentity.crafting.CraftingBlockEntity;
import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;

/** Associates a physical delivery with the exact AE2 crafting job that started it. */
public final class DispatchJobs {
    public record Ticket(GlobalPos cpu, UUID jobId) {
        public CompoundTag save() {
            var tag = new CompoundTag();
            tag.putUUID("id", jobId);
            tag.put("cpu", GlobalPos.CODEC.encodeStart(NbtOps.INSTANCE, cpu).getOrThrow());
            return tag;
        }

        public static Ticket load(CompoundTag tag) {
            if (!tag.hasUUID("id") || !tag.contains("cpu")) {
                return null;
            }
            return GlobalPos.CODEC.parse(NbtOps.INSTANCE, tag.get("cpu")).result()
                    .map(cpu -> new Ticket(cpu, tag.getUUID("id"))).orElse(null);
        }
    }

    private record Credit(DispatchCpu cpu, AEItemKey request) {}
    private record Push(DirectDispatchProvider provider, IPatternDetails pattern) {}

    private static final ThreadLocal<Credit> CREDIT = new ThreadLocal<>();
    private static final ThreadLocal<Push> DIRECT_PUSH = new ThreadLocal<>();

    private DispatchJobs() {}

    public static boolean isRequest(AEKey key) {
        return key instanceof AEItemKey item && Ae2Integration.RECEIPT.isBound()
                && item.is(Ae2Integration.RECEIPT.get());
    }

    public static boolean push(GlobalPos cpu, DispatchCpu logic, DirectDispatchProvider provider,
                               IPatternDetails pattern, KeyCounter[] inputs) {
        var output = pattern.getPrimaryOutput();
        if (pattern.getOutputs().size() != 1 || output.amount() != 1
                || !(output.what() instanceof AEItemKey request) || !DispatchReceipt.isValid(request.toStack())
                || !pattern.supportsPushInputsToExternalInventory()) {
            return false;
        }
        var link = logic.getLastLink();
        var finalOutput = logic.getFinalJobOutput();
        // A virtual completion is a terminal order. It cannot supply an input to another pattern or requester.
        if (link == null || !link.isStandalone() || finalOutput == null || !output.what().equals(finalOutput.what())) {
            return false;
        }
        if (provider.mbv$hasDirectTicket() || !validInputs(inputs)) {
            return false;
        }
        var ticket = new Ticket(cpu, link.getCraftingID());
        if (provider instanceof WirelessDispatchProvider wireless && wireless.mbv$isWireless()) {
            return wireless.mbv$pushWireless(pattern, inputs, ticket);
        }
        var previous = DIRECT_PUSH.get();
        if (previous != null && previous.provider() == provider) {
            return false;
        }
        DIRECT_PUSH.set(new Push(provider, pattern));
        try {
            return provider.mbv$queueDispatch(pattern, inputs, ticket);
        } finally {
            if (previous == null) {
                DIRECT_PUSH.remove();
            } else {
                DIRECT_PUSH.set(previous);
            }
        }
    }

    static boolean isPushingDirect(DirectDispatchProvider provider, IPatternDetails pattern) {
        var push = DIRECT_PUSH.get();
        return push != null && push.provider() == provider && push.pattern() == pattern;
    }

    public static EnumSet<Direction> loadedSides(BlockEntity provider, Set<Direction> sides) {
        var loaded = EnumSet.noneOf(Direction.class);
        if (provider.getLevel() instanceof ServerLevel level) {
            for (var side : sides) {
                if (level.hasChunkAt(provider.getBlockPos().relative(side))) {
                    loaded.add(side);
                }
            }
        }
        return loaded;
    }

    private static boolean validInputs(KeyCounter[] inputs) {
        int count = 0;
        for (var counter : inputs) {
            for (var entry : counter) {
                if (++count > WriteDispatchPattern.MAX_INPUTS
                        || !WriteDispatchPattern.validInput(new GenericStack(entry.getKey(), entry.getLongValue()))) {
                    return false;
                }
            }
        }
        return count > 0;
    }

    public static boolean ownsCredit(DispatchCpu cpu, AEKey request) {
        var credit = CREDIT.get();
        return credit != null && credit.cpu() == cpu && credit.request().equals(request);
    }

    public static boolean acknowledge(ServerLevel level, Ticket ticket) {
        return settle(level, ticket, false);
    }

    public static boolean cancelReturnedBatch(ServerLevel level, Ticket ticket) {
        return settle(level, ticket, true);
    }

    private static boolean settle(ServerLevel level, Ticket ticket, boolean cancel) {
        var cpuLevel = level.getServer().getLevel(ticket.cpu().dimension());
        var pos = ticket.cpu().pos();
        if (cpuLevel == null || !cpuLevel.hasChunkAt(pos)) {
            return false;
        }
        var entity = cpuLevel.getBlockEntity(pos);
        if (entity instanceof CraftingBlockEntity part) {
            var cpu = part.getCluster();
            return cpu != null && cpu.getGrid() != null
                    && settle((DispatchCpu) cpu.craftingLogic, ticket, cancel);
        }
        if (entity instanceof DispatchCpuHost host) {
            var cpus = host.mbv$getDispatchCpus();
            if (cpus == null) {
                return false;
            }
            for (var cpu : cpus) {
                var link = cpu.getLastLink();
                if (link != null && link.getCraftingID().equals(ticket.jobId())) {
                    return settle(cpu, ticket, cancel);
                }
            }
        }
        return true;
    }

    private static boolean settle(DispatchCpu logic, Ticket ticket, boolean cancel) {
        var link = logic.getLastLink();
        if (link == null || !link.getCraftingID().equals(ticket.jobId()) || link.isCanceled() || link.isDone()) {
            return true;
        }
        var output = logic.getFinalJobOutput();
        // Use the CPU's live key. Display-name components can normalize during saved-data decoding.
        if (!link.isStandalone() || output == null || !(output.what() instanceof AEItemKey request) || !isRequest(request)) {
            return true;
        }
        if (cancel) {
            logic.cancel();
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
