package io.github.yiaex.multiblockviewer.jei;

import java.util.List;
import java.util.function.Function;
import java.util.stream.Stream;
import mezz.jei.api.ingredients.IIngredientType;
import mezz.jei.api.ingredients.ITypedIngredient;
import mezz.jei.api.ingredients.subtypes.UidContext;
import mezz.jei.api.recipe.IFocus;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.IRecipeManager;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.category.IRecipeCategory;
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
    private static PreviewRecipe clickedRecipe;
    private static PreviewFocus currentQuery;

    private PreviewNavigation() {}

    static void install(IIngredientManager manager) {
        ingredients = manager;
        if (!installed) {
            installed = true;
            NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, PreviewNavigation::keyPressed);
            NeoForge.EVENT_BUS.addListener(PreviewNavigation::closing);
        }
    }

    static void open(PreviewRecipe source, Runnable show) {
        var previous = clickedRecipe;
        clickedRecipe = source;
        try {
            show.run();
        } finally {
            clickedRecipe = previous;
        }
    }

    public static boolean nativeLookup(IFocusGroup focuses, Function<IFocusGroup, Boolean> show) {
        var previousScreen = Minecraft.getInstance().screen;
        var previous = current;
        var query = fromPreview(focuses);
        if (query instanceof PreviewFocus next && currentQuery != null && currentQuery.source() == next.source()
                && sameQuery(currentQuery, next)) {
            return true;
        }
        boolean shown = show.apply(query);
        if (shown && query instanceof PreviewFocus preview) {
            currentQuery = preview;
            remember(previousScreen, previous);
        }
        return shown;
    }

    private static IFocusGroup fromPreview(IFocusGroup focuses) {
        var minecraft = Minecraft.getInstance();
        if (!(minecraft.screen instanceof IRecipesGui) || ingredients == null) {
            return focuses;
        }
        if (clickedRecipe != null) {
            return new PreviewFocus(focuses, clickedRecipe);
        }
        var window = minecraft.getWindow();
        double x = minecraft.mouseHandler.xpos() * window.getGuiScaledWidth() / window.getScreenWidth();
        double y = minecraft.mouseHandler.ypos() * window.getGuiScaledHeight() / window.getScreenHeight();
        var hit = PreviewMouse.ingredientAt(x, y);
        if (hit.isPresent() && matches(focuses, hit.get().ingredient())) {
            return new PreviewFocus(focuses, hit.get().recipe());
        }
        return focuses;
    }

    // Keep the source on the focus because JEI loads a category's recipes lazily, including after Back.
    private record PreviewFocus(IFocusGroup delegate, PreviewRecipe source) implements IFocusGroup {
        @Override public boolean isEmpty() { return delegate.isEmpty(); }
        @Override public List<IFocus<?>> getAllFocuses() { return delegate.getAllFocuses(); }
        @Override public Stream<IFocus<?>> getFocuses(RecipeIngredientRole role) { return delegate.getFocuses(role); }
        @Override public <T> Stream<IFocus<T>> getFocuses(IIngredientType<T> type) { return delegate.getFocuses(type); }
        @Override public <T> Stream<IFocus<T>> getFocuses(IIngredientType<T> type, RecipeIngredientRole role) {
            return delegate.getFocuses(type, role);
        }
    }

    public static Stream<IRecipeCategory<?>> filterCategories(IRecipeManager manager, IFocusGroup focuses,
                                                               Stream<IRecipeCategory<?>> categories) {
        if (!(focuses instanceof PreviewFocus preview)) {
            return categories;
        }
        var matches = categories.toList();
        var viewer = manager.getRecipeCategory(PreviewCategory.TYPE);
        if (matches.isEmpty() || (matches.size() == 1 && matches.contains(viewer)
                && manager.createRecipeLookup(PreviewCategory.TYPE).limitFocus(focuses.getAllFocuses()).get()
                        .noneMatch(recipe -> recipe != preview.source()))) {
            return Stream.empty(); // Already viewing the only result.
        }
        return matches.contains(viewer) ? matches.stream() : Stream.concat(matches.stream(), Stream.of(viewer));
    }

    public static Stream<?> includeSource(IFocusGroup focuses, IRecipeCategory<?> category, Stream<?> recipes) {
        if (focuses instanceof PreviewFocus preview && category.getRecipeType().equals(PreviewCategory.TYPE)) {
            return Stream.concat(Stream.of(preview.source()), recipes.filter(recipe -> recipe != preview.source()));
        }
        return recipes;
    }

    private static boolean sameQuery(IFocusGroup first, IFocusGroup second) {
        return first.getAllFocuses().size() == second.getAllFocuses().size()
                && first.getAllFocuses().stream().allMatch(focus -> matchesRole(second, focus));
    }

    private static <T> boolean matchesRole(IFocusGroup group, IFocus<T> focus) {
        var value = focus.getTypedValue();
        var helper = ingredients.getIngredientHelper(value.getType());
        var uid = helper.getUid(value, UidContext.Ingredient);
        return group.getFocuses(value.getType(), focus.getRole())
                .anyMatch(other -> uid.equals(helper.getUid(other.getTypedValue(), UidContext.Ingredient)));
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
        if (current != lookup) {
            currentQuery = null;
            PreviewMouse.invalidateViewports();
        }
        if (history != logic || origin == lookup) {
            screen = null;
            origin = null;
        }
        history = logic;
        current = lookup;
    }

    private static void keyPressed(ScreenEvent.KeyPressed.Pre event) {
        if (screen == event.getScreen() && event.getKeyCode() == GLFW.GLFW_KEY_ESCAPE) {
            boolean moved = false;
            while (origin != null) {
                var before = current;
                if (!history.back() || current == before) {
                    clearHistory();
                    break;
                }
                moved = true;
            }
            event.setCanceled(moved);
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
        currentQuery = null;
        screen = null;
        origin = null;
    }
}
