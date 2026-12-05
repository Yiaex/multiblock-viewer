package io.github.yiaex.multiblockviewer.verification;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.yiaex.multiblockviewer.MultiblockViewer;
import io.github.yiaex.multiblockviewer.materials.MaterialList;
import java.lang.reflect.Field;
import java.util.List;
import java.util.function.Consumer;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.glfw.GLFW;

final class NavigationVerification {
    private NavigationVerification() {}

    static <T> void run(IJeiRuntime runtime, RecipeType<T> type) {
        NeoForge.EVENT_BUS.addListener(new Consumer<ClientTickEvent.Post>() {
            @Override
            public void accept(ClientTickEvent.Post event) {
                var minecraft = Minecraft.getInstance();
                if (minecraft.player == null || minecraft.getOverlay() != null) {
                    return;
                }
                NeoForge.EVENT_BUS.unregister(this);
                try {
                    verify(runtime, type);
                } catch (ReflectiveOperationException | RuntimeException | AssertionError error) {
                    MultiblockViewer.LOG.error("MBV NAVIGATION FAIL", error);
                    minecraft.stop();
                }
            }
        });
    }

    private static <T> void verify(IJeiRuntime runtime, RecipeType<T> type) throws ReflectiveOperationException {
        var minecraft = Minecraft.getInstance();
        minecraft.setScreen(new InventoryScreen(minecraft.player));
        var parent = minecraft.screen; // Creative players are redirected to the creative inventory.
        var gui = runtime.getRecipesGui();
        var manager = runtime.getRecipeManager();
        var category = manager.getRecipeCategory(type);
        var recipe = manager.createRecipeLookup(type).get()
                .filter(r -> RenderFixtures.PLACEMENTS.equals(category.getRegistryName(r))).findFirst().orElseThrow();
        gui.showRecipes(category, List.of(recipe), List.of());
        var logic = field(gui, "logic").get(gui);
        var state = field(logic, "state");
        var origin = state.get(logic);
        var click = category.getClass().getDeclaredMethod("click", recipe.getClass(),
                double.class, double.class, boolean.class, boolean.class, boolean.class);
        click.setAccessible(true);
        click.invoke(category, recipe, 135, 160, false, false, false); // Second variant.
        click.invoke(category, recipe, 205, 42, false, false, false); // Inspect its controller.
        var selected = field(recipe, "selected").get(recipe);
        require(selected != null && field(recipe, "variation").getInt(recipe) == 1, "fixture variant and selection");
        field(recipe, "yaw").setFloat(recipe, 57.5f);
        field(recipe, "zoom").setFloat(recipe, 1.75f);
        click.invoke(category, recipe, 157, 58, false, false, false);
        var child = state.get(logic);
        require(child != origin, "controller ingredient must have recipes");
        var stick = runtime.getJeiHelpers().getFocusFactory().createFocus(
                RecipeIngredientRole.OUTPUT, VanillaTypes.ITEM_STACK, Items.STICK.getDefaultInstance());
        gui.show(stick);
        require(state.get(logic) != child, "nested vanilla lookup must open");
        key(GLFW.GLFW_KEY_BACKSPACE);
        require(minecraft.screen == gui && state.get(logic) == child, "JEI Back must return one level");
        gui.show(stick);
        key(GLFW.GLFW_KEY_ESCAPE);
        require(minecraft.screen == gui && state.get(logic) == origin, "one Escape must restore the preview across nested lookups");
        require(field(recipe, "selected").get(recipe) == selected && field(recipe, "variation").getInt(recipe) == 1
                && field(recipe, "yaw").getFloat(recipe) == 57.5f && field(recipe, "zoom").getFloat(recipe) == 1.75f,
                "selection, variant, rotation and zoom must survive navigation");
        click.invoke(category, recipe, 157, 58, true, false, false);
        require(state.get(logic) != origin, "controller usages must open");
        key(GLFW.GLFW_KEY_ESCAPE);
        require(minecraft.screen == gui && state.get(logic) == origin, "Escape from usages must restore the preview");
        key(GLFW.GLFW_KEY_ESCAPE);
        require(minecraft.screen == parent, "ordinary Escape on the restored preview must close JEI");

        var trough = manager.createRecipeLookup(type).get()
                .filter(r -> net.minecraft.resources.ResourceLocation.parse("mi_tweaks:washing_trough")
                        .equals(category.getRegistryName(r))).findFirst();
        if (trough.isPresent()) {
            var source = trough.get();
            gui.showRecipes(category, List.of(source), List.of());
            var troughOrigin = state.get(logic);
            for (boolean uses : new boolean[] {false, true}) {
                click.invoke(category, source, 156, 79, uses, false, false); // First non-controller material.
                var lookup = state.get(logic);
                require(lookup != troughOrigin, "washing trough material lookup must open");
                ControllerNavigationVerification.selectCategory(lookup, category);
                require(ControllerNavigationVerification.focusedRecipes(lookup).getFirst() == source,
                        "washing trough preview must be available from the material");
                gui.show(stick);
                key(GLFW.GLFW_KEY_ESCAPE);
                require(state.get(logic) == troughOrigin && minecraft.screen == gui, "one Escape must restore washing trough");
            }
            MultiblockViewer.LOG.info("MBV PACK NAVIGATION PASS: washing trough material recipes, uses and nested Escape");
        }

        var connections = manager.createRecipeLookup(type).get()
                .filter(r -> RenderFixtures.CONNECTIONS.equals(category.getRegistryName(r))).findFirst().orElseThrow();
        gui.showRecipes(category, List.of(connections), List.of());
        click.invoke(category, connections, 225, 161, false, false, false);
        require(field(connections, "page").getInt(connections) == 1, "fixture must be showing the second materials page");
        origin = state.get(logic);
        for (boolean uses : new boolean[] {false, true}) {
            click.invoke(category, connections, 156, 59, uses, false, false);
            var materialLookup = state.get(logic);
            require(materialLookup != origin, "material row lookup must open");
            ControllerNavigationVerification.selectCategory(materialLookup, category);
            require(ControllerNavigationVerification.focusedRecipes(materialLookup).getFirst() == connections,
                    "the original structure must be accessible in the material lookup");
            click.invoke(category, connections, 156, 59, uses, false, false);
            require(state.get(logic) == materialLookup, "repeating a material lookup must not create another page");
            key(GLFW.GLFW_KEY_ESCAPE);
            require(minecraft.screen == gui && state.get(logic) == origin && field(connections, "page").getInt(connections) == 1,
                    "Escape must preserve the material list page");
        }
        var liquid = manager.createRecipeLookup(type).get()
                .filter(r -> RenderFixtures.LIQUID.equals(category.getRegistryName(r))).findFirst().orElseThrow();
        gui.showRecipes(category, List.of(liquid), List.of());
        origin = state.get(logic);
        var pattern = ((List<?>) field(liquid, "patterns").get(liquid)).getFirst();
        var lines = (List<?>) field(pattern, "materials").get(pattern);
        int row = java.util.stream.IntStream.range(0, lines.size())
                .filter(i -> lines.get(i) instanceof MaterialList.FluidLine).findFirst().orElseThrow();
        require(row < 5, "fixture fluid must be on the first page");
        click.invoke(category, liquid, 156, 59 + row * 20, true, false, false);
        require(state.get(logic) != origin, "fluid row usages must open");
        key(GLFW.GLFW_KEY_ESCAPE);
        require(minecraft.screen == gui && state.get(logic) == origin, "Escape must restore the source of a fluid lookup");
        click.invoke(category, liquid, 156, 59 + row * 20, true, false, false);
        minecraft.setScreen(parent); // Leave midway through a lookup.
        gui.show(stick);
        key(GLFW.GLFW_KEY_ESCAPE);
        require(minecraft.screen == parent, "a later ordinary JEI lookup must keep its native Escape behavior");
        gui.showRecipes(category, List.of(connections), List.of());
        click.invoke(category, connections, 157, 161, false, false, false);
        require(field(connections, "page").getInt(connections) == 0, "show the clickable controller materials row");
        verifyNativeKeys(runtime, type, logic, state, state.get(logic));
    }

