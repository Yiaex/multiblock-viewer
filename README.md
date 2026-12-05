# Multiblock Viewer · 多方块结构预览

[English](README.en.md)

**Multiblock Viewer** 将 **Modern Industrialization（现代工业化，MI）** 的多方块结构以可交互的 3D 模型显示在 **JEI** 中。可选的 **应用能源 2（AE2）** 联动可以一键把整套结构的材料清单填入加工样板。编码后，样板供应器直接把材料送进指定容器，全部送齐后自动结单。

## 在 JEI 中查看 MI 多方块

1. 在 JEI 中找到机器控制器，查看它的配方或用途，再点击望远镜分类。也可以从某种材料的用途进入相关结构，或在游戏内的**目录**中按名称、ID、变体搜索，并按模组来源或阶段筛选。
2. 按住左键拖动旋转，用滚轮或 `−`、`+` 缩放。用 `Y−`、`Y+` 逐层查看，用 `全部` 返回完整结构，用 `↺` 复位。同一控制器有多种结构时，用变体箭头切换。
3. 查看材料数量、流体需求和替换规则。点击材料名称可在模型里定位，点击方块可查看坐标和替换条件。再点同一方块或点击空白处即可取消选择。用 `◈` 高亮控制器、功能舱、外壳等格位，用 `◐` 隔离高亮类型。
4. 悬停材料并按 JEI 收藏键（默认 `A`）即可收藏。左键点击材料图标查看配方，右键查看用途，结果页保留原结构的多方块预览标签。连续打开其他配方后，按一次 `Esc` 即可回到原预览并保留视角。对支持预览的替代材料按住 `Shift` 左键可预览替换效果，再点一次还原。

材料栏的 `×` 是默认物品数量，`~` 是其中可替换的数量。床和门等多格方块各计一件。流体条目统计结构指定的源格和流动格，含水方块同时计入物品和流体。水槽里从源头自然流出的部分只作预览，无须额外备桶。

## AE2 一键填入样板与自动结单

1. **一键填入材料。** 从样板编码终端打开 JEI 的结构预览，选择要建造的变体。点击 JEI 的 **＋**，即可把默认材料填入加工样板。放入空白样板，点击**编码**。支持普通 ME 样板编码终端、AE2WTLib 无线样板编码终端，以及闪电科技天枢样板编码终端（有线和无线）。样板中的流体按每个源格 1 桶计入。天枢终端会切到普通加工模式，并从 ME 网络取用空白样板。
2. **由供应器直接发料。** 把编码样板放入 ME 样板供应器或猪咪样板供应器，让接收容器紧贴它的输出面。闪电科技的过载和扩展过载样板供应器也支持无线发配，需绑定接收面。该面需要能接收样板指定的物品和流体。
3. **材料发齐后自动完成订单。** 在 ME 终端下单「〈多方块名〉· 材料发配请求」。供应器把材料直接送进容器，容器空间不足时订单会等待。全部批次送齐后，由发起订单的合成 CPU 自动结单。

无线目标断开后，若 ME 网络尚未接收退款，恢复目标即可继续发料。若已退回一部分材料，供应器处理完剩余材料后会取消订单。发料中拆掉供应器也会取消未交齐的订单。CPU 所在区块暂时卸载时，结算结果会保存到它重新加载时处理。

0.2.9 已移除旧材料发配器方块和物品。从使用旧代理的版本升级前，请腾出接收容器的空间，让代理发完暂存的物品和流体，结清或取消剩余订单，再备份存档。升级后把接收容器移到供应器输出面，已有编码样板可继续使用。

## 安装要求

- **Minecraft 1.21.1 · NeoForge 21.1.200 起的 21.1 系列 · Java 21**。将下载的 JAR 放入 `mods` 目录。[GitHub Releases](https://github.com/Yiaex/multiblock-viewer/releases)
- 在客户端安装 **JEI** 以启用预览，安装 **Modern Industrialization** 以查看 MI 的结构。已验证 JEI **19.25.0.322** 和 **19.70.0.469**。MI 2.5.13 要求 NeoForge **21.1.238** 或更高的 21.1 版本，其他依赖按 MI 发布页安装。预览界面支持简体中文和英文，随游戏语言切换。
- AE2 是可选联动。材料发配支持 **AE2 19.2.19 起的 19.x 系列**。联机使用发配时，客户端和服务端都需安装 AE2 与 Multiblock Viewer。仅使用预览时，在客户端安装 Viewer 即可。

## 兼容性与开发

### 模组兼容

MI 适配器通过 MI 的结构注册表与模型接口读取模板，也涵盖通过同一机制注册结构的附属模组。第三方模组可以通过 Provider API 添加自己的结构。[MI 原生结构清单与已知限制](docs/MI-COMPATIBILITY.md) · [Provider API 与示例](docs/PROVIDER-API.md)

Viewer 的预览交互参考了 Modern Industrialization: Beyond（MIB）。两者共用时，可在 `config/multiblock_viewer-client.toml` 调整重叠页面。重新进世界后生效。

| 设置 | 行为 |
| --- | --- |
| `miPreview = "AUTO"` | 默认。保留已有的 MIB 预览，Viewer 补上其余结构。 |
| `miPreview = "PREFER_VIEWER"` | 重叠的 MI 及附属结构使用 Viewer 的预览，MIB 自有结构保留专用页面。 |
| `miPreview = "OFF"` | 停止读取 MI 模板，仍可显示其他 Provider 的结构。 |
| `replaceMiMaterialPages = true` | 默认。隐藏已被交互预览覆盖的 MI 自带材料页。设为 `false` 可同时保留。 |

天枢超算与 Neo ECO 21.3.0 共存时，可以在确认页面选择天枢下单。使用 Neo ECO 21.2.18 时，Viewer 跳过需要新版 API 的 ECO 集成。

### 构建与验证

用 Java 21 运行 `./gradlew build`，Windows 可用 `gradlew.bat build`。JAR 位于 `build/libs/`。运行开发客户端可用 `gradlew.bat runClient`，并通过 `-PclientProfile=名称` 区分测试实例。可用 `-PwithMi=false` 或 `-PwithJei=false` 验证可选依赖缺失，也可用 `-PextraMods=绝对路径` 加载本地附属模组。

使用 `-PwithAe2=true` 加载 AE2。服务端发配回归测试命令如下。

```sh
./gradlew -Pverify=dispatch -PwithAe2=true -PwithMi=false -PwithJei=false runGameTestServer
```

本模组的 ID 为 `multiblock_viewer`，Java 包名为 `io.github.yiaex.multiblockviewer`。[版本进度与验证记录](PROGRESS_REPORT.md) · [0.1.0 测试档案](docs/VERIFICATION.md) · [MIT 许可证](LICENSE)
