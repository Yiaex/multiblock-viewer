package io.github.yiaex.multiblockviewer.jei;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.yiaex.multiblockviewer.MultiblockViewer;
import io.github.yiaex.multiblockviewer.api.MultiblockCell;
import io.github.yiaex.multiblockviewer.materials.MaterialList.FluidLine;
import io.github.yiaex.multiblockviewer.materials.MaterialList.ItemLine;
import io.github.yiaex.multiblockviewer.rendering.PreviewRenderer;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.gui.inputs.IJeiInputHandler;
import mezz.jei.api.gui.inputs.IJeiUserInput;
import mezz.jei.api.gui.widgets.IRecipeExtrasBuilder;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.ingredients.ITypedIngredient;
import mezz.jei.api.neoforge.NeoForgeTypes;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.lwjgl.glfw.GLFW;

final class PreviewCategory implements IRecipeCategory<PreviewRecipe> {
    static final RecipeType<PreviewRecipe> TYPE = RecipeType.create(MultiblockViewer.ID, "structures", PreviewRecipe.class);
    static final int WIDTH = 244;
    private static final int HEIGHT = 174;
    private static final int TEXT = 0xffe5edf0;
    private static final int MUTED = 0xffa5b6c0;
    private static final int ACTIVE = 0xff276566;
    private static final int MATERIAL_ROWS = 5;
    private static final int MATERIAL_STRIDE = 20;
    private static final int ALTERNATIVE_COLUMNS = 5;
    private static final int ALTERNATIVE_ROWS = 3;
    private static final int ALTERNATIVES_PER_PAGE = ALTERNATIVE_COLUMNS * ALTERNATIVE_ROWS;
    private static final Rect VIEW = new Rect(4, 34, 141, 102);
    private static final Rect CONTROLLER_ICON = new Rect(5, 7, 16, 16);
    private static final Rect SIDE = new Rect(149, 34, 91, 136);
    private static final Rect MATERIALS = new Rect(150, 35, 44, 14);
    private static final Rect REPLACE = new Rect(195, 35, 44, 14);
    private static final Rect PAGE_PREV = new Rect(151, 155, 19, 13);
    private static final Rect PAGE_NEXT = new Rect(219, 155, 19, 13);
    private static final Rect LIST = new Rect(194, 7, 45, 15);
    private static final Rect PREV_VARIANT = new Rect(4, 155, 17, 15);
    private static final Rect NEXT_VARIANT = new Rect(128, 155, 17, 15);
    private static final int MATERIAL_Y = 54;
    private static final int ALTERNATIVE_Y = 98;
    private static final int ALTERNATIVE_X = 152;
    private static final Rect INSPECTED_ICON = new Rect(152, 53, 17, 17);
    private static final int CACHED_SCENES = 4;
    private static final LinkedHashMap<PreviewRecipe, CachedScene> SCENES = new LinkedHashMap<>(8, 0.75f, true);

    private record CachedScene(int variant, Object replacements, PreviewRenderer.Scene scene) {}

    private final IDrawable icon;

    PreviewCategory(IGuiHelper gui) {
        icon = gui.createDrawableItemStack(new ItemStack(Items.SPYGLASS));
    }

    @Override
    public RecipeType<PreviewRecipe> getRecipeType() {
        return TYPE;
    }

    @Override
    public Component getTitle() {
        return Component.translatable("mbv.title");
    }

    @Override
    public int getWidth() {
        return WIDTH;
    }

    @Override
    public int getHeight() {
        return HEIGHT;
    }

    @Override
    public IDrawable getIcon() {
        return icon;
    }

    @Override
    public ResourceLocation getRegistryName(PreviewRecipe recipe) {
        return recipe.definition().id();
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder layout, PreviewRecipe recipe, IFocusGroup focuses) {
        var controller = recipe.definition().controllerItem();
        layout.addOutputSlot(CONTROLLER_ICON.x(), CONTROLLER_ICON.y()).addItemStack(controller);
        new PreviewIngredientWidget(recipe).addSlots(layout);
    }

