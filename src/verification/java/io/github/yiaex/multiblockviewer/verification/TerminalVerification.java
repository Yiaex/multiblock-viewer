package io.github.yiaex.multiblockviewer.verification;

import appeng.api.config.Actionable;
import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.features.GridLinkables;
import appeng.api.implementations.items.IAEItemPowerStorage;
import appeng.api.networking.security.IActionSource;
import appeng.api.orientation.IOrientationStrategy;
import appeng.api.parts.IPartItem;
import appeng.api.parts.PartHelper;
import appeng.api.stacks.AEItemKey;
import appeng.api.util.AEColor;
import appeng.blockentity.networking.WirelessAccessPointBlockEntity;
import appeng.blockentity.storage.DriveBlockEntity;
import appeng.core.definitions.AEBlocks;
import appeng.core.definitions.AEItems;
import appeng.core.definitions.AEParts;
import appeng.helpers.IPatternTerminalMenuHost;
import appeng.menu.MenuOpener;
import appeng.menu.locator.MenuLocators;
import appeng.menu.me.items.PatternEncodingTermMenu;
import appeng.parts.AEBasePart;
import appeng.parts.encoding.EncodingMode;
import io.github.yiaex.multiblockviewer.MultiblockViewer;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Opens real terminals, calls the handler selected by JEI, and encodes the result on the server. */
final class TerminalVerification<R> {
    private record Terminal(MenuType<?> menu, Direction side, ResourceLocation item) {}
    private enum Phase { OPEN, TRANSFER, VERIFY }

    private final Minecraft minecraft = Minecraft.getInstance();
    private final IJeiRuntime runtime;
    private final RecipeType<R> type;
    private final R recipe;
    private final List<Terminal> terminals = new ArrayList<>();
    private final BlockPos cable;
    private final BlockPos accessPoint;
    private final CompletableFuture<Void> setup;
    private CompletableFuture<Boolean> serverCheck;
    private Phase phase = Phase.OPEN;
    private int terminalIndex;
    private int ticks;

    static <R> void run(IJeiRuntime runtime, RecipeType<R> type) {
        var test = new TerminalVerification<>(runtime, type);
        NeoForge.EVENT_BUS.addListener(test::tick);
    }

    private TerminalVerification(IJeiRuntime runtime, RecipeType<R> type) {
        this.runtime = runtime;
        this.type = type;
        var manager = runtime.getRecipeManager();
        var category = manager.getRecipeCategory(type);
        recipe = manager.createRecipeLookup(type).get()
                .filter(candidate -> RenderFixtures.PLACEMENTS.equals(category.getRegistryName(candidate)))
                .findFirst().orElseThrow();
        terminals.add(new Terminal(PatternEncodingTermMenu.TYPE, Direction.NORTH, null));
        if (ModList.get().isLoaded("ae2wtlib")) {
            addWireless("ae2wtlib:wireless_pattern_encoding_terminal");
        }
        if (ModList.get().isLoaded("ae2lt")) {
            var wired = BuiltInRegistries.MENU.get(ResourceLocation.parse("ae2lt:tianshu_pattern_encoding_terminal"));
            terminals.add(new Terminal(java.util.Objects.requireNonNull(wired), Direction.SOUTH, null));
            addWireless("ae2lt:wireless_tianshu_pattern_encoding_terminal");
        }
        cable = minecraft.player.blockPosition().above(2);
        accessPoint = cable.east();
        setup = minecraft.getSingleplayerServer().submit(() -> buildNetwork(serverPlayer()));
    }

    private void addWireless(String id) {
        var key = ResourceLocation.parse(id);
        terminals.add(new Terminal(java.util.Objects.requireNonNull(BuiltInRegistries.MENU.get(key)), null, key));
    }

    private ServerPlayer serverPlayer() {
        return minecraft.getSingleplayerServer().getPlayerList().getPlayer(minecraft.player.getUUID());
    }

