package io.github.yiaex.multiblockviewer.adapters.ae2;

import appeng.api.config.Actionable;
import appeng.api.networking.crafting.ICraftingLink;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.GenericStack;

public interface DispatchCpu {
    ICraftingLink getLastLink();

    GenericStack getFinalJobOutput();

    long getWaitingFor(AEKey key);

    long insert(AEKey key, long amount, Actionable action);

    void cancel();
}
