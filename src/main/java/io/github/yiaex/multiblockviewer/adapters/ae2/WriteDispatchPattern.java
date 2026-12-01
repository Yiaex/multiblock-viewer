package io.github.yiaex.multiblockviewer.adapters.ae2;

import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import appeng.menu.me.items.PatternEncodingTermMenu;
import appeng.util.ConfigInventory;
import appeng.helpers.IPatternTerminalMenuHost;
import appeng.parts.encoding.EncodingMode;
import io.github.yiaex.multiblockviewer.MultiblockViewer;
import io.netty.handler.codec.DecoderException;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Moves a bounded material list into ghost slots only. The player still presses Encode. */
public record WriteDispatchPattern(int menuId, List<GenericStack> inputs, ItemStack receipt)
        implements CustomPacketPayload {
    public static final int MAX_INPUTS = 81;
    public static final Type<WriteDispatchPattern> TYPE = new Type<>(MultiblockViewer.id("write_dispatch_pattern"));
    static final StreamCodec<RegistryFriendlyByteBuf, WriteDispatchPattern> CODEC =
            StreamCodec.ofMember(WriteDispatchPattern::write, WriteDispatchPattern::read);

    @Override
    public Type<WriteDispatchPattern> type() {
        return TYPE;
    }

    private static WriteDispatchPattern read(RegistryFriendlyByteBuf buf) {
        int menu = buf.readVarInt();
        int count = buf.readVarInt();
        if (count < 1 || count > MAX_INPUTS) {
            throw new DecoderException("Invalid dispatch input count");
        }
        var inputs = new ArrayList<GenericStack>(count);
        for (int i = 0; i < count; i++) {
            var input = GenericStack.STREAM_CODEC.decode(buf);
            if (!validInput(input)) {
                throw new DecoderException("Invalid dispatch ingredient");
            }
            inputs.add(input);
        }
        return new WriteDispatchPattern(menu, List.copyOf(inputs), ItemStack.OPTIONAL_STREAM_CODEC.decode(buf));
    }

    private void write(RegistryFriendlyByteBuf buf) {
        buf.writeVarInt(menuId);
        buf.writeVarInt(inputs.size());
        inputs.forEach(input -> GenericStack.STREAM_CODEC.encode(buf, input));
        ItemStack.OPTIONAL_STREAM_CODEC.encode(buf, receipt);
    }

    static boolean validInput(GenericStack input) {
        return input != null && input.amount() > 0 && input.amount() <= Integer.MAX_VALUE
                && (input.what() instanceof AEFluidKey
                || (input.what() instanceof AEItemKey item && !item.is(Ae2Integration.RECEIPT.get())));
    }

    void handle(IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player)
                || !(player.containerMenu instanceof PatternEncodingTermMenu menu)
                || menu.containerId != menuId || !menu.stillValid(player)
                || !(menu.getTarget() instanceof IPatternTerminalMenuHost host)
                || !DispatchReceipt.isValid(receipt) || inputs.isEmpty() || !inputs.stream().allMatch(WriteDispatchPattern::validInput)) {
            return;
        }
        var logic = host.getLogic();
        var in = logic.getEncodedInputInv();
        var out = logic.getEncodedOutputInv();
        if (inputs.size() > in.size() || inputs.size() > menu.getProcessingInputSlots().length
                || out.size() == 0 || menu.getProcessingOutputSlots().length == 0 || !resetTianshuProcessing(menu)) {
            return;
        }

        logic.setMode(EncodingMode.PROCESSING);
        menu.setMode(EncodingMode.PROCESSING);
        fill(in, inputs);
        fill(out, List.of(new GenericStack(AEItemKey.of(receipt), 1)));
        menu.broadcastChanges();
    }

    private static boolean resetTianshuProcessing(PatternEncodingTermMenu menu) {
        for (Class<?> type = menu.getClass(); type != PatternEncodingTermMenu.class; type = type.getSuperclass()) {
            if (!type.getName().equals("com.moakiee.ae2lt.menu.TianshuPatternEncodingTermMenu")) {
                continue;
            }
            try {
                type.getMethod("resetProcessingEncoding").invoke(menu);
                return true;
            } catch (ReflectiveOperationException | LinkageError error) {
                MultiblockViewer.LOG.warn("Could not reset Tianshu to standard processing encoding", error);
                return false;
            }
        }
        return true;
    }

    private static void fill(ConfigInventory inv, List<GenericStack> stacks) {
        inv.beginBatch();
        try {
            for (int i = 0; i < inv.size(); i++) {
                inv.setStack(i, i < stacks.size() ? stacks.get(i) : null);
            }
        } finally {
            inv.endBatch();
        }
    }
}
