package io.github.yiaex.multiblockviewer.rendering;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import io.github.yiaex.multiblockviewer.MultiblockViewer;
import io.github.yiaex.multiblockviewer.api.MultiblockCell;
import io.github.yiaex.multiblockviewer.api.MultiblockViewerApi;
import io.github.yiaex.multiblockviewer.api.PreviewRenderAdapter;
import io.github.yiaex.multiblockviewer.materials.PlacementLayout;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.ToIntFunction;
import java.util.stream.Collectors;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.blockentity.BedRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BedBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.RenderTypeHelper;
import org.joml.Matrix4f;
import org.joml.Vector3f;

public final class PreviewRenderer {
    private static final int FULL_LIGHT = LightTexture.FULL_BRIGHT;
    private static final int OUTLINE_FALLBACK = 0xffffb86b;
    private static final Direction[] DIRECTIONS = Direction.values();
    private static final Set<String> REPORTED = new HashSet<>();
    private static int generation;
    private static BedModels bedModels;

    private record BedModels(ModelPart head, ModelPart foot) {}

    public record View(int x, int y, int width, int height, AABB bounds, float yaw, float pitch, float zoom,
                       boolean layered) {
        float scale() {
            double sizeX = bounds.getXsize();
            double sizeY = bounds.getYsize();
            double sizeZ = bounds.getZsize();
            double fit = layered ? Math.hypot(sizeX, sizeZ)
                    : Math.sqrt(sizeX * sizeX + sizeY * sizeY + sizeZ * sizeZ);
            return (float) ((Math.min(width, height) - 10) * zoom / fit);
        }

        float drawPitch() {
            return layered ? 90 : pitch;
        }

        Matrix4f matrix() {
            var center = bounds.getCenter();
            return new Matrix4f().translate(x + width / 2f, y + height / 2f, 350)
                    .scale(scale(), -scale(), scale()).rotate(Axis.XP.rotationDegrees(drawPitch()))
                    .rotate(Axis.YP.rotationDegrees(yaw))
                    .translate((float) -center.x, (float) -center.y, (float) -center.z);
        }
    }

    private record Face(BakedQuad quad, int tint, BlockPos hiddenBy) {}
    private record Geometry(BlockPos pos, List<Face> faces, PreviewVertices fluid) {}
    private record Issue(String description, String reason) {
        Component tooltip() {
            return Component.translatable("mbv.model." + description, reason);
        }
    }

    private static final class RenderCell {
        final MultiblockCell definition;
        final BlockState state;
        final List<AABB> boxes;
        final BlockEntity entity;
        final PreviewRenderAdapter adapter;
        final boolean multipart;
        final Map<RenderType, Geometry> layers = new LinkedHashMap<>();
        boolean adapterFailed;
        boolean entityFailed;
        boolean itemFailed;
        boolean hasBlockModel;
        boolean hasFluid;
        boolean mark;
        ItemStack item;
        Issue issue;

        RenderCell(MultiblockCell definition, BlockState state, List<AABB> boxes, BlockEntity entity,
                   PreviewRenderAdapter adapter, boolean multipart) {
            this.definition = definition;
            this.state = state;
            this.boxes = boxes;
            this.entity = entity;
            this.adapter = adapter;
            this.multipart = multipart;
        }
    }

    public static final class Scene {
        private static final int CACHED_FLUID_SELECTIONS = 4;
        private final int modelGeneration = generation;
        private final PreviewWorld world;
        private final Map<BlockPos, PreviewStreams.Segment> streams;
        private final Map<BlockPos, RenderCell> cells = new LinkedHashMap<>();
        private List<MultiblockCell> filter;
        private Integer visibleLayer;
        private MultiblockCell.Role isolatedRole;
        private List<RenderCell> visible = List.of();
        private Set<BlockPos> positions = Set.of();
        private final Map<RenderType, List<Geometry>> opaque = new LinkedHashMap<>();
        private final Map<RenderType, List<Geometry>> translucent = new LinkedHashMap<>();
        private final LinkedHashMap<Set<BlockPos>, Map<BlockPos, PreviewVertices>> fluidSelections =
                new LinkedHashMap<>(8, 0.75f, true);
        private Map<BlockPos, PreviewVertices> selectedFluids = Map.of();
        private final Set<TextureAtlasSprite> visibleFluidSprites = new HashSet<>();

