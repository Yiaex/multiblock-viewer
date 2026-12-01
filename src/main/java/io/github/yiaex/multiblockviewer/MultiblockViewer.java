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
import org.apache.maven.artifact.versioning.ArtifactVersion;
import org.apache.maven.artifact.versioning.DefaultArtifactVersion;
import org.slf4j.Logger;

@Mod(MultiblockViewer.ID)
public final class MultiblockViewer {
    public static final String ID = "multiblock_viewer";
    public static final Logger LOG = LogUtils.getLogger();
    private static final String AE2_ID = "ae2";
    private static final ArtifactVersion MIN_AE2_VERSION = new DefaultArtifactVersion("19.2.19");

    public MultiblockViewer(ModContainer container, IEventBus bus) {
        if (FMLEnvironment.dist == Dist.CLIENT) {
            ViewerClient.register(container, bus);
        }
        if (supportsAe2Dispatch()) {
            Ae2Integration.register(bus);
        } else {
            ModList.get().getModContainerById(AE2_ID).ifPresent(ae2 -> LOG.warn(
                    "AE2 material dispatch is disabled for AE2 {}. Supported versions are {} and newer in the 19.x series.",
                    ae2.getModInfo().getVersion(), MIN_AE2_VERSION));
        }
    }

    public static boolean supportsAe2Dispatch() {
        return ModList.get().getModContainerById(AE2_ID)
                .map(ae2 -> ae2.getModInfo().getVersion())
                .filter(version -> version.getMajorVersion() == MIN_AE2_VERSION.getMajorVersion())
                .filter(version -> version.compareTo(MIN_AE2_VERSION) >= 0)
                .isPresent();
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(ID, path);
    }
}
