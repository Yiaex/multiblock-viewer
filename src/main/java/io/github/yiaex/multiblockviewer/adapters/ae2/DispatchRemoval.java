package io.github.yiaex.multiblockviewer.adapters.ae2;

import appeng.helpers.patternprovider.PatternProviderLogicHost;
import net.minecraft.server.level.ServerLevel;

public interface DispatchRemoval {
    void mbv$onRemoved(ServerLevel level);

    static void notifyHolder(ServerLevel level, Object provider) {
        if (provider instanceof PatternProviderLogicHost host) {
            provider = host.getLogic();
        }
        if (provider instanceof DispatchRemoval holder) {
            holder.mbv$onRemoved(level);
        }
        if (provider instanceof WirelessDispatchProvider wireless) {
            wireless.mbv$onWirelessRemoved(level);
        }
    }
}