    private static <T> void verifyNativeKeys(IJeiRuntime runtime, RecipeType<T> type, Object logic, Field state, Object origin) {
        var minecraft = Minecraft.getInstance();
        NeoForge.EVENT_BUS.addListener(new Consumer<ScreenEvent.Render.Post>() {
            int phase;

            @Override
            public void accept(ScreenEvent.Render.Post event) {
                if (phase >= 5 || event.getScreen() != runtime.getRecipesGui()) {
                    return;
                }
                var active = minecraft.isWindowActive();
                try {
                    minecraft.setWindowActive(true);
                    int column = phase == 3 ? 158 : 183; // Item icon for left click, material name for the other actions.
                    pointAt(column, 58);
                    int code = switch (phase) {
                        case 0 -> GLFW.GLFW_KEY_R;
                        case 1 -> GLFW.GLFW_KEY_U;
                        default -> GLFW.GLFW_KEY_J;
                    };
                    var mapping = java.util.Arrays.stream(minecraft.options.keyMappings)
                            .filter(k -> k.getName().equals("key.jei.showUses")).findFirst().orElseThrow();
                    var previous = mapping.getKey();
                    try {
                        if (phase == 2) {
                            mapping.setKey(InputConstants.Type.KEYSYM.getOrCreate(code));
                            KeyMapping.resetMapping();
                        }
                        if (phase < 3) {
                            key(code);
                        } else {
                            clickMouse(phase == 3 ? GLFW.GLFW_MOUSE_BUTTON_LEFT : GLFW.GLFW_MOUSE_BUTTON_RIGHT);
                        }
                        var lookup = state.get(logic);
                        require(lookup != origin, "JEI lookup must open at input step " + phase);
                        var focusMethod = lookup.getClass().getMethod("getFocuses");
                        focusMethod.setAccessible(true);
                        var focusGroup = (IFocusGroup) focusMethod.invoke(lookup);
                        var role = phase == 0 || phase == 3 ? RecipeIngredientRole.OUTPUT : RecipeIngredientRole.INPUT;
                        require(focusGroup.getFocuses(VanillaTypes.ITEM_STACK, role)
                                .anyMatch(f -> f.getTypedValue().getIngredient().is(Items.CRAFTING_TABLE)),
                                "lookup must show the controller's " + role + " at input step " + phase);
                        if (role == RecipeIngredientRole.INPUT) {
                            require(focusGroup.getFocuses(VanillaTypes.ITEM_STACK, RecipeIngredientRole.CATALYST)
                                    .anyMatch(f -> f.getTypedValue().getIngredient().is(Items.CRAFTING_TABLE)),
                                    "usage lookup must include the crafting table as a catalyst at input step " + phase);
                        }
                        key(GLFW.GLFW_KEY_ESCAPE);
                        require(minecraft.screen == runtime.getRecipesGui() && state.get(logic) == origin,
                                "Escape must restore the preview at input step " + phase);
                    } finally {
                        if (phase == 2) {
                            mapping.setKey(previous);
                            KeyMapping.resetMapping();
                        }
                    }
                    if (++phase == 5) {
                        NeoForge.EVENT_BUS.unregister(this);
                        ControllerNavigationVerification.run(runtime, type, logic, state);
                    }
                } catch (ReflectiveOperationException | RuntimeException | AssertionError error) {
                    phase = 5;
                    MultiblockViewer.LOG.error("MBV NAVIGATION FAIL", error);
                    minecraft.stop();
                } finally {
                    minecraft.setWindowActive(active);
                }
            }
        });
    }

