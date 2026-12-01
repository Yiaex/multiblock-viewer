package io.github.yiaex.multiblockviewer.adapters.ae2;

import io.github.yiaex.multiblockviewer.MultiblockViewer;
import io.github.yiaex.multiblockviewer.compat.EcoDispatchApi;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class Ae2Integration {
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MultiblockViewer.ID);
    static final DeferredItem<Item> RECEIPT =
            ITEMS.register("dispatch_receipt", () -> new Item(new Item.Properties()));

    private Ae2Integration() {}

    public static void register(IEventBus bus) {
        ITEMS.register(bus);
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
