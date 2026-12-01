package io.github.yiaex.multiblockviewer.adapters.ae2;

import appeng.api.crafting.IPatternDetails;
import appeng.api.stacks.KeyCounter;
import net.minecraft.server.level.ServerLevel;

public interface WirelessDispatchProvider {
    String TICKET_TAG = "multiblock_viewer:wireless_dispatch";

    boolean mbv$isWireless();

    boolean mbv$hasLocalRemainder();

    boolean mbv$pushWireless(IPatternDetails pattern, KeyCounter[] inputs, DispatchJobs.Ticket ticket);

    void mbv$onWirelessRemoved(ServerLevel level);
}