        private Scene(PreviewWorld world, Map<BlockPos, PreviewStreams.Segment> streams) {
            this.world = world;
            this.streams = streams;
        }

        public boolean stale() {
            return modelGeneration != generation;
        }

        public void select(List<MultiblockCell> filter) {
            select(filter, null, null);
        }

        public void select(List<MultiblockCell> filter, Integer layer, MultiblockCell.Role role) {
            if (this.filter == filter && Objects.equals(visibleLayer, layer) && isolatedRole == role) {
                return;
            }
            this.filter = filter;
            visibleLayer = layer;
            isolatedRole = role;
            visible = filter.stream().map(cell -> cells.get(cell.position())).toList();
            positions = filter.stream().map(MultiblockCell::position).collect(Collectors.toCollection(HashSet::new));
            streams.forEach((pos, segment) -> {
                if ((layer == null || pos.getY() == layer) && (role == null || segment.roles().contains(role))) {
                    positions.add(pos);
                }
            });
            opaque.clear();
            translucent.clear();
            selectedFluids = fluidMeshes();
            for (var cell : visible) {
                cell.layers.forEach((renderLayer, geometry) -> {
                    var faces = geometry.faces.stream()
                            .filter(face -> face.hiddenBy == null || !positions.contains(face.hiddenBy)).toList();
                    if (!faces.isEmpty()) {
                        addBatch(renderLayer, new Geometry(geometry.pos, faces, null));
                    }
                });
            }
            visibleFluidSprites.clear();
            selectedFluids.forEach((pos, mesh) -> {
                addBatch(ItemBlockRenderTypes.getRenderLayer(world.getFluidState(pos)), new Geometry(pos, List.of(), mesh));
                for (var sprite : mesh.fluidSprites()) {
                    if (sprite != null) visibleFluidSprites.add(sprite);
                }
            });
        }

        private void addBatch(RenderType layer, Geometry geometry) {
            var batches = isTranslucent(layer) ? translucent : opaque;
            var type = RenderTypeHelper.getEntityRenderType(layer, false);
            batches.computeIfAbsent(type, ignored -> new ArrayList<>()).add(geometry);
        }

        private Map<BlockPos, PreviewVertices> fluidMeshes() {
            var cached = fluidSelections.get(positions);
            if (cached != null) {
                return cached;
            }
            if (streams.isEmpty() && visible.stream().noneMatch(cell -> cell.hasFluid)) {
                return Map.of();
            }
            var result = new HashMap<BlockPos, PreviewVertices>();
            world.withVisibleCells(positions, () -> {
                for (var pos : positions) {
                    var fluid = world.getFluidState(pos);
                    if (fluid.isEmpty()) {
                        continue;
                    }
                    try {
                        var mesh = PreviewVertices.liquid(world, pos);
                        if (!mesh.isEmpty()) {
                            result.put(pos, mesh);
                        }
                    } catch (RuntimeException | LinkageError error) {
                        report(world.getBlockState(pos), "fluid " + BuiltInRegistries.FLUID.getKey(fluid.getType()), error);
                        var cell = cells.get(pos);
                        if (cell != null) cell.issue = new Issue("limited", "fluid");
                    }
                }
            });
            if (fluidSelections.size() == CACHED_FLUID_SELECTIONS) {
                fluidSelections.pollFirstEntry();
            }
            fluidSelections.put(positions, result);
            return result;
        }

        public Component issue(BlockPos pos) {
            var cell = cells.get(pos);
            return cell == null || cell.issue == null ? null : cell.issue.tooltip();
        }

        public int fluidFaces(BlockPos pos) {
            var mesh = selectedFluids.get(pos);
            return mesh == null ? 0 : mesh.faceCount();
        }

