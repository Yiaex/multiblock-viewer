package io.github.yiaex.multiblockviewer.verification;

import appeng.api.config.Actionable;
import appeng.api.config.LockCraftingMode;
import appeng.api.config.Settings;
import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.inventories.InternalInventory;
import appeng.api.networking.crafting.CalculationStrategy;
import appeng.api.networking.crafting.ICraftingPlan;
import appeng.api.networking.crafting.ICraftingLink;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import appeng.api.upgrades.IUpgradeInventory;
import appeng.block.crafting.PatternProviderBlock;
import appeng.block.crafting.PushDirection;
import appeng.blockentity.crafting.PatternProviderBlockEntity;
import appeng.blockentity.grid.AENetworkedBlockEntity;
import appeng.blockentity.storage.DriveBlockEntity;
import appeng.core.definitions.AEBlocks;
import appeng.core.definitions.AEItems;
import appeng.me.helpers.MachineSource;
import appeng.me.cluster.implementations.CraftingCPUCluster;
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
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@Mod(value = "mbv_verification", dist = Dist.DEDICATED_SERVER)
public final class DispatchGameTest {
    public DispatchGameTest(IEventBus bus) {
        if (MultiblockViewer.supportsAe2Dispatch()) {
            bus.addListener(this::registerTests);
        }
    }

    private void registerTests(RegisterGameTestsEvent event) {
        event.register(DispatchGameTest.class);
        if (ModList.get().isLoaded("ae2lt")) {
            event.register(PigmeeTests.class);
        }
    }

    @PrefixGameTestTemplate(false)
    @GameTest(templateNamespace = "mbv_verification", template = "dispatch_empty", timeoutTicks = 400)
    public static void waitsForFullDelivery(GameTestHelper test) {
        var providerState = AEBlocks.PATTERN_PROVIDER.block().defaultBlockState()
                .setValue(PatternProviderBlock.PUSH_DIRECTION, PushDirection.fromDirection(Direction.EAST));
        verifyFullDelivery(test, providerState);
    }

