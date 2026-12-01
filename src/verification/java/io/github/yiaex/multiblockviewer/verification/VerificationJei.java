package io.github.yiaex.multiblockviewer.verification;

import io.github.yiaex.multiblockviewer.MultiblockViewer;
import io.github.yiaex.multiblockviewer.api.MultiblockCell;
import io.github.yiaex.multiblockviewer.api.MultiblockDefinition;
import io.github.yiaex.multiblockviewer.discovery.Discovery;
import io.github.yiaex.multiblockviewer.materials.MaterialList;
import io.github.yiaex.multiblockviewer.rendering.PreviewRenderer;
import java.util.LinkedHashMap;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.neoforge.NeoForgeTypes;
import mezz.jei.api.recipe.IRecipeManager;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;

@JeiPlugin
public final class VerificationJei implements IModPlugin {
    private static final String MI = "modern_industrialization";
    private static final ResourceLocation VIEWER = MultiblockViewer.id("structures");
    private static final ResourceLocation NATIVE_MATERIALS = id("multiblock_shapes");
    private static final String EXTENDED = "extended_industrialization";

    @Override
    public ResourceLocation getPluginUid() {
        return ResourceLocation.fromNamespaceAndPath("mbv_verification", "client_checks");
    }

    @Override
    public void onRuntimeAvailable(IJeiRuntime runtime) {
        var minecraft = Minecraft.getInstance();
        // JEI invokes plugins in its own order. The queued check observes final page visibility.
        minecraft.tell(() -> verify(runtime));
    }

