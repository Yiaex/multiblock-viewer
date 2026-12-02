package io.github.yiaex.multiblockviewer.verification;

import static io.github.yiaex.multiblockviewer.verification.NavigationVerification.clickMouse;
import static io.github.yiaex.multiblockviewer.verification.NavigationVerification.field;
import static io.github.yiaex.multiblockviewer.verification.NavigationVerification.key;
import static io.github.yiaex.multiblockviewer.verification.NavigationVerification.pointAt;
import static io.github.yiaex.multiblockviewer.verification.NavigationVerification.require;

import io.github.yiaex.multiblockviewer.MultiblockViewer;
import io.github.yiaex.multiblockviewer.api.MultiblockCell;
import io.github.yiaex.multiblockviewer.api.MultiblockController;
import io.github.yiaex.multiblockviewer.api.MultiblockDefinition;
import io.github.yiaex.multiblockviewer.api.MultiblockMaterialRule;
import io.github.yiaex.multiblockviewer.api.MultiblockVariant;
import java.lang.reflect.Field;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Collectors;
import mezz.jei.api.constants.RecipeTypes;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.glfw.GLFW;

final class ControllerNavigationVerification {
    private record Fixture(String path, Block controller) {
        ResourceLocation id() {
            return ResourceLocation.fromNamespaceAndPath("mbv_verification", path);
        }

        MultiblockDefinition definition() {
            var name = Component.literal(path);
            var cell = new MultiblockCell(BlockPos.ZERO, controller.defaultBlockState(),
                    MultiblockCell.Role.CONTROLLER, MultiblockMaterialRule.exact());
            var variant = new MultiblockVariant("default", name, new MultiblockController(BlockPos.ZERO, Direction.NORTH),
                    List.of(cell), name, List.of());
            return new MultiblockDefinition(id(), name, new ItemStack(controller), List.of(variant));
        }
    }

    private static final Fixture ISOLATED = new Fixture("isolated_controller", Blocks.REINFORCED_DEEPSLATE);
    private static final Fixture SHARED = new Fixture("shared_controller", Blocks.END_PORTAL_FRAME);
    private static final Fixture SIBLING = new Fixture("sibling_controller", Blocks.END_PORTAL_FRAME);
    private static final Fixture VANILLA_ONLY = new Fixture("vanilla_only_controller", Blocks.DIAMOND_BLOCK);
    private static final Fixture EXTERNAL = new Fixture("external_controller", Blocks.RAW_COPPER_BLOCK);
    private static final Fixture EXTERNAL_SIBLING = new Fixture("external_sibling_controller", Blocks.RAW_COPPER_BLOCK);
    private static final List<Fixture> SCENARIOS = List.of(ISOLATED, SHARED, VANILLA_ONLY, EXTERNAL);

    private ControllerNavigationVerification() {}

    static List<MultiblockDefinition> fixtures() {
        return List.of(ISOLATED.definition(), SHARED.definition(), SIBLING.definition(), VANILLA_ONLY.definition(),
                EXTERNAL.definition(), EXTERNAL_SIBLING.definition());
    }

