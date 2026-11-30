package io.github.yiaex.multiblockviewer.adapters.mi;

import aztech.modern_industrialization.api.energy.CableTier;
import aztech.modern_industrialization.api.energy.CableTierHolder;
import aztech.modern_industrialization.compat.rei.machines.ReiMachineRecipes;
import aztech.modern_industrialization.machines.MachineBlock;
import aztech.modern_industrialization.machines.MachineBlockEntity;
import aztech.modern_industrialization.machines.blockentities.multiblocks.SteamBoilerMultiblockBlockEntity;
import aztech.modern_industrialization.machines.blockentities.multiblocks.SteamCraftingMultiblockBlockEntity;
import aztech.modern_industrialization.machines.models.MachineCasings;
import aztech.modern_industrialization.machines.models.MachineModelClientData;
import aztech.modern_industrialization.machines.multiblocks.HatchBlockEntity;
import aztech.modern_industrialization.machines.multiblocks.HatchFlags;
import aztech.modern_industrialization.machines.multiblocks.HatchType;
import aztech.modern_industrialization.machines.multiblocks.MultiblockMachineBlockEntity;
import aztech.modern_industrialization.machines.multiblocks.ShapeMatcher;
import aztech.modern_industrialization.machines.multiblocks.SimpleMember;
import io.github.yiaex.multiblockviewer.MultiblockViewer;
import io.github.yiaex.multiblockviewer.api.MultiblockCell;
import io.github.yiaex.multiblockviewer.api.MultiblockCell.Role;
import io.github.yiaex.multiblockviewer.api.MultiblockController;
import io.github.yiaex.multiblockviewer.api.MultiblockDefinition;
import io.github.yiaex.multiblockviewer.api.MultiblockMaterialRule;
import io.github.yiaex.multiblockviewer.api.MultiblockMaterialRule.Alternative;
import io.github.yiaex.multiblockviewer.api.MultiblockProvider;
import io.github.yiaex.multiblockviewer.api.MultiblockVariant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.neoforge.client.model.data.ModelData;

/** MI 2.5.x compatibility. The viewer registry is populated even when REI is absent. */
public final class ModernIndustrializationProvider implements MultiblockProvider {
    private record Hatch(ItemStack item, HatchType type, CableTier voltage) {}

    @Override
    public void collect(RegistryAccess registries, Consumer<MultiblockDefinition> output) {
        var groups = new LinkedHashMap<ResourceLocation, List<ReiMachineRecipes.MultiblockShape>>();
        for (var shape : List.copyOf(ReiMachineRecipes.multiblockShapes)) {
            groups.computeIfAbsent(shape.machine(), ignored -> new ArrayList<>()).add(shape);
        }

        var hatches = findHatches();
        var casings = findCasings();
        groups.forEach((id, shapes) -> {
            var controller = BuiltInRegistries.BLOCK.get(id);
            if (controller.asItem() == Items.AIR) {
                MultiblockViewer.LOG.warn("MI structure {} has no registered controller block item", id);
                return;
            }
            var item = new ItemStack(controller);
            var variants = new ArrayList<MultiblockVariant>();
            var seen = new HashSet<String>();
            int ordinal = 0;
            for (var shape : shapes) {
                ordinal++;
                String variantId = shape.alternative() == null || shape.alternative().isBlank()
                        ? "variant_" + ordinal : shape.alternative();
                if (!seen.add(variantId)) {
                    variantId += "_" + ordinal;
                    while (!seen.add(variantId)) {
                        variantId += "_";
                    }
                }
                try {
                    variants.add(adapt(registries, controller, shape, variantId, ordinal, hatches, casings));
                } catch (RuntimeException | LinkageError error) {
                    MultiblockViewer.LOG.warn("Could not read MI structure {} variant {}", id, variantId, error);
                }
            }
            if (!variants.isEmpty()) {
                output.accept(new MultiblockDefinition(id, item.getHoverName(), item, variants));
            }
        });
    }

