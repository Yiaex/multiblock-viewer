package io.github.yiaex.multiblockviewer.mixin;

import com.moakiee.ae2lt.crafting.timewheel.TimeWheelCraftingCpuPool;
import io.github.yiaex.multiblockviewer.adapters.ae2.DispatchCpu;
import io.github.yiaex.multiblockviewer.adapters.ae2.DispatchCpuHost;
import java.util.List;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;

@Pseudo
@Mixin(targets = "com.moakiee.ae2lt.blockentity.TianshuSupercomputerControllerBlockEntity", remap = false)
abstract class TianshuSupercomputerControllerMixin implements DispatchCpuHost {
    @Shadow public abstract boolean isCpuActive();
    @Shadow public abstract TimeWheelCraftingCpuPool getTimeWheelCraftingCpuPool();

    @Override
    public List<DispatchCpu> mbv$getDispatchCpus() {
        if (!isCpuActive()) {
            return null;
        }
        return getTimeWheelCraftingCpuPool().getActiveCpus().stream()
                .map(cpu -> (DispatchCpu) (Object) cpu.getCraftingLogic()).toList();
    }
}
