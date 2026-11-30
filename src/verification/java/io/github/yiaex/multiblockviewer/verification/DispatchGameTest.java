package io.github.yiaex.multiblockviewer.verification;

import appeng.api.config.Actionable;
import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.networking.crafting.CalculationStrategy;
import appeng.api.networking.crafting.ICraftingPlan;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import appeng.block.crafting.PatternProviderBlock;
import appeng.block.crafting.PushDirection;
import appeng.blockentity.crafting.PatternProviderBlockEntity;
import appeng.blockentity.storage.DriveBlockEntity;
import appeng.core.definitions.AEBlocks;
import appeng.core.definitions.AEItems;
import appeng.me.helpers.MachineSource;
import io.github.yiaex.multiblockviewer.MultiblockViewer;
import io.github.yiaex.multiblockviewer.adapters.ae2.DispatchReceipt;
import java.util.List;
import java.util.concurrent.Future;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@Mod(value = "mbv_verification", dist = Dist.DEDICATED_SERVER)
public final class DispatchGameTest {
    public DispatchGameTest(IEventBus bus) {
        if (ModList.get().isLoaded("ae2")) {
            bus.addListener(this::registerTests);
        }
    }

    private void registerTests(RegisterGameTestsEvent event) {
        event.register(DispatchGameTest.class);
    }

    @PrefixGameTestTemplate(false)
    @GameTest(templateNamespace = "mbv_verification", template = "dispatch_empty", timeoutTicks = 400)
    public static void waitsForFullDelivery(GameTestHelper test) {
        var drivePos = new BlockPos(1, 1, 1);
        var providerPos = drivePos.east();
        var dispatcherPos = providerPos.east();
        var chestPos = dispatcherPos.east();
        test.setBlock(drivePos.west(), AEBlocks.CREATIVE_ENERGY_CELL.block());
        test.setBlock(drivePos, AEBlocks.DRIVE.block());
        test.setBlock(drivePos.south(), AEBlocks.CRAFTING_STORAGE_64K.block());
        test.setBlock(providerPos, AEBlocks.PATTERN_PROVIDER.block().defaultBlockState()
                .setValue(PatternProviderBlock.PUSH_DIRECTION, PushDirection.fromDirection(Direction.EAST)));
        test.setBlock(dispatcherPos, BuiltInRegistries.BLOCK.get(MultiblockViewer.id("material_dispatcher")));
        test.setBlock(chestPos, Blocks.CHEST);

        var level = test.getLevel();
        var provider = (PatternProviderBlockEntity) level.getBlockEntity(test.absolutePos(providerPos));
        var drive = (DriveBlockEntity) level.getBlockEntity(test.absolutePos(drivePos));
        var chest = (ChestBlockEntity) level.getBlockEntity(test.absolutePos(chestPos));
        var redstone = AEItemKey.of(Items.REDSTONE);
        var name = Component.literal("Test structure");
        var structureId = MultiblockViewer.id("test_structure");
        var receipt = AEItemKey.of(DispatchReceipt.create(structureId, "base", name));
        var otherVariant = AEItemKey.of(DispatchReceipt.create(structureId, "tall", name));
        test.assertTrue(!receipt.equals(otherVariant), "Receipts for different variants must not be interchangeable");

        provider.getLogic().getPatternInv().addItems(PatternDetailsHelper.encodeProcessingPattern(
                List.of(new GenericStack(redstone, 70)), List.of(new GenericStack(receipt, 1))));
        drive.getInternalInventory().addItems(AEItems.ITEM_CELL_64K.stack());

        for (int i = 0; i < chest.getContainerSize(); i++) {
            chest.setItem(i, new ItemStack(Items.COBBLESTONE, 64));
        }
        // Exactly one stack is accepted initially; six redstone and the whole second batch must wait.
        chest.setItem(0, ItemStack.EMPTY);

        class Request {
            Future<ICraftingPlan> pending;
            long inserted;
        }
        var request = new Request();
        var source = IActionSource.empty();
        test.startSequence().thenWaitUntil(() -> {
            var grid = provider.getGrid();
            test.assertTrue(grid != null && grid.getEnergyService().isNetworkPowered(), "Waiting for the ME network");
            var crafting = grid.getCraftingService();
            test.assertTrue(!crafting.getCpus().isEmpty() && crafting.getCraftingFor(receipt).size() > 0,
                    "Waiting for the CPU and pattern");
            if (request.pending == null) {
                if (request.inserted < 140) {
                    request.inserted += grid.getStorageService().getInventory()
                            .insert(redstone, 140 - request.inserted, Actionable.MODULATE, source);
                }
                test.assertTrue(grid.getStorageService().getCachedInventory().get(redstone) == 140,
                        "Waiting for ME storage to expose all 140 redstone to the planner");
                request.pending = crafting.beginCraftingCalculation(level, () -> new MachineSource(grid::getPivot), receipt, 2,
                        CalculationStrategy.REPORT_MISSING_ITEMS);
            }
            test.assertTrue(request.pending.isDone(), "Waiting for planning");
            var plan = request.pending.resultNow();
            test.assertTrue(!plan.simulation(), "Missing inputs: " + plan.missingItems());
            var result = crafting.submitJob(plan, null, null, true, source);
            test.assertTrue(result.successful(), "Submitting two sets: " + result.errorCode() + " " + result.errorDetail());
        }).thenWaitUntil(() ->
                test.assertTrue(chest.getItem(0).is(Items.REDSTONE) && chest.getItem(0).getCount() == 64,
                        "Waiting for partial delivery"))
                .thenExecuteAfter(20, () -> {
                    var grid = provider.getGrid();
                    test.assertTrue(grid.getCraftingService().getRequestedAmount(receipt) == 1,
                            "The CPU must still be waiting for the first receipt");
                    test.assertTrue(grid.getStorageService().getCachedInventory().get(receipt) == 0,
                            "A partially delivered batch cannot produce a receipt");
                    for (int i = 1; i < chest.getContainerSize(); i++) {
                        chest.setItem(i, ItemStack.EMPTY);
                    }
                })
                .thenWaitUntil(() -> {
                    var grid = provider.getGrid();
                    int delivered = 0;
                    for (int i = 0; i < chest.getContainerSize(); i++) {
                        var stack = chest.getItem(i);
                        if (stack.is(Items.REDSTONE)) {
                            delivered += stack.getCount();
                        }
                    }
                    test.assertTrue(delivered == 140, "Waiting for both sets of materials");
                    test.assertTrue(grid.getStorageService().getCachedInventory().get(receipt) == 2,
                            "Waiting for two receipts to reach ME storage");
                    test.assertTrue(grid.getCraftingService().getRequestedAmount(receipt) == 0,
                            "Waiting for the CPU to complete the order");
                }).thenSucceed();
    }
}
