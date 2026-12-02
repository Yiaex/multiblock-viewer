package io.github.yiaex.multiblockviewer.jei;

import io.github.yiaex.multiblockviewer.MultiblockViewer;
import io.github.yiaex.multiblockviewer.config.ViewerConfig;
import io.github.yiaex.multiblockviewer.discovery.Discovery;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.ingredients.IIngredientType;
import mezz.jei.api.ingredients.ITypedIngredient;
import mezz.jei.api.neoforge.NeoForgeTypes;
import mezz.jei.api.recipe.IFocus;
import mezz.jei.api.recipe.IRecipeManager;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import mezz.jei.api.registration.IRecipeTransferRegistration;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.FluidStack;

@JeiPlugin
public final class ViewerJei implements IModPlugin {
    private static final ResourceLocation MIB_CATEGORY =
            ResourceLocation.fromNamespaceAndPath("modern_industrialization_beyond", "multiblock_structures");
    private static final ResourceLocation MI_MATERIALS =
            ResourceLocation.fromNamespaceAndPath("modern_industrialization", "multiblock_shapes");
    private static IJeiRuntime runtime;
    private static List<PreviewRecipe> shown = List.of();
    private List<PreviewRecipe> recipes = List.of();

    @Override
    public ResourceLocation getPluginUid() {
        return MultiblockViewer.id("jei");
    }

    @Override
    public void registerCategories(IRecipeCategoryRegistration registration) {
        registration.addRecipeCategories(new PreviewCategory(registration.getJeiHelpers().getGuiHelper()));
    }


    @Override
    public void registerRecipeTransferHandlers(IRecipeTransferRegistration registration) {
        if (MultiblockViewer.supportsAe2Dispatch()) {
            Ae2RecipeTransfer.register(registration);
        }
    }

    @Override
    public void registerRecipes(IRecipeRegistration registration) {
        var level = Minecraft.getInstance().level;
        recipes = level == null ? List.of() : Discovery.discover(level.registryAccess()).stream()
                .map(PreviewRecipe::new).toList();
        registration.addRecipes(PreviewCategory.TYPE, recipes);
        MultiblockViewer.LOG.info("Registered {} structures and {} variants in JEI", recipes.size(),
                recipes.stream().mapToInt(recipe -> recipe.patterns.size()).sum());
        recipes.forEach(recipe -> MultiblockViewer.LOG.debug("{}: {} variants", recipe.definition().id(), recipe.patterns.size()));
    }

    @Override
    public void onRuntimeAvailable(IJeiRuntime jeiRuntime) {
        runtime = jeiRuntime;
        PreviewMouse.install();
        PreviewNavigation.install(runtime.getIngredientManager());
        var manager = jeiRuntime.getRecipeManager();
        var mibType = manager.getRecipeType(MIB_CATEGORY);
        Set<ResourceLocation> mibIds = mibType.map(type -> recipeIds(manager, type)).orElseGet(Set::of);
        var overlaps = new ArrayList<PreviewRecipe>();
        var visible = new ArrayList<PreviewRecipe>();
        Set<ResourceLocation> controllerIds = new HashSet<>();
        for (var recipe : recipes) {
            var id = recipe.definition().id();
            boolean preferMib = id.getNamespace().equals(MIB_CATEGORY.getNamespace())
                    || ViewerConfig.MI_PREVIEW.get() != ViewerConfig.MiPreview.PREFER_VIEWER;
            if (recipe.fromMiAdapter() && mibIds.contains(id) && preferMib) {
                overlaps.add(recipe);
            } else {
                visible.add(recipe);
                if (recipe.fromMiAdapter()) {
                    controllerIds.add(id);
                }
            }
        }
        manager.hideRecipes(PreviewCategory.TYPE, overlaps);
        if (ViewerConfig.MI_PREVIEW.get() == ViewerConfig.MiPreview.PREFER_VIEWER) {
            mibType.ifPresent(type -> hide(manager, type, controllerIds::contains));
        }
        if (ViewerConfig.REPLACE_MI_MATERIAL_PAGES.get()) {
            var coveredControllers = new HashSet<>(controllerIds);
            coveredControllers.addAll(mibIds);
            manager.getRecipeType(MI_MATERIALS).ifPresent(type ->
                    hide(manager, type, id -> coveredControllers.stream().anyMatch(controller -> isMiMaterialPage(id, controller))));
        }
        shown = List.copyOf(visible);
        MultiblockViewer.LOG.info("Showing {} Multiblock Viewer structures; deferred {} overlapping structures to MIB",
                shown.size(), overlaps.size());
    }

