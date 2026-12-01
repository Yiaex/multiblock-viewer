package io.github.yiaex.multiblockviewer.verification;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.yiaex.multiblockviewer.MultiblockViewer;
import io.github.yiaex.multiblockviewer.api.MultiblockCell;
import io.github.yiaex.multiblockviewer.api.MultiblockController;
import io.github.yiaex.multiblockviewer.api.MultiblockDefinition;
import io.github.yiaex.multiblockviewer.api.MultiblockMaterialRule;
import io.github.yiaex.multiblockviewer.api.MultiblockVariant;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.ingredients.ITypedIngredient;
import mezz.jei.api.neoforge.NeoForgeTypes;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.fluids.FluidStack;
import org.lwjgl.glfw.GLFW;

final class BookmarkVerification {
    private static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("mbv_verification", "bookmark_targets");

    static MultiblockDefinition fixture() {
        var marker = Component.literal("Bookmark target");
        var rule = new MultiblockMaterialRule(marker, List.of(),
                List.of(new MultiblockMaterialRule.Alternative(new ItemStack(Items.EMERALD_BLOCK), marker)));
        var cells = List.of(new MultiblockCell(BlockPos.ZERO, Blocks.DIAMOND_BLOCK.defaultBlockState(), MultiblockCell.Role.CONTROLLER, rule),
                new MultiblockCell(BlockPos.ZERO.east(), Blocks.WATER.defaultBlockState(), MultiblockCell.Role.SPECIAL, MultiblockMaterialRule.exact()));
        var variant = new MultiblockVariant("base", marker, new MultiblockController(BlockPos.ZERO, Direction.NORTH), cells, marker, List.of());
        return new MultiblockDefinition(ID, marker, new ItemStack(Items.DIAMOND_BLOCK), List.of(variant));
    }

    private record Target(String label, int x, int y, Object expected) {}
    private static final List<Target> TARGETS = List.of(
            new Target("material name", 205, 60, Items.DIAMOND_BLOCK),
            new Target("fluid name", 205, 80, Fluids.WATER),
            new Target("3D block", -1, -1, Items.DIAMOND_BLOCK),
            new Target("3D fluid", -1, -1, Fluids.WATER),
            new Target("inspected icon", 158, 59, Items.DIAMOND_BLOCK),
            new Target("alternative", 157, 104, Items.EMERALD_BLOCK));

