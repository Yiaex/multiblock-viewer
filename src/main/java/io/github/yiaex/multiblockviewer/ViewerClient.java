package io.github.yiaex.multiblockviewer;

import io.github.yiaex.multiblockviewer.config.ViewerConfig;
import io.github.yiaex.multiblockviewer.rendering.PreviewRenderer;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;

final class ViewerClient {
    private ViewerClient() {}

    static void register(ModContainer container, IEventBus bus) {
        bus.addListener(ViewerClient::registerReloadListeners);
        container.registerConfig(ModConfig.Type.CLIENT, ViewerConfig.SPEC);
    }

    private static void registerReloadListeners(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((ResourceManagerReloadListener) manager -> PreviewRenderer.modelsReloaded());
    }
}
