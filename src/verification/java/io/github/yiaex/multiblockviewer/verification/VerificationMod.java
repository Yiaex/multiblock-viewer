package io.github.yiaex.multiblockviewer.verification;

import io.github.yiaex.multiblockviewer.api.MultiblockCell;
import io.github.yiaex.multiblockviewer.api.MultiblockCell.Role;
import io.github.yiaex.multiblockviewer.api.MultiblockController;
import io.github.yiaex.multiblockviewer.api.MultiblockDefinition;
import io.github.yiaex.multiblockviewer.api.MultiblockMaterialRule;
import io.github.yiaex.multiblockviewer.api.MultiblockVariant;
import io.github.yiaex.multiblockviewer.api.MultiblockViewerApi;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;
import net.neoforged.neoforge.common.NeoForge;

@Mod(value = "mbv_verification", dist = Dist.CLIENT)
public final class VerificationMod {
    static final ResourceLocation CONTROL = id("test_structure");
    private static final ModelProperty<Boolean> BROKEN_MODEL = new ModelProperty<>();
    private boolean noJeiChecked;

    public VerificationMod(IEventBus bus) {
        if ("failure".equals(System.getProperty("mbv.verification"))) {
            bus.addListener(this::breakPreviewModel);
            MultiblockViewerApi.registerProvider(id("broken_provider"), (registries, output) -> {
                throw new IllegalStateException("Deliberate provider failure");
            });
            MultiblockViewerApi.registerProvider(id("healthy_provider"), (registries, output) -> output.accept(testStructure()));
        } else if ("no-jei".equals(System.getProperty("mbv.verification"))) {
            NeoForge.EVENT_BUS.addListener(this::checkWithoutJei);
        } else if (System.getProperty("mbv.verification", "").startsWith("rendering")) {
            if ("rendering-bookmarks".equals(System.getProperty("mbv.verification"))) {
                MultiblockViewerApi.registerProvider(id("bookmarks"), (registries, output) -> output.accept(BookmarkVerification.fixture()));
            } else if ("rendering-navigation".equals(System.getProperty("mbv.verification"))) {
                MultiblockViewerApi.registerProvider(id("navigation"), (registries, output) ->
                        ControllerNavigationVerification.fixtures().forEach(output));
            }
            MultiblockViewerApi.registerProvider(id("rendering"), (registries, output) ->
                    RenderFixtures.definitions().forEach(output));
        }
    }

    private void checkWithoutJei(ClientTickEvent.Post event) {
        var minecraft = Minecraft.getInstance();
        if (!noJeiChecked && minecraft.player != null) {
            noJeiChecked = true;
            var logger = io.github.yiaex.multiblockviewer.MultiblockViewer.LOG;
            if (ModList.get().isLoaded("jei")) {
                logger.error("MBV VERIFICATION FAIL no-jei: JEI is unexpectedly installed");
            } else {
                logger.info("MBV VERIFICATION PASS no-jei: joined a world without JEI");
            }
            minecraft.stop();
        }
    }

    private static MultiblockDefinition testStructure() {
        var controllerPos = new BlockPos(2, 1, -1);
        var cells = List.of(
                new MultiblockCell(controllerPos, Blocks.IRON_BLOCK.defaultBlockState(), Role.CONTROLLER, MultiblockMaterialRule.exact()),
                new MultiblockCell(new BlockPos(3, 1, -1), Blocks.LAPIS_BLOCK.defaultBlockState(), Role.SPECIAL,
                        MultiblockMaterialRule.exact(), ModelData.builder().with(BROKEN_MODEL, true).build()),
                new MultiblockCell(new BlockPos(3, 2, -1), Blocks.GLASS.defaultBlockState(), Role.CASING, MultiblockMaterialRule.exact()));
        var variant = new MultiblockVariant("asymmetric", Component.literal("Asymmetric"), new MultiblockController(controllerPos, Direction.WEST),
                cells, Component.literal("Fixture"), List.of());
        return new MultiblockDefinition(CONTROL, Component.literal("Render Fallback Test"), new ItemStack(Blocks.IRON_BLOCK), List.of(variant));
    }

    private void breakPreviewModel(ModelEvent.ModifyBakingResult event) {
        event.getModels().replaceAll((modelId, original) -> {
            if (!modelId.id().equals(ResourceLocation.withDefaultNamespace("lapis_block"))) {
                return original;
            }
            return new BakedModelWrapper<>(original) {
                @Override
                public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData data) {
                    if (Boolean.TRUE.equals(data.get(BROKEN_MODEL))) {
                        throw new IllegalStateException("Deliberate preview model failure");
                    }
                    return super.getModelData(level, pos, state, data);
                }
            };
        });
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("mbv_verification", path);
    }
}
