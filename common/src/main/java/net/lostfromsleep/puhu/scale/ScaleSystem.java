package net.lostfromsleep.puhu.scale;

import net.lostfromsleep.puhu.Compat;
import net.lostfromsleep.puhu.Ids;
import com.mojang.logging.LogUtils;
import net.lostfromsleep.puhu.Config;
import net.lostfromsleep.puhu.Puhu;
import net.lostfromsleep.puhu.api.ScaleZone;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import dev.architectury.event.events.common.LifecycleEvent;
import dev.architectury.platform.Platform;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

public final class ScaleSystem {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final ResourceLocation STEP_ASSIST =
            Ids.puhu("scale_zone_step");

    private static final List<ScaleZone> ZONES = new CopyOnWriteArrayList<>();
    // Sources a zone multiplies on top of its own scale instead of absorbing.
    private static final java.util.Set<ResourceLocation> ON_TOP = new java.util.concurrent.CopyOnWriteArraySet<>();

    public static void stackOnZones(ResourceLocation source) {
        ON_TOP.add(source);
    }
    private static final Set<Entity> ANIMATING = Collections.newSetFromMap(new WeakHashMap<>());

    private static ScaleBackend backend;
    private static ScaleBackend fallback;

    private ScaleSystem() {
    }

    // A player's own size, kept on top of zones.
    public static final ResourceLocation COMMAND = Ids.puhu("command");

    public static void init() {
        stackOnZones(COMMAND);
        registerZone(new MiniReplicaScaleZone());
        registerZone(new GiantScaleZone());
        // Pehkui reads its scale types while mods are still being built in parallel, so ours goes
        // in once setup runs - still well before any world loads.
        LifecycleEvent.SETUP.register(ScaleSystem::registerPehkui);
    }

    private static void registerPehkui() {
        if (!Platform.isModLoaded("pehkui")) return;
        try {
            PehkuiScaleBackend.register();
        } catch (Throwable error) {
            LOGGER.error("[Scale] Pehkui is installed but its API refused our scale type; using the vanilla attribute", error);
        }
    }

    private static Boolean pehkui;

    public static boolean pehkuiLoaded() {
        if (pehkui == null) pehkui = Platform.isModLoaded("pehkui") && PehkuiScaleBackend.registered();
        return pehkui;
    }

    public static float externalWidthScale(Entity entity) {
        return pehkuiLoaded() ? PehkuiScaleBackend.widthScale(entity) : 1.0f;
    }

    public static float externalMotionScale(Entity entity) {
        return pehkuiLoaded() ? PehkuiScaleBackend.motionScale(entity) : 1.0f;
    }

    public static ScaleBackend backend() {
        if (backend == null) {
            fallback = new AttributeScaleBackend();
            backend = Config.scaleUsePehkui && Platform.isModLoaded("pehkui") && PehkuiScaleBackend.registered()
                    ? new PehkuiScaleBackend() : fallback;
            LOGGER.info("[Scale] scaling entities through {}", backend.name());
        }
        return backend;
    }

    public static void registerZone(ScaleZone zone) {
        ZONES.removeIf(existing -> existing.id().equals(zone.id()));
        ZONES.add(zone);
    }

    public static void set(Entity entity, ResourceLocation source, float factor, int ticks) {
        ScaleState state = ScaleAttachments.get(entity);
        if (Math.abs(factor - 1.0f) < 1.0e-6f) state.sources.remove(source);
        else state.sources.put(source, factor);
        push(entity, state, ticks);
    }

    public static void clear(Entity entity, ResourceLocation source, int ticks) {
        if (!ScaleAttachments.has(entity)) return;
        ScaleState state = ScaleAttachments.get(entity);
        if (state.sources.remove(source) != null) push(entity, state, ticks);
    }

    public static float factor(Entity entity, ResourceLocation source) {
        if (!ScaleAttachments.has(entity)) return 1.0f;
        return ScaleAttachments.get(entity).sources.getOrDefault(source, 1.0f);
    }

    public static float target(Entity entity) {
        if (!ScaleAttachments.has(entity)) return 1.0f;
        return clamp(ScaleAttachments.get(entity).product());
    }

    public static java.util.Map<ResourceLocation, Float> sources(Entity entity) {
        if (!ScaleAttachments.has(entity)) return java.util.Map.of();
        return java.util.Map.copyOf(ScaleAttachments.get(entity).sources);
    }

