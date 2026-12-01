package io.github.yiaex.multiblockviewer.mixin;

import io.github.yiaex.multiblockviewer.adapters.ae2.DispatchCpu;
import io.github.yiaex.multiblockviewer.adapters.ae2.DispatchCpuHost;
import java.util.List;
import net.pedroksl.advanced_ae.common.cluster.AdvCraftingCPUCluster;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;

@Pseudo
@Mixin(targets = "net.pedroksl.advanced_ae.common.entities.AdvCraftingBlockEntity", remap = false)
abstract class AdvancedCraftingBlockEntityMixin implements DispatchCpuHost {
    @Shadow public abstract AdvCraftingCPUCluster getCluster();

    @Override
    public List<DispatchCpu> mbv$getDispatchCpus() {
        var cluster = getCluster();
        if (cluster == null || cluster.getGrid() == null) {
            return null;
        }
        return cluster.getActiveCPUs().stream().map(cpu -> (DispatchCpu) cpu.craftingLogic).toList();
    }
}
