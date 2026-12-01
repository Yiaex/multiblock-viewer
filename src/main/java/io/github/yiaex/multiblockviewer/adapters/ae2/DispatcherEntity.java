package io.github.yiaex.multiblockviewer.adapters.ae2;

import appeng.api.config.Actionable;
import appeng.api.config.LockCraftingMode;
import appeng.api.crafting.IPatternDetails;
import appeng.api.implementations.blockentities.ICraftingMachine;
import appeng.api.implementations.blockentities.PatternContainerGroup;
import appeng.api.networking.crafting.ICraftingProvider;
import appeng.api.parts.IPartHost;
import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.GenericStack;
import appeng.api.stacks.KeyCounter;
import appeng.helpers.patternprovider.PatternProviderLogicHost;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;
import net.neoforged.neoforge.items.ItemHandlerHelper;

final class DispatcherEntity extends BlockEntity implements ICraftingMachine {
    private DeliveryBatch<AEKey> materials;
    private AEItemKey receipt;
    private Direction providerSide;
    private DispatchJobs.Ticket job;

    DispatcherEntity(BlockPos pos, BlockState state) {
        super(Ae2Integration.DISPATCHER_ENTITY.get(), pos, state);
    }

    @Override
    public PatternContainerGroup getCraftingMachineInfo() {
        return new PatternContainerGroup(AEItemKey.of(Ae2Integration.DISPATCHER_ITEM.get()),
                Component.translatable("block.multiblock_viewer.material_dispatcher"), List.of());
    }

    @Override
    public boolean acceptsPlans() {
        return true;
    }

    @Override
    public boolean pushPattern(IPatternDetails pattern, KeyCounter[] inputs, Direction side) {
        var ticket = DispatchJobs.currentPush();
        if (level == null || level.isClientSide || materials != null || side == null || pattern.getOutputs().size() != 1
                || ticket == null) {
            return false;
        }
        var provider = adjacentBlockOrPart(side);
        // Add-ons can implement the crafting service directly without AE2's provider logic.
        if (!(provider instanceof PatternProviderLogicHost || provider instanceof ICraftingProvider)) {
            return false;
        }
        var output = pattern.getPrimaryOutput();
        if (!(output.what() instanceof AEItemKey key) || output.amount() != 1 || !DispatchReceipt.isValid(key.toStack())) {
            return false;
        }
        var batch = new LinkedHashMap<AEKey, Long>();
        try {
            for (var input : inputs) {
                for (var entry : input) {
                    long amount = entry.getLongValue();
                    if (amount == 0) {
                        continue;
                    }
                    if (!WriteDispatchPattern.validInput(new GenericStack(entry.getKey(), amount))) {
                        return false;
                    }
                    batch.merge(entry.getKey(), amount, Math::addExact);
                }
            }
        } catch (ArithmeticException overflow) {
            return false;
        }
        if (batch.isEmpty() || batch.size() > WriteDispatchPattern.MAX_INPUTS) {
            return false;
        }
        // Do not touch the provided counters or neighboring inventories until the whole batch is accepted.
        materials = new DeliveryBatch<>(batch);
        receipt = key;
        providerSide = side;
        job = ticket;
        setChanged();
        return true;
    }

    void tick() {
        if (materials == null || !(level instanceof ServerLevel serverLevel) || providerSide == null || receipt == null
                || level.getGameTime() % 5 != 0) {
            return;
        }
        if (!materials.isDelivered()) {
            var target = worldPosition.relative(providerSide.getOpposite());
            if (!level.hasChunkAt(target)) {
                return;
            }
            var items = level.getCapability(Capabilities.ItemHandler.BLOCK, target, providerSide);
            var fluids = level.getCapability(Capabilities.FluidHandler.BLOCK, target, providerSide);
            for (var entry : materials.snapshot().entrySet()) {
                long accepted = 0;
                if (entry.getKey() instanceof AEItemKey item && items != null) {
                    int count = (int) Math.min(entry.getValue(), item.getMaxStackSize());
                    var remainder = ItemHandlerHelper.insertItemStacked(items, item.toStack(count), false);
                    accepted = count - remainder.getCount();
                } else if (entry.getKey() instanceof AEFluidKey fluid && fluids != null) {
                    int count = Math.toIntExact(Math.min(entry.getValue(), 16_000L));
                    accepted = fluids.fill(fluid.toStack(count), FluidAction.EXECUTE);
                }
                if (accepted > 0) {
                    materials.delivered(entry.getKey(), accepted);
                    setChanged();
                }
            }
        }
        if (materials.isDelivered() && (job == null || DispatchJobs.acknowledge(serverLevel, job))) {
            unlockProvider();
            materials = null;
            receipt = null;
            providerSide = null;
            job = null;
            setChanged();
        }
    }

