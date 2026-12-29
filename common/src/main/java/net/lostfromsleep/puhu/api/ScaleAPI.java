package net.lostfromsleep.puhu.api;

import net.lostfromsleep.puhu.scale.ScaleSystem;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;

/**
 * Resizing entities, through one modular layer whatever does the actual scaling.
 * <p>
 * Each reason an entity is resized is a <b>source</b>: an id and a factor. An entity's scale is
 * the product of all its sources, so a shrinking ability, a mini replica underfoot and anything
 * an addon adds compose without knowing about each other, and removing one source restores
 * exactly what the others asked for. Sources persist with the entity.
 * <p>
 * The scaling itself is done by a backend chosen at startup:
 * <ul>
 *     <li><b>Pehkui</b>, when installed (and {@code scaleUsePehkui} is on). This mod registers its
 *     own Pehkui scale type, {@code puhu:scale}, multiplied into Pehkui's base scale - so
 *     Pehkui's own {@code /scale} commands and other Pehkui mods stack with it rather than fight
 *     it, and Pehkui scales hitbox, eye height, motion, flight, reach, step height and the rest.</li>
 *     <li><b>Vanilla's scale attribute</b> otherwise, with matching modifiers on step height,
 *     movement speed, jump strength, interaction range and safe fall distance, and a player's
 *     flying speed. It cannot go below 1/16 or above 16.</li>
 * </ul>
 * All calls are server-side; both backends sync to clients themselves.
 */
public final class ScaleAPI {

    private ScaleAPI() {
    }

    /**
     * Sets one source's factor and moves the entity to its new overall scale.
     *
     * @param source your own id, e.g. {@code mymod:giant_form}
     * @param factor the multiplier this source contributes; 1 is the same as clearing it
     * @param ticks  how long the change takes; 0 is instant
     */
    public static void setSource(Entity entity, ResourceLocation source, float factor, int ticks) {
        ScaleSystem.set(entity, source, factor, ticks);
    }

    /** Removes one source, moving the entity to whatever the others leave. */
    public static void clearSource(Entity entity, ResourceLocation source, int ticks) {
        ScaleSystem.clear(entity, source, ticks);
    }

    /** One source's factor, or 1 when it is not set. */
    public static float getSource(Entity entity, ResourceLocation source) {
        return ScaleSystem.factor(entity, source);
    }

    /** The scale this mod is moving the entity to: every source multiplied, clamped to the backend. */
    public static float getTarget(Entity entity) {
        return ScaleSystem.target(entity);
    }

    /** This mod's contribution to the entity's scale right now, mid-transition included. */
    public static float getCurrent(Entity entity) {
        return ScaleSystem.current(entity);
    }

    /** Every source set on the entity, id to factor; empty when none. */
    public static java.util.Map<ResourceLocation, Float> getSources(Entity entity) {
        return ScaleSystem.sources(entity);
    }

    /** "pehkui" or "attribute". */
    public static String backendName() {
        return ScaleSystem.backend().name();
    }

    /**
     * Makes a source stack on top of zones. Normally a zone holds a player at its own scale
     * overall, absorbing every other source (so a game shrinking a player to a board's scale and
     * the board's zone never multiply into something smaller). A source marked here is instead
     * multiplied on top: a player's personal choice of size still applies while a zone holds them.
     *
     * @param source the source id passed to {@link #setSource}
     */
    public static void stackOnZones(ResourceLocation source) {
        ScaleSystem.stackOnZones(source);
    }

    /**
     * Replaces the box used to check for room when a player grows, for mods whose players can
     * take bodies bigger than their hitbox (a transformation, say). The default is
     * {@link Entity#getBoundingBox()}.
     */
    public static void setBodyBox(java.util.function.Function<Entity, net.minecraft.world.phys.AABB> box) {
        ScaleSystem.bodyBox = box;
    }

    /** Adds a zone that scales players standing in it. See {@link ScaleZone}. */
    public static void registerZone(ScaleZone zone) {
        ScaleSystem.registerZone(zone);
    }
}