    static <T> void run(IJeiRuntime runtime, RecipeType<T> type) throws ReflectiveOperationException {
        var manager = runtime.getRecipeManager();
        var category = manager.getRecipeCategory(type);
        var recipe = manager.createRecipeLookup(type).get().filter(r -> ID.equals(category.getRegistryName(r))).findFirst().orElseThrow();
        var minecraft = Minecraft.getInstance();
        var binding = Arrays.stream(minecraft.options.keyMappings).filter(k -> k.getName().equals("key.jei.bookmark")).findFirst().orElseThrow();
        var oldKey = binding.getKey();
        binding.setKey(InputConstants.Type.KEYSYM.getOrCreate(GLFW.GLFW_KEY_A));
        KeyMapping.resetMapping();
        var viewports = Class.forName("io.github.yiaex.multiblockviewer.jei.PreviewMouse").getDeclaredField("viewports");
        viewports.setAccessible(true);
        var move = MouseHandler.class.getDeclaredMethod("onMove", long.class, double.class, double.class);
        move.setAccessible(true);
        var overlay = runtime.getBookmarkOverlay();
        var listField = overlay.getClass().getDeclaredField("bookmarkList");
        listField.setAccessible(true);
        var bookmarks = listField.get(overlay);
        var elements = bookmarks.getClass().getMethod("getElements");
        var elementType = Class.forName("mezz.jei.gui.overlay.elements.IElement");
        var reader = new BookmarkReader(bookmarks, elements, elementType.getMethod("getBookmark"),
                elementType.getMethod("getTypedIngredient"), Class.forName("mezz.jei.gui.input.IClickableIngredientInternal").getMethod("getElement"));
        var overlayAt = overlay.getClass().getMethod("getIngredientUnderMouse", double.class, double.class);
        var tooltipLayout = manager.createRecipeLayoutDrawable(category, recipe, runtime.getJeiHelpers().getFocusFactory().getEmptyFocusGroup()).orElseThrow();
        tooltipLayout.setPosition(0, 0);
        var slot = tooltipLayout.getSlotUnderMouse(205, 60).orElseThrow().slot();
        require(slot.getRole() == RecipeIngredientRole.INPUT, "Material name is a native recipe input");
        var rich = (mezz.jei.api.gui.builder.ITooltipBuilder) Class.forName("mezz.jei.common.gui.JeiTooltip").getConstructor().newInstance();
        slot.getTooltip(rich);
        var tips = rich.toLegacyToComponents().stream().map(Component::getString).toList();
        require(tips.contains(Component.translatable("mbv.material_count", 1, 0, 1).getString())
                        && tips.contains(Component.translatable("mbv.locate_hint").getString()),
                "Native slot tooltip keeps quantity and location: " + tips);
        var tab = recipe.getClass().getDeclaredMethod("tab", boolean.class);
        tab.setAccessible(true);

        NeoForge.EVENT_BUS.addListener(ScreenEvent.Render.Post.class, new java.util.function.Consumer<>() {
            int index;
            Map<Object, ITypedIngredient<?>> before;
            Object addedBookmark;
            boolean inspector;

            @Override
            public void accept(ScreenEvent.Render.Post event) {
                if (index >= TARGETS.size() || event.getScreen() != runtime.getRecipesGui()) return;
                boolean active = minecraft.isWindowActive();
                minecraft.setWindowActive(true);
                try {
                    if (index == 4 && !inspector) {
                        tab.invoke(recipe, true);
                        inspector = true;
                        return;
                    }
                    var v = ((List<?>) viewports.get(null)).getLast();
                    var target = TARGETS.get(index);
                    var frame = new Frame(runtime, move, edge(v, "left"), edge(v, "top"),
                            (edge(v, "right") - edge(v, "left")) / 141, (edge(v, "bottom") - edge(v, "top")) / 102);
                    if (addedBookmark == null) {
                        frame.pointAt(target);
                        before = reader.snapshot();
                        pressBookmark(index == 0 ? GLFW.GLFW_KEY_A : GLFW.GLFW_KEY_F8);
                        var after = reader.snapshot();
                        require(after.size() == before.size() + 1 && after.keySet().containsAll(before.keySet()), "Adding " + target.label);
                        var entry = after.entrySet().stream().filter(e -> !before.containsKey(e.getKey())).findFirst().orElseThrow();
                        addedBookmark = entry.getKey();
                        require(addedBookmark.getClass().getSimpleName().equals("IngredientBookmark") && matches(entry.getValue(), target.expected),
                                "Expected ingredient bookmark for " + target.label + ", got " + entry);
                    } else {
                        frame.pointAtBookmark(overlayAt, reader, addedBookmark, target.expected);
                        pressBookmark(index == 0 ? GLFW.GLFW_KEY_A : GLFW.GLFW_KEY_F8);
                        require(reader.snapshot().keySet().equals(before.keySet()), "Removing only the added " + target.label + " bookmark");
                        MultiblockViewer.LOG.info("MBV BOOKMARK OK {} added and removed using {}", target.label, index == 0 ? "A" : "F8");
                        index++;
                        if (index == 1) {
                            binding.setKey(InputConstants.Type.KEYSYM.getOrCreate(GLFW.GLFW_KEY_F8));
                            KeyMapping.resetMapping();
                        }
                        addedBookmark = null;
                    }
                    if (index == TARGETS.size()) MultiblockViewer.LOG.info("MBV BOOKMARK PASS six hovered ingredients");
                } catch (ReflectiveOperationException | RuntimeException | AssertionError e) {
                    index = TARGETS.size();
                    MultiblockViewer.LOG.error("MBV BOOKMARK FAIL", e);
                } finally {
                    minecraft.setWindowActive(active);
                    if (index == TARGETS.size()) {
                        binding.setKey(oldKey);
                        KeyMapping.resetMapping();
                        minecraft.tell(minecraft::stop);
                    }
                }
            }
        });
        runtime.getRecipesGui().showRecipes(category, List.of(recipe), List.of());
    }