    static void pointAt(int column, int row) throws ReflectiveOperationException {
        var minecraft = Minecraft.getInstance();
        var viewports = Class.forName("io.github.yiaex.multiblockviewer.jei.PreviewMouse").getDeclaredField("viewports");
        viewports.setAccessible(true);
        var viewport = ((List<?>) viewports.get(null)).getFirst();
        double left = field(viewport, "left").getFloat(viewport);
        double top = field(viewport, "top").getFloat(viewport);
        double x = left + (column - 4) * (field(viewport, "right").getFloat(viewport) - left) / 141;
        double y = top + (row - 34) * (field(viewport, "bottom").getFloat(viewport) - top) / 102;
        var window = minecraft.getWindow();
        var move = MouseHandler.class.getDeclaredMethod("onMove", long.class, double.class, double.class);
        move.setAccessible(true);
        move.invoke(minecraft.mouseHandler, window.getWindow(), x * window.getScreenWidth() / window.getGuiScaledWidth(),
                y * window.getScreenHeight() / window.getGuiScaledHeight());
    }

    static void clickMouse(int button) throws ReflectiveOperationException {
        var minecraft = Minecraft.getInstance();
        var press = MouseHandler.class.getDeclaredMethod("onPress", long.class, int.class, int.class, int.class);
        press.setAccessible(true);
        long window = minecraft.getWindow().getWindow();
        press.invoke(minecraft.mouseHandler, window, button, GLFW.GLFW_PRESS, 0);
        press.invoke(minecraft.mouseHandler, window, button, GLFW.GLFW_RELEASE, 0);
    }

    static Field field(Object instance, String name) throws NoSuchFieldException {
        var field = instance.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    static void key(int key) {
        var minecraft = Minecraft.getInstance();
        long window = minecraft.getWindow().getWindow();
        minecraft.keyboardHandler.keyPress(window, key, 0, GLFW.GLFW_PRESS, 0);
        minecraft.keyboardHandler.keyPress(window, key, 0, GLFW.GLFW_RELEASE, 0);
    }

    static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
