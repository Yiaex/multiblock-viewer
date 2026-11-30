# 0.1.0 编译与客户端验证

验证环境为 Windows 11、Java 21.0.11、Gradle 9.2.1、Minecraft 1.21.1、NeoForge 21.1.267、JEI 19.25.0.322 和 Modern Industrialization 2.5.13。验证使用独立开发实例及测试世界，检查了从 `mods` 目录加载的发布 JAR。

| 场景 | 验证结果 |
| --- | --- |
| 基础 MI + JEI | 识别 20 种控制器及 32 个变体。真空冷却机可通过控制器或防冻机器外壳查询，结构内的控制器使用 MI 模型数据。真空冷却机、大型蒸汽锅炉和多变体蒸馏塔均有实机画面。 |
| Extended Industrialization 1.16.5-1.21.1 + Tesseract API 1.12.20-1.21.1 | 总计 29 种控制器及 56 个变体，其中该附属提供 9 种控制器、24 个变体。确认大型蒸汽炉、电动农耕机、处理阵列可通过各自控制器查询，并核对电动农耕机和处理阵列的多变体数据。 |
| MI Item-Fluid Combined Hatch 1.0.3 | 通过 MI 的 `HatchFlags.allows` 读取附属修改后的验证规则，青铜物品流体输入总成仓在允许的格位出现在替换候选中。 |
| 缺少 MI | JEI 正常启动，MI 适配器跳过发现，独立分类没有结构条目。 |
| 缺少 JEI | 游戏正常进入测试世界。 |
| Provider 异常 | 故意抛出读取异常；同一轮注册仍显示其他 20 个 MI 页面与 1 个健康 Provider 页面。 |
| 方块模型异常 | 故意让一个方块的模型加载抛出异常；该格使用紫色占位模型并保留拾取，其他方块及玻璃正常显示。 |

手动检查了拖动旋转、真空冷却机逐层查看、3D 方块选取、舱室候选列表、按名称搜索目录以及从目录精确跳转到大型蒸汽锅炉。构建通过 `gradlew.bat --offline --console=plain build`，客户端验证夹具通过 `gradlew.bat compileVerificationJava -Pverify=standalone` 编译。验收夹具位于 `src/verification`，仅在传入 `-Pverify` 时加入开发运行。

发布 JAR 的 SHA-256 为 `ed069f7525e0c6822dc58e6b76216fcb366f63ce55afe40293b14b7c8a930bbbc`，与 Extended Industrialization 验证实例中加载的文件一致。

## 实机截图

- [真空冷却机 3D 及材料清单](screenshots/vacuum-freezer-3d.png)
- [真空冷却机逐层查看及舱室替换](screenshots/vacuum-freezer-layer-replacements.png)
- [大型蒸汽锅炉](screenshots/large-steam-boiler.png)
- [蒸馏塔及变体切换](screenshots/distillation-tower.png)
- [Extended Industrialization 处理阵列](screenshots/extended-processing-array.png)
- [Extended Industrialization 电动农耕机](screenshots/extended-electric-farmer.png)
- [方块模型异常回退](screenshots/model-fallback.png)

## 复现

先用 `-PclientProfile=your-check` 启动开发客户端并创建测试世界。在同一运行目录下执行以下命令，把 `Verification World` 替换成存档目录名。

```powershell
.\gradlew.bat build
.\gradlew.bat runClient '-Pverify=standalone' '-PclientProfile=your-check' '-PpackagedViewer=true' '-PquickPlayWorld=Verification World'
```

Extended Industrialization 用例使用独立的 `-PclientProfile`，将 `-Pverify` 改成 `extended`，并通过 `-PextraMods` 传入 Extended Industrialization 和 Tesseract API 两个 JAR 的绝对路径。Windows 下用分号连接路径，并将整个 Gradle 参数置于引号内。[Extended Industrialization 1.16.5](https://modrinth.com/mod/extended-industrialization/version/5yzbZ1iI) · [Tesseract API 1.12.20](https://modrinth.com/mod/tesseract-api/version/6vPblZTq)

故障注入用例使用 `-Pverify=failure`。无 MI 和无 JEI 用例分别为 `-Pverify=no-mi -PwithMi=false` 和 `-Pverify=no-jei -PwithJei=false`。建议使用空白测试存档。每轮结果写入对应的 `runs/<clientProfile>/logs/latest.log`，测试夹具会写出 `MBV VERIFICATION PASS` 或 `MBV VERIFICATION FAIL`。
