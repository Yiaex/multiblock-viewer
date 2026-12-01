package io.github.yiaex.multiblockviewer.adapters.ae2;

import appeng.api.networking.crafting.ICraftingCPU;
import appeng.api.networking.crafting.ICraftingPlan;
import cn.dancingsnow.neoecoae.api.me.ECOExternalCrafting;
import cn.dancingsnow.neoecoae.grid.crafting.execution.external.ECOExternalCpuSupport;
import com.moakiee.ae2lt.blockentity.TianshuSupercomputerControllerBlockEntity;
import com.moakiee.ae2lt.crafting.timewheel.TimeWheelCraftingCpuPool;

final class TianshuEcoPlanning implements ECOExternalCrafting.Adapter {
    static void register() {
        ECOExternalCrafting.register(new TianshuEcoPlanning());
    }

    @Override
    public boolean accepts(ICraftingCPU cpu, ICraftingPlan plan) {
        return cpu instanceof TimeWheelCraftingCpuPool pool
                && pool.getHost() instanceof TianshuSupercomputerControllerBlockEntity
                && plan != null && plan.finalOutput() != null
                && DispatchJobs.isRequest(plan.finalOutput().what())
                && ECOExternalCpuSupport.supportsPlan(plan) && pool.canHandle(plan);
    }
}
