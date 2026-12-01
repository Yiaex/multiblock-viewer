# Multiblock Viewer · 多方块结构预览

[English](README.en.md)

Multiblock Viewer 是 Minecraft 1.21.1 的 NeoForge 模组。它为 JEI 增加交互式多方块预览，读取 Modern Industrialization（MI）注册的结构、变体、格位与替换规则，也支持第三方通过 Provider 注册自己的多方块。

## 安装

将从 [GitHub Releases](https://github.com/Yiaex/multiblock-viewer/releases) 下载的 Multiblock Viewer JAR 放进客户端的 `mods` 目录。客户端需要 Minecraft **1.21.1**、Java **21** 和 NeoForge **21.1.200 起的 21.1 系列**。MI 2.5.13 自身需要 NeoForge **21.1.238** 或更高的 21.1 版本。已验证 JEI **19.25.0.322** 和 **19.70.0.469**，MI 所需的 Grand Power、GuideME 等依赖按其发布页安装。仅使用预览时，服务器可以沿用原来的模组配置；启用 AE2 发配时两端均须安装本模组。

JEI 在场时启用预览。MI 在场时自动启用其结构适配器。选择简体中文或英文游戏语言即可切换界面。

## 使用

1. 在 JEI 中搜索机器控制器，查看配方或用途，点击望远镜图标进入 **多方块结构预览**。也可对机器外壳、功能舱等材料查看用途，查找采用该材料的结构。
2. 在预览中按住左键拖动旋转，用滚轮或 `−`、`+` 缩放。`Y−`、`Y+` 逐层查看，`全部` 回到完整结构，`↺` 复位。单层和完整结构之间切换会保留当前缩放。
3. 点击 `◈` 循环切换控制器、舱室格位、外壳和特殊方块的高亮，再用 `◐` 隔离。点击任意可见方块可查看坐标、类型、数量和当前格位的替换规则。
4. 材料栏的 `×` 是默认结构所需的物品数量，`~` 是其中可替换的数量。一张床或一扇门各计一件。流体单独显示源格数和流动格数，含水方块同时计入物品和流体。点击名称定位材料，点击图标查询配方，右键查看用途。替换页可翻页，悬停候选材料查看有效条件。对支持预览的候选按住 Shift 左键即可预览替换效果，再点一次还原。
5. 点击 **目录**，按名称、ID 或变体搜索。上方按钮按模组来源及阶段筛选，点击结果精确打开对应结构的 JEI 页面。控制器有多个结构变体时，用预览区底部的箭头切换。

## 与 MIB 共存

客户端配置位于 `config/multiblock_viewer-client.toml`，重新进世界后生效。

| 设置 | 行为 |
| --- | --- |
| `miPreview = "AUTO"` | 默认。保留已有的 MIB 预览，Multiblock Viewer 补上其余结构。 |
| `miPreview = "PREFER_VIEWER"` | 重叠的 MI 及附属结构使用 Multiblock Viewer 的预览，MIB 自有结构保留其专用页面。 |
| `miPreview = "OFF"` | 关闭本模组的 MI 结构发现。其他 Provider 仍可工作。 |
| `replaceMiMaterialPages = true` | 默认。隐藏已被交互预览覆盖的 MI 自带材料页。设为 `false` 可同时保留。 |

## 兼容性与开发

- [MI 原生结构清单与已知限制](docs/MI-COMPATIBILITY.md)
- [开发者 API 与示例](docs/PROVIDER-API.md)
- [版本进度与验证记录](PROGRESS_REPORT.md)
- [0.1.0 测试档案](docs/VERIFICATION.md)

用 Java 21 执行 `./gradlew build`（Windows 可执行 `gradlew.bat build`）。产物在 `build/libs/`。运行开发客户端可执行 `gradlew.bat runClient`。使用 `-PclientProfile=名称` 区分测试实例，用 `-PwithMi=false` 或 `-PwithJei=false` 测试可选依赖缺失。可通过 `-PextraMods=绝对路径` 为测试客户端加入本地附属模组 JAR。

本项目使用独立的 mod ID `multiblock_viewer` 与 Java 包 `io.github.yiaex.multiblockviewer`。MIB 的预览作为交互参考。MI 适配层读取 [MI 2.5.13](https://github.com/AztechMC/Modern-Industrialization/tree/2.5.13) 的运行时结构注册表和模型接口。Minecraft、NeoForge、MI、MIB、JEI 的代码和资源由各自的模组提供。

### AE2 材料发配（可选）

从 0.2.3 起，发配支持 AE2 **19.2.19 起的 19.x 系列**。安装其他 AE2 版本时，结构预览仍可使用。

1. 联机时请在客户端和服务端都安装 Multiblock Viewer 与 AE2；在客户端安装 JEI。
2. 从 **ME 样板编码终端**、**AE2WTLib 无线样板编码终端**或**闪电科技天枢样板编码终端（有线和无线）**打开 JEI 多方块预览。切到所需变体，点 JEI 的 **＋** 填入加工样板，再提供空白样板并点击编码。天枢会切到普通加工模式，并从 ME 网络取用空白样板。样板使用材料页列出的默认材料，流体按每个源格 1 桶计入。
3. 把编码样板放入一个只朝向发配器的 **定向 ME 样板供应器**。按直线摆放 `供应器 → 多方块材料发配器 → 接收容器`。接收端需要能从相邻面接收对应物品或流体；混合材料可用同一面支持两类能力的物流设备分流。
4. 在 ME 终端发起合成「〈多方块名〉· 材料发配凭证」。发配器每次接收一套材料，箱满或缺槽时等待；右键发配器可看状态。材料全部进入接收端后，凭证经原供应器的回收槽返回 ME 网络，订单正常结单。凭证不是机器方块，不会搭建结构。
5. 等订单完成后再拆发配器或移动供应器。否则未发的材料会在拆除时掉落（未发的流体不会掉落），未完成的 ME 订单需手动取消。

开发环境可使用 `-PwithAe2=true` 加载 AE2。服务端回归测试：`./gradlew -Pverify=dispatch -PwithAe2=true -PwithMi=false -PwithJei=false runGameTestServer`。
