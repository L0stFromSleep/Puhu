package net.lostfromsleep.puhu.fabric.client;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;

/**
 * A test harness, not a feature: with {@code -Dpuhu.renderProbe=true} it saves a screenshot every
 * few seconds after joining a world, so the renderers can be checked on a real client in CI or a
 * headless container. Does nothing at all without that property.
 */
public final class PuhuRenderProbe {

    private static final String PROPERTY = "puhu.renderProbe";

    private PuhuRenderProbe() {
    }

    public static void register() {
        if (!Boolean.getBoolean(PROPERTY)) return;

        ClientTickEvents.END_CLIENT_TICK.register(new ClientTickEvents.EndTick() {
            private int ticks;
            private int shots;

            @Override
            public void onEndTick(Minecraft client) {
                if (client.level == null || client.player == null) return;
                ticks++;
                // Clean frames for screenshots: no HUD, no tutorial toasts.
                client.options.hideGui = true;
                client.getToasts().clear();
                // Give the world a moment to arrive, then one shot every five seconds while the run lasts.
                if (ticks < 100 || ticks % 60 != 0 || shots >= 90) return;
                shots++;
                System.out.println("[PuhuRenderProbe] edge="
                        + net.lostfromsleep.puhu.scale.building.ScaledBuilding.edgeFor(client.player)
                        + " giant=" + net.lostfromsleep.puhu.scale.building.GiantBuilding.sizeFor(client.player)
                        + " hit=" + (client.hitResult == null ? "null" : client.hitResult.getType())
                        + " outlineDrawn=" + net.lostfromsleep.puhu.client.renderer.ScaledBuildHighlight.drewLastFrame());
                String name = "puhu-probe-" + shots + ".png";
                Screenshot.grab(client.gameDirectory, name, client.getMainRenderTarget(),
                        message -> System.out.println("[PuhuRenderProbe] " + name + ": " + message.getString()));
            }
        });
    }
}
