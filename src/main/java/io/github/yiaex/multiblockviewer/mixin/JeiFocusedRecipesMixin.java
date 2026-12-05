package io.github.yiaex.multiblockviewer.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import io.github.yiaex.multiblockviewer.jei.PreviewNavigation;
import java.util.stream.Stream;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.category.IRecipeCategory;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets = "mezz.jei.gui.recipes.lookups.FocusedRecipes", remap = false)
abstract class JeiFocusedRecipesMixin {
    @Shadow @Final private IFocusGroup focuses;
    @Shadow @Final private IRecipeCategory<?> recipeCategory;

    @ModifyExpressionValue(method = "getRecipes",
            at = @At(value = "INVOKE", target = "Lmezz/jei/api/recipe/IRecipeLookup;get()Ljava/util/stream/Stream;"),
            require = 0)
    private Stream<?> mbv$includeSourcePreview(Stream<?> recipes) {
        return PreviewNavigation.includeSource(focuses, recipeCategory, recipes);
    }
}