    static <T> void run(IJeiRuntime runtime, RecipeType<T> type, Object logic, Field state) throws IllegalAccessException {
        var minecraft = Minecraft.getInstance();
        var gui = runtime.getRecipesGui();
        var manager = runtime.getRecipeManager();
        var category = manager.getRecipeCategory(type);
        Map<ResourceLocation, T> recipes = manager.createRecipeLookup(type).get()
                .collect(Collectors.toMap(category::getRegistryName, Function.identity()));
        // Vanilla JEI publishes tag contents as recipes for these blocks. Hide those tabs for the
        // first two fixtures so their complete visible result set can be exactly zero or one.
        var tagTabs = manager.createRecipeCategoryLookup().get().map(IRecipeCategory::getRecipeType)
                .filter(t -> t.getUid().getNamespace().equals("minecraft") && t.getUid().getPath().startsWith("tag_recipes/"))
                .toList();
        tagTabs.forEach(manager::hideRecipeCategory);
        var sequence = new Consumer<ScreenEvent.Render.Post>() {
            int scenario;
            int step;
            Object origin;

            void open() throws IllegalAccessException {
                gui.showRecipes(category, List.of(recipes.get(SCENARIOS.get(scenario).id())), List.of());
                origin = state.get(logic);
                step = 0;
            }

            @Override
            public void accept(ScreenEvent.Render.Post event) {
                if (event.getScreen() != gui || scenario == SCENARIOS.size()) {
                    return;
                }
                var active = minecraft.isWindowActive();
                try {
                    minecraft.setWindowActive(true);
                    var fixture = SCENARIOS.get(scenario);
                    int action = step % 4;
                    boolean header = (step / 4) % 2 == 1;
                    pointAt(header ? 13 : action == 2 ? 158 : 183, header ? 15 : 58);
                    int before = historyDepth(logic);
                    switch (action) {
                        case 0 -> key(GLFW.GLFW_KEY_R);
                        case 1 -> key(GLFW.GLFW_KEY_U);
                        case 2 -> clickMouse(GLFW.GLFW_MOUSE_BUTTON_LEFT);
                        case 3 -> clickMouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
                    }
                    String context = fixture.path() + ", step " + step + (header ? " (header)" : " (row)");
                    Object lookup = state.get(logic);
                    if (fixture == ISOLATED) {
                        if (minecraft.screen != gui || lookup != origin) {
                            var categories = (List<?>) invoke(lookup, "getRecipeCategories");
                            var recipeTypes = categories.stream().map(c ->
                                    ((IRecipeCategory<?>) c).getRecipeType().getUid()).toList();
                            var results = focusedRecipes(lookup);
                            throw new AssertionError("self-only lookup replaced its origin: " + context + "; categories="
                                    + recipeTypes + "; focused=" + results.stream().limit(3).toList() + " of " + results.size());
                        }
                        require(historyDepth(logic) == before, "self-only lookup pushed history: " + context);
                    } else {
                        require(minecraft.screen == gui && lookup != origin, "missing real controller lookup: " + context);
                        var categories = (List<?>) invoke(lookup, "getRecipeCategories");
                        if (fixture == SHARED) {
                            require(categories.equals(List.of(category)), "expected only the Viewer category: " + context);
                            require(focusedRecipes(lookup).equals(List.of(recipes.get(SIBLING.id()))),
                                    "expected only the sibling structure: " + context);
                        } else {
                            require(categories.contains(manager.getRecipeCategory(RecipeTypes.CRAFTING)),
                                    "missing vanilla crafting: " + context);
                            if (fixture == VANILLA_ONLY) {
                                require(!categories.contains(category), "self-only Viewer category must be absent: " + context);
                            } else {
                                require(categories.contains(category), "missing Viewer category alongside crafting: " + context);
                                selectCategory(lookup, category);
                                require(focusedRecipes(lookup).equals(List.of(recipes.get(EXTERNAL_SIBLING.id()))),
                                        "switching to Viewer must resolve only the sibling: " + context);
                            }
                        }
                        key(GLFW.GLFW_KEY_ESCAPE);
                        require(minecraft.screen == gui && state.get(logic) == origin && historyDepth(logic) == before,
                                "Escape failed to restore exactly one lookup: " + context);
                    }
                    if (++step == (fixture == ISOLATED ? 16 : 8)) {
                        if (++scenario < SCENARIOS.size()) {
                            if (SCENARIOS.get(scenario) == VANILLA_ONLY) {
                                tagTabs.forEach(manager::unhideRecipeCategory);
                            }
                            open();
                        } else {
                            NeoForge.EVENT_BUS.unregister(this);
                            minecraft.setScreen(new InventoryScreen(minecraft.player));
                            for (var role : List.of(RecipeIngredientRole.OUTPUT, RecipeIngredientRole.INPUT)) {
                                var focus = runtime.getJeiHelpers().getFocusFactory().createFocus(role,
                                        VanillaTypes.ITEM_STACK, new ItemStack(ISOLATED.controller()));
                                gui.show(focus);
                                Object outside = state.get(logic);
                                selectCategory(outside, category);
                                require(minecraft.screen == gui && focusedRecipes(outside).equals(List.of(recipes.get(ISOLATED.id()))),
                                        "ordinary JEI lookup must still index isolated controller for " + role);
                                key(GLFW.GLFW_KEY_ESCAPE);
                                require(minecraft.screen != gui, "ordinary controller lookup must close with Escape");
                            }
                            MultiblockViewer.LOG.info("MBV NAVIGATION PASS: item and fluid rows, nested Escape and JEI Back, R/U and rebound usage, controller row and header mouse/keys, repeated self-only lookups, sibling and vanilla results, ordinary controller indexing");
                            minecraft.stop();
                        }
                    }
                } catch (ReflectiveOperationException | RuntimeException | AssertionError error) {
                    scenario = SCENARIOS.size();
                    MultiblockViewer.LOG.error("MBV NAVIGATION FAIL", error);
                    minecraft.stop();
                } finally {
                    minecraft.setWindowActive(active);
                }
            }
        };
        sequence.open();
        NeoForge.EVENT_BUS.addListener(sequence);
    }

    private static Object invoke(Object instance, String method) throws ReflectiveOperationException {
        var accessor = instance.getClass().getMethod(method);
        accessor.setAccessible(true);
        return accessor.invoke(instance);
    }

    private static List<?> focusedRecipes(Object lookup) throws ReflectiveOperationException {
        return (List<?>) invoke(invoke(lookup, "getFocusedRecipes"), "getRecipes");
    }

    private static void selectCategory(Object lookup, IRecipeCategory<?> category) throws ReflectiveOperationException {
        var select = lookup.getClass().getMethod("moveToRecipeCategory", IRecipeCategory.class);
        select.setAccessible(true);
        select.invoke(lookup, category);
    }

    private static int historyDepth(Object logic) throws ReflectiveOperationException {
        var history = field(logic, "stateHistory").get(logic);
        // JEI 19.25 stores the stack directly. 19.70 has separate back and forward stacks.
        var backward = history instanceof Collection<?> stack ? stack : (Collection<?>) field(history, "backwardHistory").get(history);
        return backward.size();
    }
}