    private void unlockProvider() {
        if (!(adjacentBlockOrPart(providerSide) instanceof PatternProviderLogicHost provider)
                || provider.getTargets().size() != 1 || !provider.getTargets().contains(providerSide.getOpposite())) {
            return;
        }
        var logic = provider.getLogic();
        var unlock = logic.getUnlockStack();
        if (logic.getCraftingLockedReason() == LockCraftingMode.LOCK_UNTIL_RESULT
                && unlock != null && unlock.amount() == 1 && unlock.what() instanceof AEItemKey key
                && DispatchReceipt.sameRequest(receipt.toStack(), key.toStack())) {
            logic.resetCraftingLock();
        }
    }

    private Object adjacentBlockOrPart(Direction side) {
        var pos = worldPosition.relative(side);
        if (level == null || !level.hasChunkAt(pos)) {
            return null;
        }
        var neighbor = level.getBlockEntity(pos);
        if (neighbor instanceof IPartHost host
                && !(neighbor instanceof PatternProviderLogicHost || neighbor instanceof ICraftingProvider)) {
            return host.getPart(side.getOpposite());
        }
        return neighbor;
    }

    Component status() {
        if (materials == null) {
            return Component.translatable("mbv.ae2.idle");
        }
        if (materials.isDelivered()) {
            return Component.translatable("mbv.ae2.waiting_completion");
        }
        return Component.translatable("mbv.ae2.waiting_delivery", materials.snapshot().size());
    }

    void dropUndelivered() {
        if (level == null || materials == null) {
            return;
        }
        var drops = new ArrayList<ItemStack>();
        for (var entry : materials.snapshot().entrySet()) {
            entry.getKey().addDrops(entry.getValue(), drops, level, worldPosition);
        }
        drops.forEach(stack -> Block.popResource(level, worldPosition, stack));
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (materials != null && providerSide != null && receipt != null) {
            var pending = new ListTag();
            materials.snapshot().forEach((key, amount) ->
                    pending.add(GenericStack.writeTag(registries, new GenericStack(key, amount))));
            tag.put("pending", pending);
            tag.putString("provider_side", providerSide.getName());
            tag.put("receipt", GenericStack.writeTag(registries, new GenericStack(receipt, 1)));
            if (job != null) {
                tag.put("job", job.save());
            }
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        materials = null;
        receipt = null;
        providerSide = null;
        job = null;
        if (!tag.contains("receipt", Tag.TAG_COMPOUND) || !tag.contains("pending", Tag.TAG_LIST)) {
            return;
        }
        var storedReceipt = GenericStack.readTag(registries, tag.getCompound("receipt"));
        var side = Direction.byName(tag.getString("provider_side"));
        if (storedReceipt == null || storedReceipt.amount() != 1
                || !(storedReceipt.what() instanceof AEItemKey key) || side == null
                || !DispatchReceipt.isValid(key.toStack())) {
            return;
        }
        var pending = new LinkedHashMap<AEKey, Long>();
        var list = tag.getList("pending", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            var stack = GenericStack.readTag(registries, list.getCompound(i));
            if (stack != null && stack.amount() > 0 && !pending.containsKey(stack.what())
                    && (stack.what() instanceof AEItemKey || stack.what() instanceof AEFluidKey)) {
                pending.put(stack.what(), stack.amount());
            } else {
                // An unrecognizable ingredient must never look like a completed delivery.
                return;
            }
        }
        receipt = key;
        providerSide = side;
        job = DispatchJobs.Ticket.load(tag.getCompound("job"));
        materials = new DeliveryBatch<>(pending);
    }
}