        public BlockState visualState(BlockPos pos) {
            return world.getBlockState(pos);
        }
    }

    private PreviewRenderer() {}

    public static void modelsReloaded() {
        generation++;
        REPORTED.clear();
        bedModels = null;
    }

    public static Scene bake(List<MultiblockCell> cells) {
        return bake(cells, Map.of());
    }

    public static Scene bake(List<MultiblockCell> cells, Map<BlockPos, BlockState> replacements) {
        return bake(PlacementLayout.resolve(cells), replacements);
    }

    public static Scene bake(PlacementLayout layout, Map<BlockPos, BlockState> replacements) {
        var minecraft = Minecraft.getInstance();
        var level = java.util.Objects.requireNonNull(minecraft.level, "Preview requires synchronized client registries");
        var world = new PreviewWorld(level.registryAccess(), level.enabledFeatures(), layout, replacements);
        var cells = layout.cells();
        var streams = PreviewStreams.find(world, cells);
        streams.forEach((pos, segment) -> world.addStream(pos, segment.fluid()));
        var scene = new Scene(world, streams);
        var random = RandomSource.create(42);
        for (var cell : cells) {
            var pos = cell.position();
            var state = world.getBlockState(pos);
            var adapter = MultiblockViewerApi.renderAdapter(BuiltInRegistries.BLOCK.getKey(state.getBlock()));
            var entry = new RenderCell(cell, state, pickBoxes(world, pos, state), world.getBlockEntity(pos), adapter,
                    layout.placement(pos).cells().size() > 1);
            scene.cells.put(pos, entry);
            var fluid = world.getFluidState(pos);
            entry.hasFluid = !fluid.isEmpty();
            if (state.isAir() && !entry.hasFluid) {
                continue;
            }
            if (state.getRenderShape() == RenderShape.MODEL) {
                bakeBlock(world, pos, state, entry, random);
            }
            if (!entry.hasBlockModel && entry.layers.isEmpty() && entry.entity == null && entry.adapter == null
                    && (!entry.hasFluid || entry.issue != null)) {
                fallback(entry, "visual model");
            }
        }
        scene.select(cells);
        return scene;
    }

    private static boolean isTranslucent(RenderType type) {
        return type == RenderType.translucent() || type == RenderType.tripwire();
    }

    private static List<AABB> pickBoxes(PreviewWorld world, BlockPos pos, BlockState state) {
        try {
            var shape = state.getShape(world, pos);
            if (!shape.isEmpty()) {
                return shape.toAabbs().stream().map(box -> box.move(pos)).toList();
            }
        } catch (RuntimeException | LinkageError error) {
            report(state, "outline", error);
        }
        var fluid = world.getFluidState(pos);
        return fluid.isEmpty() ? List.of(new AABB(pos))
                : List.of(new AABB(pos.getX(), pos.getY(), pos.getZ(), pos.getX() + 1,
                        pos.getY() + fluid.getHeight(world, pos), pos.getZ() + 1));
    }

    static void report(BlockState state, String stage, Throwable error) {
        var id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        if (REPORTED.size() < 256 && REPORTED.add(id + "/" + stage)) {
            if (error == null) {
                MultiblockViewer.LOG.warn("Preview render for {} ({}) cannot use {}", id, state.getRenderShape(), stage);
            } else {
                MultiblockViewer.LOG.warn("Preview render for {} ({}) failed during {}", id, state.getRenderShape(), stage, error);
            }
        }
    }

