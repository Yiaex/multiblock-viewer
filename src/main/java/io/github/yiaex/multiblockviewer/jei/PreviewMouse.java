package io.github.yiaex.multiblockviewer.jei;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import mezz.jei.api.ingredients.ITypedIngredient;
import mezz.jei.api.runtime.IRecipesGui;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.util.Mth;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;

/** Keeps the preview's mouse gestures ahead of JEI's generic actions on ingredient slots. */
final class PreviewMouse {
    private static final double DRAG_THRESHOLD_SQUARED = 16;
    private static final List<Viewport> viewports = new ArrayList<>();
    private static Screen screen;
    private static final Gesture[] gestures = new Gesture[2];
    private static final boolean[] ownsRelease = new boolean[2];
    private static boolean installed;

    private PreviewMouse() {}

    record IngredientHit(PreviewRecipe recipe, ITypedIngredient<?> ingredient) {}

    @FunctionalInterface
    interface Selection {
        void select(double localX, double localY);
    }

    private record Viewport(PreviewRecipe recipe, int variant, boolean layered, int localX, int localY, int width, int height,
                            float left, float top, float right, float bottom, Selection selection) {
        boolean contains(double x, double y) {
            return x >= left && x < right && y >= top && y < bottom;
        }

        double recipeX(double x) {
            return localX + (x - left) * width / (right - left);
        }

        double recipeY(double y) {
            return localY + (y - top) * height / (bottom - top);
        }

        boolean sameView(Viewport other) {
            return other.recipe == recipe && other.variant == variant && other.layered == layered
                    && other.left == left && other.top == top && other.right == right && other.bottom == bottom;
        }
    }

    private static final class Gesture {
        final Viewport viewport;
        final boolean model;
        final boolean right;
        final boolean shift;
        final boolean inspector;
        final int page;
        double x;
        double y;
        boolean dragging;

        Gesture(Viewport viewport, double x, double y, boolean model, boolean right, boolean shift) {
            this.viewport = viewport;
            this.x = x;
            this.y = y;
            this.model = model;
            this.right = right;
            this.shift = shift;
            this.inspector = viewport.recipe.inspector;
            this.page = viewport.recipe.page;
        }

        void move(double nextX, double nextY) {
            double dx = nextX - x;
            double dy = nextY - y;
            if (!dragging) {
                if (dx * dx + dy * dy < DRAG_THRESHOLD_SQUARED) {
                    return;
                }
                dragging = true;
            }
            if (!model) return;
            var recipe = viewport.recipe;
            recipe.yaw = (recipe.yaw + (float) dx) % 360;
            if (!recipe.layered) {
                recipe.pitch = Mth.clamp(recipe.pitch + (float) dy, -85, 85);
            }
            x = nextX;
            y = nextY;
        }

        void release(double nextX, double nextY) {
            move(nextX, nextY);
            if (dragging) return;
            if (model && viewport.contains(nextX, nextY)) {
                viewport.selection.select(viewport.recipeX(nextX), viewport.recipeY(nextY));
            } else if (!model && viewport.recipe.inspector == inspector && viewport.recipe.page == page
                    && PreviewCategory.clickMaterial(viewport.recipe, viewport.recipeX(nextX), viewport.recipeY(nextY), right, shift, true)) {
                PreviewCategory.clickMaterial(viewport.recipe, viewport.recipeX(x), viewport.recipeY(y), right, shift, false);
            }
        }
    }

    static void install() {
        if (installed) {
            return;
        }
        installed = true;
        var bus = NeoForge.EVENT_BUS;
        bus.addListener(EventPriority.HIGHEST, PreviewMouse::mouseButton);
        bus.addListener(EventPriority.HIGHEST, PreviewMouse::mouseDragged);
        bus.addListener(PreviewMouse::beginFrame);
        bus.addListener(PreviewMouse::endFrame);
        bus.addListener(PreviewMouse::checkFocus);
        bus.addListener(PreviewMouse::close);
    }

    static void addViewport(PreviewRecipe recipe, GuiGraphics graphics, int x, int y, int width, int height,
                            Selection selection) {
        var pose = graphics.pose().last().pose();
        var topLeft = pose.transformPosition(new Vector3f(x, y, 0));
        var bottomRight = pose.transformPosition(new Vector3f(x + width, y + height, 0));
        viewports.add(new Viewport(recipe, recipe.variation, recipe.layered, x, y, width, height,
                topLeft.x, topLeft.y, bottomRight.x, bottomRight.y, selection));
    }

