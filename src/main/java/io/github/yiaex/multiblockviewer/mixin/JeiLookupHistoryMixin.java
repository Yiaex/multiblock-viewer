package io.github.yiaex.multiblockviewer.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import io.github.yiaex.multiblockviewer.jei.PreviewNavigation;
import java.util.stream.Stream;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.IRecipeManager;
import mezz.jei.api.recipe.category.IRecipeCategory;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "mezz.jei.gui.recipes.RecipeGuiLogic", remap = false)
abstract class JeiLookupHistoryMixin implements PreviewNavigation.History {
    @Shadow @Final private IRecipeManager recipeManager;

    @WrapMethod(method = "showFocus", require = 0)
    private boolean mbv$followHoveredIngredient(IFocusGroup focuses, Operation<Boolean> original) {
        return PreviewNavigation.nativeLookup(focuses, original::call);
    }

    @ModifyExpressionValue(method = "showFocus",
            at = @At(value = "INVOKE", target = "Lmezz/jei/api/recipe/IRecipeCategoriesLookup;get()Ljava/util/stream/Stream;"),
            require = 0)
    private Stream<IRecipeCategory<?>> mbv$excludeEmptyViewerCategory(Stream<IRecipeCategory<?>> categories, IFocusGroup focuses) {
        return PreviewNavigation.filterCategories(recipeManager, focuses, categories);
    }

    @Inject(method = "setState(Lmezz/jei/gui/recipes/lookups/ILookupState;Z)Z", at = @At("RETURN"), require = 0)
    private void mbv$onLookupChanged(@Coerce Object lookup, boolean saveHistory, CallbackInfoReturnable<Boolean> result) {
        if (result.getReturnValueZ()) {
            PreviewNavigation.changed(this, lookup);
        }
    }
}
