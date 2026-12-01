package io.github.yiaex.multiblockviewer.verification;

import io.github.yiaex.multiblockviewer.MultiblockViewer;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.glfw.GLFW;

final class SelectionVerification {
    static <T> void run(IJeiRuntime runtime, RecipeType<T> type, Runnable done) throws ReflectiveOperationException {
        var manager = runtime.getRecipeManager();
        var category = manager.getRecipeCategory(type);
        var recipe = manager.createRecipeLookup(type).get()
                .filter(r -> RenderFixtures.PLACEMENTS.equals(category.getRegistryName(r))).findFirst().orElseThrow();
        // The second variant contains just one centered controller, with clear space all around it.
        var change = recipe.getClass().getDeclaredMethod("changeVariant", int.class);
        change.setAccessible(true);
        change.invoke(recipe, 1);
        var selection = recipe.getClass().getDeclaredField("selected");
        selection.setAccessible(true);
        var inspector = recipe.getClass().getDeclaredField("inspector");
        inspector.setAccessible(true);
        var replacements = recipe.getClass().getDeclaredMethod("replacements");
        replacements.setAccessible(true);
        var viewports = Class.forName("io.github.yiaex.multiblockviewer.jei.PreviewMouse").getDeclaredField("viewports");
        viewports.setAccessible(true);
        var move = MouseHandler.class.getDeclaredMethod("onMove", long.class, double.class, double.class);
        var button = MouseHandler.class.getDeclaredMethod("onPress", long.class, int.class, int.class, int.class);
        move.setAccessible(true);
        button.setAccessible(true);

        var minecraft = Minecraft.getInstance();
        var listener = new java.util.function.Consumer<ScreenEvent.Render.Post>() {
            int pass;

            @Override
            public void accept(ScreenEvent.Render.Post event) {
                if (pass >= 2 || event.getScreen() != runtime.getRecipesGui()) return;
                boolean active = minecraft.isWindowActive();
                try {
                    var viewport = ((List<?>) viewports.get(null)).getLast();
                    var mouse = new Mouse(viewport, move, button);
                    minecraft.setWindowActive(true);
                    mouse.click(75, 85);
                    var controller = selection.get(recipe);
                    require(controller != null && inspector.getBoolean(recipe), "clicking the model selects it");
                    mouse.shiftClick(159, 106);
                    require(((Map<?, ?>) replacements.invoke(recipe)).size() == 1, "Shift-click previews the substitute");
                    mouse.shiftClick(159, 106);
                    require(((Map<?, ?>) replacements.invoke(recipe)).isEmpty(), "Shift-click again restores the original");
                    mouse.drag(75, 85, 88, 90);
                    require(selection.get(recipe) == controller, "rotating preserves the selection");
                    mouse.click(75, 85);
                    require(selection.get(recipe) == null && !inspector.getBoolean(recipe), "clicking it again deselects it");
                    mouse.click(190, 62);
                    require(selection.get(recipe) == controller && !inspector.getBoolean(recipe), "locating a material selects it");
                    mouse.click(7, 36);
                    require(selection.get(recipe) == null, "clicking an empty spot clears a material selection");
                    mouse.click(75, 85);
                    mouse.click(7, 36);
                    require(selection.get(recipe) == null && !inspector.getBoolean(recipe), "clearing from the inspector returns to materials");
                    if (++pass == 1) {
                        mouse.click(54, 145); // full structure -> single layer
                        var layered = recipe.getClass().getDeclaredField("layered");
                        layered.setAccessible(true);
                        require(layered.getBoolean(recipe), "switched to the layer view");
                    } else {
                        MultiblockViewer.LOG.info("MBV SELECTION PASS: click, repeat click, row locate, empty click, drag and Shift-click substitution in 3D and layer views");
                        minecraft.tell(done);
                    }
                } catch (AssertionError | ReflectiveOperationException | RuntimeException e) {
                    pass = 2;
                    MultiblockViewer.LOG.error("MBV SELECTION FAIL", e);
                    minecraft.tell(minecraft::stop);
                } finally {
                    minecraft.setWindowActive(active);
                }
            }
        };
        NeoForge.EVENT_BUS.addListener(ScreenEvent.Render.Post.class, listener);
        runtime.getRecipesGui().showRecipes(category, List.of(recipe), List.of());
    }

    private record Mouse(Object viewport, Method move, Method button) {
        private float edge(String name) throws ReflectiveOperationException {
            var getter = viewport.getClass().getDeclaredMethod(name);
            getter.setAccessible(true);
            return (float) getter.invoke(viewport);
        }

        void click(int x, int y) throws ReflectiveOperationException {
            drag(x, y, x, y);
        }

        void shiftClick(int x, int y) throws ReflectiveOperationException {
            drag(x, y, x, y, GLFW.GLFW_MOD_SHIFT);
        }

        void drag(int x, int y, int endX, int endY) throws ReflectiveOperationException {
            drag(x, y, endX, endY, 0);
        }

        void drag(int x, int y, int endX, int endY, int modifiers) throws ReflectiveOperationException {
            var minecraft = Minecraft.getInstance();
            var window = minecraft.getWindow();
            double scaleX = (edge("right") - edge("left")) / 141.0;
            double scaleY = (edge("bottom") - edge("top")) / 102.0;
            for (int action : new int[] {GLFW.GLFW_PRESS, GLFW.GLFW_RELEASE}) {
                double guiX = edge("left") + ((action == GLFW.GLFW_PRESS ? x : endX) - 4) * scaleX;
                double guiY = edge("top") + ((action == GLFW.GLFW_PRESS ? y : endY) - 34) * scaleY;
                move.invoke(minecraft.mouseHandler, window.getWindow(), guiX * window.getScreenWidth() / window.getGuiScaledWidth(),
                        guiY * window.getScreenHeight() / window.getGuiScaledHeight());
                button.invoke(minecraft.mouseHandler, window.getWindow(), GLFW.GLFW_MOUSE_BUTTON_LEFT, action, modifiers);
            }
        }
    }

    private static void require(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
}