    private static void bakeBlock(PreviewWorld world, BlockPos pos, BlockState state, RenderCell cell,
                                  RandomSource random) {
        String stage = "baked model";
        try {
            var minecraft = Minecraft.getInstance();
            var model = minecraft.getBlockRenderer().getBlockModel(state);
            stage = model.getClass().getName();
            if (model == minecraft.getModelManager().getMissingModel()) {
                report(state, stage, null);
                cell.issue = new Issue("limited", "baked model missing");
                return;
            }
            var data = model.getModelData(world, pos, state, world.getModelData(pos));
            long seed = state.getSeed(pos);
            random.setSeed(seed);
            var baked = new LinkedHashMap<RenderType, Geometry>();
            for (var layer : model.getRenderTypes(state, random, data)) {
                var faces = new ArrayList<Face>();
                random.setSeed(seed);
                for (var quad : model.getQuads(state, null, random, data, layer)) {
                    faces.add(tint(world, pos, state, quad, null));
                }
                for (var side : DIRECTIONS) {
                    var neighbor = pos.relative(side);
                    var hiddenBy = Block.shouldRenderFace(state, world, pos, side, neighbor) ? null : neighbor;
                    random.setSeed(seed);
                    for (var quad : model.getQuads(state, side, random, data, layer)) {
                        faces.add(tint(world, pos, state, quad, hiddenBy));
                    }
                }
                if (!faces.isEmpty()) {
                    baked.put(layer, new Geometry(pos, faces, null));
                }
            }
            cell.layers.putAll(baked);
            cell.hasBlockModel = !baked.isEmpty();
        } catch (RuntimeException | LinkageError error) {
            report(state, stage, error);
            cell.issue = new Issue("limited", stage);
        }
    }

    private static Face tint(PreviewWorld world, BlockPos pos, BlockState state, BakedQuad quad, BlockPos hiddenBy) {
        int rgb = quad.isTinted() ? Minecraft.getInstance().getBlockColors().getColor(state, world, pos, quad.getTintIndex()) : -1;
        return new Face(quad, rgb, hiddenBy);
    }

    private static void fallback(RenderCell cell, String reason) {
        if (cell.item != null || cell.mark) {
            return;
        }
        var minecraft = Minecraft.getInstance();
        var item = new ItemStack(cell.state.getBlock());
        try {
            if (!item.isEmpty() && minecraft.getItemRenderer().getModel(item, null, null, 0)
                    != minecraft.getModelManager().getMissingModel()) {
                cell.issue = new Issue("item", reason);
                cell.item = item;
                return;
            }
        } catch (RuntimeException | LinkageError error) {
            report(cell.state, "item model", error);
        }
        cell.mark = true;
        cell.issue = new Issue("outline", reason);
        report(cell.state, reason, null);
    }

    public static MultiblockCell pick(Scene scene, View view, double mouseX, double mouseY) {
        var inverse = view.matrix().invert();
        var start = inverse.transformPosition(new Vector3f((float) mouseX, (float) mouseY, 1800));
        var end = inverse.transformPosition(new Vector3f((float) mouseX, (float) mouseY, -1100));
        var from = new Vec3(start.x, start.y, start.z);
        var to = new Vec3(end.x, end.y, end.z);
        MultiblockCell nearest = null;
        double best = Double.POSITIVE_INFINITY;
        for (var target : scene.visible) {
            for (var box : target.boxes) {
                var hit = box.clip(from, to);
                if (hit.isPresent()) {
                    double distance = from.distanceToSqr(hit.get());
                    if (distance < best) {
                        nearest = target.definition;
                        best = distance;
                    }
                }
            }
        }
        return nearest;
    }