    private static MultiblockVariant adapt(RegistryAccess registries, Block controller,
                                           ReiMachineRecipes.MultiblockShape shape, String id, int ordinal,
                                           List<Hatch> hatches, Set<Block> casings) {
        var template = shape.shapeTemplate();
        MachineBlockEntity machine = controller instanceof MachineBlock block ? block.getBlockEntityInstance() : null;
        var state = controller.defaultBlockState();
        Direction facing = Direction.NORTH;
        if (machine instanceof MultiblockMachineBlockEntity multi) {
            facing = multi.getOrientation().facingDirection;
        } else if (state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
            facing = state.getValue(BlockStateProperties.HORIZONTAL_FACING);
        } else if (state.hasProperty(BlockStateProperties.FACING)) {
            facing = state.getValue(BlockStateProperties.FACING);
        }
        if (!facing.getAxis().isHorizontal()) {
            throw new IllegalArgumentException("MI's ShapeMatcher requires horizontal controller facing");
        }

        var rotation = rotation(facing);
        var cells = new ArrayList<MultiblockCell>();
        cells.add(new MultiblockCell(BlockPos.ZERO, state, Role.CONTROLLER, MultiblockMaterialRule.exact(),
                machine == null ? ModelData.EMPTY : machine.getModelData()));

        var rulesByMember = new IdentityHashMap<SimpleMember, Map<HatchFlags, MultiblockMaterialRule>>();
        var acceptedByFlags = new IdentityHashMap<HatchFlags, List<Hatch>>();
        var voltages = new TreeSet<CableTier>();
        for (var entry : template.simpleMembers.entrySet().stream().sorted(Map.Entry.comparingByKey()).toList()) {
            if (entry.getKey().equals(BlockPos.ZERO)) {
                continue;
            }
            var member = entry.getValue();
            var flags = template.hatchFlags.getOrDefault(entry.getKey(), HatchFlags.NO_HATCH);
            var memberState = member.getPreviewState();
            var pos = ShapeMatcher.toWorldPos(BlockPos.ZERO, facing, entry.getKey());
            var preview = memberState.rotate(rotation);
            // Call the matcher predicate so compatibility patches to HatchFlags are respected.
            var accepted = acceptedByFlags.computeIfAbsent(flags, predicate -> hatches.stream()
                    .filter(hatch -> predicate.allows(hatch.type())).toList());
            accepted.stream().filter(hatch -> hatch.voltage() != null)
                    .map(Hatch::voltage).forEach(voltages::add);
            var rule = rulesByMember.computeIfAbsent(member, ignored -> new IdentityHashMap<>())
                    .computeIfAbsent(flags, ignored -> rule(registries, member, memberState, accepted, rotation));
            ModelData data = ModelData.EMPTY;
            var role = !accepted.isEmpty() || preview.getBlock() instanceof MachineBlock ? Role.HATCH
                    : casings.contains(preview.getBlock()) ? Role.CASING : Role.SPECIAL;
            if (preview.getBlock() instanceof MachineBlock block) {
                var memberMachine = block.getBlockEntityInstance();
                if (memberMachine instanceof HatchBlockEntity && template.hatchCasing != null) {
                    var original = memberMachine.getMachineModelData();
                    var model = new MachineModelClientData(template.hatchCasing, original.frontDirection).active(original.isActive);
                    model.outputDirection = original.outputDirection;
                    model.itemAutoExtract = original.itemAutoExtract;
                    model.fluidAutoExtract = original.fluidAutoExtract;
                    data = ModelData.builder().with(MachineModelClientData.KEY, model).build();
                } else {
                    data = memberMachine.getModelData();
                    role = Role.SPECIAL;
                }
            }
            cells.add(new MultiblockCell(pos, preview, role, rule, data));
        }

        var details = new ArrayList<Component>();
        Component casing = template.hatchCasing == null ? Component.empty() : template.hatchCasing.getName();
        if (template.hatchCasing != null) {
            details.add(Component.translatable("mbv.mi.casing", casing));
        }
        if (!voltages.isEmpty()) {
            var names = Component.empty();
            for (var tier : voltages) {
                if (!names.getSiblings().isEmpty()) {
                    names.append(", ");
                }
                names.append(tier.shortEnglishName());
            }
            details.add(Component.translatable("mbv.mi.voltages", names));
        }
        Component stage;
        if (machine instanceof CableTierHolder holder && holder.getCableTier() != null) {
            stage = holder.getCableTier().shortEnglishName();
        } else if (machine instanceof SteamBoilerMultiblockBlockEntity || machine instanceof SteamCraftingMultiblockBlockEntity) {
            stage = Component.translatable("mbv.mi.steam");
        } else if (template.hatchCasing != null) {
            stage = casing;
        } else {
            stage = Component.translatable("mbv.stage.unknown");
        }

        Component name = shape.alternative() == null || shape.alternative().isBlank()
                ? Component.translatable("mbv.variant.number", ordinal)
                : Component.translatable("mbv.variant.named", shape.alternative());
        if (shape.alternative() != null && !shape.alternative().isBlank()
                && shape.alternative().chars().allMatch(Character::isDigit)) {
            var heights = cells.stream().mapToInt(cell -> cell.position().getY()).summaryStatistics();
            name = Component.translatable("mbv.variant.height", heights.getMax() - heights.getMin() + 1);
        }
        return new MultiblockVariant(id, name, new MultiblockController(BlockPos.ZERO, facing), cells, stage, details);
    }

