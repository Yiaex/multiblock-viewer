package io.github.yiaex.multiblockviewer;

import com.mojang.logging.LogUtils;
import io.github.yiaex.multiblockviewer.config.ViewerConfig;
import io.github.yiaex.multiblockviewer.rendering.PreviewRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import org.slf4j.Logger;

@Mod(value = MultiblockViewer.ID, dist = Dist.CLIENT)
public final class MultiblockViewer {
    public static final String ID = "multiblock_viewer";
    public static final Logger LOG = LogUtils.getLogger();

    public MultiblockViewer(ModContainer container, IEventBus bus) {
        bus.addListener(this::registerReloadListeners);
        container.registerConfig(ModConfig.Type.CLIENT, ViewerConfig.SPEC);
    }

    private void registerReloadListeners(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((ResourceManagerReloadListener) manager -> PreviewRenderer.modelsReloaded());
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(ID, path);
    }
}

