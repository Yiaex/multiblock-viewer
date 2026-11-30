# Modern Industrialization 兼容性

MI 2.5.13 的基础实例发现 **20 种控制器、32 个结构变体**。同一控制器的变体在该控制器的 JEI 页面里切换。

| 中文名 | 控制器 ID 路径 |
| --- | --- |
| 进阶大型蒸汽锅炉 | `advanced_large_steam_boiler` |
| 焦炉 | `coke_oven` |
| 蒸馏塔 | `distillation_tower` |
| 电力高炉 | `electric_blast_furnace` |
| 电动采石机 | `electric_quarry` |
| 聚变反应堆 | `fusion_reactor` |
| 热交换机 | `heat_exchanger` |
| 高压进阶大型蒸汽锅炉 | `high_pressure_advanced_large_steam_boiler` |
| 高压大型蒸汽锅炉 | `high_pressure_large_steam_boiler` |
| 内爆压缩机 | `implosion_compressor` |
| 大型柴油发电机 | `large_diesel_generator` |
| 大型蒸汽锅炉 | `large_steam_boiler` |
| 大型蒸汽涡轮机 | `large_steam_turbine` |
| 核反应堆 | `nuclear_reactor` |
| 石油钻机 | `oil_drilling_rig` |
| 等离子涡轮机 | `plasma_turbine` |
| 增压器 | `pressurizer` |
| 蒸汽高炉 | `steam_blast_furnace` |
| 蒸汽采石场 | `steam_quarry` |
| 真空冷却机 | `vacuum_freezer` |

以上控制器的命名空间均为 `modern_industrialization`。

Extended Industrialization 1.16.5-1.21.1 另外提供 9 种控制器、24 个变体，覆盖大型蒸汽炉、大型电炉、大型蒸汽粉碎机、大型电动粉碎机、蒸汽农耕机、电动农耕机、电动信标、处理阵列和特斯拉塔。具体测试环境见 [验证记录](VERIFICATION.md)。

## 数据来源

适配器遍历 `ReiMachineRecipes.multiblockShapes`，其中的 `ShapeTemplate` 同时为 MI 的实际控制器提供结构定义。这个注册表的类名来自 MI 的历史命名，JEI 环境下同样由 MI 填充。坐标使用 `ShapeMatcher` 的世界坐标约定，以控制器为锚点，并读取控制器的默认朝向与模型数据。清单和替换详情来自 `SimpleMember`、其预览物品、`HatchFlags` 和已注册舱室的实际 `HatchType`。

MI 并未为每个多方块公开一个固定的科技层级。界面在可读取时使用机器声明的电压，蒸汽机标注为蒸汽，其余结构使用原模板的舱室外壳作为筛选阶段。悬停标题可以查看可用电压和朝向。可用电压来自实际允许使用的能源舱类型及其电压。

## 限制

- 基础材料数量对应当前模板的默认方块。实际建造时需要把部分格位换成指定输入、输出或能源舱，供能、配方、舱室数量与运行条件由 MI 检查。结构预览展示单格替换条件，无法验证整机运行状态。
- MI 兼容层读取已向其预览注册表提交的模板及变体。只在机器运行时生成、未注册、依赖服务器私有逻辑的结构需要专用 Provider。第三方自定义材料验证如果没有通过预览物品接口公开候选项，界面只能展示该规则公开的数据。
- MI 对通用预览未提供统一的结构部件标签。舱室高亮按 hatch 格位和方块类型划分，外壳按已注册外壳对应的方块划分，其他零件归入特殊方块。标为空气的普通格位不绘制。
- 使用完整变体的邻接关系解析连接和模型数据，支持可离线绘制的方块实体模型，以及原版和 NeoForge 的流体渲染。依赖实际世界、持续 Tick 或专用着色器的模型可能需要 Provider 附带渲染适配器。回退时会显示对应物品模型或带提示的轮廓。
- MI 的原油等仅供机器加工的流体原生状态没有世界内液面高度。场景中的可放置流体按其实际状态绘制。
- MI 适配层在 2.5.13 上验证。JEI 和 MI 其他版本及 Sodium、Iris、其他材质包尚未执行兼容性测试。
- MIB 去重依赖双方以同一控制器 ID 提交 JEI 预览。