    @Override
    public void createRecipeExtras(IRecipeExtrasBuilder extras, PreviewRecipe recipe, IFocusGroup focuses) {
        extras.addInputHandler(new IJeiInputHandler() {
            @Override
            public ScreenRectangle getArea() {
                return new ScreenRectangle(0, 0, WIDTH, HEIGHT);
            }

            @Override
            public boolean handleMouseScrolled(double x, double y, double horizontal, double vertical) {
                if (VIEW.contains(x, y)) {
                    recipe.scale(vertical);
                } else if (SIDE.contains(x, y)) {
                    changePage(recipe, vertical > 0 ? -1 : 1);
                } else {
                    return false;
                }
                return true;
            }

            @Override
            public boolean handleInput(double x, double y, IJeiUserInput input) {
                var key = input.getKey();
                if (key.getType() != InputConstants.Type.MOUSE) {
                    return false;
                }
                boolean left = key.getValue() == GLFW.GLFW_MOUSE_BUTTON_LEFT;
                boolean right = key.getValue() == GLFW.GLFW_MOUSE_BUTTON_RIGHT;
                boolean shift = (input.getModifiers() & GLFW.GLFW_MOD_SHIFT) != 0;
                return (left || right) && click(recipe, x, y, right, shift, input.isSimulate());
            }
        });
    }

    @Override
    public void draw(PreviewRecipe recipe, IRecipeSlotsView slots, GuiGraphics g, double x, double y) {
        PreviewMouse.addViewport(recipe, g, VIEW.x(), VIEW.y(), VIEW.w(), VIEW.h(), (localX, localY) -> {
            var hit = PreviewRenderer.pick(scene(recipe), view(recipe), localX, localY);
            recipe.selectInView(hit);
        });
        g.fill(0, 0, WIDTH, HEIGHT, 0xff17242d);
        g.fill(3, 4, 23, 26, 0xff293b45);
        clipped(g, recipe.definition().name().getString(), 27, 6, 164, TEXT);
        var bounds = recipe.pattern().bounds();
        String size = "%d × %d × %d".formatted((int) bounds.getXsize(), (int) bounds.getYsize(), (int) bounds.getZsize());
        clipped(g, size + "  •  " + recipe.pattern().variant().stage().getString(), 27, 19, 164, MUTED);
        button(g, LIST, words("catalog"), false, x, y);
        g.fill(VIEW.x(), VIEW.y(), VIEW.right(), VIEW.bottom(), 0xff0d181e);
        g.fill(SIDE.x(), SIDE.y(), SIDE.right(), SIDE.bottom(), 0xff1e3039);
        PreviewRenderer.render(g, scene(recipe), view(recipe), cell -> {
            if (recipe.selectedPlacement(cell)) {
                return 0xffffffff;
            }
            if (cell.state().isAir() && cell.previewFluid().isEmpty() || recipe.highlight != null && recipe.matchesHighlight(cell)) {
                return cell.role().color();
            }
            return 0;
        });
        text(g, recipe.layered ? "Y " + recipe.layer : "3D", 8, 38, MUTED);
        if (recipe.highlight != null) {
            clipped(g, role(recipe.highlight), 35, 38, 104, recipe.highlight.color());
        }

        for (Tool tool : Tool.values()) {
            button(g, tool.bounds, tool.label(recipe), tool.active(recipe), x, y);
        }
        if (recipe.patterns.size() > 1) {
            button(g, PREV_VARIANT, "‹", false, x, y);
            button(g, NEXT_VARIANT, "›", false, x, y);
            String variant = recipe.pattern().variant().name().getString();
            clipped(g, (recipe.variation + 1) + "/" + recipe.patterns.size() + " " + variant, 24, 159, 102, TEXT);
        } else {
            clipped(g, words("orbit_hint"), 7, 159, 135, MUTED);
        }
        button(g, MATERIALS, words("materials"), !recipe.inspector, x, y);
        button(g, REPLACE, words("replace"), recipe.inspector, x, y);
        if (recipe.inspector) {
            drawInspector(g, recipe);
        } else {
            drawMaterials(g, recipe);
        }
        int pages = pages(recipe);
        if (pages > 1) {
            button(g, PAGE_PREV, "‹", false, x, y);
            button(g, PAGE_NEXT, "›", false, x, y);
            centered(g, (recipe.page + 1) + "/" + pages, SIDE, 158, MUTED);
        }
    }