    public static void render(GuiGraphics gui, Scene scene, View view, ToIntFunction<MultiblockCell> outline) {
        PreviewFluidSprites.markVisible(scene.visibleFluidSprites);
        gui.flush();
        var pose = gui.pose();
        var transform = pose.last().pose();
        var corner = transform.transformPosition(new Vector3f(view.x(), view.y(), 0));
        var opposite = transform.transformPosition(new Vector3f(view.x() + view.width(), view.y() + view.height(), 0));
        gui.enableScissor(Math.round(corner.x), Math.round(corner.y), Math.round(opposite.x), Math.round(opposite.y));
        pose.pushPose();
        try {
            pose.translate(view.x() + view.width() / 2f, view.y() + view.height() / 2f, 350);
            float scale = view.scale();
            pose.scale(scale, -scale, scale);
            pose.mulPose(Axis.XP.rotationDegrees(view.drawPitch()));
            pose.mulPose(Axis.YP.rotationDegrees(view.yaw()));
            var center = view.bounds().getCenter();
            pose.translate(-center.x, -center.y, -center.z);
            RenderSystem.enableDepthTest();
            Lighting.setupFor3DItems();
            drawBatches(gui, scene.opaque);
            drawSpecial(gui, scene);
            drawBatches(gui, scene.translucent);
            var lines = gui.bufferSource().getBuffer(RenderType.lines());
            for (var target : scene.visible) {
                int color = outline.applyAsInt(target.definition);
                if (color == 0 && target.mark) {
                    color = OUTLINE_FALLBACK;
                }
                if (color != 0) {
                    for (var box : target.boxes) {
                        LevelRenderer.renderLineBox(pose, lines, box.inflate(0.012),
                                (color >> 16 & 255) / 255f, (color >> 8 & 255) / 255f,
                                (color & 255) / 255f, (color >>> 24) / 255f);
                    }
                }
            }
            gui.bufferSource().endBatch(RenderType.lines());
        } finally {
            pose.popPose();
            Lighting.setupFor3DItems();
            gui.disableScissor();
        }
    }

    private static void drawSpecial(GuiGraphics gui, Scene scene) {
        var minecraft = Minecraft.getInstance();
        var dispatcher = minecraft.getBlockEntityRenderDispatcher();
        for (var cell : scene.visible) {
            var pos = cell.definition.position();
            boolean custom = cell.adapter != null && !cell.adapterFailed;
            boolean entity = cell.entity != null && !cell.entityFailed && dispatcher.getRenderer(cell.entity) != null;
            if (!custom && !entity && cell.item == null) {
                if (!cell.hasBlockModel && cell.layers.isEmpty() && !cell.state.isAir()
                        && (!cell.hasFluid || cell.issue != null)) {
                    fallback(cell, "block entity renderer unavailable");
                }
                if (cell.item == null || cell.itemFailed) {
                    continue;
                }
            }
            var pose = copyAt(gui, pos);
            if (custom && cell.multipart) {
                if (drawAdapter(gui, scene, cell, pose)) {
                    continue;
                }
                pose = copyAt(gui, pos);
            }
            if (entity) {
                var renderer = dispatcher.getRenderer(cell.entity);
                try {
                    var output = new SpecialBuffers();
                    if (renderer.getClass() == BedRenderer.class && cell.entity instanceof BedBlockEntity bed) {
                        drawBedPart(pose, output, bed, cell.state);
                    } else {
                        dispatcher.renderItem(cell.entity, pose, output, FULL_LIGHT, OverlayTexture.NO_OVERLAY);
                    }
                    if (output.draw(gui.bufferSource())) {
                        continue;
                    }
                    cell.entityFailed = true;
                    report(cell.state, renderer.getClass().getName(), null);
                    pose = copyAt(gui, pos);
                } catch (RuntimeException | LinkageError error) {
                    cell.entityFailed = true;
                    report(cell.state, renderer.getClass().getName(), error);
                    cell.issue = new Issue("limited", renderer.getClass().getSimpleName());
                    pose = copyAt(gui, pos);
                }
            }
            if (custom && !cell.multipart) {
                if (drawAdapter(gui, scene, cell, pose)) {
                    continue;
                }
                pose = copyAt(gui, pos);
            }
            if (cell.hasBlockModel || !cell.layers.isEmpty() || cell.itemFailed) {
                continue;
            }
            String reason = cell.issue == null ? "block entity model" : cell.issue.reason;
            fallback(cell, reason);
            if (cell.item == null) {
                continue;
            }
            try {
                var output = new SpecialBuffers();
                pose.translate(0.5, 0.5, 0.5);
                minecraft.getItemRenderer().renderStatic(cell.item, ItemDisplayContext.FIXED, FULL_LIGHT,
                        OverlayTexture.NO_OVERLAY, pose, output, null, 0);
                if (output.draw(gui.bufferSource())) {
                    continue;
                }
                report(cell.state, "empty item model", null);
            } catch (RuntimeException | LinkageError error) {
                report(cell.state, "item rendering", error);
            }
            cell.itemFailed = true;
            cell.mark = true;
            cell.issue = new Issue("outline", reason);
        }
    }

