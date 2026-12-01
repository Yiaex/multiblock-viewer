# Multiblock Viewer · 多方块结构预览

[English](README.en.md)

Multiblock Viewer 是 Minecraft 1.21.1 的 NeoForge 模组。它为 JEI 增加交互式多方块预览，读取 Modern Industrialization（MI）注册的结构、变体、格位与替换规则，也支持第三方通过 Provider 注册自己的多方块。

## 安装

将从 [GitHub Releases](https://github.com/Yiaex/multiblock-viewer/releases) 下载的 Multiblock Viewer JAR 放进客户端的 `mods` 目录。客户端需要 Minecraft **1.21.1**、Java **21** 和 NeoForge **21.1.200 起的 21.1 系列**。MI 2.5.13 自身需要 NeoForge **21.1.238** 或更高的 21.1 版本。已验证 JEI **19.25.0.322** 和 **19.70.0.469**，MI 所需的 Grand Power、GuideME 等依赖按其发布页安装。仅使用预览时，服务器可以沿用原来的模组配置；启用 AE2 发配时两端均须安装本模组。

JEI 在场时启用预览。MI 在场时自动启用其结构适配器。选择简体中文或英文游戏语言即可切换界面。

## 使用

1. 在 JEI 中搜索机器控制器，查看配方或用途，点击望远镜图标进入 **多方块结构预览**。也可对机器外壳、功能舱等材料查看用途，查找采用该材料的结构。
2. 在预览中按住左键拖动旋转，用滚轮或 `−`、`+` 缩放。`Y−`、`Y+` 逐层查看，`全部` 回到完整结构，`↺` 复位。单层和完整结构之间切换会保留当前缩放。
3. 点击 `◈` 循环切换控制器、舱室格位、外壳和特殊方块的高亮，再用 `◐` 隔离。点击方块查看坐标、数量和替换规则。再点同一方块，或点模型旁的空白处，即可取消选择。
4. 材料栏的 `×` 是默认结构所需的物品数量，`~` 是其中可替换的数量。一张床或一扇门各计一件。流体单独统计结构指定的源格和流动格，含水方块同时计入物品和流体。水槽里从源头自然流出的部分只作预览，无须额外备桶。点击名称定位材料，点击图标查询配方，右键查看用途。替换页可翻页，悬停候选材料查看有效条件。对支持预览的候选按住 Shift 左键即可预览替换效果，再点一次还原。
5. 悬停材料名称或图标，按 JEI 的收藏键（默认 `A`）加入收藏。若要移除，将鼠标移到 JEI 收藏栏里对应的条目，再按收藏键。从预览查看材料的配方或用途后，按 `Esc` 逐级返回原预览。
6. 点击 **目录**，按名称、ID 或变体搜索。上方按钮按模组来源及阶段筛选，点击结果精确打开对应结构的 JEI 页面。控制器有多个结构变体时，用预览区底部的箭头切换。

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
3. 把编码样板放入样板供应器。ME 样板供应器与猪咪样板供应器的输出面直接贴着容器。闪电科技过载与扩展过载样板供应器也可以切换到无线模式，绑定目标容器的接收面。接收面需要支持对应物品或流体，混合材料需要同一面同时支持两类输入。
4. 在 ME 终端直接下单「〈多方块名〉· 材料发配请求」。箱满或缺槽时订单会等待。容器收齐每批材料后，原合成 CPU 确认交付，全部批次完成后自动结单。
5. 无线目标断开时，供应器会处理剩余材料。若 ME 尚未收回材料，恢复目标可继续发料；若已退回一部分，剩余材料处理完后会取消该订单。发料中拆掉供应器也会取消未交齐的订单。CPU 所在区块暂时卸载时会保存结算结果，等它加载后处理。

0.2.9 移除了旧材料发配器方块及其物品。升级使用过旧代理的世界前，请在旧版腾出接收容器的空间，等代理送完暂存的物品和流体，结清或取消剩余订单，再备份存档。升级后把接收容器移到供应器输出面。已有编码样板可以继续使用。

天枢超算与 Neo ECO 21.3.0 共存时可以在确认页面选择天枢下单。装有 Neo ECO 21.2.18 时会跳过需要新版接口的 ECO 集成。

开发环境可使用 `-PwithAe2=true` 加载 AE2。服务端回归测试：`./gradlew -Pverify=dispatch -PwithAe2=true -PwithMi=false -PwithJei=false runGameTestServer`。