    private static void drawMaterials(GuiGraphics g, PreviewRecipe recipe) {
        var materials = recipe.pattern().materials();
        int start = recipe.page * MATERIAL_ROWS;
        for (int row = 0; row < MATERIAL_ROWS && start + row < materials.size(); row++) {
            var line = materials.get(start + row);
            int y = MATERIAL_Y + row * MATERIAL_STRIDE;
            g.fill(151, y, 238, y + MATERIAL_STRIDE - 1, row % 2 == 0 ? 0xff283d46 : 0xff20343e);
            if (line instanceof ItemLine item) {
                var stack = new ItemStack(item.item());
                g.renderItem(stack, 152, y + 2);
                clipped(g, stack.getHoverName().getString(), 172, y + 1, 64, TEXT);
                text(g, "×" + item.count() + (item.flexible() > 0 ? "  ~" + item.flexible() : ""), 172, y + 11,
                        item.flexible() > 0 ? 0xff6dd9cd : MUTED);
            } else if (line instanceof FluidLine fluid) {
                var stack = fluid.stack();
                ViewerJei.drawFluid(g, stack, 152, y + 2);
                clipped(g, stack.getHoverName().getString(), 172, y + 1, 64, TEXT);
                clipped(g, fluidCount(fluid, "mbv.fluid.short").getString(), 172, y + 11, 64, MUTED);
            }
        }
    }

    private static void drawInspector(GuiGraphics g, PreviewRecipe recipe) {
        var cell = recipe.selected;
        if (cell == null) {
            return;
        }
        var block = cell.state().getBlock();
        var stack = new ItemStack(block);
        var fluid = recipe.pattern().fluidAt(cell);
        if (!stack.isEmpty()) {
            g.renderItem(stack, 152, 53);
        } else if (fluid != null) {
            ViewerJei.drawFluid(g, fluid.stack(), 152, 53);
        }
        var name = stack.isEmpty() && fluid != null ? fluid.stack().getHoverName() : block.getName();
        clipped(g, name.getString(), 170, 54, 67, TEXT);
        clipped(g, role(cell.role()), 170, 65, 67, cell.role().color());
        var p = cell.position();
        String quantity = stack.isEmpty()
                ? (fluid == null ? "" : "  " + fluidCount(fluid, "mbv.fluid.short").getString())
                : "  ×" + materialCount(recipe, cell);
        clipped(g, p.toShortString() + quantity, 153, 77, 83, MUTED);
        clipped(g, cell.rule().name().getString(), 153, 88, 83, TEXT);

        var alternatives = cell.rule().alternatives();
        int start = recipe.page * ALTERNATIVES_PER_PAGE;
        for (int i = 0; i < ALTERNATIVES_PER_PAGE && start + i < alternatives.size(); i++) {
            int x = ALTERNATIVE_X + i % ALTERNATIVE_COLUMNS * 17;
            int y = ALTERNATIVE_Y + i / ALTERNATIVE_COLUMNS * 18;
            g.fill(x, y, x + 16, y + 17, 0xff304b54);
            g.renderItem(alternatives.get(start + i).item(), x, y);
        }
    }

    private static int materialCount(PreviewRecipe recipe, MultiblockCell cell) {
        var item = recipe.pattern().layout().placement(cell.position()).anchor().state().getBlock().asItem();
        return recipe.pattern().materials().stream().filter(line -> line instanceof ItemLine stack && stack.item() == item)
                .mapToInt(line -> ((ItemLine) line).count()).findFirst().orElse(0);
    }

