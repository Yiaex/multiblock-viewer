package io.github.yiaex.multiblockviewer.jei;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.neoforged.fml.ModList;

final class StructureCatalog extends Screen {
    private final Screen parent;
    private final List<PreviewRecipe> all;
    private final List<String> sources;
    private final List<String> stages;
    private final List<Button> rowButtons = new ArrayList<>();
    private List<PreviewRecipe> filtered = List.of();
    private String query = "";
    private int source;
    private int stage;
    private int page;
    private int rows;
    private int left;
    private int panelWidth;
    private Button sourceButton;
    private Button stageButton;
    private Button prevButton;
    private Button nextButton;

    StructureCatalog(Screen parent, List<PreviewRecipe> recipes) {
        super(Component.translatable("mbv.catalog.title"));
        this.parent = parent;
        this.all = recipes;
        sources = all.stream().map(recipe -> recipe.definition().id().getNamespace()).distinct().sorted().toList();
        stages = all.stream().flatMap(recipe -> recipe.patterns.stream()).map(pattern -> pattern.variant().stage().getString())
                .distinct().sorted().toList();
    }

    @Override
    protected void init() {
        panelWidth = Math.min(390, width - 20);
        left = (width - panelWidth) / 2;
        rows = Math.max(1, Math.min(10, (height - 102) / 19));
        var search = new EditBox(font, left, 31, panelWidth, 18, Component.translatable("mbv.catalog.search"));
        search.setMaxLength(160);
        search.setHint(Component.translatable("mbv.catalog.search"));
        search.setValue(query);
        addRenderableWidget(search);
        sourceButton = addRenderableWidget(Button.builder(Component.empty(), button -> {
            source = (source + 1) % (sources.size() + 1);
            page = 0;
            refresh();
        }).bounds(left, 54, panelWidth / 2 - 2, 17).build());
        stageButton = addRenderableWidget(Button.builder(Component.empty(), button -> {
            stage = (stage + 1) % (stages.size() + 1);
            page = 0;
            refresh();
        }).bounds(left + panelWidth / 2 + 2, 54, panelWidth - panelWidth / 2 - 2, 17).build());
        rowButtons.clear();
        for (int row = 0; row < rows; row++) {
            final int rowIndex = row;
            rowButtons.add(addRenderableWidget(Button.builder(Component.empty(), button -> open(rowIndex))
                    .bounds(left + 20, 75 + row * 19, panelWidth - 20, 18).build()));
        }

        int footer = 76 + rows * 19;
        prevButton = addRenderableWidget(Button.builder(Component.literal("‹"), button -> step(-1))
                .bounds(left, footer, 29, 18).build());
        nextButton = addRenderableWidget(Button.builder(Component.literal("›"), button -> step(1))
                .bounds(left + 32, footer, 29, 18).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.back"), button -> onClose())
                .bounds(left + panelWidth - 61, footer, 61, 18).build());
        search.setResponder(value -> {
            query = value;
            page = 0;
            refresh();
        });
        setInitialFocus(search);
        refresh();
    }

    private void refresh() {
        String term = query.strip().toLowerCase(Locale.ROOT);
        filtered = all.stream().filter(recipe -> {
            var definition = recipe.definition();
            return (source == 0 || sources.get(source - 1).equals(definition.id().getNamespace()))
                    && (stage == 0 || matchingVariant(recipe) >= 0)
                    && (definition.name().getString().toLowerCase(Locale.ROOT).contains(term)
                    || definition.id().toString().contains(term)
                    || recipe.patterns.stream().anyMatch(pattern ->
                    pattern.variant().name().getString().toLowerCase(Locale.ROOT).contains(term)));
        }).toList();
        page = Mth.clamp(page, 0, pages() - 1);
        Component sourceLabel = Component.translatable("mbv.catalog.source", source == 0
                ? Component.translatable("mbv.catalog.all") : Component.literal(sourceName(sources.get(source - 1))));
        Component stageLabel = Component.translatable("mbv.catalog.stage", stage == 0
                ? Component.translatable("mbv.catalog.all") : Component.literal(stages.get(stage - 1)));
        label(sourceButton, sourceLabel);
        label(stageButton, stageLabel);
        sourceButton.active = !sources.isEmpty();
        stageButton.active = !stages.isEmpty();
        for (int row = 0; row < rows; row++) {
            int index = page * rows + row;
            var button = rowButtons.get(row);
            button.visible = index < filtered.size();
            if (button.visible) {
                var recipe = filtered.get(index);
                label(button, recipe.definition().name());
                button.setTooltip(Tooltip.create(Component.literal(recipe.definition().id().toString())));
            }
        }
        prevButton.active = page > 0;
        nextButton.active = page + 1 < pages();
    }

    private void label(Button button, Component label) {
        String text = label.getString();
        if (font.width(text) > button.getWidth() - 8) {
            button.setMessage(Component.literal(font.plainSubstrByWidth(text, button.getWidth() - 15) + "…"));
        } else {
            button.setMessage(label);
        }
        button.setTooltip(Tooltip.create(label));
    }

    private int matchingVariant(PreviewRecipe recipe) {
        if (stage == 0) {
            return -1;
        }
        for (int i = 0; i < recipe.patterns.size(); i++) {
            if (stages.get(stage - 1).equals(recipe.patterns.get(i).variant().stage().getString())) {
                return i;
            }
        }
        return -1;
    }

    private static String sourceName(String id) {
        return ModList.get().getModContainerById(id).map(container -> container.getModInfo().getDisplayName()).orElse(id);
    }

    private void open(int row) {
        int index = page * rows + row;
        if (index < filtered.size()) {
            var recipe = filtered.get(index);
            minecraft.setScreen(parent);
            ViewerJei.showExact(recipe, matchingVariant(recipe));
        }
    }

    private int pages() {
        return Math.max(1, Mth.positiveCeilDiv(filtered.size(), rows));
    }

    private void step(int delta) {
        page = Mth.clamp(page + delta, 0, pages() - 1);
        refresh();
    }

    @Override
    public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (vertical != 0 && x >= left && x < left + panelWidth && y >= 75 && y < 75 + rows * 19) {
            step(vertical > 0 ? -1 : 1);
            return true;
        }
        return super.mouseScrolled(x, y, horizontal, vertical);
    }

    @Override
    public void renderBackground(GuiGraphics gui, int mouseX, int mouseY, float delta) {
        gui.fillGradient(0, 0, width, height, 0xef17242d, 0xf5091218);
        gui.drawCenteredString(font, title, width / 2, 14, 0xffe5edf0);
        for (int row = 0; row < rows && page * rows + row < filtered.size(); row++) {
            var item = filtered.get(page * rows + row).definition().controllerItem();
            gui.renderItem(item, left, 76 + row * 19);
        }
        if (filtered.isEmpty()) {
            gui.drawCenteredString(font, Component.translatable("mbv.catalog.empty"), width / 2, 83, 0xffa5b6c0);
        }
        gui.drawCenteredString(font, Component.translatable("mbv.catalog.page", page + 1, pages(), filtered.size()),
                width / 2, 81 + rows * 19, 0xffa5b6c0);
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }
}