    public static List<String> describe(ServerPlayer player) {
        ScaleBackend active = backend();
        List<String> lines = new ArrayList<>();
        lines.add(String.format("Body scale %.4f (1/%.1f) through %s; ours %.4f now, %.4f target",
                active.total(player), 1.0f / Math.max(1.0e-6f, active.total(player)), active.name(),
                active.current(player), target(player)));
        float ours = Math.max(1.0e-6f, active.current(player));
        if (Math.abs(active.total(player) / ours - 1.0f) > 1.0e-3f) {
            lines.add(String.format("  x%.4f of that comes from outside this mod (Pehkui /scale, another mod)",
                    active.total(player) / ours));
        }
        sources(player).forEach((id, factor) -> lines.add(String.format("  source %s: %.4f (1/%.1f)", id, factor, 1.0f / factor)));
        for (ScaleZone zone : ZONES) {
            ScaleZone.Hold hold = zone.check(player, true);
            if (hold != null) {
                lines.add(String.format("  under you: %s at %.4f (1/%.1f), step %.4f", zone.id(), hold.scale(),
                        1.0f / hold.scale(), hold.stepHeight()));
            }
        }
        lines.add(String.format("  box %.4f x %.4f, step %.4f, may fly %s",
                player.getBbWidth(), player.getBbHeight(), Compat.stepHeight(player), player.getAbilities().mayfly));
        return lines;
    }

    public static float current(Entity entity) {
        return backend().current(entity);
    }

    private static float clamp(float scale) {
        ScaleBackend active = backend();
        return Mth.clamp(scale, active.minScale(), active.maxScale());
    }

    private static void push(Entity entity, ScaleState state, int ticks) {
        float target = clamp(state.product());
        state.applied = target;
        backend().apply(entity, target, ticks);
    }

    static void animate(Entity entity) {
        ANIMATING.add(entity);
    }

    public static void tickTransitions() {
        if (ANIMATING.isEmpty()) return;
        for (Entity entity : new ArrayList<>(ANIMATING)) {
            if (entity.isRemoved() || !backend().tickTransition(entity)) ANIMATING.remove(entity);
        }
    }

    public static void reconcile(Entity entity) {
        ScaleBackend active = backend();
        if (fallback != active) fallback.strip(entity);
        if (!ScaleAttachments.has(entity)) return;

        ScaleState state = ScaleAttachments.get(entity);
        float target = clamp(state.product());
        if (Math.abs(active.target(entity) - target) > 1.0e-4f) {
            state.applied = target;
            active.apply(entity, target, 0);
        }
    }

    public static void tickZones(ServerPlayer player) {
        boolean spectating = player.gameMode.getGameModeForPlayer() == GameType.SPECTATOR;
        ScaleState state = ScaleAttachments.has(player)
                ? ScaleAttachments.get(player) : null;
        float step = 0.0f;

        for (ScaleZone zone : ZONES) {
            boolean held = state != null && state.has(zone.id());
            ScaleZone.Hold hold = spectating ? null : zone.check(player, held);

            // A zone holds the player at its scale overall: a small zone only ever shrinks, a big one only grows.
            float wanted = hold == null ? 1.0f : towards(hold.scale(), hold.scale() / otherScale(player, zone.id()));
            if (hold != null && Math.abs(wanted - 1.0f) > 1.0e-4f) {
                float now = held ? factor(player, zone.id()) : 1.0f;
                boolean change = !held || Math.abs(now - wanted) > 1.0e-5f;
                // Growing into a wall is worse than not growing at all.
                if (change && wanted > now && !roomFor(player, wanted / now)) change = false;
                if (change) {
                    set(player, zone.id(), wanted, Config.scaleTransitionTicks);
                    state = ScaleAttachments.get(player);
                }
                if (held || change) {
                    if (current(player) > target(player) * 1.001f) state.zoneLanding = true;
                    step = Math.max(step, hold.stepHeight());
                }
            } else if (held && (spectating || hold != null && alreadyThere(player, zone.id(), hold.scale())
                    || roomToGrow(player, factor(player, zone.id())) || stepOutToGrow(player, factor(player, zone.id())))) {
                clear(player, zone.id(), Config.scaleTransitionTicks);
            }
        }
        // A drop that was short at the old size is deadly at the new one: no fall damage till landing.
        if (state != null && state.zoneLanding) {
            player.resetFallDistance();
            if (Compat.onGround(player) && current(player) <= target(player) * 1.001f) state.zoneLanding = false;
        }
        assistStep(player, step);
    }

    // Everything but this zone: other sources, and scaling from outside this mod.
    private static float otherScale(ServerPlayer player, ResourceLocation zone) {
        float others = 1.0f;
        if (ScaleAttachments.has(player)) {
            for (var entry : ScaleAttachments.get(player).sources.entrySet()) {
                if (!entry.getKey().equals(zone) && !ON_TOP.contains(entry.getKey())) others *= entry.getValue();
            }
        }
        return Math.max(1.0e-6f, others * outside(player));
    }

    private static float sourcesWithout(ServerPlayer player, ResourceLocation zone) {
        float product = 1.0f;
        if (ScaleAttachments.has(player)) {
            for (var entry : ScaleAttachments.get(player).sources.entrySet()) {
                if (!entry.getKey().equals(zone) && !ON_TOP.contains(entry.getKey())) product *= entry.getValue();
            }
        }
        return product;
    }

    // Scaling from outside this mod, measured only when ours is at rest: mid-transition it wobbles.
    private static float outside(ServerPlayer player) {
        ScaleBackend active = backend();
        ScaleState state = ScaleAttachments.get(player);
        float ours = active.current(player);
        if (Math.abs(ours - active.target(player)) <= 1.0e-4f * Math.max(ours, 1.0e-4f)) {
            float measured = active.total(player) / Math.max(1.0e-6f, ours);
            // Snap noise to 1 so float error never reads as a real outside scale.
            state.outside = Math.abs(measured - 1.0f) < 1.0e-3f ? 1.0f : measured;
        }
        return state.outside;
    }

