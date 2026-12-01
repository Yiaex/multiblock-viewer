# Multiblock Viewer

[简体中文](README.md)

Multiblock Viewer adds interactive multiblock previews to JEI on Minecraft 1.21.1. It reads Modern Industrialization (MI) structures, variants, and material rules, including structures registered through the same system by add-ons. Other mods can register structures through the Viewer provider API.

## Installation

Put the Multiblock Viewer JAR from [GitHub Releases](https://github.com/Yiaex/multiblock-viewer/releases) in the client's `mods` folder. Use Minecraft **1.21.1**, Java **21**, and NeoForge **21.1.200 or newer in the 21.1 series**. JEI 19.25.0.322 and 19.70.0.469 have been tested. MI is optional. MI 2.5.13 requires NeoForge **21.1.238** or later in that series and its own dependencies. For preview only, the server can keep its existing mod configuration. AE2 dispatch requires the mod on both ends.

The preview interface follows the game's English or Simplified Chinese language setting.

## Usage

1. Find a controller in JEI and open its recipes or uses. Select the spyglass category. Material uses can also lead to the structures that require them.
2. Drag the model to rotate it. Scroll or use the zoom buttons. Use the Y controls to step through layers and the view toggle to return to the full structure.
3. Cycle the role button to highlight controllers, hatches, casings, and other positions. Click a block to inspect its coordinates and material rules. Click the same block again or click empty space in the model view to clear the selection.
4. The materials list shows item counts and the number of replaceable items. A bed or door counts as one item. Fluid entries count the source and flowing cells specified by the structure. Waterlogged blocks contribute to both the item and fluid totals. Flow spreading through an open channel in the preview requires no extra buckets.
5. Click a material name to locate it, click its icon for recipes, or right-click for uses. Shift-click an eligible substitute to preview it. Use the catalog to search by name, ID, or variant.
6. Hover over a material icon or name and press the JEI bookmark key (default `A`) to bookmark it. To remove it, hover over its entry in the JEI bookmark list and press the same key. After opening recipes or uses from the preview, press `Esc` to go back one step at a time.

## Compatibility and development

- [MI structure coverage and known limits](docs/MI-COMPATIBILITY.md)
- [Provider and rendering API](docs/PROVIDER-API.md)
- [Version progress and verification](PROGRESS_REPORT.md)

Build with Java 21 using `./gradlew build` or `gradlew.bat build` on Windows. Build artifacts are written to `build/libs/`. Run a development client with `gradlew.bat runClient` and set `-PclientProfile=<name>` to keep test instances separate.

The client configuration is stored in `config/multiblock_viewer-client.toml`. The `miPreview` setting controls which preview is shown for overlapping MI structures. The `replaceMiMaterialPages` setting controls whether covered MI material pages remain visible.

Multiblock Viewer uses the mod ID `multiblock_viewer`. See [LICENSE](LICENSE) for its MIT license.

### Optional AE2 material dispatch

As of 0.2.3, dispatch supports AE2 **19.2.19 or newer in the 19.x series**. The structure viewer remains available with other AE2 versions.

Install Multiblock Viewer and AE2 on both ends in multiplayer, and JEI on the client. Open a Viewer recipe from the ME Pattern Encoding Terminal, the AE2WTLib Wireless Pattern Encoding Terminal, or either AE2 Lightning Tech Tianshu Pattern Encoding Terminal. Select the variant, click JEI’s **+**, provide a blank pattern, and press Encode. Tianshu switches to standard processing and draws blank patterns from ME network storage. The pattern uses the default bill of materials. Fluid sources cost one bucket per cell.

Place an **ME Pattern Provider** or an **AE2 Lightning Tech Pigmee Pattern Provider** directly against the destination, facing its input side. For AE2 Lightning Tech's Overloaded or Extended Overloaded Pattern Provider in wireless mode, bind the destination's input face. That face must accept the required items, fluids, or both. Request the named Material Dispatch Request from the ME terminal. The original crafting CPU credits each batch after the destination accepts all its materials and closes the order automatically after the last batch.

When a wireless destination disconnects, restoring it can resume delivery if ME storage has accepted no refund. A partial refund cancels the order once the provider has handled the remaining materials. Breaking a provider during a partial delivery also cancels its order. If the CPU chunk is unloaded, the result is saved until the CPU is available again.

Version 0.2.9 removes the old Material Dispatcher block and its item. Before upgrading a world that used it, make room in its destination on the old version and let it dispatch any buffered items and fluids. Finish or cancel outstanding orders and back up the world. After upgrading, move the destination next to the provider. Existing encoded patterns can be reused.

Tianshu can be selected in the confirmation menu alongside Neo ECO 21.3.0. With Neo ECO 21.2.18, Viewer skips the ECO integration that requires the newer API.

For development, pass `-PwithAe2=true` to load AE2. Dedicated-server regression: `./gradlew -Pverify=dispatch -PwithAe2=true -PwithMi=false -PwithJei=false runGameTestServer`.