    private static Component fluidCount(FluidLine fluid, String key) {
        return Component.translatable(key, fluid.sources(), fluid.flowing());
    }

    private static void addCellQuantity(ITooltipBuilder tip, PreviewRecipe recipe, MultiblockCell cell, FluidLine fluid) {
        int count = materialCount(recipe, cell);
        if (count > 0) {
            tip.add(Component.translatable("mbv.count", count));
        }
        if (fluid != null) {
            tip.add(Component.translatable("mbv.fluid.name_count", fluid.stack().getHoverName(), fluid.sources(), fluid.flowing()));
        }
    }

    private boolean click(PreviewRecipe recipe, double x, double y, boolean right, boolean shift, boolean simulate) {
        if (!right) {
            if (LIST.contains(x, y)) {
                if (!simulate) {
                    ViewerJei.openCatalog();
                }
                return true;
            }
            for (Tool tool : Tool.values()) {
                if (tool.bounds.contains(x, y)) {
                    if (!simulate) {
                        tool.apply(recipe);
                    }
                    return true;
                }
            }
            if (recipe.patterns.size() > 1 && (PREV_VARIANT.contains(x, y) || NEXT_VARIANT.contains(x, y))) {
                if (!simulate) {
                    recipe.changeVariant(PREV_VARIANT.contains(x, y) ? -1 : 1);
                }
                return true;
            }
            if (MATERIALS.contains(x, y) || REPLACE.contains(x, y)) {
                if (!simulate) {
                    recipe.tab(REPLACE.contains(x, y));
                }
                return true;
            }
            if (pages(recipe) > 1 && (PAGE_PREV.contains(x, y) || PAGE_NEXT.contains(x, y))) {
                if (!simulate) {
                    changePage(recipe, PAGE_PREV.contains(x, y) ? -1 : 1);
                }
                return true;
            }
        }
        return clickMaterial(recipe, x, y, right, shift, simulate);
    }

    static boolean clickMaterial(PreviewRecipe recipe, double x, double y, boolean right, boolean shift, boolean simulate) {
        if (recipe.inspector) {
            var candidate = alternative(recipe, x, y);
            if (candidate != null) {
                if (!simulate && (right || !shift || !recipe.replace(recipe.selected, candidate))) {
                    ViewerJei.showItem(recipe, candidate.item(), right);
                }
                return true;
            }
            if (recipe.selected != null && INSPECTED_ICON.contains(x, y)) {
                var item = new ItemStack(recipe.selected.state().getBlock());
                if (!item.isEmpty()) {
                    if (!simulate) {
                        if (shift && !right) {
                            recipe.replace(recipe.selected, null);
                        } else {
                            ViewerJei.showItem(recipe, item, right);
                        }
                    }
                    return true;
                }
                var fluid = recipe.pattern().fluidAt(recipe.selected);
                if (fluid != null) {
                    if (!simulate) {
                        ViewerJei.showFluid(recipe, fluid.stack(), right);
                    }
                    return true;
                }
            }
        } else {
            int row = materialAt(recipe, x, y);
            if (row >= 0) {
                if (!simulate) {
                    var line = recipe.pattern().materials().get(row);
                    if (x < 170 || right) {
                        switch (line) {
                            case ItemLine item -> ViewerJei.showItem(recipe, new ItemStack(item.item()), right);
                            case FluidLine fluid -> ViewerJei.showFluid(recipe, fluid.stack(), right);
                        }
                    } else {
                        int previous = recipe.selected == null ? -1 : line.cells().indexOf(recipe.selected);
                        int next = (previous + 1) % line.cells().size();
                        recipe.selected = line.cells().get(next);
                        recipe.reveal(recipe.selected.position());
                    }
                }
                return true;
            }
        }
        return false;
    }

    @Override
    public void getTooltip(ITooltipBuilder tip, PreviewRecipe recipe, IRecipeSlotsView slots, double x, double y) {
        addHoverTooltip(tip, recipe, x, y);
    }