    private static void verify(IJeiRuntime runtime) {
        String mode = System.getProperty("mbv.verification", "standalone");
        try {
            var manager = runtime.getRecipeManager();
            var viewer = manager.getRecipeType(VIEWER).orElseThrow();
            var visible = ids(manager, viewer);
            if (mode.equals("rendering-bookmarks")) {
                BookmarkVerification.run(runtime, viewer);
                return;
            }
            if (mode.equals("rendering-navigation")) {
                NavigationVerification.run(runtime, viewer);
                return;
            }
            if (mode.equals("rendering-selection") || mode.equals("rendering-pack-trough")) {
                Runnable done = Minecraft.getInstance()::stop;
                if (mode.equals("rendering-pack-trough")) {
                    var trough = Discovery.discover(Minecraft.getInstance().level.registryAccess()).stream()
                            .filter(Discovery.Entry::fromMiAdapter)
                            .map(Discovery.Entry::definition).filter(d -> d.id().getPath().equals("washing_trough"))
                            .findFirst().orElseThrow();
                    RenderFixtures.verifyWashingTrough(trough.variants().getFirst());
                    require(visible.contains(trough.id()), "pack washing trough is visible in JEI");
                    MultiblockViewer.LOG.info("MBV PACK TROUGH PASS: registered pack controller {}", trough.id());
                    done = () -> capture(runtime, viewer, Map.of(trough.id(), "washing-trough.png"));
                }
                SelectionVerification.run(runtime, viewer, done);
                return;
            }
            if (mode.equals("rendering-terminals")) {
                TerminalVerification.run(runtime, viewer);
                return;
            }
            if (mode.startsWith("rendering")) {
                var definitions = Discovery.discover(Minecraft.getInstance().level.registryAccess()).stream()
                        .map(Discovery.Entry::definition).collect(Collectors.toMap(MultiblockDefinition::id, Function.identity()));
                boolean withMi = ModList.get().isLoaded(MI);
                if (!mode.equals("rendering-before")) {
                    RenderFixtures.verify(definitions);
                }
                require(visible.containsAll(List.of(RenderFixtures.CONNECTIONS, RenderFixtures.LIQUID,
                        RenderFixtures.WET, RenderFixtures.SPECIAL)), "all render fixtures must be visible in JEI");
                if (mode.equals("rendering-materials")) {
                    for (var fluid : RenderFixtures.verifyMaterials(definitions)) {
                        checkFluidFocus(runtime, viewer, fluid);
                    }
                    require(visible.contains(RenderFixtures.PLACEMENTS), "placement fixture is visible in JEI");
                    checkInspectorVariant(manager, viewer);
                    MultiblockViewer.LOG.info("MBV MATERIALS CHECK: multi-cell, waterlogging and JEI fluid uses passed");
                }
                if (withMi && !mode.equals("rendering-before")) {
                    checkNative(definitions);
                    checkFocus(runtime, viewer, id("vacuum_freezer"), id("frostproof_machine_casing"));
                    var largest = definitions.values().stream().flatMap(definition -> definition.variants().stream())
                            .max(Comparator.comparingInt(variant -> variant.cells().size())).orElseThrow();
                    long start = System.nanoTime();
                    var scene = PreviewRenderer.bake(largest.cells());
                    double cold = (System.nanoTime() - start) / 1_000_000d;
                    var top = largest.cells().stream()
                            .mapToInt(cell -> cell.position().getY()).max().orElseThrow();
                    var visibleLayer = largest.cells().stream().filter(cell -> cell.position().getY() == top).toList();
                    start = System.nanoTime();
                    scene.select(visibleLayer);
                    MultiblockViewer.LOG.info("MBV RENDER PERF: {} cells, {} ms cold bake, {} ms cached layer selection",
                            largest.cells().size(), cold, (System.nanoTime() - start) / 1_000_000d);
                }
            } else if (mode.equals("no-mi")) {
                require(visible.isEmpty(), "MI absence must leave the adapter inactive");
            } else {
                var definitions = Discovery.discover(Minecraft.getInstance().level.registryAccess()).stream()
                        .map(Discovery.Entry::definition).collect(Collectors.toMap(MultiblockDefinition::id, Function.identity()));
                checkNative(definitions);
                checkFocus(runtime, viewer, id("vacuum_freezer"), id("frostproof_machine_casing"));
                require(visible.contains(id("vacuum_freezer")), "Viewer supplies the native vacuum freezer page");
                if (mode.equals("extended")) {
                    for (String path : List.of("large_steam_furnace", "electric_farmer", "processing_array")) {
                        var machine = ResourceLocation.fromNamespaceAndPath(EXTENDED, path);
                        require(visible.contains(machine), "Extended Industrialization structure was discovered: " + machine);
                        var definition = definitions.get(machine);
                        require(!definition.variants().getFirst().details().isEmpty(), "Addon shape metadata is available: " + machine);
                        if (!path.equals("large_steam_furnace")) {
                            require(definition.variants().size() > 1, "Addon structure variants are available: " + machine);
                        }
                        checkFocus(runtime, viewer, machine, null);
                    }
                    var extended = definitions.values().stream()
                            .filter(definition -> definition.id().getNamespace().equals(EXTENDED)).toList();
                    MultiblockViewer.LOG.info("MBV EXTENDED: {} addon controllers, {} addon variants: {}", extended.size(),
                            extended.stream().mapToInt(definition -> definition.variants().size()).sum(),
                            extended.stream().map(MultiblockDefinition::id).sorted().toList());
                }
                if (mode.equals("addon")) {
                    require(definitions.values().stream().flatMap(def -> def.variants().stream())
                            .flatMap(variant -> variant.cells().stream()).flatMap(cell -> cell.rule().alternatives().stream())
                            .map(alternative -> BuiltInRegistries.ITEM.getKey(alternative.item().getItem()))
                            .anyMatch(id("bronze_item_fluid_input_hatch")::equals),
                            "MI addon hatches must come from the actual accepted hatch type");
                }
                if (mode.equals("failure")) {
                    require(visible.contains(VerificationMod.CONTROL), "A healthy provider must survive a failed provider");
                    var fixture = definitions.get(VerificationMod.CONTROL).variants().getFirst();
                    var scene = PreviewRenderer.bake(fixture.cells());
                    var view = new PreviewRenderer.View(0, 0, 141, 102, new AABB(2, 1, -1, 4, 3, 0), 0, 0, 1, false);
                    require(PreviewRenderer.pick(scene, view, 88, 67) != null, "A failed model must retain a pickable cell");
                }
            }
            MultiblockViewer.LOG.info("MBV VERIFICATION PASS {}: {} visible Viewer pages, {} visible MI material pages",
                    mode, visible.size(), manager.getRecipeType(NATIVE_MATERIALS).map(type -> ids(manager, type).size()).orElse(0));
            if (mode.equals("rendering-interactive")) {
                Minecraft.getInstance().getWindow().setTitle("Multiblock Viewer - JEI input verification");
                show(runtime, viewer, id("vacuum_freezer"));
                return;
            }
            var screenshots = new LinkedHashMap<ResourceLocation, String>();
            if (mode.equals("rendering-materials")) {
                screenshots.put(RenderFixtures.PLACEMENTS, "multi-cell-materials.png");
                screenshots.put(RenderFixtures.LIQUID, "fluid-materials.png");
                screenshots.put(RenderFixtures.WET, "waterlogged-materials.png");
            } else if (mode.startsWith("rendering")) {
                screenshots.put(RenderFixtures.SPECIAL, "special-model.png");
                screenshots.put(RenderFixtures.CONNECTIONS, "connections.png");
                screenshots.put(RenderFixtures.LIQUID, "liquids.png");
                screenshots.put(RenderFixtures.WET, "waterlogged.png");
            } else if (mode.equals("failure")) {
                screenshots.put(VerificationMod.CONTROL, "model-fallback.png");
            } else if (mode.equals("screenshots")) {
                screenshots.put(id("vacuum_freezer"), "vacuum-freezer-3d.png");
                screenshots.put(id("large_steam_boiler"), "large-steam-boiler.png");
                screenshots.put(id("distillation_tower"), "distillation-tower.png");
            } else if (mode.equals("extended")) {
                screenshots.put(ResourceLocation.fromNamespaceAndPath(EXTENDED, "processing_array"), "extended-processing-array.png");
                screenshots.put(ResourceLocation.fromNamespaceAndPath(EXTENDED, "electric_farmer"), "extended-electric-farmer.png");
            }
            if (screenshots.isEmpty()) {
                Minecraft.getInstance().stop();
            } else {
                capture(runtime, viewer, screenshots);
            }
        } catch (AssertionError | ReflectiveOperationException | RuntimeException error) {
            MultiblockViewer.LOG.error("MBV VERIFICATION FAIL " + mode, error);
            Minecraft.getInstance().stop();
        }
    }