    private void buildNetwork(ServerPlayer player) {
        var level = player.serverLevel();
        level.setBlockAndUpdate(cable, Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(cable.west(), AEBlocks.CREATIVE_ENERGY_CELL.block().defaultBlockState());
        var antenna = AEBlocks.WIRELESS_ACCESS_POINT.block().defaultBlockState();
        level.setBlockAndUpdate(accessPoint, IOrientationStrategy.get(antenna).setFacing(antenna, Direction.EAST));
        require(PartHelper.setPart(level, cable, null, player, AEParts.GLASS_CABLE.item(AEColor.TRANSPARENT)) != null,
                "Could not place the test cable");
        require(PartHelper.setPart(level, cable, Direction.NORTH, player, AEParts.PATTERN_ENCODING_TERMINAL.asItem()) != null,
                "Could not place the AE2 Pattern Encoding Terminal");
        if (ModList.get().isLoaded("ae2lt")) {
            level.setBlockAndUpdate(cable.below(), AEBlocks.DRIVE.block().defaultBlockState());
            var drive = (DriveBlockEntity) level.getBlockEntity(cable.below());
            drive.getInternalInventory().addItems(AEItems.ITEM_CELL_64K.stack());
            var item = BuiltInRegistries.ITEM.get(ResourceLocation.parse("ae2lt:tianshu_pattern_encoding_terminal"));
            require(item instanceof IPartItem<?> part && PartHelper.setPart(level, cable, Direction.SOUTH, player, part) != null,
                    "Could not place the wired Tianshu terminal");
        }
        for (int index = 0; index < terminals.size(); index++) {
            var terminal = terminals.get(index);
            if (terminal.item() == null) {
                continue;
            }
            var item = BuiltInRegistries.ITEM.get(terminal.item());
            var stack = new ItemStack(item);
            var link = GridLinkables.get(item);
            require(link != null && link.canLink(stack), "Wireless terminal has no link handler");
            link.link(stack, GlobalPos.of(level.dimension(), accessPoint));
            var power = (IAEItemPowerStorage) item;
            power.injectAEPower(stack, power.getAEMaxPower(stack), Actionable.MODULATE);
            player.getInventory().setItem(index + 1, stack);
        }
        player.inventoryMenu.broadcastChanges();
    }

    private boolean open(Terminal terminal) {
        var player = serverPlayer();
        var level = player.serverLevel();
        if (!(level.getBlockEntity(accessPoint) instanceof WirelessAccessPointBlockEntity antenna) || !antenna.isActive()) {
            return false;
        }
        if (terminal.item() == null) {
            var part = (AEBasePart) PartHelper.getPart(level, cable, terminal.side());
            require(MenuOpener.open(terminal.menu(), player, MenuLocators.forPart(part)), "Wired terminal failed to open");
        } else {
            require(MenuOpener.open(terminal.menu(), player, MenuLocators.forInventorySlot(terminalIndex + 1)),
                    "Wireless terminal failed to open");
        }
        var menu = (PatternEncodingTermMenu) player.containerMenu;
        menu.setMode(EncodingMode.CRAFTING);
        return true;
    }

    private void tick(ClientTickEvent.Post event) {
        if (terminalIndex >= terminals.size()) {
            return;
        }
        var terminal = terminals.get(terminalIndex);
        var id = BuiltInRegistries.MENU.getKey(terminal.menu());
        try {
            require(++ticks < 400, "Timed out in " + phase + " for " + id);
            if (!setup.isDone()) {
                return;
            }
            setup.join();
            var player = minecraft.player;
            require(player != null, "Client disconnected while testing " + id);
            switch (phase) {
                case OPEN -> {
                    // The wireless menu locates its host in the client's matching inventory slot.
                    if (terminal.item() != null && !player.getInventory().getItem(terminalIndex + 1)
                            .is(BuiltInRegistries.ITEM.get(terminal.item()))) {
                        return;
                    }
                    if (onServer(() -> open(terminal))) {
                        phase = Phase.TRANSFER;
                    }
                }
                case TRANSFER -> {
                    if (player.containerMenu instanceof PatternEncodingTermMenu menu && menu.getType() == terminal.menu()) {
                        var category = runtime.getRecipeManager().getRecipeCategory(type);
                        var handler = runtime.getRecipeTransferManager().getRecipeTransferHandler(menu, category)
                                .orElseThrow(() -> new AssertionError("JEI found no Viewer transfer handler for " + id));
                        require(type.equals(handler.getRecipeType()), "JEI selected a different mod's transfer handler");
                        require(handler.transferRecipe(menu, recipe, null, player, false, true) == null, "JEI refused " + id);
                        phase = Phase.VERIFY;
                    }
                }
                case VERIFY -> {
                    if (onServer(() -> checkAndEncode(terminal))) {
                        MultiblockViewer.LOG.info("MBV TERMINAL PASS {}: JEI filled and AE2 encoded the processing pattern", id);
                        terminalIndex++;
                        phase = Phase.OPEN;
                        ticks = 0;
                        if (terminalIndex == terminals.size()) {
                            minecraft.stop();
                        }
                    }
                }
            }
        } catch (RuntimeException | AssertionError error) {
            MultiblockViewer.LOG.error("MBV TERMINAL FAIL " + id, error);
            terminalIndex = terminals.size();
            minecraft.stop();
        }
    }

    private boolean onServer(java.util.function.Supplier<Boolean> action) {
        if (serverCheck == null) {
            serverCheck = minecraft.getSingleplayerServer().submit(action);
        }
        if (!serverCheck.isDone()) {
            return false;
        }
        boolean result = serverCheck.join();
        serverCheck = null;
        return result;
    }

    private boolean checkAndEncode(Terminal terminal) {
        var player = serverPlayer();
        if (!(player.containerMenu instanceof PatternEncodingTermMenu menu) || menu.getType() != terminal.menu()) {
            throw new AssertionError("Server terminal closed before the transfer was applied");
        }
        var logic = ((IPatternTerminalMenuHost) menu.getTarget()).getLogic();
        var receipt = logic.getEncodedOutputInv().getStack(0);
        if (receipt == null) {
            return false;
        }
        var receiptItem = BuiltInRegistries.ITEM.get(MultiblockViewer.id("dispatch_receipt"));
        require(receipt.what() instanceof AEItemKey key && key.is(receiptItem),
                "Output must be a material dispatch receipt");
        require(menu.getMode() == EncodingMode.PROCESSING, "The terminal did not switch from crafting to processing");
        boolean bedCount = false;
        var inputs = logic.getEncodedInputInv();
        for (int i = 0; i < inputs.size(); i++) {
            var stack = inputs.getStack(i);
            if (stack != null && stack.what().equals(AEItemKey.of(Items.WHITE_BED))) {
                bedCount = stack.amount() == 2;
            }
        }
        require(bedCount, "The real processing slots did not receive two white beds");
        var menuId = BuiltInRegistries.MENU.getKey(terminal.menu());
        if (menuId != null && menuId.getNamespace().equals("ae2lt")) {
            // Tianshu's native Encode action consumes blank patterns from ME storage.
            var storage = menu.getGridNode().getGrid().getStorageService().getInventory();
            require(storage.insert(AEItemKey.of(AEItems.BLANK_PATTERN.stack()), 1, Actionable.MODULATE,
                    IActionSource.empty()) == 1, "Could not put a blank pattern in the Tianshu network");
        } else {
            logic.getBlankPatternInv().setItemDirect(0, AEItems.BLANK_PATTERN.stack());
        }
        menu.encode();
        var pattern = logic.getEncodedPatternInv().getStackInSlot(0);
        require(AEItems.PROCESSING_PATTERN.is(pattern), "The terminal must encode a normal AE2 processing pattern");
        var details = PatternDetailsHelper.decodePattern(pattern, player.serverLevel());
        require(details != null && details.getPrimaryOutput().equals(receipt), "The encoded pattern lost its receipt");
        player.closeContainer();
        return true;
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