    static void addHoverTooltip(ITooltipBuilder tip, PreviewRecipe recipe, double x, double y) {
        for (Tool tool : Tool.values()) {
            if (tool.bounds.contains(x, y)) {
                tip.add(Component.translatable("mbv.tool." + tool.name().toLowerCase(Locale.ROOT)));
                if (tool == Tool.ROLE) {
                    tip.add(Component.translatable("mbv.highlight.current", role(recipe.highlight)));
                }
                return;
            }
        }
        if (x >= 27 && x < 192 && y < 30) {
            var variant = recipe.pattern().variant();
            tip.add(recipe.definition().name());
            tip.add(Component.literal(recipe.definition().id().toString()));
            tip.add(Component.translatable("mbv.facing", Component.translatable("mbv.direction."
                    + variant.controller().facing().getName()), variant.controller().position().toShortString()));
            tip.addAll(variant.details());
        } else if (VIEW.contains(x, y)) {
            var scene = scene(recipe);
            var cell = PreviewRenderer.pick(scene, view(recipe), x, y);
            if (cell != null) {
                var fluid = recipe.pattern().fluidAt(cell);
                tip.add(cell.state().getBlock().asItem() == Items.AIR && fluid != null
                        ? fluid.stack().getHoverName() : cell.state().getBlock().getName());
                var preview = recipe.replacements().get(cell.position());
                if (preview != null) {
                    tip.add(Component.translatable("mbv.model.replaced", preview.getBlock().getName()));
                }
                tip.add(Component.literal(role(cell.role()) + "  " + cell.position().toShortString()).withColor(cell.role().color()));
                addCellQuantity(tip, recipe, cell, fluid);
                tip.add(cell.rule().name());
                var issue = scene.issue(cell.position());
                if (issue != null) {
                    tip.add(issue.copy().withColor(0xffffb86b));
                }
                tip.add(Component.translatable(recipe.selectedPlacement(cell) ? "mbv.deselect_hint" : "mbv.inspect_hint"));
            } else if (recipe.selected != null) {
                tip.add(Component.translatable("mbv.deselect_hint"));
            }
        } else if (recipe.inspector && recipe.selected != null) {
            var candidate = alternative(recipe, x, y);
            if (candidate != null) {
                tip.add(candidate.item().getHoverName());
                tip.add(candidate.condition());
                tip.add(Component.translatable("mbv.item_hint"));
                if (recipe.canPreview(recipe.selected, candidate)) {
                    tip.add(Component.translatable("mbv.model.preview_hint"));
                }
            } else if (y >= 51 && y < 98 && SIDE.contains(x, y)) {
                tip.add(recipe.selected.rule().name());
                tip.addAll(recipe.selected.rule().notes());
                addCellQuantity(tip, recipe, recipe.selected, recipe.pattern().fluidAt(recipe.selected));
            }
        } else {
            int row = materialAt(recipe, x, y);
            if (row >= 0) {
                var line = recipe.pattern().materials().get(row);
                switch (line) {
                    case ItemLine item -> {
                        tip.add(new ItemStack(item.item()).getHoverName());
                        tip.add(Component.translatable("mbv.material_count", item.count(), item.count() - item.flexible(), item.flexible()));
                    }
                    case FluidLine fluid -> {
                        tip.add(fluid.stack().getHoverName());
                        tip.add(fluidCount(fluid, "mbv.fluid.count"));
                    }
                }
                tip.add(Component.translatable(x < 170 ? "mbv.item_hint" : "mbv.locate_hint"));
            }
        }
    }

    static Optional<ITypedIngredient<?>> lookupIngredientAt(PreviewRecipe recipe, double x, double y) {
        if (CONTROLLER_ICON.contains(x, y)) {
            return ViewerJei.typed(VanillaTypes.ITEM_STACK, recipe.definition().controllerItem());
        }
        return ingredientAt(recipe, x, y);
    }