    public static final class PigmeeTests {
        @PrefixGameTestTemplate(false)
        @GameTest(templateNamespace = "mbv_verification", template = "dispatch_empty", timeoutTicks = 400)
        public static void pigmeeWaitsForFullDelivery(GameTestHelper test) throws ReflectiveOperationException {
            var block = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("ae2lt:pigmee_pattern_provider"));
            @SuppressWarnings("unchecked")
            var direction = (EnumProperty<PushDirection>) block.getClass().getField("PUSH_DIRECTION").get(null);
            verifyFullDelivery(test, block.defaultBlockState()
                    .setValue(direction, PushDirection.fromDirection(Direction.EAST)));
        }
    }

    private static void verifyFullDelivery(GameTestHelper test, BlockState providerState) {
        var drivePos = new BlockPos(1, 1, 1);
        var providerPos = drivePos.east();
        var dispatcherPos = providerPos.east();
        var chestPos = dispatcherPos.east();
        test.setBlock(drivePos.west(), AEBlocks.CREATIVE_ENERGY_CELL.block());
        test.setBlock(drivePos, AEBlocks.DRIVE.block());
        test.setBlock(drivePos.south(), AEBlocks.CRAFTING_STORAGE_64K.block());
        test.setBlock(providerPos, providerState);
        test.setBlock(dispatcherPos, BuiltInRegistries.BLOCK.get(MultiblockViewer.id("material_dispatcher")));
        test.setBlock(chestPos, Blocks.CHEST);

        var level = test.getLevel();
        var provider = (AENetworkedBlockEntity) level.getBlockEntity(test.absolutePos(providerPos));
        var standard = provider instanceof PatternProviderBlockEntity standardProvider ? standardProvider : null;
        if (standard != null) {
            if (ModList.get().isLoaded("extendedae_plus")) {
                installVirtualCard(standard);
            }
            standard.getLogic().getConfigManager().putSetting(Settings.LOCK_CRAFTING_MODE, LockCraftingMode.LOCK_UNTIL_RESULT);
        }
        var drive = (DriveBlockEntity) level.getBlockEntity(test.absolutePos(drivePos));
        var chest = (ChestBlockEntity) level.getBlockEntity(test.absolutePos(chestPos));
        var redstone = AEItemKey.of(Items.REDSTONE);
        var name = Component.literal("Test structure");
        var structureId = MultiblockViewer.id("test_structure");
        var receipt = AEItemKey.of(DispatchReceipt.create(structureId, "base", name));
        var otherVariant = AEItemKey.of(DispatchReceipt.create(structureId, "tall", name));
        test.assertTrue(!receipt.equals(otherVariant), "Receipts for different variants must not be interchangeable");

        var pattern = PatternDetailsHelper.encodeProcessingPattern(
                List.of(new GenericStack(redstone, 70)), List.of(new GenericStack(receipt, 1)));
        var inventory = standard != null ? standard.getLogic().getPatternInv() : pigmeePatternInventory(provider);
        test.assertTrue(inventory.addItems(pattern).isEmpty(), "The dispatch pattern must fit in the provider");
        drive.getInternalInventory().addItems(AEItems.ITEM_CELL_64K.stack());

        for (int i = 0; i < chest.getContainerSize(); i++) {
            chest.setItem(i, new ItemStack(Items.COBBLESTONE, 64));
        }
        // Exactly one stack is accepted initially; six redstone and the whole second batch must wait.
        chest.setItem(0, ItemStack.EMPTY);

        class Request {
            Future<ICraftingPlan> pending;
            ICraftingLink link;
            CraftingCPUCluster cpu;
            long inserted;
        }
        var request = new Request();
        var source = IActionSource.empty();
        test.startSequence().thenWaitUntil(() -> {
            var grid = provider.getMainNode().getGrid();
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
            request.cpu = (CraftingCPUCluster) crafting.getCpus().iterator().next();
            var result = crafting.submitJob(plan, null, request.cpu, true, source);
            test.assertTrue(result.successful(), "Submitting two sets: " + result.errorCode() + " " + result.errorDetail());
            request.link = request.cpu.craftingLogic.getLastLink();
            test.assertTrue(request.link != null && request.link.isStandalone(), "The CPU has a standalone dispatch job");
        }).thenWaitUntil(() ->
                test.assertTrue(chest.getItem(0).is(Items.REDSTONE) && chest.getItem(0).getCount() == 64,
                        "Waiting for partial delivery"))
                .thenExecuteAfter(20, () -> {
                    var grid = provider.getMainNode().getGrid();
                    test.assertTrue(grid.getCraftingService().getRequestedAmount(receipt) == 1,
                            "The CPU must still be waiting for the first delivery");
                    test.assertTrue(!request.link.isDone() && !request.link.isCanceled(), "Partial delivery must keep the job active");
                    if (standard != null) {
                        test.assertTrue(standard.getLogic().getCraftingLockedReason() == LockCraftingMode.LOCK_UNTIL_RESULT,
                                "The provider must stay locked while delivery is incomplete");
                    }
                    test.assertTrue(request.cpu.craftingLogic.insert(receipt, 1, Actionable.MODULATE) == 0
                            && request.cpu.craftingLogic.getWaitingFor(receipt) == 1,
                            "An old physical receipt must not complete a pending delivery");
                    test.assertTrue(grid.getStorageService().getCachedInventory().get(receipt) == 0,
                            "Partial delivery must not produce an item");
                    var dispatcher = level.getBlockEntity(test.absolutePos(dispatcherPos));
                    var saved = dispatcher.saveWithoutMetadata(level.registryAccess());
                    test.assertTrue(saved.contains("job"), "The pending delivery must store its exact crafting job");
                    dispatcher.loadWithComponents(saved, level.registryAccess());
                    test.assertTrue(saved.getCompound("job").equals(dispatcher.saveWithoutMetadata(level.registryAccess()).getCompound("job")),
                            "The saved dispatcher must restore the original job ticket");
                    for (int i = 1; i < chest.getContainerSize(); i++) {
                        chest.setItem(i, ItemStack.EMPTY);
                    }
                })
                .thenWaitUntil(() -> {
                    var grid = provider.getMainNode().getGrid();
                    int delivered = 0;
                    for (int i = 0; i < chest.getContainerSize(); i++) {
                        var stack = chest.getItem(i);
                        if (stack.is(Items.REDSTONE)) {
                            delivered += stack.getCount();
                        }
                    }
                    test.assertTrue(delivered == 140, "Waiting for both sets of materials");
                    test.assertTrue(grid.getStorageService().getCachedInventory().get(receipt) == 0,
                            "Virtual completion must not add any receipt to ME storage");
                    if (standard != null) {
                        test.assertTrue(standard.getLogic().getReturnInv().isEmpty(), "The provider return slots must stay empty");
                        test.assertTrue(standard.getLogic().getCraftingLockedReason() == LockCraftingMode.NONE,
                                "The delivery acknowledgement must release the provider lock");
                    }
                    test.assertTrue(grid.getCraftingService().getRequestedAmount(receipt) == 0,
                            "Waiting for the CPU to complete the order");
                    test.assertTrue(!request.cpu.craftingLogic.hasJob() && !request.link.isCanceled(), "The order must finish normally");
                }).thenSucceed();
    }

    private static InternalInventory pigmeePatternInventory(AENetworkedBlockEntity provider) {
        try {
            return (InternalInventory) provider.getClass().getMethod("getPatternInventory").invoke(provider);
        } catch (ReflectiveOperationException error) {
            throw new AssertionError("Could not access the Pigmee pattern inventory", error);
        }
    }

    private static void installVirtualCard(PatternProviderBlockEntity provider) {
        var logic = provider.getLogic();
        try {
            var upgrades = (IUpgradeInventory) logic.getClass().getMethod("eap$getCompatUpgrades").invoke(logic);
            var card = BuiltInRegistries.ITEM.get(ResourceLocation.parse("extendedae_plus:virtual_crafting_card"));
            var remainder = upgrades.addItems(new ItemStack(card));
            boolean enabled = (boolean) logic.getClass().getMethod("eap$compatIsVirtualCraftingEnabled").invoke(logic);
            if (!remainder.isEmpty() || !enabled) {
                throw new AssertionError("The EAEP virtual card must be active on the test provider");
            }
        } catch (ReflectiveOperationException error) {
            throw new AssertionError("Could not set up the optional EAEP virtual card", error);
        }
    }
}
