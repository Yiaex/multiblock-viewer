package io.github.yiaex.multiblockviewer.config;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class ViewerConfig {
    public enum MiPreview {
        AUTO, PREFER_VIEWER, OFF
    }

    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.EnumValue<MiPreview> MI_PREVIEW;
    public static final ModConfigSpec.BooleanValue REPLACE_MI_MATERIAL_PAGES;

    static {
        var builder = new ModConfigSpec.Builder();
        MI_PREVIEW = builder.comment(
                "AUTO uses existing MIB previews for overlapping controllers.",
                "PREFER_VIEWER uses this mod for overlapping controllers. OFF disables MI discovery.",
                "Changes take effect when JEI reloads its recipes.")
                .defineEnum("miPreview", MiPreview.AUTO);
        REPLACE_MI_MATERIAL_PAGES = builder.comment(
                "Hide MI's built-in materials pages when this viewer has the same controller.")
                .define("replaceMiMaterialPages", true);
        SPEC = builder.build();
    }

    private ViewerConfig() {}
}
