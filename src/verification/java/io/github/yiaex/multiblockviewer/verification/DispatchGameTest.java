package io.github.yiaex.multiblockviewer.verification;

import appeng.api.config.Actionable;
import appeng.api.config.LockCraftingMode;
import appeng.api.config.Settings;
import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.inventories.InternalInventory;
import appeng.api.networking.IGridNode;
import appeng.api.networking.crafting.ICraftingCPU;
import appeng.api.networking.crafting.CalculationStrategy;
import appeng.api.networking.crafting.ICraftingPlan;
import appeng.api.networking.crafting.ICraftingLink;
import appeng.api.networking.security.IActionSource;
import appeng.api.networking.security.IActionHost;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import appeng.api.storage.ISubMenuHost;
import appeng.api.upgrades.IUpgradeInventory;
import appeng.api.upgrades.IUpgradeableObject;
import appeng.block.crafting.PatternProviderBlock;
import appeng.block.crafting.PushDirection;
import appeng.blockentity.crafting.PatternProviderBlockEntity;
import appeng.blockentity.grid.AENetworkedBlockEntity;
import appeng.blockentity.storage.DriveBlockEntity;
import appeng.core.definitions.AEBlocks;
import appeng.core.definitions.AEItems;
import appeng.me.helpers.MachineSource;
import appeng.me.cluster.implementations.CraftingCPUCluster;
import appeng.menu.ISubMenu;
import appeng.menu.me.crafting.CraftConfirmMenu;
import cn.dancingsnow.neoecoae.api.me.menu.ECOCraftConfirmMenuMode;
import cn.dancingsnow.neoecoae.blocks.entity.computation.ECOComputationDriveBlockEntity;
import cn.dancingsnow.neoecoae.blocks.entity.computation.ECOComputationThreadingCoreBlockEntity;
import cn.dancingsnow.neoecoae.grid.crafting.execution.cpu.ECOCraftingCPU;
import com.moakiee.ae2lt.blockentity.TianshuSupercomputerControllerBlockEntity;
import com.moakiee.ae2lt.crafting.timewheel.TimeWheelCraftingCpuPool;
import com.moakiee.ae2lt.logic.tianshu.TianshuMultiblockTemplate;
import com.mojang.authlib.GameProfile;
import io.github.yiaex.multiblockviewer.MultiblockViewer;
import io.github.yiaex.multiblockviewer.adapters.ae2.DirectDispatchProvider;
import io.github.yiaex.multiblockviewer.adapters.ae2.DispatchCpu;
import io.github.yiaex.multiblockviewer.adapters.ae2.DispatchCpuHost;
import io.github.yiaex.multiblockviewer.adapters.ae2.DispatchReceipt;
import io.github.yiaex.multiblockviewer.adapters.ae2.WirelessDispatchProvider;
import io.netty.buffer.Unpooled;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Future;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@Mod(value = "mbv_verification", dist = Dist.DEDICATED_SERVER)
public final class DispatchGameTest {
    private enum CpuKind {
        BASE, QUANTUM, TIANSHU, ECO, ECO_POOLED;

        boolean isEco() {
            return this == ECO || this == ECO_POOLED;
        }

        boolean matches(ICraftingCPU cpu) {
            return switch (this) {
                case BASE -> cpu instanceof CraftingCPUCluster;
                case QUANTUM -> cpu.getClass().getName().equals("net.pedroksl.advanced_ae.common.cluster.AdvCraftingCPU");
                case TIANSHU -> cpu instanceof TimeWheelCraftingCpuPool;
                case ECO, ECO_POOLED -> cpu instanceof ECOCraftingCPU;
            };
        }
    }

    private enum Layout {
        ADJACENT,
        ROUND_ROBIN,
        REMOVE_PROVIDER,
        VIRTUAL_CARD,
        WIRELESS,
        WIRELESS_TARGET_REMOVED
    }

    public DispatchGameTest(IEventBus bus) {
        if (MultiblockViewer.supportsAe2Dispatch()) {
            bus.addListener(this::registerTests);
        }
    }

    private void registerTests(RegisterGameTestsEvent event) {
        event.register(DispatchGameTest.class);
        if (ModList.get().isLoaded("extendedae_plus")) {
            event.register(VirtualCardTests.class);
        }
        if (io.github.yiaex.multiblockviewer.compat.EcoDispatchApi.isAvailable()) {
            event.register(EcoTests.class);
            if (ModList.get().isLoaded("ae2lt")) {
                event.register(EcoWirelessTests.class);
                event.register(TianshuConfirmationTests.class);
            }
        }
        if (ModList.get().isLoaded("ae2lt")) {
            event.register(PigmeeTests.class);
            event.register(OverloadedProviderTests.class);
            event.register(TianshuTests.class);
        }
        if (ModList.get().isLoaded("advanced_ae")) {
            event.register(QuantumCpuTests.class);
            if (ModList.get().isLoaded("ae2lt")) {
                event.register(QuantumWirelessTests.class);
            }
        }
    }

    public static final class TianshuConfirmationTests {
        private static long reportRevision(CraftConfirmMenu menu) {
            // A real client echoes this server revision from the ECO report packet.
            try {
                var revision = CraftConfirmMenu.class.getDeclaredField("neoecoae$diagnosticsVersion");
                revision.setAccessible(true);
                return revision.getLong(menu);
            } catch (ReflectiveOperationException exception) {
                throw new IllegalStateException("Cannot read the reported plan revision", exception);
            }
        }

