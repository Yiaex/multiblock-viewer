package io.github.yiaex.multiblockviewer.rendering;

import io.github.yiaex.multiblockviewer.MultiblockViewer;
import java.lang.reflect.Method;
import java.util.Set;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.neoforged.fml.ModList;

/** Cached vertices bypass Sodium's normal visible-sprite tracking. Its public API accepts an atlas sprite. */
final class PreviewFluidSprites {
    private record Tracker(Object api, Method markActive) {}

    private static Tracker tracker = findTracker();

    static void markVisible(Set<TextureAtlasSprite> sprites) {
        if (tracker == null) return;
        try {
            for (var sprite : sprites) tracker.markActive().invoke(tracker.api(), sprite);
        } catch (ReflectiveOperationException | LinkageError error) {
            MultiblockViewer.LOG.warn("Could not mark visible fluid animations in Sodium", error);
            tracker = null;
        }
    }

    private static Tracker findTracker() {
        if (!ModList.get().isLoaded("sodium")) return null;
        try {
            var api = Class.forName("net.caffeinemc.mods.sodium.api.texture.SpriteUtil");
            return new Tracker(api.getField("INSTANCE").get(null), api.getMethod("markSpriteActive", TextureAtlasSprite.class));
        } catch (ReflectiveOperationException | LinkageError error) {
            MultiblockViewer.LOG.debug("This Sodium version does not expose fluid animation tracking", error);
            return null;
        }
    }

    private PreviewFluidSprites() {}
}
