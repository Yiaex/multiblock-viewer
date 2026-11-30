package io.github.yiaex.multiblockviewer.api;

import java.util.List;
import java.util.Objects;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

public record MultiblockMaterialRule(Component name, List<Component> notes, List<Alternative> alternatives) {
    public MultiblockMaterialRule {
        Objects.requireNonNull(name);
        notes = List.copyOf(notes);
        alternatives = List.copyOf(alternatives);
    }

    public static MultiblockMaterialRule exact() {
        return new MultiblockMaterialRule(Component.translatable("mbv.rule.exact"), List.of(), List.of());
    }

    /** The condition describes when the source mod accepts the substitution. */
    public record Alternative(ItemStack item, Component condition, BlockState previewState) {
        public Alternative(ItemStack item, Component condition) {
            this(item, condition, item.getItem() instanceof BlockItem block ? block.getBlock().defaultBlockState() : null);
        }

        public Alternative {
            if (item.isEmpty()) {
                throw new IllegalArgumentException("A substitution needs an item");
            }
            item = item.copyWithCount(1);
            Objects.requireNonNull(condition);
        }

        @Override
        public ItemStack item() {
            return item.copy();
        }
    }
}
