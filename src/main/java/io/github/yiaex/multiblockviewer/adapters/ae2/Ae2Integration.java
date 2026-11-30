package io.github.yiaex.multiblockviewer.adapters.ae2;

import appeng.api.AECapabilities;
import io.github.yiaex.multiblockviewer.MultiblockViewer;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class Ae2Integration {
    private static final String ID = MultiblockViewer.ID;
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ID);
    private static final DeferredRegister<BlockEntityType<?>> ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, ID);

    static final DeferredBlock<DispatcherBlock> DISPATCHER =
            BLOCKS.register("material_dispatcher", () -> new DispatcherBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.IRON_BLOCK)));
    static final DeferredItem<BlockItem> DISPATCHER_ITEM =
            ITEMS.registerSimpleBlockItem(DISPATCHER);
    static final DeferredHolder<BlockEntityType<?>, BlockEntityType<DispatcherEntity>> DISPATCHER_ENTITY =
            ENTITIES.register("material_dispatcher", () -> BlockEntityType.Builder.of(DispatcherEntity::new, DISPATCHER.get()).build(null));
    static final DeferredItem<Item> RECEIPT =
            ITEMS.register("dispatch_receipt", () -> new Item(new Item.Properties()));

    private Ae2Integration() {}

    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        ENTITIES.register(bus);
        bus.addListener(Ae2Integration::capabilities);
        bus.addListener(Ae2Integration::network);
        bus.addListener(Ae2Integration::creative);
    }

    private static void capabilities(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(AECapabilities.CRAFTING_MACHINE, DISPATCHER_ENTITY.get(), (entity, side) -> entity);
    }

    private static void network(RegisterPayloadHandlersEvent event) {
        event.registrar("1").optional().playToServer(WriteDispatchPattern.TYPE, WriteDispatchPattern.CODEC,
                WriteDispatchPattern::handle);
    }

    private static void creative(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey().equals(CreativeModeTabs.REDSTONE_BLOCKS)) {
            event.accept(DISPATCHER_ITEM);
        }
    }
}
