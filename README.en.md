# Multiblock Viewer

[简体中文](README.md)

Multiblock Viewer adds interactive multiblock previews to JEI on Minecraft 1.21.1. It reads Modern Industrialization (MI) structures, variants, and material rules, including structures registered through the same system by add-ons. Other mods can register structures through the Viewer provider API.

## Installation

Put `multiblock-viewer-0.2.1.jar` from [GitHub Releases](https://github.com/Yiaex/multiblock-viewer/releases) in the client's `mods` folder. Use Minecraft **1.21.1**, Java **21**, and NeoForge **21.1.200 or newer in the 21.1 series**. JEI 19.25.0.322 was used for verification. MI is optional. MI 2.5.13 requires NeoForge **21.1.238** or later in that series and its own dependencies. The server can keep its existing mod configuration.

The preview interface follows the game's English or Simplified Chinese language setting.

## Usage

1. Find a controller in JEI and open its recipes or uses. Select the spyglass category. Material uses can also lead to the structures that require them.
2. Drag the model to rotate it. Scroll or use the zoom buttons. Use the Y controls to step through layers and the view toggle to return to the full structure.
3. Cycle the role button to highlight controllers, hatches, casings, and other positions. Click a position to inspect its coordinates and the material rules it accepts.
4. The materials list shows item counts and the number of replaceable items. A bed or door counts as one item. Fluid entries show source and flowing cells. Waterlogged blocks contribute to both the item and fluid totals.
5. Click a material name to locate it, click its icon for recipes, or right-click for uses. Shift-click an eligible substitute to preview it. Use the catalog to search by name, ID, or variant.

## Compatibility and development

- [MI structure coverage and known limits](docs/MI-COMPATIBILITY.md)
- [Provider and rendering API](docs/PROVIDER-API.md)
- [Rendering and NeoForge verification](PROGRESS_REPORT.md)

Build with Java 21 using `./gradlew build` or `gradlew.bat build` on Windows. Build artifacts are written to `build/libs/`. Run a development client with `gradlew.bat runClient` and set `-PclientProfile=<name>` to keep test instances separate.

The client configuration is stored in `config/multiblock_viewer-client.toml`. The `miPreview` setting controls which preview is shown for overlapping MI structures. The `replaceMiMaterialPages` setting controls whether covered MI material pages remain visible.

Multiblock Viewer uses the mod ID `multiblock_viewer`. See [LICENSE](LICENSE) for its MIT license.
