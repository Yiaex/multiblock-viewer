# 第三方结构 Provider

在 NeoForge 的 **客户端**初始化阶段调用 `MultiblockViewerApi.registerProvider`。注册发生在进入世界前。Provider 在 JEI 建立或重新加载客户端配方时执行，这时可读取已同步的注册表和标签。Provider 可以按需引用来源模组的 API，核心数据类型仅使用 Minecraft 与 NeoForge。

```java
import io.github.yiaex.multiblockviewer.api.*;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;

MultiblockViewerApi.registerProvider(
    ResourceLocation.fromNamespaceAndPath("examplemod", "preview_provider"),
    (registries, output) -> {
        var controller = new MultiblockController(new BlockPos(0, 0, 0), Direction.WEST);
        var casing = new MultiblockMaterialRule(
            Component.literal("Compatible casings"),
            List.of(),
            List.of(new MultiblockMaterialRule.Alternative(
                new ItemStack(Blocks.GOLD_BLOCK),
                Component.literal("Accepted at this position in the basic variant"))));
        var cells = List.of(
            new MultiblockCell(controller.position(), Blocks.BEACON.defaultBlockState(),
                MultiblockCell.Role.CONTROLLER, MultiblockMaterialRule.exact()),
            new MultiblockCell(new BlockPos(1, 0, 0), Blocks.IRON_BLOCK.defaultBlockState(),
                MultiblockCell.Role.CASING, casing));
        var pattern = new MultiblockVariant("basic", Component.literal("Basic"), controller,
            cells, Component.literal("Demonstration"), List.of());
        output.accept(new MultiblockDefinition(
            ResourceLocation.fromNamespaceAndPath("examplemod", "demo_structure"),
            Component.literal("Demonstration structure"),
            new ItemStack(Blocks.BEACON), List.of(pattern)));
    });
```

- 依赖项目 JAR 或现有 Gradle 项目产物。直接调用 API 的客户端模组应声明 `multiblock_viewer` 为必需依赖，使用可选依赖的适配层应先检查模组是否已加载，再调用 API。
- 每个定义的资源 ID 与每个定义内部的变体 ID 必须唯一。定义 ID 的命名空间用于目录的模组来源筛选。Provider 的结构优先于 MI 自动生成的同 ID 结构。
- 坐标、朝向和 `BlockState` 应已转换到同一个预览坐标系。一个变体需要且只能有一个控制器格位。可提交显式空气格位，方便保留结构约束与尺寸。
- 床、门和使用原版上下半部属性的多格方块应提交每个占用格位。填写各部件正确的 `BlockState` 可保持指定朝向。使用自定义部件或占用更多格位时，可将各附属格位的 `placementAnchor` 指向同一个主格位。材料清单会使用主格位的物品，每个格位依然按各自的状态绘制。
- 为需要自定义外观的格位传入 NeoForge `ModelData`。也可为格位赋予独立的 `FluidState`。分层与隔离复用完整变体的渲染世界，变体、替代材料或资源包改变时重建相应场景。
- 材料表读取方块状态和格位的 `fluidOverride`，并按流体类型统计源格与流动格。通过渲染适配器临时提供的流体用于外观。结构要求的独立流体应在格位数据中声明。
- `Role.HATCH`、`Role.SPECIAL` 等用于高亮和隔离。每个替换项的条件文本应说明其方块状态、格位或其他限制，替换候选会参与 JEI 用途查询。
- Provider 应提供客户端快照。若希望某一条解析错误后继续上报其他条目，请在 Provider 内按条目捕获解析异常。框架会隔离单个 Provider 的异常。

代码位于 `api`、`discovery`、`adapters/mi`、`materials`、`jei`、`rendering` 与 `config`；其中只有 `adapters/mi` 引用 MI 类。

## 自定义渲染

在客户端初始化时调用 `MultiblockViewerApi.registerRenderer(blockId, adapter)`。先检查对应模组是否已加载，再注册实现 `PreviewRenderAdapter` 的适配器。

- `resolveState` 可读取预览邻居并补齐自定义连接属性。返回值需保留方块类型和原有流体属性。
- `resolveFluid` 可单独提供该格位的流体状态。可放置流体可沿用原版与 NeoForge 的流体渲染扩展。
- `createBlockEntity` 可初始化显示所需的方块实体和模型数据。实体应始终脱离实际世界，预览只保存本地副本。
- `renderSpecial` 可补充标准烘焙模型。对于属于同一放置物的多个格位，方块实体绘制前会先尝试该方法，适配器可根据坐标和状态只绘制对应部件。其他格位在原方块实体渲染器没有可用输出时调用该方法。坐标原点位于当前格位。渲染结果输出到给定的 `MultiBufferSource`。

`MultiblockMaterialRule.Alternative` 可接收单独的预览 `BlockState`。依赖真实方块实体才能验证且没有安全预览状态的材料，可传入 `null`，保留条件说明及 JEI 查询。