    static Optional<ITypedIngredient<?>> ingredientAt(PreviewRecipe recipe, double x, double y) {
        if (VIEW.contains(x, y)) {
            var cell = PreviewRenderer.pick(scene(recipe), view(recipe), x, y);
            if (cell != null) {
                return cellIngredient(recipe, cell, true);
            }
        } else if (recipe.inspector) {
            var candidate = alternative(recipe, x, y);
            if (candidate != null) {
                return ViewerJei.typed(VanillaTypes.ITEM_STACK, candidate.item());
            }
            if (recipe.selected != null && INSPECTED_ICON.contains(x, y)) {
                return cellIngredient(recipe, recipe.selected, false);
            }
        } else {
            int index = materialAt(recipe, x, y);
            if (index >= 0) {
                return switch (recipe.pattern().materials().get(index)) {
                    case ItemLine item -> ViewerJei.typed(VanillaTypes.ITEM_STACK, new ItemStack(item.item()));
                    case FluidLine fluid -> ViewerJei.typed(NeoForgeTypes.FLUID_STACK, fluid.stack());
                };
            }
        }
        return Optional.empty();
    }

    private static Optional<ITypedIngredient<?>> cellIngredient(PreviewRecipe recipe, MultiblockCell cell,
                                                                boolean usePreviewState) {
        var state = usePreviewState ? recipe.replacements().getOrDefault(cell.position(), cell.state()) : cell.state();
        if (state.getBlock().asItem() != Items.AIR) {
            return ViewerJei.typed(VanillaTypes.ITEM_STACK, new ItemStack(state.getBlock()));
        }
        var fluid = recipe.pattern().fluidAt(cell);
        return fluid == null ? Optional.empty() : ViewerJei.typed(NeoForgeTypes.FLUID_STACK, fluid.stack());
    }

    private static int materialAt(PreviewRecipe recipe, double x, double y) {
        if (x < 151 || x >= 238 || y < MATERIAL_Y || y >= MATERIAL_Y + MATERIAL_ROWS * MATERIAL_STRIDE) {
            return -1;
        }
        int index = recipe.page * MATERIAL_ROWS + ((int) y - MATERIAL_Y) / MATERIAL_STRIDE;
        return index < recipe.pattern().materials().size() ? index : -1;
    }

    private static io.github.yiaex.multiblockviewer.api.MultiblockMaterialRule.Alternative alternative(
            PreviewRecipe recipe, double x, double y) {
        if (recipe.selected == null || x < ALTERNATIVE_X || y < ALTERNATIVE_Y
                || x >= ALTERNATIVE_X + ALTERNATIVE_COLUMNS * 17 || y >= ALTERNATIVE_Y + ALTERNATIVE_ROWS * 18) {
            return null;
        }
        int col = ((int) x - ALTERNATIVE_X) / 17;
        int row = ((int) y - ALTERNATIVE_Y) / 18;
        int index = recipe.page * ALTERNATIVES_PER_PAGE + row * ALTERNATIVE_COLUMNS + col;
        var alternatives = recipe.selected.rule().alternatives();
        return index < alternatives.size() ? alternatives.get(index) : null;
    }

    private static PreviewRenderer.View view(PreviewRecipe recipe) {
        return new PreviewRenderer.View(VIEW.x(), VIEW.y(), VIEW.w(), VIEW.h(), recipe.pattern().bounds(),
                recipe.yaw, recipe.pitch, recipe.zoom, recipe.layered);
    }

    private static PreviewRenderer.Scene scene(PreviewRecipe recipe) {
        var cached = SCENES.get(recipe);
        if (cached == null || cached.variant() != recipe.variation || cached.replacements() != recipe.replacements()
                || cached.scene().stale()) {
            cached = new CachedScene(recipe.variation, recipe.replacements(),
                    PreviewRenderer.bake(recipe.pattern().layout(), recipe.replacements()));
            SCENES.put(recipe, cached);
            if (SCENES.size() > CACHED_SCENES) {
                SCENES.pollFirstEntry();
            }
        }
        cached.scene().select(recipe.visible(), recipe.layered ? recipe.layer : null, recipe.isolate ? recipe.highlight : null);
        return cached.scene();
    }

