package io.github.yiaex.multiblockviewer.compat;

import java.nio.file.Files;
import net.neoforged.fml.loading.LoadingModList;

public final class EcoDispatchApi {
    private EcoDispatchApi() {}

    public static boolean isAvailable() {
        var info = LoadingModList.get().getModFileById("neoecoae");
        if (info == null) {
            return false;
        }
        // 21.2.x also has the threading core, but its CPU type and adapter API differ from 21.3.
        var file = info.getFile();
        return Files.isRegularFile(file.findResource("cn/dancingsnow/neoecoae/api/me/ECOExternalCrafting$Adapter.class"))
                && Files.isRegularFile(file.findResource("cn/dancingsnow/neoecoae/grid/crafting/execution/cpu/ECOCraftingCPU.class"));
    }
}
