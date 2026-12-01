package io.github.yiaex.multiblockviewer.verification;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.github.yiaex.multiblockviewer.MultiblockViewer;
import io.github.yiaex.multiblockviewer.api.MultiblockCell;
import io.github.yiaex.multiblockviewer.api.MultiblockController;
import io.github.yiaex.multiblockviewer.api.MultiblockDefinition;
import io.github.yiaex.multiblockviewer.api.MultiblockMaterialRule;
import io.github.yiaex.multiblockviewer.api.MultiblockVariant;
import io.github.yiaex.multiblockviewer.materials.MaterialList;
import io.github.yiaex.multiblockviewer.rendering.PreviewRenderer;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.textures.FluidSpriteCache;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL45;
import org.lwjgl.system.MemoryStack;

/** All 68 added members of the pack's washing_trough_machine.js, plus its controller. */
final class WashingTroughFixture {
    static final ResourceLocation ID = ResourceLocation.parse("mbv_verification:washing_trough");

    static MultiblockDefinition definition() {
        var cells = new ArrayList<MultiblockCell>();
        var controller = new MultiblockController(BlockPos.ZERO, Direction.SOUTH);
        cells.add(new MultiblockCell(BlockPos.ZERO, Blocks.CRAFTING_TABLE.defaultBlockState(),
                MultiblockCell.Role.CONTROLLER, MultiblockMaterialRule.exact()));
        var stream = WashingTroughFixture.class.getResourceAsStream("/mbv_verification/washing_trough.txt");
        try (var reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            for (String line; (line = reader.readLine()) != null;) {
                var fields = line.split(" ");
                var pos = new BlockPos(Integer.parseInt(fields[0]), Integer.parseInt(fields[1]), Integer.parseInt(fields[2]));
                var state = BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(), fields[3], false).blockState();
                cells.add(new MultiblockCell(pos, state, MultiblockCell.Role.STRUCTURAL, MultiblockMaterialRule.exact()));
            }
        } catch (IOException | CommandSyntaxException error) {
            throw new IllegalStateException("Invalid washing trough fixture", error);
        }
        var name = Component.literal("水力淘洗槽");
        var variant = new MultiblockVariant("trough", name, controller, cells, name, List.of());
        return new MultiblockDefinition(ID, name, new ItemStack(Blocks.CRAFTING_TABLE), List.of(variant));
    }

    static void verify(MultiblockVariant variant) {
        var cells = variant.cells();
        var water = MaterialList.count(cells).stream().filter(MaterialList.FluidLine.class::isInstance)
                .map(MaterialList.FluidLine.class::cast).filter(line -> line.fluid() == Fluids.WATER).findFirst().orElseThrow();
        require(cells.size() == 69 && water.sources() == 1 && water.flowing() == 0, "one required bucket in the 69-cell template");
        var source = water.cells().getFirst();
        var pos = source.position();
        var scene = PreviewRenderer.bake(cells);
        // The only empty horizontal neighbor of the template source is the head of the channel.
        var downstream = Direction.Plane.HORIZONTAL.stream().filter(direction -> cells.stream()
                .noneMatch(cell -> cell.position().equals(pos.relative(direction)))).findFirst().orElseThrow();
        var lip = pos.relative(downstream);
        var drop = lip.below();
        var bed = drop.relative(downstream);
        require(scene.visualState(lip).getFluidState().is(Fluids.FLOWING_WATER), "flow over the lip at " + lip);
        var falling = scene.visualState(drop).getFluidState();
        require(falling.is(Fluids.FLOWING_WATER) && falling.getValue(FlowingFluid.FALLING), "waterfall at " + drop);
        require(scene.visualState(bed).getFluidState().is(Fluids.FLOWING_WATER) && scene.fluidFaces(bed) > 0,
                "rendered downstream water at " + bed);
        require(scene.visualState(pos).getFluidState().isSource() && scene.visualState(lip.above()).getFluidState().isEmpty(),
                "source and dry upper air remain intact");
        require(scene.visualState(drop.relative(downstream, 6)).getFluidState().isEmpty(), "water stops beyond the trough");
        var slice = cells.stream().filter(cell -> cell.position().getY() == drop.getY()).toList();
        scene.select(slice, drop.getY(), null);
        require(scene.fluidFaces(bed) > 0 && scene.fluidFaces(pos) == 0, "lower slice retains water with the source hidden");
        scene.select(slice.stream().filter(cell -> cell.role() == MultiblockCell.Role.CONTROLLER).toList(),
                drop.getY(), MultiblockCell.Role.CONTROLLER);
        require(scene.fluidFaces(bed) == 0, "controller isolation hides derived water");
        scene.select(cells);
        if (ModList.get().isLoaded("sodium")) verifySodium(scene, pos);
        MultiblockViewer.LOG.info("MBV TROUGH PASS: source {}, lip {}, waterfall {}, downstream {}, {} faces, one bucket",
                pos, lip, drop, bed, scene.fluidFaces(bed));
    }

    static void verifyChannelRules() {
        var origin = BlockPos.ZERO.above();
        var source = new MultiblockCell(origin, Blocks.AIR.defaultBlockState(), MultiblockCell.Role.SPECIAL,
                MultiblockMaterialRule.exact(), ModelData.EMPTY, Fluids.WATER.getSource(false));
        var water = channel(source);
        var scene = PreviewRenderer.bake(water);
        require(scene.visualState(origin.east(7)).getFluidState().getAmount() == 1
                && scene.visualState(origin.east(8)).isAir(), "free water override uses water's horizontal reach");
        water.add(cell(origin.east(), Blocks.AIR.defaultBlockState()));
        require(PreviewRenderer.bake(water).visualState(origin.east(2)).isAir(), "explicit dry air stops a display stream");

        var lava = PreviewRenderer.bake(channel(cell(origin, Blocks.LAVA.defaultBlockState())));
        require(lava.visualState(origin.east()).getFluidState().getAmount() == 6
                && lava.visualState(origin.east(3)).getFluidState().getAmount() == 2
                && lava.visualState(origin.east(4)).isAir(), "Overworld lava uses its own decay of two");
        var mixed = channel(source);
        mixed.add(cell(origin.east(4), Blocks.LAVA.defaultBlockState()));
        var boundary = PreviewRenderer.bake(mixed);
        require(boundary.visualState(origin.east()).getFluidState().is(Fluids.FLOWING_WATER)
                && boundary.visualState(origin.east(2)).isAir()
                && boundary.visualState(origin.east(3)).getFluidState().is(Fluids.FLOWING_LAVA),
                "water and lava end at their contact without overlapping");
        var slab = Blocks.OAK_SLAB.defaultBlockState().setValue(BlockStateProperties.WATERLOGGED, true);
        require(PreviewRenderer.bake(channel(cell(origin, slab))).visualState(origin.east()).isAir(), "waterlogged solids do not seed streams");
        var brine = BuiltInRegistries.FLUID.get(ResourceLocation.parse("mekanism:brine"));
        if (brine instanceof FlowingFluid flowing) {
            FluidState brineSource = flowing.getSource(false);
            var tank = channel(cell(origin, brineSource.createLegacyBlock()));
            var output = PreviewRenderer.bake(tank);
            require(output.visualState(origin.east()).getFluidState().getType().isSame(brine) && output.fluidFaces(origin.east()) > 0,
                    "Mekanism brine propagates and renders as brine");
            MultiblockViewer.LOG.info("MBV CHANNEL PASS: Mekanism brine retains its registered flowing type and mesh");
        }
        MultiblockViewer.LOG.info("MBV CHANNEL PASS: free source override, explicit dry air, lava decay, mixed-fluid contact, waterlogged solid");
    }

    private static List<MultiblockCell> channel(MultiblockCell source) {
        var cells = new ArrayList<MultiblockCell>();
        cells.add(source);
        for (int x = 0; x < 10; x++) {
            cells.add(cell(new BlockPos(x, 0, 0), Blocks.STONE.defaultBlockState()));
            cells.add(cell(new BlockPos(x, 1, 1), Blocks.STONE.defaultBlockState()));
            cells.add(cell(new BlockPos(x, 1, -1), Blocks.STONE.defaultBlockState()));
        }
        return cells;
    }

    private static MultiblockCell cell(BlockPos pos, BlockState state) {
        return new MultiblockCell(pos, state, MultiblockCell.Role.STRUCTURAL, MultiblockMaterialRule.exact());
    }

    private static void verifySodium(PreviewRenderer.Scene scene, BlockPos pos) {
        var minecraft = Minecraft.getInstance();
        var sprite = FluidSpriteCache.getFluidSprites(minecraft.level, pos, Fluids.WATER.getSource(false))[1];
        try {
            var ext = Class.forName("net.caffeinemc.mods.sodium.client.render.texture.SpriteContentsExtension");
            var contents = sprite.contents();
            require((boolean) ext.getMethod("sodium$hasAnimation").invoke(contents), "water_flow has an animated atlas sprite");
            ext.getMethod("sodium$setActive", boolean.class).invoke(contents, false);
            var graphics = new GuiGraphics(minecraft, minecraft.renderBuffers().bufferSource());
            var view = new PreviewRenderer.View(0, 0, 141, 102, new AABB(pos).inflate(3), 145, 28, 1, false);
            PreviewRenderer.render(graphics, scene, view, cell -> 0);
            require((boolean) ext.getMethod("sodium$isActive").invoke(contents), "drawing the cached preview activates water_flow");
            MultiblockViewer.LOG.info("MBV TROUGH ANIMATION PASS: cached draw activated Sodium's animated water_flow atlas sprite");
            if (GL.getCapabilities().OpenGL45) {
                var atlas = (TextureAtlas) minecraft.getTextureManager().getTexture(sprite.atlasLocation());
                var initial = atlasPixels(atlas, sprite);
                for (int tick = 0; tick < 40; tick++) {
                    PreviewRenderer.render(graphics, scene, view, cell -> 0);
                    atlas.tick();
                    if (atlasPixels(atlas, sprite) != initial) {
                        MultiblockViewer.LOG.info("MBV TROUGH PIXELS PASS: water_flow changed on the GPU atlas at animation tick {}", tick + 1);
                        return;
                    }
                }
                throw new AssertionError("Washing trough: GPU water_flow pixels never changed");
            }
        } catch (ReflectiveOperationException error) {
            throw new AssertionError("Sodium animation verification failed", error);
        }
    }

    private static int atlasPixels(TextureAtlas atlas, TextureAtlasSprite sprite) {
        int width = Math.min(32, sprite.contents().width());
        int height = Math.min(32, sprite.contents().height());
        try (var stack = MemoryStack.stackPush()) {
            var pixels = stack.malloc(width * height * 4);
            GL45.glGetTextureSubImage(atlas.getId(), 0, sprite.getX(), sprite.getY(), 0, width, height, 1,
                    GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, pixels);
            return pixels.hashCode();
        }
    }

    private static void require(boolean ok, String message) {
        if (!ok) throw new AssertionError("Washing trough: " + message);
    }

    private WashingTroughFixture() {}
}
