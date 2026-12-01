package io.github.yiaex.multiblockviewer.adapters.ae2;

import io.github.yiaex.multiblockviewer.MultiblockViewer;
import io.github.yiaex.multiblockviewer.compat.EcoDispatchApi;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.common.NeoForge;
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
    static final DeferredHolder<BlockEntityType<?>, BlockEntityType<DispatcherEntity>> DISPATCHER_ENTITY =
            ENTITIES.register("material_dispatcher", () -> BlockEntityType.Builder.of(DispatcherEntity::new, DISPATCHER.get()).build(null));
    static final DeferredItem<Item> RECEIPT =
            ITEMS.register("dispatch_receipt", () -> new Item(new Item.Properties()));

    private Ae2Integration() {}

    public static void register(IEventBus bus) {
        // Preserve registered IDs for dispatchers placed or stored by older versions.
        ITEMS.registerSimpleBlockItem(DISPATCHER);
        BLOCKS.register(bus);
        ITEMS.register(bus);
        ENTITIES.register(bus);
        bus.addListener(Ae2Integration::network);
        NeoForge.EVENT_BUS.addListener(RemovedDispatches::retry);
        if (ModList.get().isLoaded("ae2lt") && EcoDispatchApi.isAvailable()) {
            bus.addListener(Ae2Integration::registerTianshuPlanning);
        }
    }

    private static void registerTianshuPlanning(FMLCommonSetupEvent event) {
        event.enqueueWork(TianshuEcoPlanning::register);
    }

    private static void network(RegisterPayloadHandlersEvent event) {
        event.registrar("1").optional().playToServer(WriteDispatchPattern.TYPE, WriteDispatchPattern.CODEC,
                WriteDispatchPattern::handle);
    }

}