    private static void capture(IJeiRuntime runtime, RecipeType<?> viewer, Map<ResourceLocation, String> screenshots) {
        var minecraft = Minecraft.getInstance();
        var captures = screenshots.entrySet().iterator();
        var listener = new java.util.function.Consumer<ScreenEvent.Render.Post>() {
            private Map.Entry<ResourceLocation, String> next = captures.next();
            private int frames;

            @Override
            public void accept(ScreenEvent.Render.Post event) {
                if (event.getScreen() != runtime.getRecipesGui() || next == null || ++frames < 20) {
                    return;
                }
                event.getGuiGraphics().flush();
                String file = next.getValue();
                next = captures.hasNext() ? captures.next() : null;
                boolean last = next == null;
                Screenshot.grab(minecraft.gameDirectory, file, minecraft.getMainRenderTarget(), message -> {
                    MultiblockViewer.LOG.info("{}", message.getString());
                    if (last) {
                        minecraft.tell(minecraft::stop);
                    }
                });
                if (!last) {
                    frames = 0;
                    minecraft.tell(() -> show(runtime, viewer, next.getKey()));
                }
            }
        };
        NeoForge.EVENT_BUS.addListener(ScreenEvent.Render.Post.class, listener);
        show(runtime, viewer, screenshots.keySet().iterator().next());
    }

    private static void checkNative(Map<ResourceLocation, MultiblockDefinition> definitions) {
        var freezer = definitions.get(id("vacuum_freezer")).variants().getFirst();
        var boiler = definitions.get(id("large_steam_boiler")).variants().getFirst();
        require(definitions.keySet().stream().filter(key -> key.getNamespace().equals(MI)).count() == 20, "MI native machine count");
        require(definitions.get(id("distillation_tower")).variants().size() > 1, "Tower variants must be preserved");
        require(definitions.get(id("electric_blast_furnace")).variants().size() > 1, "Coil variants must be preserved");
        for (var variant : List.of(freezer, boiler)) {
            var controller = variant.cells().stream().filter(cell -> cell.role() == MultiblockCell.Role.CONTROLLER).findFirst().orElseThrow();
            require(controller.position().equals(BlockPos.ZERO), "Controller must have its actual MI anchor");
            require(controller.modelData() != net.neoforged.neoforge.client.model.data.ModelData.EMPTY,
                    "MI controller must have model data");
            require(variant.cells().stream().anyMatch(cell -> !cell.rule().alternatives().isEmpty()), "Accepted hatches must be enumerated");
            require(MaterialList.count(variant.cells()).stream().filter(MaterialList.ItemLine.class::isInstance)
                    .map(MaterialList.ItemLine.class::cast).mapToInt(MaterialList.ItemLine::count).sum()
                    == variant.cells().stream().filter(cell -> !cell.state().isAir()).count(), "Material counts must match variant cells");
        }
        require(BuiltInRegistries.BLOCK.getKey(boiler.cells().getFirst().state().getBlock()).equals(id("large_steam_boiler")),
                "Boiler controller cannot be replaced by casing");
        require(BuiltInRegistries.BLOCK.getKey(freezer.cells().getFirst().state().getBlock()).equals(id("vacuum_freezer")),
                "Freezer controller cannot be replaced by casing");
    }