    private static MultiblockMaterialRule rule(RegistryAccess registries, SimpleMember member, BlockState preview,
                                               List<Hatch> hatches, Rotation rotation) {
        var notes = new ArrayList<>(member.getTooltipPreview(registries));
        if (preview.isAir()) {
            notes.add(Component.translatable("mbv.rule.air"));
        }
        var alternatives = new ArrayList<Alternative>();
        for (var candidate : member.getItemPreviewState(registries).getItems()) {
            if (!candidate.isEmpty() && candidate.getItem() != preview.getBlock().asItem()) {
                alternatives.add(new Alternative(candidate, Component.translatable("mbv.rule.member"),
                        matchingState(member, candidate, rotation)));
            }
        }
        if (!hatches.isEmpty()) {
            hatches.stream().map(Hatch::type).distinct().sorted(Comparator.comparing(HatchType::id))
                    .map(HatchType::description).forEach(notes::add);
            for (var hatch : hatches) {
                if (hatch.item().getItem() != preview.getBlock().asItem()) {
                    alternatives.add(new Alternative(hatch.item(),
                            Component.translatable("mbv.rule.hatch_condition", hatch.type().description())));
                }
            }
        }

        Component name = Component.translatable(hatches.isEmpty()
                ? alternatives.isEmpty() ? "mbv.rule.exact" : "mbv.rule.ingredient"
                : "mbv.rule.hatch");
        return new MultiblockMaterialRule(name, notes, alternatives);
    }

    private static BlockState matchingState(SimpleMember member, ItemStack candidate, Rotation rotation) {
        if (candidate.getItem() instanceof BlockItem item) {
            try {
                var block = item.getBlock();
                var initial = block.defaultBlockState();
                if (member.matchesState(initial, null)) {
                    return initial.rotate(rotation);
                }
                for (var state : block.getStateDefinition().getPossibleStates()) {
                    if (member.matchesState(state, null)) {
                        return state.rotate(rotation);
                    }
                }
            } catch (RuntimeException | LinkageError error) {
                MultiblockViewer.LOG.debug("No detached preview state for {}", candidate, error);
            }
        }
        return null;
    }

    private static Rotation rotation(Direction facing) {
        return switch (facing) {
            case NORTH -> Rotation.CLOCKWISE_180;
            case EAST -> Rotation.COUNTERCLOCKWISE_90;
            case WEST -> Rotation.CLOCKWISE_90;
            default -> Rotation.NONE;
        };
    }

    private static List<Hatch> findHatches() {
        var result = new ArrayList<Hatch>();
        for (var block : BuiltInRegistries.BLOCK) {
            if (block instanceof MachineBlock machine && block.asItem() != Items.AIR) {
                try {
                    if (machine.getBlockEntityInstance() instanceof HatchBlockEntity hatch) {
                        CableTier voltage = hatch instanceof CableTierHolder holder ? holder.getCableTier() : null;
                        result.add(new Hatch(new ItemStack(block), hatch.getHatchType(), voltage));
                    }
                } catch (RuntimeException | LinkageError error) {
                    MultiblockViewer.LOG.warn("Could not inspect MI machine {}", BuiltInRegistries.BLOCK.getKey(block), error);
                }
            }
        }
        result.sort(Comparator.comparing(hatch -> BuiltInRegistries.ITEM.getKey(hatch.item().getItem())));
        return result;
    }

    private static Set<Block> findCasings() {
        var casings = new HashSet<Block>();
        for (var casing : MachineCasings.registeredCasings.values()) {
            if (casing.imitatedBlock != null) {
                try {
                    casings.add(casing.imitatedBlock.get());
                } catch (RuntimeException | LinkageError error) {
                    MultiblockViewer.LOG.warn("Could not resolve MI casing {}", casing.key, error);
                }
            }
        }
        return casings;
    }
}