    static void clearScenes() {
        SCENES.clear();
    }

    private static int pages(PreviewRecipe recipe) {
        if (recipe.inspector) {
            int size = recipe.selected == null ? 0 : recipe.selected.rule().alternatives().size();
            return Math.max(1, Mth.positiveCeilDiv(size, ALTERNATIVES_PER_PAGE));
        }
        return Math.max(1, Mth.positiveCeilDiv(recipe.pattern().materials().size(), MATERIAL_ROWS));
    }

    private static void changePage(PreviewRecipe recipe, int delta) {
        recipe.page = Mth.clamp(recipe.page + delta, 0, pages(recipe) - 1);
    }

    private static String role(MultiblockCell.Role role) {
        return Component.translatable("mbv.role." + (role == null ? "all" : role.name().toLowerCase(Locale.ROOT))).getString();
    }

    private static String words(String key) {
        return Component.translatable("mbv." + key).getString();
    }

    private static void button(GuiGraphics g, Rect rect, String label, boolean active, double x, double y) {
        g.fill(rect.x(), rect.y(), rect.right(), rect.bottom(), active ? ACTIVE
                : rect.contains(x, y) ? 0xff395461 : 0xff2b414d);
        centered(g, label, rect, rect.y() + (rect.h() - 8) / 2, TEXT);
    }

    private static void centered(GuiGraphics g, String label, Rect rect, int y, int color) {
        var font = Minecraft.getInstance().font;
        String text = font.plainSubstrByWidth(label, rect.w() - 3);
        text(g, text, rect.x() + (rect.w() - font.width(text)) / 2, y, color);
    }

    private static void clipped(GuiGraphics g, String label, int x, int y, int width, int color) {
        var font = Minecraft.getInstance().font;
        text(g, font.width(label) > width ? font.plainSubstrByWidth(label, width - font.width("…")) + "…" : label, x, y, color);
    }

    private static void text(GuiGraphics g, String text, int x, int y, int color) {
        g.drawString(Minecraft.getInstance().font, text, x, y, color, false);
    }

    private record Rect(int x, int y, int w, int h) {
        int right() { return x + w; }
        int bottom() { return y + h; }
        boolean contains(double mx, double my) {
            return mx >= x && mx < right() && my >= y && my < bottom();
        }
    }

    private enum Tool {
        DOWN(4, 20, "Y-"),
        UP(25, 20, "Y+"),
        MODE(46, 24, "3D"),
        RESET(71, 17, "↺"),
        LESS(89, 14, "−"),
        MORE(104, 14, "+"),
        ROLE(119, 13, "◈"),
        HIDE(133, 12, "◐");

        final Rect bounds;
        final String label;

        Tool(int x, int width, String label) {
            this.bounds = new Rect(x, 138, width, 14);
            this.label = label;
        }

        String label(PreviewRecipe recipe) {
            return this == MODE && recipe.layered ? words("all_short") : label;
        }

        boolean active(PreviewRecipe recipe) {
            return switch (this) {
                case MODE -> recipe.layered;
                case ROLE -> recipe.highlight != null;
                case HIDE -> recipe.isolate;
                default -> false;
            };
        }

        void apply(PreviewRecipe recipe) {
            switch (this) {
                case DOWN -> recipe.stepLayer(-1);
                case UP -> recipe.stepLayer(1);
                case MODE -> recipe.toggleLayer();
                case RESET -> recipe.reset();
                case LESS -> recipe.scale(-1);
                case MORE -> recipe.scale(1);
                case ROLE -> recipe.changeHighlight(1);
                case HIDE -> {
                    if (recipe.highlight == null) {
                        recipe.highlight = MultiblockCell.Role.CONTROLLER;
                    }
                    recipe.isolate = !recipe.isolate;
                    recipe.invalidateScene();
                }
            }
        }
    }
}