    private static <T> void checkFocus(IJeiRuntime runtime, RecipeType<T> type, ResourceLocation controller, ResourceLocation material) {
        var manager = runtime.getRecipeManager();
        var category = manager.getRecipeCategory(type);
        var factory = runtime.getJeiHelpers().getFocusFactory();
        for (var ingredient : material == null ? List.of(controller) : List.of(controller, material)) {
            var stack = new ItemStack(BuiltInRegistries.ITEM.get(ingredient));
            require(!stack.isEmpty(), "Test ingredient is present: " + ingredient);
            var role = ingredient.equals(controller) ? RecipeIngredientRole.OUTPUT : RecipeIngredientRole.INPUT;
            var focus = factory.createFocus(role, VanillaTypes.ITEM_STACK, stack);
            boolean found = manager.createRecipeLookup(type).limitFocus(List.of(focus)).get()
                    .anyMatch(recipe -> controller.equals(category.getRegistryName(recipe)));
            require(found, "JEI focus must locate " + controller + " for " + ingredient);
        }
    }

    private static <T> void checkFluidFocus(IJeiRuntime runtime, RecipeType<T> type, MaterialList.FluidLine fluid) {
        var manager = runtime.getRecipeManager();
        var category = manager.getRecipeCategory(type);
        var focus = runtime.getJeiHelpers().getFocusFactory().createFocus(RecipeIngredientRole.INPUT,
                NeoForgeTypes.FLUID_STACK, fluid.stack());
        require(manager.createRecipeLookup(type).limitFocus(List.of(focus)).get()
                .anyMatch(recipe -> RenderFixtures.LIQUID.equals(category.getRegistryName(recipe))),
                "JEI fluid uses must locate the structure for " + BuiltInRegistries.FLUID.getKey(fluid.fluid()));
    }

    private static <T> void checkInspectorVariant(IRecipeManager manager, RecipeType<T> type) {
        var category = manager.getRecipeCategory(type);
        var recipe = manager.createRecipeLookup(type).get()
                .filter(entry -> RenderFixtures.PLACEMENTS.equals(category.getRegistryName(entry))).findFirst().orElseThrow();
        // Exercise the same state transitions as the JEI tab and variant buttons.
        // These are internal to the Viewer module and are not part of the provider API.
        try {
            var tab = recipe.getClass().getDeclaredMethod("tab", boolean.class);
            var change = recipe.getClass().getDeclaredMethod("changeVariant", int.class);
            var selected = recipe.getClass().getDeclaredField("selected");
            tab.setAccessible(true);
            change.setAccessible(true);
            selected.setAccessible(true);
            tab.invoke(recipe, true);
            change.invoke(recipe, 1);
            var cell = (MultiblockCell) selected.get(recipe);
            require(cell != null && cell.role() == MultiblockCell.Role.CONTROLLER
                    && cell.position().equals(new BlockPos(6, 2, 0)), "inspector selects the second variant's controller");
            tab.invoke(recipe, false);
            change.invoke(recipe, -1);
            require(selected.get(recipe) == null, "changing variant in materials tab clears the old selection");
            var visible = recipe.getClass().getDeclaredMethod("visible");
            var select = recipe.getClass().getDeclaredMethod("selectInView", MultiblockCell.class);
            visible.setAccessible(true);
            select.setAccessible(true);
            var cells = ((List<?>) visible.invoke(recipe)).stream().map(MultiblockCell.class::cast).toList();
            var foot = cells.stream().filter(c -> c.position().equals(new BlockPos(2, 0, 2))).findFirst().orElseThrow();
            var head = cells.stream().filter(c -> c.position().equals(new BlockPos(2, 0, 1))).findFirst().orElseThrow();
            select.invoke(recipe, foot);
            require(selected.get(recipe) == foot, "clicking the foot selects the bed placement");
            select.invoke(recipe, head);
            require(selected.get(recipe) == null, "clicking the head deselects the same bed");
        } catch (ReflectiveOperationException error) {
            throw new AssertionError("Could not exercise JEI variant selection", error);
        }
    }

    private static <T> void show(IJeiRuntime runtime, RecipeType<T> type, ResourceLocation id) {
        var manager = runtime.getRecipeManager();
        var category = manager.getRecipeCategory(type);
        var recipes = manager.createRecipeLookup(type).get().filter(recipe -> id.equals(category.getRegistryName(recipe))).toList();
        runtime.getRecipesGui().showRecipes(category, recipes, List.of());
    }

    private static <T> List<ResourceLocation> ids(IRecipeManager manager, RecipeType<T> type) {
        var category = manager.getRecipeCategory(type);
        return manager.createRecipeLookup(type).get().map(category::getRegistryName).toList();
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MI, path);
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