    private static boolean drawAdapter(GuiGraphics gui, Scene scene, RenderCell cell, PoseStack pose) {
        try {
            var output = new SpecialBuffers();
            if (cell.adapter.renderSpecial(scene.world, cell.definition.position(), cell.state, cell.entity, pose, output,
                    FULL_LIGHT, OverlayTexture.NO_OVERLAY) && output.draw(gui.bufferSource())) {
                return true;
            }
        } catch (RuntimeException | LinkageError error) {
            report(cell.state, cell.adapter.getClass().getName(), error);
            cell.issue = new Issue("limited", "preview adapter");
        }
        cell.adapterFailed = true;
        return false;
    }

    private static void drawBedPart(PoseStack pose, MultiBufferSource output, BedBlockEntity bed, BlockState state) {
        if (bedModels == null) {
            var models = Minecraft.getInstance().getEntityModels();
            bedModels = new BedModels(models.bakeLayer(ModelLayers.BED_HEAD), models.bakeLayer(ModelLayers.BED_FOOT));
        }
        // The detached vanilla renderer renders the inventory model, including both parts.
        var part = state.getValue(BedBlock.PART) == BedPart.HEAD ? bedModels.head() : bedModels.foot();
        var material = Sheets.BED_TEXTURES[bed.getColor().getId()];
        pose.translate(0, 0.5625, 0);
        pose.mulPose(Axis.XP.rotationDegrees(90));
        pose.translate(0.5, 0.5, 0.5);
        pose.mulPose(Axis.ZP.rotationDegrees(180 + state.getValue(BedBlock.FACING).toYRot()));
        pose.translate(-0.5, -0.5, -0.5);
        part.render(pose, material.buffer(output, RenderType::entitySolid), FULL_LIGHT, OverlayTexture.NO_OVERLAY);
    }

    private static PoseStack copyAt(GuiGraphics gui, BlockPos pos) {
        var pose = new PoseStack();
        pose.last().pose().set(gui.pose().last().pose());
        pose.last().normal().set(gui.pose().last().normal());
        pose.translate(pos.getX(), pos.getY(), pos.getZ());
        return pose;
    }

    private static final class SpecialBuffers implements MultiBufferSource {
        private final Map<RenderType, PreviewVertices> layers = new LinkedHashMap<>();

        @Override
        public VertexConsumer getBuffer(RenderType type) {
            return layers.computeIfAbsent(type, key -> new PreviewVertices(BlockPos.ZERO));
        }

        boolean draw(MultiBufferSource.BufferSource target) {
            boolean drew = false;
            for (var layer : layers.entrySet()) {
                if (!layer.getValue().isEmpty()) {
                    layer.getValue().drawTransformed(target.getBuffer(layer.getKey()));
                    target.endBatch(layer.getKey());
                    drew = true;
                }
            }
            return drew;
        }
    }

    private static void drawBatches(GuiGraphics gui, Map<RenderType, List<Geometry>> batches) {
        var pose = gui.pose();
        for (var entry : batches.entrySet()) {
            var type = entry.getKey();
            var buffer = gui.bufferSource().getBuffer(type);
            for (var geometry : entry.getValue()) {
                var pos = geometry.pos;
                pose.pushPose();
                pose.translate(pos.getX(), pos.getY(), pos.getZ());
                for (var face : geometry.faces) {
                    int color = face.tint();
                    buffer.putBulkData(pose.last(), face.quad(), (color >> 16 & 255) / 255f,
                            (color >> 8 & 255) / 255f, (color & 255) / 255f, 1f,
                            FULL_LIGHT, OverlayTexture.NO_OVERLAY);
                }
                if (geometry.fluid != null) {
                    geometry.fluid.draw(pose.last(), buffer);
                }
                pose.popPose();
            }
            gui.bufferSource().endBatch(type);
        }
    }
}
