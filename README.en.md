# Multiblock Viewer

[简体中文](README.md)

**Multiblock Viewer** brings the multiblock structures of **Modern Industrialization (MI)** into **JEI** as interactive 3D previews. The optional **Applied Energistics 2 (AE2)** integration fills a processing pattern with a structure's entire material list in one click. Once encoded, the pattern provider sends the materials directly to a receiving container and the order completes automatically after every batch arrives.

## Browse MI multiblocks in JEI

1. Find a machine controller in JEI, open its recipes or uses, and select the spyglass category. You can also open related structures from the uses of a material or search the in-game **catalog** by name, ID, or variant and filter by source mod or stage.
2. Hold the left mouse button and drag to rotate. Use the scroll wheel or `−` and `+` to zoom. Use `Y−` and `Y+` to step through layers, the view toggle to return to the full structure, and `↺` to reset. Use the variant arrows when a controller has multiple layouts.
3. Check material counts, fluid requirements, and replacement rules. Click a material name to locate it in the model, or click a block to inspect its coordinates and replacement rules. Click the same block again or click empty space to clear the selection. Use `◈` to highlight controllers, hatches, casings, or other roles and `◐` to isolate the highlighted role.
4. Hover over a material and press the JEI bookmark key (default `A`). Left-click the material icon for recipes or right-click for uses. The results include a tab for the original structure. Press `Esc` once to return to the preview with the same camera angle, even after opening further recipes. `Shift` + left-click an eligible substitute to preview it, then repeat to restore the original block.

The materials list shows the default item count as `×` and the number of replaceable items as `~`. A bed or door counts as one item. Fluid entries count the source and flowing cells specified by the structure. Waterlogged blocks count toward both item and fluid totals. Flow that spreads from a source in the preview requires no extra buckets.

## AE2 pattern encoding and automatic order completion

1. **Fill the pattern in one click.** Open the JEI structure preview from a pattern encoding terminal and select the variant you want to build. Click JEI's **+** to fill the processing pattern with the default materials. Insert a blank pattern and press **Encode**. This works with the standard ME Pattern Encoding Terminal, the AE2WTLib Wireless Pattern Encoding Terminal, and the wired and wireless Tianshu terminals from AE2 Lightning Tech. The pattern counts one bucket per fluid source cell. Tianshu switches to standard processing mode and draws blank patterns from ME storage.
2. **Deliver directly from the pattern provider.** Put the encoded pattern in an ME or Pigmee Pattern Provider and place a receiving container against its output face. Lightning Tech's Overloaded and Extended Overloaded providers also support wireless delivery to a bound receiving face. That face must accept the items and fluids specified in the pattern.
3. **Complete the order after delivery.** Request the structure's **Material Dispatch Request** from an ME terminal. The provider sends the materials directly to the container. The order waits if the container runs out of space. After every batch arrives, the crafting CPU that started the order completes it automatically.

If a wireless destination disconnects, reconnecting it can resume delivery while ME storage has received no refund. If some materials have been refunded, the order is canceled once the provider has handled the remaining materials. Breaking a provider during delivery also cancels the incomplete order. If the CPU chunk is unloaded, the delivery result is saved until the CPU is available again.

Version 0.2.9 removes the legacy Material Dispatcher block and item. Before upgrading a world that used it, make room in the receiving container so the dispatcher can drain its buffered items and fluids. Finish or cancel outstanding orders and back up the world. After upgrading, move the receiving container to the provider's output face. Existing encoded patterns can be reused.

## Installation

- **Minecraft 1.21.1 · NeoForge 21.1.200 or later in the 21.1 series · Java 21.** Put the downloaded JAR in the `mods` folder. [GitHub Releases](https://github.com/Yiaex/multiblock-viewer/releases)
- Install **JEI** on the client for previews and **Modern Industrialization** to browse its structures. JEI **19.25.0.322** and **19.70.0.469** have been tested. MI 2.5.13 requires NeoForge **21.1.238** or later in the 21.1 series. See the MI release page for its other dependencies. The preview interface follows the game's English or Simplified Chinese language setting.
- AE2 integration is optional. Material dispatch supports **AE2 19.2.19 or later in the 19.x series**. For multiplayer dispatch, install AE2 and Multiblock Viewer on both the client and server. For previews alone, Viewer can be installed on the client.

## Compatibility and development

### Mod compatibility

The MI adapter reads templates through MI's structure registry and model interfaces, including structures that add-ons register through the same system. Other mods can add structures through the provider API. [MI structure coverage and known limits](docs/MI-COMPATIBILITY.md) · [Provider API and examples](docs/PROVIDER-API.md)

Modern Industrialization: Beyond (MIB) served as a reference for Viewer’s preview controls. When using both mods, configure overlapping views in `config/multiblock_viewer-client.toml`. Rejoin the world to apply changes.

| Setting | Behavior |
| --- | --- |
| `miPreview = "AUTO"` | Default. Keeps existing MIB previews and uses Viewer for the remaining structures. |
| `miPreview = "PREFER_VIEWER"` | Uses Viewer for overlapping MI and add-on structures. MIB keeps its dedicated views for its own structures. |
| `miPreview = "OFF"` | Disables the MI adapter. Structures from other providers remain available. |
| `replaceMiMaterialPages = true` | Default. Hides MI material pages covered by the interactive preview. Set it to `false` to keep both views. |

The Tianshu Supercomputer can be selected on the order confirmation screen alongside Neo ECO 21.3.0. With Neo ECO 21.2.18, Viewer skips the integration that requires the newer ECO API.

### Build and verification

Use Java 21 and run `./gradlew build` or `gradlew.bat build` on Windows. The JAR is written to `build/libs/`. Run a development client with `gradlew.bat runClient` and set `-PclientProfile=<name>` to keep test instances separate. Use `-PwithMi=false` or `-PwithJei=false` to test optional dependencies, or `-PextraMods=<absolute path>` to load local add-on JARs.

Pass `-PwithAe2=true` to load AE2. Run the dedicated-server dispatch regression tests with the following command.

```sh
./gradlew -Pverify=dispatch -PwithAe2=true -PwithMi=false -PwithJei=false runGameTestServer
```

The mod ID is `multiblock_viewer` and the Java package is `io.github.yiaex.multiblockviewer`. [Version progress and verification](PROGRESS_REPORT.md) · [0.1.0 verification archive](docs/VERIFICATION.md) · [MIT license](LICENSE)
