package io.github.yiaex.multiblockviewer.api;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

public record MultiblockDefinition(ResourceLocation id, Component name, ItemStack controllerItem,
                                   List<MultiblockVariant> variants) {
    public MultiblockDefinition {
        Objects.requireNonNull(id);
        Objects.requireNonNull(name);
        if (controllerItem.isEmpty() || variants.isEmpty()) {
            throw new IllegalArgumentException("A definition needs a controller item and at least one variant");
        }
        controllerItem = controllerItem.copyWithCount(1);
        variants = List.copyOf(variants);
        var identifiers = new HashSet<String>();
        for (var variant : variants) {
            if (!identifiers.add(variant.id())) {
                throw new IllegalArgumentException("Duplicate variant " + variant.id());
            }
        }
    }

    @Override
    public ItemStack controllerItem() {
        return controllerItem.copy();
    }
}
