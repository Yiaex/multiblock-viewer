package io.github.yiaex.multiblockviewer.api;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import net.minecraft.resources.ResourceLocation;

public final class MultiblockViewerApi {
    private static final Map<ResourceLocation, MultiblockProvider> PROVIDERS = new LinkedHashMap<>();
    private static final Map<ResourceLocation, PreviewRenderAdapter> RENDERERS = new LinkedHashMap<>();

    private MultiblockViewerApi() {}

    /** Register during client mod setup, before joining a world. Provider IDs must be unique. */
    public static synchronized void registerProvider(ResourceLocation id, MultiblockProvider provider) {
        if (PROVIDERS.putIfAbsent(Objects.requireNonNull(id), Objects.requireNonNull(provider)) != null) {
            throw new IllegalArgumentException("Duplicate multiblock provider " + id);
        }
    }

    public static synchronized Map<ResourceLocation, MultiblockProvider> providers() {
        return java.util.Collections.unmodifiableMap(new LinkedHashMap<>(PROVIDERS));
    }

    /** Install a client-side render adapter for a block ID during client setup. */
    public static synchronized void registerRenderer(ResourceLocation block, PreviewRenderAdapter adapter) {
        if (RENDERERS.putIfAbsent(Objects.requireNonNull(block), Objects.requireNonNull(adapter)) != null) {
            throw new IllegalArgumentException("Duplicate preview renderer for " + block);
        }
    }

    public static synchronized PreviewRenderAdapter renderAdapter(ResourceLocation block) {
        return RENDERERS.get(block);
    }
}