    static Optional<IngredientHit> ingredientAt(double x, double y) {
        if (!(screen instanceof IRecipesGui) || Minecraft.getInstance().screen != screen) {
            return Optional.empty();
        }
        for (int i = viewports.size() - 1; i >= 0; i--) {
            var viewport = viewports.get(i);
            var ingredient = PreviewCategory.lookupIngredientAt(viewport.recipe, viewport.recipeX(x), viewport.recipeY(y));
            if (ingredient.isPresent()) {
                return Optional.of(new IngredientHit(viewport.recipe, ingredient.get()));
            }
        }
        return Optional.empty();
    }

    private static void beginFrame(ScreenEvent.Render.Pre event) {
        if (screen != event.getScreen()) {
            Arrays.fill(gestures, null);
            screen = event.getScreen();
        }
        viewports.clear();
    }

    private static void endFrame(ScreenEvent.Render.Post event) {
        for (int i = 0; i < gestures.length; i++) {
            var gesture = gestures[i];
            if (gesture != null && viewports.stream().noneMatch(gesture.viewport::sameView)) gestures[i] = null;
        }
    }

    private static void mouseDragged(ScreenEvent.MouseDragged.Pre event) {
        int button = event.getMouseButton();
        if (button < 0 || button >= gestures.length || !ownsRelease[button]) {
            return;
        }
        event.setCanceled(true);
        var gesture = gestures[button];
        if (gesture != null && event.getScreen() == screen && Minecraft.getInstance().isWindowActive()) {
            gesture.move(event.getMouseX(), event.getMouseY());
        }
    }

    private static void close(ScreenEvent.Closing event) {
        if (screen == event.getScreen()) {
            reset();
        }
    }

    private static void checkFocus(ClientTickEvent.Post event) {
        var minecraft = Minecraft.getInstance();
        if (!minecraft.isWindowActive() || minecraft.screen != screen) {
            Arrays.fill(gestures, null);
        }
    }

    static void reset() {
        invalidateViewports();
        screen = null;
        PreviewCategory.clearScenes();
    }

    static void invalidateViewports() {
        // The original press was consumed. Still consume its eventual release after cancellation.
        Arrays.fill(gestures, null);
        viewports.clear();
    }

    private static void mouseButton(InputEvent.MouseButton.Pre event) {
        int button = event.getButton();
        if (button < 0 || button >= gestures.length) return;
        if (event.getAction() == GLFW.GLFW_RELEASE && ownsRelease[button]) {
            event.setCanceled(true);
            ownsRelease[button] = false;
            var ended = gestures[button];
            gestures[button] = null;
            var minecraft = Minecraft.getInstance();
            if (ended != null && minecraft.screen == screen && minecraft.getOverlay() == null && minecraft.isWindowActive()
                    && viewports.stream().anyMatch(ended.viewport::sameView)) {
                ended.release(mouseX(), mouseY());
            }
            return;
        }
        if (event.getAction() != GLFW.GLFW_PRESS) {
            return;
        }
        gestures[button] = null;
        ownsRelease[button] = false;
        var minecraft = Minecraft.getInstance();
        if (minecraft.screen != screen || minecraft.getOverlay() != null || !minecraft.isWindowActive()) {
            return;
        }
        double x = mouseX();
        double y = mouseY();
        boolean right = button == GLFW.GLFW_MOUSE_BUTTON_RIGHT;
        boolean shift = (event.getModifiers() & GLFW.GLFW_MOD_SHIFT) != 0;
        for (int i = viewports.size() - 1; i >= 0; i--) {
            var viewport = viewports.get(i);
            boolean model = !right && viewport.contains(x, y);
            if (model || PreviewCategory.clickMaterial(viewport.recipe, viewport.recipeX(x), viewport.recipeY(y), right, shift, true)) {
                gestures[button] = new Gesture(viewport, x, y, model, right, shift);
                ownsRelease[button] = true;
                event.setCanceled(true);
                break;
            }
        }
    }

    private static double mouseX() {
        var minecraft = Minecraft.getInstance();
        var window = minecraft.getWindow();
        return minecraft.mouseHandler.xpos() * window.getGuiScaledWidth() / window.getScreenWidth();
    }

    private static double mouseY() {
        var minecraft = Minecraft.getInstance();
        var window = minecraft.getWindow();
        return minecraft.mouseHandler.ypos() * window.getGuiScaledHeight() / window.getScreenHeight();
    }
}
