package io.github.yiaex.multiblockviewer.mixin;

import cn.dancingsnow.neoecoae.blocks.entity.computation.ECOComputationThreadingCoreBlockEntity;
import io.github.yiaex.multiblockviewer.adapters.ae2.DispatchCpu;
import io.github.yiaex.multiblockviewer.adapters.ae2.DispatchCpuHost;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "cn.dancingsnow.neoecoae.blocks.entity.computation.ECOComputationThreadingCoreBlockEntity", remap = false)
abstract class EcoComputationThreadingCoreMixin implements DispatchCpuHost {
    @Override
    public List<DispatchCpu> mbv$getDispatchCpus() {
        var core = (ECOComputationThreadingCoreBlockEntity) (Object) this;
        var cluster = core.getCluster();
        if (cluster == null || !cluster.isActive()) {
            return null;
        }
        return Arrays.stream(core.getCpus()).filter(Objects::nonNull)
                .map(cpu -> (DispatchCpu) cpu.getLogic()).toList();
    }
}
