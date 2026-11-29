package net.lostfromsleep.puhu.scale;

import net.minecraft.world.entity.Entity;

public final class ScaleAttachments {

    private ScaleAttachments() {
    }

    // Not copied on death: a respawn starts at full size, and zones re-apply if needed.
    public static ScaleState get(Entity entity) {
        return ((ScaleHolder) entity).puhu$scaleState();
    }

    public static boolean has(Entity entity) {
        return ((ScaleHolder) entity).puhu$scaleStateOrNull() != null;
    }
}
