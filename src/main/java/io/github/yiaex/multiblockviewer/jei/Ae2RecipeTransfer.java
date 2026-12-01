package io.github.yiaex.multiblockviewer.jei;

import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import appeng.menu.me.items.PatternEncodingTermMenu;
import io.github.yiaex.multiblockviewer.MultiblockViewer;
import io.github.yiaex.multiblockviewer.adapters.ae2.DispatchReceipt;
import io.github.yiaex.multiblockviewer.adapters.ae2.WriteDispatchPattern;
import io.github.yiaex.multiblockviewer.materials.MaterialList.FluidLine;
import io.github.yiaex.multiblockviewer.materials.MaterialList.ItemLine;
import java.util.ArrayList;
import java.lang.reflect.Modifier;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.transfer.IRecipeTransferError;
import mezz.jei.api.recipe.transfer.IRecipeTransferHandler;
import mezz.jei.api.recipe.transfer.IRecipeTransferHandlerHelper;
import mezz.jei.api.registration.IRecipeTransferRegistration;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MenuType;
import net.neoforged.neoforge.fluids.FluidType;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.fml.ModList;
import org.objectweb.asm.Type;

final class Ae2RecipeTransfer<M extends PatternEncodingTermMenu> implements IRecipeTransferHandler<M, PreviewRecipe> {
    private final Class<M> menuClass;
    private final IRecipeTransferHandlerHelper helper;

    private Ae2RecipeTransfer(Class<M> menuClass, IRecipeTransferHandlerHelper helper) {
        this.menuClass = menuClass;
        this.helper = helper;
    }

    static void register(IRecipeTransferRegistration registration) {
        var helper = registration.getTransferHelper();
        for (var menu : EncodingMenus.CLASSES) {
            registration.addRecipeTransferHandler(new Ae2RecipeTransfer<>(menu, helper), PreviewCategory.TYPE);
        }
    }

    @Override
    public Class<M> getContainerClass() {
        return menuClass;
    }

    @Override
    public Optional<MenuType<M>> getMenuType() {
        // JEI matches the exact menu class. A subclass may be registered under multiple menu types.
        return Optional.empty();
    }

    @Override
    public RecipeType<PreviewRecipe> getRecipeType() {
        return PreviewCategory.TYPE;
    }

    @Override
    public IRecipeTransferError transferRecipe(M menu, PreviewRecipe recipe, IRecipeSlotsView slots,
                                              Player player, boolean maxTransfer, boolean doTransfer) {
        var connection = Minecraft.getInstance().getConnection();
        if (connection == null || !connection.hasChannel(WriteDispatchPattern.TYPE)) {
            return helper.createUserErrorWithTooltip(Component.translatable("mbv.ae2.server_required"));
        }

        var inputs = new ArrayList<GenericStack>();
        var current = recipe.pattern();
        for (var line : current.materials()) {
            switch (line) {
                case ItemLine item -> inputs.add(new GenericStack(AEItemKey.of(item.item()), item.count()));
                case FluidLine fluid -> {
                    // Flowing cells are produced by source blocks, not extra buckets.
                    if (fluid.sources() > 0) {
                        inputs.add(new GenericStack(AEFluidKey.of(fluid.fluid()),
                                (long) fluid.sources() * FluidType.BUCKET_VOLUME));
                    }
                }
            }
        }
        int capacity = Math.min(WriteDispatchPattern.MAX_INPUTS, menu.getProcessingInputSlots().length);
        if (inputs.isEmpty() || inputs.size() > capacity || inputs.stream().anyMatch(input -> input.amount() > Integer.MAX_VALUE)) {
            return helper.createUserErrorWithTooltip(Component.translatable("mbv.ae2.too_many_inputs", capacity));
        }
        if (doTransfer) {
            Component name = recipe.definition().name();
            if (recipe.patterns.size() > 1) {
                name = Component.translatable("mbv.ae2.variant", name, current.variant().name());
            }
            var receipt = DispatchReceipt.create(recipe.definition().id(), current.variant().id(), name);
            PacketDistributor.sendToServer(new WriteDispatchPattern(menu.containerId, List.copyOf(inputs), receipt));
        }
        return null;
    }

    private static final class EncodingMenus {
        private static final List<Class<? extends PatternEncodingTermMenu>> CLASSES = discover();

        private static List<Class<? extends PatternEncodingTermMenu>> discover() {
            var children = new HashMap<Type, List<Type>>();
            for (var scan : ModList.get().getAllScanData()) {
                for (var entry : scan.getClasses()) {
                    children.computeIfAbsent(entry.parent(), ignored -> new ArrayList<>()).add(entry.clazz());
                }
            }
            var base = Type.getType(PatternEncodingTermMenu.class);
            var pending = new LinkedHashSet<Type>();
            var visited = new LinkedHashSet<Type>();
            pending.add(base);
            var menus = new ArrayList<Class<? extends PatternEncodingTermMenu>>();
            menus.add(PatternEncodingTermMenu.class);
            while (!pending.isEmpty()) {
                var type = pending.removeFirst();
                if (!visited.add(type)) {
                    continue;
                }
                pending.addAll(children.getOrDefault(type, List.of()));
                if (type.equals(base)) {
                    continue;
                }
                try {
                    var candidate = Class.forName(type.getClassName(), false, Ae2RecipeTransfer.class.getClassLoader());
                    if (PatternEncodingTermMenu.class.isAssignableFrom(candidate)
                            && !Modifier.isAbstract(candidate.getModifiers())) {
                        menus.add(candidate.asSubclass(PatternEncodingTermMenu.class));
                    }
                } catch (ClassNotFoundException | LinkageError error) {
                    MultiblockViewer.LOG.debug("Could not inspect AE2 encoding menu {}", type.getClassName(), error);
                }
            }
            return List.copyOf(menus);
        }
    }
}
