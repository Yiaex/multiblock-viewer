package io.github.yiaex.multiblockviewer.jei;

import java.util.function.BooleanSupplier;
import mezz.jei.api.ingredients.ITypedIngredient;
import mezz.jei.api.ingredients.subtypes.UidContext;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.runtime.IIngredientManager;
import mezz.jei.api.runtime.IRecipesGui;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.glfw.GLFW;

/** Routes Escape through JEI's own history until it restores the lookup that contained the preview. */
public final class PreviewNavigation {
    public interface History {
        boolean back();
    }

    private static boolean installed;
    private static History history;
    private static Object current;
    private static Screen screen;
    private static Object origin;
    private static IIngredientManager ingredients;

    private PreviewNavigation() {}

    static void install(IIngredientManager manager) {
        ingredients = manager;
        if (!installed) {
            installed = true;
            NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, PreviewNavigation::keyPressed);
            NeoForge.EVENT_BUS.addListener(PreviewNavigation::closing);
        }
    }

    static void open(IRecipesGui gui, Runnable show) {
        var previousScreen = Minecraft.getInstance().screen;
        var previous = current;
        show.run();
        if (previousScreen == gui) {
            remember(previousScreen, previous);
        }
    }

    public static boolean nativeLookup(IFocusGroup focuses, BooleanSupplier show) {
        var mc = Minecraft.getInstance();
        var previousScreen = mc.screen;
        if (origin != null || !(previousScreen instanceof IRecipesGui) || ingredients == null) {
            return show.getAsBoolean();
        }
        var window = mc.getWindow();
        double x = mc.mouseHandler.xpos() * window.getGuiScaledWidth() / window.getScreenWidth();
        double y = mc.mouseHandler.ypos() * window.getGuiScaledHeight() / window.getScreenHeight();
        var hit = PreviewMouse.typedIngredientAt(x, y);
        if (hit.isEmpty() || !matches(focuses, hit.get())) {
            return show.getAsBoolean();
        }
        var previous = current;
        boolean shown = show.getAsBoolean();
        if (shown) {
            remember(previousScreen, previous);
        }
        return shown;
    }

    private static <T> boolean matches(IFocusGroup focuses, ITypedIngredient<T> hovered) {
        var type = hovered.getType();
        var helper = ingredients.getIngredientHelper(type);
        var uid = helper.getUid(hovered, UidContext.Ingredient);
        return focuses.getFocuses(type).anyMatch(focus -> uid.equals(helper.getUid(focus.getTypedValue(), UidContext.Ingredient)));
    }

    private static void remember(Screen previousScreen, Object previous) {
        if (origin == null && previous != null && previous != current && Minecraft.getInstance().screen == previousScreen) {
            screen = previousScreen;
            origin = previous;
        }
    }

    public static void changed(History logic, Object lookup) {
        if (history != logic || origin == lookup) {
            screen = null;
            origin = null;
        }
        history = logic;
        current = lookup;
    }

    private static void keyPressed(ScreenEvent.KeyPressed.Pre event) {
        if (screen == event.getScreen() && event.getKeyCode() == GLFW.GLFW_KEY_ESCAPE) {
            if (history.back()) {
                event.setCanceled(true);
            } else {
                clearHistory();
            }
        }
    }

    private static void closing(ScreenEvent.Closing event) {
        if (event.getScreen() instanceof IRecipesGui) {
            clearHistory();
        }
    }

    static void reset() {
        clearHistory();
        ingredients = null;
    }

    private static void clearHistory() {
        history = null;
        current = null;
        screen = null;
        origin = null;
    }
}
