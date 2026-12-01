package io.github.yiaex.multiblockviewer.verification;

import appeng.api.config.Actionable;
import appeng.api.networking.crafting.ICraftingLink;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEItemKey;
import appeng.blockentity.grid.AENetworkedBlockEntity;
import appeng.blockentity.storage.DriveBlockEntity;
import com.moakiee.ae2lt.blockentity.OverloadedPatternProviderBlockEntity;
import io.github.yiaex.multiblockviewer.adapters.ae2.DispatchCpu;
import io.github.yiaex.multiblockviewer.adapters.ae2.DispatchJobs;
import io.github.yiaex.multiblockviewer.adapters.ae2.WirelessDispatchProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;

/** Starts with six redstone in the provider's native overflow and seventy on the CPU for a second set. */
final class WirelessRefundTest {
    enum Scenario { NO_SPACE, TWO_ITEMS, LEGACY_REFUND }

    private final Scenario scenario;
    private long removedAt;
    private long storedBeforeRefund;
    private DispatchJobs.Ticket originalTicket;
    private boolean restored;

    WirelessRefundTest(Scenario scenario) {
        this.scenario = scenario;
    }

    void prepare(GameTestHelper test, AENetworkedBlockEntity provider, DriveBlockEntity drive) {
        var level = test.getLevel();
        removedAt = level.getGameTime();
        switch (scenario) {
            case NO_SPACE -> drive.getInternalInventory().setItemDirect(0, ItemStack.EMPTY);
            case TWO_ITEMS -> {
                var storage = provider.getMainNode().getGrid().getStorageService().getInventory();
                var redstone = AEItemKey.of(Items.REDSTONE);
                var source = IActionSource.empty();
                long capacity = storage.insert(redstone, 10_000_000, Actionable.MODULATE, source);
                test.assertTrue(capacity > 6 && storage.insert(redstone, 1, Actionable.SIMULATE, source) == 0,
                        "The ME cell must be full before making room for a two-item refund");
                test.assertTrue(storage.extract(redstone, 2, Actionable.MODULATE, source) == 2, "Free two items");
                storedBeforeRefund = capacity - 2;
            }
            case LEGACY_REFUND -> {
                var saved = provider.saveWithoutMetadata(level.registryAccess());
                var ticket = saved.getCompound(WirelessDispatchProvider.TICKET_TAG);
                originalTicket = DispatchJobs.Ticket.load(ticket);
                var unloaded = provider.getBlockPos().offset(4096, 0, 0);
                test.assertTrue(!level.hasChunkAt(unloaded), "Refund should retry against an unloaded CPU chunk");
                var unavailable = new DispatchJobs.Ticket(GlobalPos.of(level.dimension(), unloaded), originalTicket.jobId());
                ticket.put("cpu", unavailable.save().get("cpu"));
                provider.loadWithComponents(saved, level.registryAccess());
            }
        }
    }

    void check(GameTestHelper test, AENetworkedBlockEntity provider, BlockPos chestPos, ICraftingLink link, DispatchCpu cpu) {
        var level = test.getLevel();
        var storage = provider.getMainNode().getGrid().getStorageService().getInventory();
        var redstone = AEItemKey.of(Items.REDSTONE);
        if (!restored) {
            long elapsed = level.getGameTime() - removedAt;
            if (elapsed == 12) {
                ((OverloadedPatternProviderBlockEntity) provider).pruneInvalidConnections(64);
            }
            test.assertTrue(elapsed >= 25, "Wait for the provider to attempt the refund");
            var saved = provider.saveWithoutMetadata(level.registryAccess());
            var ticket = saved.getCompound(WirelessDispatchProvider.TICKET_TAG);
            test.assertTrue(!link.isCanceled() && ticket.hasUUID("id"), "Keep the job and its ticket until settlement");
            long returned = storage.extract(redstone, 10_000_000, Actionable.SIMULATE, IActionSource.empty()) - storedBeforeRefund;
            if (scenario == Scenario.LEGACY_REFUND) {
                test.assertTrue(returned == 6 && ticket.getBoolean("refunded") && !ticket.getBoolean("waiting"),
                        "A fully refunded bucket must keep a pending cancellation while the CPU is unloaded");
                // Recreate the old ticket after a successful refund with an unreachable CPU. There is no native bucket left.
                ticket.remove("refunded");
                ticket.putBoolean("returned", true);
                ticket.putBoolean("waiting", true);
                provider.loadWithComponents(saved, level.registryAccess());
                var migrated = provider.saveWithoutMetadata(level.registryAccess());
                var pending = migrated.getCompound(WirelessDispatchProvider.TICKET_TAG);
                test.assertTrue(pending.getBoolean("refunded") && !pending.getBoolean("waiting"),
                        "An old fully refunded ticket should be ready to retry cancellation");
                pending.put("cpu", originalTicket.save().get("cpu"));
                provider.loadWithComponents(migrated, level.registryAccess());
            } else {
                boolean partial = scenario == Scenario.TWO_ITEMS;
                test.assertTrue(ticket.getBoolean("waiting") && ticket.getBoolean("refunded") == partial
                                && returned == (partial ? 2 : 0),
                        "Only items actually accepted into ME storage count as refunded");
                if (partial) {
                    // Old tickets with a surviving native bucket must still wait for its four remaining items.
                    ticket.remove("refunded");
                    ticket.putBoolean("returned", true);
                }
                provider.loadWithComponents(saved, level.registryAccess());
                var reloaded = provider.saveWithoutMetadata(level.registryAccess()).getCompound(WirelessDispatchProvider.TICKET_TAG);
                test.assertTrue(reloaded.getBoolean("waiting") && reloaded.getBoolean("refunded") == partial,
                        "Recover the open bucket and its refund decision after saving");
                test.setBlock(chestPos, Blocks.CHEST);
            }
            restored = true;
        }

        test.assertTrue(cpu.getLastLink() == null, "Wait for the CPU to settle the dispatch");
        if (scenario == Scenario.LEGACY_REFUND) {
            test.assertTrue(link.isCanceled() && storage.extract(redstone, 76, Actionable.SIMULATE, IActionSource.empty()) == 76,
                    "The reachable CPU must cancel and release the seventy unshipped materials");
            return;
        }
        var chest = (ChestBlockEntity) level.getBlockEntity(test.absolutePos(chestPos));
        int delivered = chest.countItem(Items.REDSTONE);
        if (scenario == Scenario.NO_SPACE) {
            test.assertTrue(!link.isCanceled() && delivered == 76, "After a refused refund deliver six plus seventy");
        } else {
            test.assertTrue(link.isCanceled() && delivered == 4, "After refunding two deliver the remaining four then cancel");
        }
    }
}
