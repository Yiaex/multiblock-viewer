package io.github.yiaex.multiblockviewer.adapters.ae2;

import java.util.List;
import org.jetbrains.annotations.Nullable;

public interface DispatchCpuHost {
    // null means the cluster has not finished loading.
    @Nullable List<DispatchCpu> mbv$getDispatchCpus();
}