    private static float towards(float zoneScale, float ratio) {
        if (zoneScale < 1.0f) return Math.min(1.0f, ratio);
        if (zoneScale > 1.0f) return Math.max(1.0f, ratio);
        return 1.0f;
    }

    // Other sources already hold the player at least as far as the zone would.
    private static boolean alreadyThere(ServerPlayer player, ResourceLocation zone, float zoneScale) {
        float others = sourcesWithout(player, zone);
        return zoneScale < 1.0f ? others <= zoneScale * 1.001f : others >= zoneScale * 0.999f;
    }

    // Never grow a player into walls.
    private static boolean roomToGrow(ServerPlayer player, float zoneFactor) {
        if (zoneFactor >= 1.0f) return true;
        float now = Math.max(1.0e-4f, current(player));
        float after = clamp(target(player) / zoneFactor);
        return roomFor(player, after / now);
    }

    public static java.util.function.Function<net.minecraft.world.entity.Entity, AABB> bodyBox = net.minecraft.world.entity.Entity::getBoundingBox;

    // Whether the body, grown by ratio about its feet, fits where it stands.
    private static boolean roomFor(ServerPlayer player, double ratio) {
        if (ratio <= 1.0) return true;
        AABB box = bodyBox.apply(player);
        double halfWidth = box.getXsize() * ratio / 2.0;
        double height = box.getYsize() * ratio;
        double cx = (box.minX + box.maxX) / 2.0;
        double cz = (box.minZ + box.maxZ) / 2.0;
        AABB grown = new AABB(cx - halfWidth, box.minY, cz - halfWidth, cx + halfWidth, box.minY + height, cz + halfWidth)
                .deflate(1.0e-3);
        return Compat.levelOf(player).noCollision(player, grown);
    }

    // No room to grow where a shrunk player stands: set them down at the nearest spot with room.
    private static boolean stepOutToGrow(ServerPlayer player, float zoneFactor) {
        float now = Math.max(1.0e-4f, current(player));
        float after = clamp(target(player) / zoneFactor);
        AABB box = bodyBox.apply(player);
        double width = box.getXsize() * after / now;
        double height = box.getYsize() * after / now;
        net.minecraft.core.BlockPos feet = player.blockPosition();
        double best = Double.MAX_VALUE;
        net.minecraft.world.phys.Vec3 spot = null;
        for (int dx = -3; dx <= 3; dx++) {
            for (int dz = -3; dz <= 3; dz++) {
                for (int dy = -1; dy <= 2; dy++) {
                    net.minecraft.core.BlockPos ground = feet.offset(dx, dy - 1, dz);
                    if (!Compat.levelOf(player).getBlockState(ground).isFaceSturdy(Compat.levelOf(player), ground, net.minecraft.core.Direction.UP)) continue;
                    double x = ground.getX() + 0.5;
                    double y = ground.getY() + 1.0;
                    double z = ground.getZ() + 0.5;
                    AABB grown = new AABB(x - width / 2, y, z - width / 2, x + width / 2, y + height, z + width / 2).deflate(1.0e-3);
                    if (!Compat.levelOf(player).noCollision(player, grown)) continue;
                    double distance = player.distanceToSqr(x, y, z);
                    if (distance < best) {
                        best = distance;
                        spot = new net.minecraft.world.phys.Vec3(x, y, z);
                    }
                }
            }
        }
        if (spot == null) return false;
        player.teleportTo(spot.x, spot.y, spot.z);
        player.resetFallDistance();
        return true;
    }

//? if >=1.20.5 {
    private static void assistStep(LivingEntity living, float wanted) {
        AttributeInstance instance = living.getAttribute(Attributes.STEP_HEIGHT);
        if (instance == null) return;

        AttributeModifier existing = instance.getModifier(STEP_ASSIST);
        if (wanted <= 0.0f) {
            if (existing != null) instance.removeModifier(STEP_ASSIST);
            return;
        }

        double added = existing == null ? 0.0 : existing.amount();
        double sensitivity = Math.max(1.0e-4, backend().stepSensitivity(living));
        double next = Math.max(0.0, added + (wanted - Compat.stepHeight(living)) / sensitivity);
        if (Math.abs(next - added) < 1.0e-5) return;

        if (next <= 0.0) instance.removeModifier(STEP_ASSIST);
        else instance.addOrUpdateTransientModifier(new AttributeModifier(STEP_ASSIST, next, AttributeModifier.Operation.ADD_VALUE));
    }
//?} else {
/*    private static void assistStep(LivingEntity living, float wanted) {
        // No step height attribute before 1.20.5: the field is the only lever.
        if (wanted > 0.0f) Compat.setStepHeight(living, Math.max(Compat.stepHeight(living), wanted));
    }
*/
//?}
}