    private record BookmarkReader(Object list, Method elements, Method bookmark, Method ingredient, Method clickedElement) {
        Map<Object, ITypedIngredient<?>> snapshot() throws ReflectiveOperationException {
            var result = new LinkedHashMap<Object, ITypedIngredient<?>>();
            for (var element : (List<?>) elements.invoke(list)) {
                var key = ((Optional<?>) bookmark.invoke(element)).orElseThrow();
                require(result.put(key, (ITypedIngredient<?>) ingredient.invoke(element)) == null, "Duplicate bookmark: " + key);
            }
            return result;
        }

        boolean isClickedBookmark(Object hit, Object expected) throws ReflectiveOperationException {
            var element = clickedElement.invoke(hit);
            return ((Optional<?>) bookmark.invoke(element)).filter(expected::equals).isPresent();
        }
    }

    private record Frame(IJeiRuntime runtime, Method move, double left, double top, double scaleX, double scaleY) {
        void pointAt(Target target) throws ReflectiveOperationException {
            if (target.x >= 0) {
                require(hover(target.x, target.y, target.expected), "Hovered " + target.label);
                return;
            }
            for (int y = 36; y < 135; y += 3) {
                for (int x = 6; x < 144; x += 3) {
                    if (hover(x, y, target.expected)) return;
                }
            }
            throw new AssertionError("No visible " + target.label);
        }

        boolean hover(int localX, int localY, Object expected) throws ReflectiveOperationException {
            double x = left + (localX - 4) * scaleX, y = top + (localY - 34) * scaleY;
            moveTo(x, y);
            var gui = runtime.getRecipesGui();
            return expected instanceof net.minecraft.world.item.Item
                    ? gui.getIngredientUnderMouse(VanillaTypes.ITEM_STACK).filter(stack -> stack.getItem() == expected).isPresent()
                    : gui.getIngredientUnderMouse(NeoForgeTypes.FLUID_STACK).filter(stack -> stack.getFluid() == expected).isPresent();
        }

        void pointAtBookmark(Method overlayAt, BookmarkReader reader, Object added, Object expected) throws ReflectiveOperationException {
            var minecraft = Minecraft.getInstance();
            var overlay = runtime.getBookmarkOverlay();
            for (int y = 4; y < minecraft.screen.height; y += 7) {
                for (int x = 4; x < minecraft.screen.width; x += 7) {
                    var hit = ((Stream<?>) overlayAt.invoke(overlay, (double) x, (double) y)).findFirst();
                    if (hit.isEmpty() || !reader.isClickedBookmark(hit.get(), added)) continue;
                    moveTo(x, y);
                    if (overlay.getIngredientUnderMouse().filter(entry -> matches(entry, expected)).isPresent()) return;
                }
            }
            throw new AssertionError("Added bookmark missing from JEI's bookmark overlay: " + expected);
        }

        void moveTo(double x, double y) throws ReflectiveOperationException {
            var mc = Minecraft.getInstance();
            var window = mc.getWindow();
            move.invoke(mc.mouseHandler, window.getWindow(), x * window.getScreenWidth() / window.getGuiScaledWidth(),
                    y * window.getScreenHeight() / window.getGuiScaledHeight());
        }
    }

    private static boolean matches(ITypedIngredient<?> hit, Object expected) {
        return hit.getIngredient() instanceof ItemStack item && item.getItem() == expected
                || hit.getIngredient() instanceof FluidStack fluid && fluid.getFluid() == expected;
    }

    private static double edge(Object v, String name) throws ReflectiveOperationException {
        var getter = v.getClass().getDeclaredMethod(name);
        getter.setAccessible(true);
        return (float) getter.invoke(v);
    }

    private static void pressBookmark(int key) {
        var mc = Minecraft.getInstance();
        long window = mc.getWindow().getWindow();
        mc.keyboardHandler.keyPress(window, key, 0, GLFW.GLFW_PRESS, 0);
        mc.keyboardHandler.keyPress(window, key, 0, GLFW.GLFW_RELEASE, 0);
    }

    private static void require(boolean ok, String reason) {
        if (!ok) throw new AssertionError(reason);
    }
}
