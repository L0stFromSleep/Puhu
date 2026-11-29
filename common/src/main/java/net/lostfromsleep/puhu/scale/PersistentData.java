package net.lostfromsleep.puhu.scale;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;

/**
 * A tag that saves with an entity, for the mod's own bookkeeping. Vanilla has nothing like
 * NeoForge's {@code Entity#getPersistentData()}, so this rides the same mixin-held state.
 */
public final class PersistentData {

    private PersistentData() {
    }

    public static CompoundTag of(Entity entity) {
        return ((ScaleHolder) entity).puhu$persistentData();
    }
}
