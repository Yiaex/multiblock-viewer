package io.github.yiaex.multiblockviewer;

import com.mojang.logging.LogUtils;
import io.github.yiaex.multiblockviewer.adapters.ae2.Ae2Integration;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLEnvironment;
import org.slf4j.Logger;

@Mod(MultiblockViewer.ID)
public final class MultiblockViewer {
    public static final String ID = "multiblock_viewer";
    public static final Logger LOG = LogUtils.getLogger();

    public MultiblockViewer(ModContainer container, IEventBus bus) {
        if (FMLEnvironment.dist == Dist.CLIENT) {
            ViewerClient.register(container, bus);
        }
        if (ModList.get().isLoaded("ae2")) {
            Ae2Integration.register(bus);
        }
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(ID, path);
    }
}