        private static final class Terminal extends BlockEntity implements ISubMenuHost, IActionHost {
            private final IGridNode node;

            private Terminal(IGridNode node, ChestBlockEntity chest) {
                super(BlockEntityType.CHEST, chest.getBlockPos(), chest.getBlockState());
                this.node = node;
                setLevel(chest.getLevel());
            }

            @Override
            public IGridNode getActionableNode() {
                return node;
            }

            @Override
            public void returnToMainMenu(Player player, ISubMenu menu) {}

            @Override
            public ItemStack getMainMenuIcon() {
                return ItemStack.EMPTY;
            }
        }

        @PrefixGameTestTemplate(false)
        @GameTest(templateNamespace = "mbv_verification", template = "tianshu_dispatch_empty", timeoutTicks = 6000)
        public static void confirmsThousandSetsWithEcoOnline(GameTestHelper test) {
            var cpuPos = TianshuTests.buildComputer(test, new BlockPos(1, 4, 1), Layout.WIRELESS);
            var ecoCore = EcoTests.buildComputer(test, new BlockPos(1, 1, 4), false);
            var drivePos = new BlockPos(4, 3, 4);
            var providerPos = drivePos.east();
            var chestPos = providerPos.east();
            test.setBlock(drivePos.west(), AEBlocks.CREATIVE_ENERGY_CELL.block());
            test.setBlock(drivePos, AEBlocks.DRIVE.block());
            test.setBlock(drivePos.below().west(), AEBlocks.DRIVE.block());
            test.setBlock(drivePos.below(), AEBlocks.DRIVE.block());
            test.setBlock(providerPos, AEBlocks.PATTERN_PROVIDER.block().defaultBlockState()
                    .setValue(PatternProviderBlock.PUSH_DIRECTION, PushDirection.fromDirection(Direction.EAST)));
            test.setBlock(chestPos, Blocks.CHEST);

            var level = test.getLevel();
            var drive = (DriveBlockEntity) level.getBlockEntity(test.absolutePos(drivePos));
            var provider = (PatternProviderBlockEntity) level.getBlockEntity(test.absolutePos(providerPos));
            var chest = (ChestBlockEntity) level.getBlockEntity(test.absolutePos(chestPos));
            drive.getInternalInventory().addItems(AEItems.ITEM_CELL_64K.stack());
            var material = AEItemKey.of(Items.REDSTONE);
            var receipt = AEItemKey.of(DispatchReceipt.create(MultiblockViewer.id("test_confirm"), "base",
                    Component.literal("Confirmation test")));
            var pattern = PatternDetailsHelper.encodeProcessingPattern(
                    List.of(new GenericStack(material, 1)), List.of(new GenericStack(receipt, 1)));
            test.assertTrue(provider.getLogic().getPatternInv().addItems(pattern).isEmpty(), "Pattern must fit");

            class Confirmation {
                long stored;
                CraftConfirmMenu menu;
                TimeWheelCraftingCpuPool pool;
                DispatchCpu cpu;
                ICraftingLink link;
            }
            var confirm = new Confirmation();
            test.startSequence().thenWaitUntil(() -> {
                TianshuTests.waitForFormation(test, cpuPos);
                var eco = EcoTests.activeCore(test, ecoCore).getCluster();
                if (!eco.getController().isLocallyFastCraftingPlannerEnabled()) {
                    eco.getController().applyNetworkFastCraftingPlannerEnabled(true);
                }
                var grid = provider.getMainNode().getGrid();
                test.assertTrue(grid == eco.getController().getMainNode().getGrid()
                        && grid.getEnergyService().isNetworkPowered(), "Waiting for both CPUs on the same ME network");
                var crafting = grid.getCraftingService();
                confirm.pool = crafting.getCpus().stream().filter(TimeWheelCraftingCpuPool.class::isInstance)
                        .map(TimeWheelCraftingCpuPool.class::cast).findFirst().orElse(null);
                test.assertTrue(confirm.pool != null && crafting.getCpus().stream().anyMatch(ECOCraftingCPU.class::isInstance)
                        && !crafting.getCraftingFor(receipt).isEmpty(), "Waiting for both CPU entries and the pattern");
                confirm.stored += grid.getStorageService().getInventory()
                        .insert(material, 1000 - confirm.stored, Actionable.MODULATE, IActionSource.empty());
                test.assertTrue(grid.getStorageService().getCachedInventory().get(material) == 1000,
                        "Waiting for planner storage");

                var player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "mbv_verify"));
                player.moveTo(chest.getBlockPos().getX() + 0.5, chest.getBlockPos().getY() + 1,
                        chest.getBlockPos().getZ() + 0.5);
                var terminal = new Terminal(provider.getActionableNode(), chest);
                confirm.menu = new CraftConfirmMenu(1, player.getInventory(), terminal);
                player.containerMenu = confirm.menu;
                test.assertTrue(((ECOCraftConfirmMenuMode) confirm.menu).neoecoae$isEcoPlannerAvailable(),
                        "The confirmation menu must have the ECO planner available");
                test.assertTrue(confirm.menu.planJob(receipt, 1000, CalculationStrategy.REPORT_MISSING_ITEMS),
                        "The confirmation menu must start planning");
            }).thenWaitUntil(() -> {
                confirm.menu.broadcastChanges();
                test.assertTrue(confirm.menu.getPlan() != null, "Waiting for the confirmation menu plan");
            }).thenExecuteAfter(2, () -> {
                confirm.menu.broadcastChanges();
                test.assertTrue(confirm.pool.getAvailableStorage() >= confirm.menu.getPlan().getUsedBytes(),
                        "The available Tianshu must have enough storage");
                for (int i = 0; i < 4 && !confirm.pool.getName().equals(confirm.menu.getName()); i++) {
                    confirm.menu.cycleSelectedCPU(true);
                }
                test.assertTrue(!confirm.menu.hasNoCPU() && confirm.pool.getName().equals(confirm.menu.getName()),
                        "The confirmation menu must list Tianshu when the ECO planner is online");
            }).thenExecute(() -> {
                var mode = (ECOCraftConfirmMenuMode) confirm.menu;
                test.assertTrue(mode.neoecoae$lockDisplayedPlan(reportRevision(confirm.menu)),
                        "The menu must accept the displayed plan revision: " + mode.neoecoae$getPlanRejection());
                confirm.menu.startJob();
                var host = (DispatchCpuHost) level.getBlockEntity(test.absolutePos(cpuPos));
                var cpu = host.mbv$getDispatchCpus().stream().filter(logic -> logic.getLastLink() != null)
                        .findFirst().orElse(null);
                test.assertTrue(cpu != null, "The confirmation menu must submit to the selected Tianshu: "
                        + mode.neoecoae$getPlanRejection() + " " + confirm.menu.submitError);
                confirm.cpu = cpu;
                confirm.link = cpu.getLastLink();
            }).thenWaitUntil(() -> {
                test.assertTrue(confirm.link != null, "No Tianshu job was created by the confirmation menu");
                int delivered = 0;
                for (int i = 0; i < chest.getContainerSize(); i++) {
                    var stack = chest.getItem(i);
                    if (stack.is(Items.REDSTONE)) {
                        delivered += stack.getCount();
                    }
                }
                test.assertTrue(delivered == 1000, "Tianshu delivered " + delivered + " of 1000");
                test.assertTrue(confirm.cpu.getLastLink() == null && confirm.cpu.getWaitingFor(receipt) == 0
                        && !confirm.link.isCanceled(), "Tianshu must clear the completed standalone order");
                test.assertTrue(provider.getMainNode().getGrid().getStorageService().getInventory()
                        .extract(receipt, 1, Actionable.SIMULATE, IActionSource.empty()) == 0,
                        "The ME network must not receive receipts");
            }).thenSucceed();
        }
    }

    public static final class EcoTests {
        @PrefixGameTestTemplate(false)
        @GameTest(templateNamespace = "mbv_verification", template = "tianshu_dispatch_empty", timeoutTicks = 700)
        public static void ecoWithStandardProvider(GameTestHelper test) {
            var providerState = AEBlocks.PATTERN_PROVIDER.block().defaultBlockState()
                    .setValue(PatternProviderBlock.PUSH_DIRECTION, PushDirection.fromDirection(Direction.EAST));
            verifyFullDelivery(test, providerState, Layout.ADJACENT, CpuKind.ECO);
        }

        private static BlockPos buildComputer(GameTestHelper test, BlockPos origin, boolean pooled) {
            var lowerDrive = origin.offset(0, 0, 3);
            var threadCore = origin.offset(1, 1, 3);
            var casing = block("computation_casing");
            for (var pos : BlockPos.betweenClosed(origin, origin.offset(1, 2, 4))) {
                test.setBlock(pos, casing);
            }
            for (int y : new int[] {0, 2}) {
                test.setBlock(origin.offset(0, y, 3), facing("computation_drive", Direction.WEST));
                test.setBlock(origin.offset(1, y, 3), facing("computation_parallel_core_l9", Direction.EAST));
            }
            test.setBlock(origin.offset(0, 1, 1), facing("computation_system_l9", Direction.WEST));
            if (pooled) {
                test.setBlock(origin.offset(0, 1, 0), block("computation_high_energy_network_switch"));
            }
            test.setBlock(origin.offset(0, 1, 3), facing("computation_transmitter", Direction.WEST));
            test.setBlock(origin.offset(0, 1, 4), facing("computation_cooling_controller_l9", Direction.SOUTH));
            test.setBlock(origin.offset(1, 1, 0), block("computation_interface"));
            test.setBlock(threadCore, facing("computation_threading_core_l9", Direction.EAST));

            var drive = (ECOComputationDriveBlockEntity) test.getLevel().getBlockEntity(test.absolutePos(lowerDrive));
            var flash = BuiltInRegistries.ITEM.get(ResourceLocation.parse("neoecoae:eco_computation_cell_l9"));
            test.assertTrue(drive.getItemHandler().insertItem(0, new ItemStack(flash), false).isEmpty(),
                    "The computation drive must accept its flash array");
            return threadCore;
        }

        private static ECOComputationThreadingCoreBlockEntity coreAt(GameTestHelper test, BlockPos threadCore) {
            return (ECOComputationThreadingCoreBlockEntity) test.getLevel().getBlockEntity(test.absolutePos(threadCore));
        }

        private static void waitForFormation(GameTestHelper test, BlockPos threadCore, boolean pooled) {
            var cluster = activeCore(test, threadCore).getCluster();
            if (pooled) {
                var upper = activeCore(test, threadCore.above(4)).getCluster();
                cluster.getController().setNetworkFrequency(1);
                upper.getController().setNetworkFrequency(1);
                test.assertTrue(cluster.getNetworkMemberCount() == 2 && upper.getNetworkMemberCount() == 2,
                        "Waiting for both C9 controllers to join the same computation network");
            }
        }

        private static ECOComputationThreadingCoreBlockEntity activeCore(GameTestHelper test, BlockPos threadCore) {
            var core = coreAt(test, threadCore);
            test.assertTrue(core != null && core.getCluster() != null && core.getCluster().isActive(),
                    "Waiting for the Neo ECO computation subsystem");
            return core;
        }

        private static BlockState block(String id) {
            return BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("neoecoae", id)).defaultBlockState();
        }

        private static BlockState facing(String id, Direction direction) {
            return block(id).setValue(BlockStateProperties.HORIZONTAL_FACING, direction);
        }
    }

    public static final class EcoWirelessTests {
        @PrefixGameTestTemplate(false)
        @GameTest(templateNamespace = "mbv_verification", template = "tianshu_dispatch_empty", timeoutTicks = 700)
        public static void ecoWithWirelessProvider(GameTestHelper test) {
            verifyFullDelivery(test, TianshuTests.block("extended_overloaded_pattern_provider"), Layout.WIRELESS, CpuKind.ECO);
        }

        @PrefixGameTestTemplate(false)
        @GameTest(templateNamespace = "mbv_verification", template = "tianshu_dispatch_empty", timeoutTicks = 700)
        public static void pooledEcoWithWirelessProvider(GameTestHelper test) {
            verifyFullDelivery(test, TianshuTests.block("extended_overloaded_pattern_provider"), Layout.WIRELESS,
                    CpuKind.ECO_POOLED);
        }

        @PrefixGameTestTemplate(false)
        @GameTest(templateNamespace = "mbv_verification", template = "tianshu_dispatch_empty", timeoutTicks = 700)
        public static void ecoCancelsAfterWirelessRefund(GameTestHelper test) {
            verifyFullDelivery(test, TianshuTests.block("overloaded_pattern_provider"), Layout.WIRELESS_TARGET_REMOVED, CpuKind.ECO);
        }
    }

    public static final class QuantumCpuTests {
        @PrefixGameTestTemplate(false)
        @GameTest(templateNamespace = "mbv_verification", template = "dispatch_empty", timeoutTicks = 500)
        public static void quantumCpuWaitsForFullDelivery(GameTestHelper test) {
            var providerState = AEBlocks.PATTERN_PROVIDER.block().defaultBlockState()
                    .setValue(PatternProviderBlock.PUSH_DIRECTION, PushDirection.fromDirection(Direction.EAST));
            verifyFullDelivery(test, providerState, Layout.ADJACENT, CpuKind.QUANTUM);
        }
    }

    public static final class QuantumWirelessTests {
        @PrefixGameTestTemplate(false)
        @GameTest(templateNamespace = "mbv_verification", template = "dispatch_empty", timeoutTicks = 500)
        public static void quantumCpuWithWirelessProvider(GameTestHelper test) {
            var block = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("ae2lt:overloaded_pattern_provider"));
            verifyFullDelivery(test, block.defaultBlockState(), Layout.WIRELESS, CpuKind.QUANTUM);
        }
    }

    public static final class TianshuTests {
        @PrefixGameTestTemplate(false)
        @GameTest(templateNamespace = "mbv_verification", template = "tianshu_dispatch_empty", timeoutTicks = 700)
        public static void tianshuWithStandardProvider(GameTestHelper test) {
            var providerState = AEBlocks.PATTERN_PROVIDER.block().defaultBlockState()
                    .setValue(PatternProviderBlock.PUSH_DIRECTION, PushDirection.fromDirection(Direction.EAST));
            verifyFullDelivery(test, providerState, Layout.ADJACENT, CpuKind.TIANSHU);
        }

        @PrefixGameTestTemplate(false)
        @GameTest(templateNamespace = "mbv_verification", template = "tianshu_dispatch_empty", timeoutTicks = 700)
        public static void tianshuWithWirelessProvider(GameTestHelper test) {
            verifyFullDelivery(test, block("extended_overloaded_pattern_provider"), Layout.WIRELESS, CpuKind.TIANSHU);
        }

        @PrefixGameTestTemplate(false)
        @GameTest(templateNamespace = "mbv_verification", template = "tianshu_dispatch_empty", timeoutTicks = 700)
        public static void tianshuCancelsAfterWirelessRefund(GameTestHelper test) {
            verifyFullDelivery(test, block("overloaded_pattern_provider"), Layout.WIRELESS_TARGET_REMOVED, CpuKind.TIANSHU);
        }

        private static BlockPos buildComputer(GameTestHelper test, BlockPos origin, Layout layout) {
            String core = switch (layout) {
                case ADJACENT, ROUND_ROBIN, REMOVE_PROVIDER, VIRTUAL_CARD -> "tianshu_baseline_main_core";
                case WIRELESS -> "tianshu_multidimensional_main_core";
                case WIRELESS_TARGET_REMOVED -> "tianshu_overload_main_core";
            };
            int last = TianshuMultiblockTemplate.SIZE - 1;
            for (var pos : BlockPos.betweenClosed(BlockPos.ZERO, new BlockPos(last, last, last))) {
                var state = switch (TianshuMultiblockTemplate.roleAt(pos)) {
                    case CASING -> block("tianshu_supercomputer_casing");
                    case GLASS -> block("tianshu_supercomputer_glass");
                    case COOLING -> block("phase_change_cooling_unit");
                    case CONTROLLER -> block("tianshu_supercomputer_controller")
                            .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.WEST);
                    case PORT_CANDIDATE -> pos.equals(TianshuMultiblockTemplate.LOWER_PORT)
                            ? block("tianshu_supercomputer_port") : block("phase_change_cooling_unit");
                    case CORE_RESERVED -> pos.equals(new BlockPos(3, 3, 3))
                            ? block(core)
                            : block("tianshu_blank_unit");
                    case IGNORED -> Blocks.AIR.defaultBlockState();
                };
                test.setBlock(origin.offset(pos), state);
            }
            return origin.offset(TianshuMultiblockTemplate.CONTROLLER);
        }

        private static void waitForFormation(GameTestHelper test, BlockPos position) {
            var controller = (TianshuSupercomputerControllerBlockEntity) test.getLevel()
                    .getBlockEntity(test.absolutePos(position));
            test.assertTrue(controller != null && controller.isFormed(),
                    "Waiting for Tianshu formation: " + (controller == null ? "missing controller" : controller.issueText()));
            if (!controller.isFastPlanningEnabled()) {
                controller.toggleFastPlanning();
            }
        }

        private static BlockState block(String id) {
            return BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("ae2lt", id)).defaultBlockState();
        }
    }

    @PrefixGameTestTemplate(false)
    @GameTest(templateNamespace = "mbv_verification", template = "dispatch_empty")
    public static void legacyDispatcherIsRemoved(GameTestHelper test) {
        var id = MultiblockViewer.id("material_dispatcher");
        test.assertFalse(BuiltInRegistries.BLOCK.keySet().contains(id), "Legacy dispatcher block must be absent");
        test.assertFalse(BuiltInRegistries.ITEM.keySet().contains(id), "Legacy dispatcher item must be absent");
        test.assertFalse(BuiltInRegistries.BLOCK_ENTITY_TYPE.keySet().contains(id), "Legacy dispatcher block entity type must be absent");
        test.assertTrue(test.getLevel().getRecipeManager().byKey(id).isEmpty(), "Legacy dispatcher recipe must be absent");
        test.assertTrue(BuiltInRegistries.ITEM.containsKey(MultiblockViewer.id("dispatch_receipt")),
                "Existing encoded patterns must keep their dispatch request item");
        test.succeed();
    }

    @PrefixGameTestTemplate(false)
    @GameTest(templateNamespace = "mbv_verification", template = "dispatch_empty", timeoutTicks = 400)
    public static void waitsForFullDelivery(GameTestHelper test) {
        var providerState = AEBlocks.PATTERN_PROVIDER.block().defaultBlockState()
                .setValue(PatternProviderBlock.PUSH_DIRECTION, PushDirection.fromDirection(Direction.EAST));
        verifyFullDelivery(test, providerState, Layout.ADJACENT);
    }

    @PrefixGameTestTemplate(false)
    @GameTest(templateNamespace = "mbv_verification", template = "dispatch_empty", timeoutTicks = 400)
    public static void usesBothOutputFaces(GameTestHelper test) {
        verifyFullDelivery(test, AEBlocks.PATTERN_PROVIDER.block().defaultBlockState()
                .setValue(PatternProviderBlock.PUSH_DIRECTION, PushDirection.ALL), Layout.ROUND_ROBIN);
    }

    @PrefixGameTestTemplate(false)
    @GameTest(templateNamespace = "mbv_verification", template = "dispatch_empty", timeoutTicks = 400)
    public static void removalCancelsPartialDelivery(GameTestHelper test) {
        verifyFullDelivery(test, AEBlocks.PATTERN_PROVIDER.block().defaultBlockState(), Layout.REMOVE_PROVIDER);
    }

    public static final class VirtualCardTests {
        @PrefixGameTestTemplate(false)
        @GameTest(templateNamespace = "mbv_verification", template = "dispatch_empty", timeoutTicks = 400)
        public static void virtualCardWaitsForPhysicalDelivery(GameTestHelper test) {
            verifyFullDelivery(test, AEBlocks.PATTERN_PROVIDER.block().defaultBlockState(), Layout.VIRTUAL_CARD);
        }
    }

    public static final class PigmeeTests {
        @PrefixGameTestTemplate(false)
        @GameTest(templateNamespace = "mbv_verification", template = "dispatch_empty", timeoutTicks = 400)
        public static void pigmeeWaitsForFullDelivery(GameTestHelper test) throws ReflectiveOperationException {
            var block = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("ae2lt:pigmee_pattern_provider"));
            @SuppressWarnings("unchecked")
            var direction = (EnumProperty<PushDirection>) block.getClass().getField("PUSH_DIRECTION").get(null);
            verifyFullDelivery(test, block.defaultBlockState()
                    .setValue(direction, PushDirection.fromDirection(Direction.EAST)), Layout.ADJACENT);
        }
    }

    public static final class OverloadedProviderTests {
        @PrefixGameTestTemplate(false)
        @GameTest(templateNamespace = "mbv_verification", template = "dispatch_empty", timeoutTicks = 500)
        public static void overloadedAdjacentWaitsForFullDelivery(GameTestHelper test) {
            var block = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("ae2lt:overloaded_pattern_provider"));
            verifyFullDelivery(test, block.defaultBlockState(), Layout.ADJACENT);
        }

        @PrefixGameTestTemplate(false)
        @GameTest(templateNamespace = "mbv_verification", template = "dispatch_empty", timeoutTicks = 500)
        public static void overloadedWirelessWaitsForDelivery(GameTestHelper test) {
            var block = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("ae2lt:overloaded_pattern_provider"));
            verifyFullDelivery(test, block.defaultBlockState(), Layout.WIRELESS);
        }

        @PrefixGameTestTemplate(false)
        @GameTest(templateNamespace = "mbv_verification", template = "dispatch_empty", timeoutTicks = 500)
        public static void extendedOverloadedWirelessWaitsForDelivery(GameTestHelper test) {
            var block = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("ae2lt:extended_overloaded_pattern_provider"));
            verifyFullDelivery(test, block.defaultBlockState(), Layout.WIRELESS);
        }

        @PrefixGameTestTemplate(false)
        @GameTest(templateNamespace = "mbv_verification", template = "dispatch_empty", timeoutTicks = 500)
        public static void wirelessRefundCancelsOrder(GameTestHelper test) {
            var block = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("ae2lt:overloaded_pattern_provider"));
            verifyFullDelivery(test, block.defaultBlockState(), Layout.WIRELESS_TARGET_REMOVED);
        }

        @PrefixGameTestTemplate(false)
        @GameTest(templateNamespace = "mbv_verification", template = "dispatch_empty", timeoutTicks = 500)
        public static void refusedRefundCanResumeDelivery(GameTestHelper test) {
            verifyRefundRecovery(test, WirelessRefundTest.Scenario.NO_SPACE);
        }

        @PrefixGameTestTemplate(false)
        @GameTest(templateNamespace = "mbv_verification", template = "dispatch_empty", timeoutTicks = 500)
        public static void partialRefundWaitsForTheRemainingDelivery(GameTestHelper test) {
            verifyRefundRecovery(test, WirelessRefundTest.Scenario.TWO_ITEMS);
        }

        @PrefixGameTestTemplate(false)
        @GameTest(templateNamespace = "mbv_verification", template = "dispatch_empty", timeoutTicks = 500)
        public static void legacyRefundRetriesWhenCpuReturns(GameTestHelper test) {
            verifyRefundRecovery(test, WirelessRefundTest.Scenario.LEGACY_REFUND);
        }

        private static void verifyRefundRecovery(GameTestHelper test, WirelessRefundTest.Scenario scenario) {
            var block = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("ae2lt:overloaded_pattern_provider"));
            verifyFullDelivery(test, block.defaultBlockState(), Layout.WIRELESS_TARGET_REMOVED, CpuKind.BASE,
                    new WirelessRefundTest(scenario));
        }
    }

    private static void verifyFullDelivery(GameTestHelper test, BlockState providerState, Layout layout) {
        verifyFullDelivery(test, providerState, layout, CpuKind.BASE);
    }

    private static void verifyFullDelivery(GameTestHelper test, BlockState providerState, Layout layout, CpuKind cpuKind) {
        verifyFullDelivery(test, providerState, layout, cpuKind, null);
    }

    private static void verifyFullDelivery(GameTestHelper test, BlockState providerState, Layout layout, CpuKind cpuKind,
                                           WirelessRefundTest recovery) {
        boolean wireless = layout == Layout.WIRELESS || layout == Layout.WIRELESS_TARGET_REMOVED;
        var computerOrigin = new BlockPos(1, 3, 1);
        var drivePos = switch (cpuKind) {
            case TIANSHU -> computerOrigin.offset(3, -1, 3);
            case ECO, ECO_POOLED -> computerOrigin.offset(2, 1, 0);
            default -> new BlockPos(1, 1, 1);
        };
        var providerPos = drivePos.east();
        var adjacentPos = providerPos.east();
        var chestPos = switch (layout) {
            case WIRELESS, WIRELESS_TARGET_REMOVED -> adjacentPos.south();
            case ROUND_ROBIN -> providerPos.above();
            default -> adjacentPos;
        };
        test.setBlock(cpuKind.isEco() ? drivePos.below() : drivePos.west(), AEBlocks.CREATIVE_ENERGY_CELL.block());
        test.setBlock(drivePos, AEBlocks.DRIVE.block());
        var cpuPos = switch (cpuKind) {
            case BASE -> {
                var pos = drivePos.south();
                test.setBlock(pos, AEBlocks.CRAFTING_STORAGE_64K.block());
                yield pos;
            }
            case QUANTUM -> {
                var pos = drivePos.above();
                test.setBlock(pos, BuiltInRegistries.BLOCK.get(ResourceLocation.parse("advanced_ae:quantum_core")));
                yield pos;
            }
            case TIANSHU -> TianshuTests.buildComputer(test, computerOrigin, layout);
            case ECO -> EcoTests.buildComputer(test, computerOrigin, false);
            case ECO_POOLED -> {
                var core = EcoTests.buildComputer(test, computerOrigin, true);
                EcoTests.buildComputer(test, computerOrigin.above(4), true);
                for (int y = 1; y <= 4; y++) {
                    test.setBlock(drivePos.above(y), AEBlocks.DRIVE.block());
                }
                yield core;
            }
        };
        test.setBlock(providerPos, providerState);
        test.setBlock(chestPos, Blocks.CHEST);
        if (wireless || layout == Layout.ROUND_ROBIN) {
            test.setBlock(adjacentPos, Blocks.CHEST);
        }

        var level = test.getLevel();
        var provider = (AENetworkedBlockEntity) level.getBlockEntity(test.absolutePos(providerPos));
        var standard = provider instanceof PatternProviderBlockEntity standardProvider ? standardProvider : null;
        if (wireless) {
            bindWirelessChest(test, provider, chestPos);
        }
        if (standard != null) {
            if (layout == Layout.VIRTUAL_CARD) {
                installVirtualCard(standard);
            }
            standard.getLogic().getConfigManager().putSetting(Settings.LOCK_CRAFTING_MODE, LockCraftingMode.LOCK_UNTIL_RESULT);
        }
        var drive = (DriveBlockEntity) level.getBlockEntity(test.absolutePos(drivePos));
        var chest = (ChestBlockEntity) level.getBlockEntity(test.absolutePos(chestPos));
        var redstone = AEItemKey.of(Items.REDSTONE);
        var name = Component.literal("Test structure");
        var structureId = MultiblockViewer.id("test_structure");
        // The terminal receives the key through WriteDispatchPattern before the network ever sees the pattern.
        // The network codec normalizes literal arguments inside the translated receipt name.
        var packetBuffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess());
        AEItemKey receipt;
        try {
            ItemStack.OPTIONAL_STREAM_CODEC.encode(packetBuffer, DispatchReceipt.create(structureId, "base", name));
            receipt = AEItemKey.of(ItemStack.OPTIONAL_STREAM_CODEC.decode(packetBuffer));
        } finally {
            packetBuffer.release();
        }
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
            DispatchCpu cpu;
            long inserted;
        }
        var request = new Request();
        var source = IActionSource.empty();
        test.startSequence().thenWaitUntil(() -> {
            if (cpuKind == CpuKind.TIANSHU) {
                TianshuTests.waitForFormation(test, cpuPos);
            }
            if (cpuKind.isEco()) {
                EcoTests.waitForFormation(test, cpuPos, cpuKind == CpuKind.ECO_POOLED);
            }
            var grid = provider.getMainNode().getGrid();
            test.assertTrue(grid != null && grid.getEnergyService().isNetworkPowered(), "Waiting for the ME network");
            var crafting = grid.getCraftingService();
            var cpu = crafting.getCpus().stream().filter(cpuKind::matches).findFirst().orElse(null);
            test.assertTrue(cpu != null && !crafting.getCraftingFor(receipt).isEmpty(),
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
            var result = crafting.submitJob(plan, null, cpu, true, source);
            test.assertTrue(result.successful(), "Submitting two sets: " + result.errorCode() + " " + result.errorDetail());
            if (cpuKind == CpuKind.ECO_POOLED) {
                var lower = (DispatchCpuHost) EcoTests.coreAt(test, cpuPos);
                var upper = (DispatchCpuHost) EcoTests.coreAt(test, cpuPos.above(4));
                request.cpu = java.util.stream.Stream.concat(lower.mbv$getDispatchCpus().stream(),
                                upper.mbv$getDispatchCpus().stream())
                        .filter(logic -> logic.getLastLink() != null).findFirst().orElseThrow();
            } else if (cpuKind != CpuKind.BASE) {
                var core = (DispatchCpuHost) level.getBlockEntity(test.absolutePos(cpuPos));
                request.cpu = core.mbv$getDispatchCpus().stream().filter(logic -> logic.getLastLink() != null)
                        .findFirst().orElseThrow();
            } else {
                request.cpu = (DispatchCpu) ((CraftingCPUCluster) cpu).craftingLogic;
            }
            request.link = request.cpu.getLastLink();
            test.assertTrue(request.link != null && request.link.isStandalone(), "The CPU has a standalone dispatch job");
        }).thenWaitUntil(() ->
                test.assertTrue(chest.getItem(0).is(Items.REDSTONE) && chest.getItem(0).getCount() == 64,
                        "Waiting for partial delivery"))
                .thenExecuteAfter(20, () -> {
                    var grid = provider.getMainNode().getGrid();
                    test.assertTrue(request.cpu.getWaitingFor(receipt) == 1,
                            "The CPU must still be waiting for the first delivery");
                    test.assertTrue(!request.link.isDone() && !request.link.isCanceled(), "Partial delivery must keep the job active");
                    if (standard != null) {
                        test.assertTrue(standard.getLogic().getCraftingLockedReason() == LockCraftingMode.LOCK_UNTIL_RESULT,
                                "The provider must stay locked while delivery is incomplete");
                    }
                    test.assertTrue(request.cpu.insert(receipt, 1, Actionable.MODULATE) == 0
                            && request.cpu.getWaitingFor(receipt) == 1,
                            "An old physical receipt must not complete a pending delivery");
                    test.assertTrue(grid.getStorageService().getCachedInventory().get(receipt) == 0,
                            "Partial delivery must not produce an item");
                    var saved = provider.saveWithoutMetadata(level.registryAccess());
                    provider.loadWithComponents(saved, level.registryAccess());
                    var restored = provider.saveWithoutMetadata(level.registryAccess());
                    var ticketTag = wireless ? WirelessDispatchProvider.TICKET_TAG : DirectDispatchProvider.TICKET_TAG;
                    var ticket = saved.getCompound(ticketTag);
                    var restoredTicket = restored.getCompound(ticketTag);
                    test.assertTrue(ticket.hasUUID("id") && ticket.equals(restoredTicket),
                            "The provider must save and restore the exact crafting job");
                    if (layout == Layout.REMOVE_PROVIDER) {
                        level.destroyBlock(test.absolutePos(providerPos), true);
                        return;
                    }
                    if (layout == Layout.WIRELESS_TARGET_REMOVED) {
                        if (recovery != null) {
                            recovery.prepare(test, provider, drive);
                        }
                        test.setBlock(chestPos, Blocks.AIR);
                        return;
                    }
                    for (int i = 1; i < chest.getContainerSize(); i++) {
                        chest.setItem(i, ItemStack.EMPTY);
                    }
                })
                .thenWaitUntil(() -> {
                    var grid = drive.getMainNode().getGrid();
                    if (layout == Layout.REMOVE_PROVIDER) {
                        test.assertTrue(request.cpu.getLastLink() == null && request.link.isCanceled(),
                                "Breaking a provider with six materials pending must release its CPU");
                        test.assertTrue(chest.countItem(Items.REDSTONE) == 64
                                        && grid.getStorageService().getCachedInventory().get(redstone) == 70,
                                "Delivered materials must stay in the chest and the unshipped batch must return to ME");
                        return;
                    }
                    if (recovery != null) {
                        recovery.check(test, provider, chestPos, request.link, request.cpu);
                        return;
                    }
                    if (layout == Layout.WIRELESS_TARGET_REMOVED) {
                        test.assertTrue(request.cpu.getLastLink() == null && request.link.isCanceled(),
                                "Returning undelivered materials must cancel the order");
                        test.assertTrue(grid.getStorageService().getCachedInventory().get(redstone) == 76,
                                "Expected the six queued items and seventy unshipped items back in the network");
                        return;
                    }
                    int delivered = 0;
                    for (int i = 0; i < chest.getContainerSize(); i++) {
                        var stack = chest.getItem(i);
                        if (stack.is(Items.REDSTONE)) {
                            delivered += stack.getCount();
                        }
                    }
                    if (layout == Layout.ROUND_ROBIN) {
                        var second = (ChestBlockEntity) level.getBlockEntity(test.absolutePos(adjacentPos));
                        test.assertTrue(delivered == 70 && second.countItem(Items.REDSTONE) == 70,
                                "Both output faces must receive one whole batch");
                    } else {
                        test.assertTrue(delivered == 140, "Expected exactly 140 delivered items, found " + delivered);
                    }
                    if (wireless) {
                        var adjacent = (ChestBlockEntity) level.getBlockEntity(test.absolutePos(adjacentPos));
                        test.assertTrue(adjacent.isEmpty(), "The unbound adjacent chest must stay empty");
                    }
                    test.assertTrue(grid.getStorageService().getCachedInventory().get(receipt) == 0,
                            "Virtual completion must not add any receipt to ME storage");
                    if (standard != null) {
                        test.assertTrue(standard.getLogic().getReturnInv().isEmpty(), "The provider return slots must stay empty");
                        test.assertTrue(standard.getLogic().getCraftingLockedReason() == LockCraftingMode.NONE,
                                "The delivery acknowledgement must release the provider lock");
                    }
                    test.assertTrue(request.cpu.getWaitingFor(receipt) == 0,
                            "Waiting for the CPU to complete the order");
                    test.assertTrue(request.cpu.getLastLink() == null && !request.link.isCanceled(), "The order must finish normally");
                }).thenSucceed();
    }

    private static void bindWirelessChest(GameTestHelper test, AENetworkedBlockEntity provider, BlockPos chestPos) {
        try {
            var modeType = provider.getClass().getMethod("getProviderMode").getReturnType();
            var wireless = Arrays.stream(modeType.getEnumConstants())
                    .filter(mode -> ((Enum<?>) mode).name().equals("WIRELESS")).findFirst().orElseThrow();
            provider.getClass().getMethod("setProviderMode", modeType).invoke(provider, wireless);
            boolean bound = (boolean) provider.getClass()
                    .getMethod("addOrUpdateConnection", net.minecraft.resources.ResourceKey.class, BlockPos.class, Direction.class)
                    .invoke(provider, test.getLevel().dimension(), test.absolutePos(chestPos), Direction.WEST);
            test.assertTrue(bound, "The provider must bind the non-adjacent chest");
        } catch (ReflectiveOperationException error) {
            throw new AssertionError("Could not configure a wireless overloaded provider", error);
        }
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
            // Applied Flux supplies the slots used by the provider menu when both add-ons are present.
            var upgrades = logic instanceof IUpgradeableObject host && ModList.get().isLoaded("appflux")
                    ? host.getUpgrades() : (IUpgradeInventory) logic.getClass().getMethod("eap$getCompatUpgrades").invoke(logic);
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