    @Override
    public void onRuntimeUnavailable() {
        PreviewMouse.reset();
        PreviewNavigation.reset();
        runtime = null;
        shown = List.of();
        recipes = List.of();
    }

    private static <T> Set<ResourceLocation> recipeIds(IRecipeManager manager, RecipeType<T> type) {
        var category = manager.getRecipeCategory(type);
        var ids = new HashSet<ResourceLocation>();
        manager.createRecipeLookup(type).get().map(category::getRegistryName)
                .filter(java.util.Objects::nonNull).forEach(ids::add);
        return ids;
    }

    private static <T> void hide(IRecipeManager manager, RecipeType<T> type, Predicate<ResourceLocation> matches) {
        var category = manager.getRecipeCategory(type);
        var duplicates = manager.createRecipeLookup(type).get().filter(recipe -> {
            var id = category.getRegistryName(recipe);
            return id != null && matches.test(id);
        }).toList();
        manager.hideRecipes(type, duplicates);
        MultiblockViewer.LOG.info("Hid {} overlapping JEI pages in {}", duplicates.size(), type.getUid());
    }

    /** MI materials IDs use /controller_path/material_count[/variant]. */
    private static boolean isMiMaterialPage(ResourceLocation recipe, ResourceLocation controller) {
        String prefix = "/" + controller.getPath() + "/";
        if (!recipe.getNamespace().equals(controller.getNamespace()) || !recipe.getPath().startsWith(prefix)) {
            return false;
        }
        String tail = recipe.getPath().substring(prefix.length());
        int separator = tail.indexOf('/');
        String count = separator < 0 ? tail : tail.substring(0, separator);
        return !count.isEmpty() && count.chars().allMatch(Character::isDigit);
    }

    static <T> Optional<ITypedIngredient<?>> typed(IIngredientType<T> type, T ingredient) {
        return runtime == null ? Optional.empty() : runtime.getIngredientManager().createTypedIngredient(type, ingredient).map(hit -> hit);
    }

    static void showItem(PreviewRecipe source, ItemStack item, boolean uses) {
        if (!item.isEmpty()) {
            showIngredient(source, VanillaTypes.ITEM_STACK, item, uses);
        }
    }

    static void showFluid(PreviewRecipe source, FluidStack fluid, boolean uses) {
        showIngredient(source, NeoForgeTypes.FLUID_STACK, fluid, uses);
    }

    private static <T> void showIngredient(PreviewRecipe source, IIngredientType<T> type, T ingredient, boolean uses) {
        if (runtime != null) {
            var factory = runtime.getJeiHelpers().getFocusFactory();
            List<IFocus<?>> focuses = uses
                    ? List.of(factory.createFocus(RecipeIngredientRole.INPUT, type, ingredient),
                            factory.createFocus(RecipeIngredientRole.CATALYST, type, ingredient))
                    : List.of(factory.createFocus(RecipeIngredientRole.OUTPUT, type, ingredient));
            var gui = runtime.getRecipesGui();
            PreviewNavigation.open(source, () -> gui.show(focuses));
        }
    }

    static void drawFluid(GuiGraphics graphics, FluidStack fluid, int x, int y) {
        if (runtime != null) {
            runtime.getIngredientManager().getIngredientRenderer(NeoForgeTypes.FLUID_STACK).render(graphics, fluid, x, y);
        }
    }

    static void showExact(PreviewRecipe recipe, int variant) {
        if (runtime != null) {
            if (variant >= 0) {
                recipe.changeVariant(variant - recipe.variation);
            }
            var category = runtime.getRecipeManager().getRecipeCategory(PreviewCategory.TYPE);
            runtime.getRecipesGui().showRecipes(category, List.of(recipe), List.of());
        }
    }

    static void openCatalog() {
        var minecraft = Minecraft.getInstance();
        minecraft.setScreen(new StructureCatalog(minecraft.screen, shown));
    }
}
