package io.github.yiaex.multiblockviewer.adapters.ae2;

import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

/** Stable AE2 request key. Its components distinguish all structure variants. */
public final class DispatchReceipt {
    private DispatchReceipt() {}

    public static ItemStack create(ResourceLocation id, String variant, Component displayName) {
        var stack = new ItemStack(Ae2Integration.RECEIPT.get());
        var identity = new CompoundTag();
        identity.putString("structure", id.toString());
        identity.putString("variant", variant);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(identity));
        stack.set(DataComponents.ITEM_NAME, Component.translatable("mbv.ae2.receipt", displayName));
        return stack;
    }

    static boolean isValid(ItemStack stack) {
        if (!stack.is(Ae2Integration.RECEIPT.get()) || stack.getCount() != 1) {
            return false;
        }
        var data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) {
            return false;
        }
        var tag = data.copyTag();
        return !tag.getString("structure").isBlank()
                && ResourceLocation.tryParse(tag.getString("structure")) != null
                && tag.contains("structure", net.minecraft.nbt.Tag.TAG_STRING)
                && tag.contains("variant", net.minecraft.nbt.Tag.TAG_STRING);
    }

    static boolean sameRequest(ItemStack first, ItemStack second) {
        return isValid(first) && isValid(second)
                && first.get(DataComponents.CUSTOM_DATA).equals(second.get(DataComponents.CUSTOM_DATA));
    }
}
