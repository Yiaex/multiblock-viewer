package io.github.yiaex.multiblockviewer.adapters.ae2;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Keeps a removed provider's last delivery result while its CPU is unloaded. */
public final class RemovedDispatches extends SavedData {
    private static final String NAME = "multiblock_viewer_removed_dispatches";
    private static final Factory<RemovedDispatches> FACTORY = new Factory<>(RemovedDispatches::new, RemovedDispatches::load);
    private final List<Pending> pending = new ArrayList<>();

    private record Pending(DispatchJobs.Ticket ticket, boolean delivered) {
        boolean settle(ServerLevel level) {
            return delivered ? DispatchJobs.acknowledge(level, ticket) : DispatchJobs.cancelReturnedBatch(level, ticket);
        }
    }

    private RemovedDispatches() {}

    public static void settle(ServerLevel level, DispatchJobs.Ticket ticket, boolean delivered) {
        var result = new Pending(ticket, delivered);
        if (!result.settle(level)) {
            var storage = level.getServer().overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
            // Each provider owns one batch. Several removed providers can share the same job UUID.
            storage.pending.add(result);
            storage.setDirty();
        }
    }

    static void retry(ServerTickEvent.Post event) {
        if (event.getServer().getTickCount() % 20 != 0) {
            return;
        }
        var level = event.getServer().overworld();
        var data = level.getDataStorage().get(FACTORY, NAME);
        if (data != null && data.pending.removeIf(batch -> batch.settle(level))) {
            data.setDirty();
        }
    }

    private static RemovedDispatches load(CompoundTag tag, HolderLookup.Provider registries) {
        var data = new RemovedDispatches();
        var entries = tag.getList("batches", Tag.TAG_COMPOUND);
        for (int i = 0; i < entries.size(); i++) {
            var entry = entries.getCompound(i);
            var ticket = DispatchJobs.Ticket.load(entry);
            if (ticket != null) {
                data.pending.add(new Pending(ticket, entry.getBoolean("delivered")));
            }
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        var entries = new ListTag();
        for (var batch : pending) {
            var entry = batch.ticket().save();
            entry.putBoolean("delivered", batch.delivered());
            entries.add(entry);
        }
        tag.put("batches", entries);
        return tag;
    }
}
