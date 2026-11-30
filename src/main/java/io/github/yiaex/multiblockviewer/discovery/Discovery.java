package io.github.yiaex.multiblockviewer.discovery;

import io.github.yiaex.multiblockviewer.MultiblockViewer;
import io.github.yiaex.multiblockviewer.adapters.mi.ModernIndustrializationProvider;
import io.github.yiaex.multiblockviewer.api.MultiblockDefinition;
import io.github.yiaex.multiblockviewer.api.MultiblockProvider;
import io.github.yiaex.multiblockviewer.api.MultiblockViewerApi;
import io.github.yiaex.multiblockviewer.config.ViewerConfig;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.fml.ModList;

public final class Discovery {
    private Discovery() {}

    public record Entry(MultiblockDefinition definition, boolean fromMiAdapter) {}

    public static List<Entry> discover(RegistryAccess registries) {
        Map<ResourceLocation, Entry> entries = new LinkedHashMap<>();
        MultiblockViewerApi.providers().forEach((id, provider) -> collect(registries, entries, id, provider, false));
        if (ViewerConfig.MI_PREVIEW.get() != ViewerConfig.MiPreview.OFF && ModList.get().isLoaded("modern_industrialization")) {
            try {
                collect(registries, entries, MultiblockViewer.id("modern_industrialization"),
                        new ModernIndustrializationProvider(), true);
            } catch (LinkageError error) {
                MultiblockViewer.LOG.warn("The installed Modern Industrialization version could not be linked", error);
            }
        }
        return entries.values().stream().sorted(Comparator.comparing(entry -> entry.definition().id())).toList();
    }

    private static void collect(RegistryAccess registries, Map<ResourceLocation, Entry> entries,
                                ResourceLocation id, MultiblockProvider provider, boolean mi) {
        try {
            provider.collect(registries, definition -> {
                var entry = new Entry(definition, mi);
                if (entries.putIfAbsent(definition.id(), entry) != null) {
                    MultiblockViewer.LOG.debug("Skipped duplicate structure {} from {}", definition.id(), id);
                }
            });
        } catch (RuntimeException | LinkageError error) {
            MultiblockViewer.LOG.warn("Multiblock provider {} failed", id, error);
        }
    }
}
