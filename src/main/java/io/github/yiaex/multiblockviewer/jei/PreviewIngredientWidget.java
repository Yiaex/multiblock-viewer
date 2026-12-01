package io.github.yiaex.multiblockviewer.jei;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.ingredient.IRecipeSlotDrawable;
import mezz.jei.api.gui.inputs.RecipeSlotUnderMouse;
import mezz.jei.api.gui.widgets.IRecipeExtrasBuilder;
import mezz.jei.api.gui.widgets.ISlottedRecipeWidget;
import mezz.jei.api.gui.widgets.ISlottedWidgetFactory;
import mezz.jei.api.ingredients.IIngredientRenderer;
import mezz.jei.api.ingredients.IIngredientType;
import mezz.jei.api.neoforge.NeoForgeTypes;
import mezz.jei.api.recipe.RecipeIngredientRole;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.navigation.ScreenPosition;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.neoforged.neoforge.fluids.FluidStack;

/** Routes custom-drawn materials through JEI's native recipe-slot actions. */
final class PreviewIngredientWidget implements ISlottedWidgetFactory<PreviewRecipe>, ISlottedRecipeWidget {
    private record IngredientKey(Object ingredient, DataComponentPatch components) {
        static IngredientKey of(Object value) {
            if (value instanceof ItemStack item) return new IngredientKey(item.getItem(), item.getComponentsPatch());
            var fluid = (FluidStack) value;
            return new IngredientKey(fluid.getFluid(), fluid.getComponentsPatch());
        }
    }

    private final PreviewRecipe recipe;
    private final Map<IngredientKey, IRecipeSlotDrawable> slots = new HashMap<>();
    private double mouseX, mouseY;

    PreviewIngredientWidget(PreviewRecipe recipe) {
        this.recipe = recipe;
    }

    void addSlots(IRecipeLayoutBuilder layout) {
        addSlot(layout, VanillaTypes.ITEM_STACK, recipe.definition().controllerItem());
        recipe.inputs.forEach(item -> addSlot(layout, VanillaTypes.ITEM_STACK, item));
        recipe.fluidInputs.forEach(fluid -> addSlot(layout, NeoForgeTypes.FLUID_STACK, fluid));
    }

    private <T> void addSlot(IRecipeLayoutBuilder layout, IIngredientType<T> type, T value) {
        layout.addSlotToWidget(RecipeIngredientRole.INPUT, this)
                .addIngredient(type, value)
                .setCustomRenderer(type, new HoverRenderer<>())
                .addRichTooltipCallback((slot, tooltip) -> {
                    tooltip.clear();
                    PreviewCategory.addHoverTooltip(tooltip, recipe, mouseX, mouseY);
                });
    }

    @Override
    public void createWidgetForSlots(IRecipeExtrasBuilder extras, PreviewRecipe recipe, List<IRecipeSlotDrawable> drawables) {
        for (var slot : drawables) {
            slot.getDisplayedIngredient().ifPresent(i -> slots.put(IngredientKey.of(i.getIngredient()), slot));
        }
        extras.addSlottedWidget(this, drawables);
    }

    @Override
    public ScreenPosition getPosition() {
        return new ScreenPosition(0, 0);
    }

    @Override
    public Optional<RecipeSlotUnderMouse> getSlotUnderMouse(double x, double y) {
        mouseX = x;
        mouseY = y;
        return PreviewCategory.ingredientAt(recipe, x, y).map(i -> slots.get(IngredientKey.of(i.getIngredient())))
                .map(slot -> new RecipeSlotUnderMouse(slot, Mth.floor(x), Mth.floor(y)));
    }

    /** The category draws the icon or 3D model. Limit JEI's rectangular hover highlight to the pointer. */
    private static final class HoverRenderer<T> implements IIngredientRenderer<T> {
        @Override public void render(GuiGraphics graphics, T ingredient) {}
        @Override public List<Component> getTooltip(T ingredient, TooltipFlag flag) { return List.of(); }
        @Override public int getWidth() { return 1; }
        @Override public int getHeight() { return 1; }
    }
}
