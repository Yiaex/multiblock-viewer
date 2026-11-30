package io.github.yiaex.multiblockviewer.api;

import java.util.function.Consumer;
import net.minecraft.core.RegistryAccess;

/** Supplies client snapshots after registries, tags and recipes are synced. */
@FunctionalInterface
public interface MultiblockProvider {
    void collect(RegistryAccess registries, Consumer<MultiblockDefinition> output);
}
