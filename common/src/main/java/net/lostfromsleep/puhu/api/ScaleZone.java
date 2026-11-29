package net.lostfromsleep.puhu.api;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;

import org.jetbrains.annotations.Nullable;

/**
 * A place in the world that holds whoever stands in it at a scale of its own - the way a mini
 * replica shrinks a player who steps onto it to the replica's own 1/N, or a giant block grows a
 * player who steps onto it to its own N.
 * <p>
 * Zones are polled for players every couple of ticks on the server. Each zone owns one scale
 * source (keyed by {@link #id()}), so zones and every other {@link ScaleAPI} source stack
 * multiplicatively. A zone below full size only ever shrinks and one above only ever grows, so a
 * player already that small (or that big) is left alone. Growing - on entering a big zone, or on
 * leaving a small one - only happens once the grown body would fit, so a zone never pushes
 * anyone into a wall.
 * <p>
 * Register with {@link ScaleAPI#registerZone(ScaleZone)} during mod setup.
 */
public interface ScaleZone {

    /** Unique id; also the id of the scale source this zone sets. */
    ResourceLocation id();

    /**
     * Whether the entity is in this zone, and at what scale.
     *
     * @param entity a server-side player (the only entities polled today)
     * @param held   true while this zone already holds the entity. Use a looser test then -
     *               the entity is smaller and nearer the edges - so standing at a rim does not
     *               flicker in and out
     * @return the scale to hold it at, or null when the zone does not claim it
     */
    @Nullable
    Hold check(Entity entity, boolean held);

    /**
     * @param scale      the scale this zone holds the entity at overall, e.g. 0.0625 for a 1/16
     *                   replica or 16 for a 16x16x16 giant block
     * @param stepHeight the least absolute step height, in blocks, the entity should have while
     *                   held, or 0 for no change. For geometry coarser than the entity's scale -
     *                   a downsampled replica's half-voxel stair steps - that its scaled step
     *                   height would otherwise not climb
     */
    record Hold(float scale, float stepHeight) {
        public static Hold of(float scale) {
            return new Hold(scale, 0.0f);
        }
    }
}
