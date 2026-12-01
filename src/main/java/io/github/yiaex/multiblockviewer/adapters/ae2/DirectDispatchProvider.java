package io.github.yiaex.multiblockviewer.adapters.ae2;

import appeng.api.crafting.IPatternDetails;
import appeng.api.stacks.KeyCounter;

public interface DirectDispatchProvider {
    String TICKET_TAG = "multiblock_viewer:dispatch_ticket";

    boolean mbv$queueDispatch(IPatternDetails pattern, KeyCounter[] inputs, DispatchJobs.Ticket ticket);

    boolean mbv$hasDirectTicket();

    default boolean mbv$isPushingDirect(IPatternDetails pattern) {
        return DispatchJobs.isPushingDirect(this, pattern);
    }
}
