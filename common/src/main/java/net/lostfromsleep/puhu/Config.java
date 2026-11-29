package net.lostfromsleep.puhu;

import com.mojang.logging.LogUtils;
import dev.architectury.platform.Platform;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Server-owned settings, read from {@code config/puhu.properties}. NeoForge's {@code ModConfigSpec}
 * has no counterpart on the other loaders, so this is a plain key/value file written and read the
 * same way everywhere. Values a scaled player can toggle per world are game rules instead, in
 * {@link net.lostfromsleep.puhu.registry.GameRuleRegistry}.
 */
public final class Config {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String FILE = Puhu.MOD_ID + ".properties";

    public static boolean miniReplicaShrinksPlayers = true;
    public static int scaleTransitionTicks = 20;
    public static boolean scaleUsePehkui = true;
    public static boolean scaledMobPathfinding = true;
    public static double scaledPathfindingThreshold = 0.75;
    public static double grownPathfindingThreshold = 1.5;
    public static int grownPathfindingMaxUnit = 16;
    public static int scaledBuildingMaxEdge = 256;
    public static double giantBuildingThreshold = 1.5;
    public static int giantBuildingMaxSize = 16;
    public static boolean giantBlocksGrowPlayers = true;

    private Config() {
    }

    private record Entry(String key, String comment, String value) {
    }

    public static void load() {
        Path path = Platform.getConfigFolder().resolve(FILE);
        Map<String, String> read = new LinkedHashMap<>();
        if (Files.isRegularFile(path)) {
            try {
                for (String line : Files.readAllLines(path)) {
                    String trimmed = line.trim();
                    if (trimmed.isEmpty() || trimmed.startsWith("#")) continue;
                    int split = trimmed.indexOf('=');
                    if (split > 0) read.put(trimmed.substring(0, split).trim(), trimmed.substring(split + 1).trim());
                }
            } catch (IOException error) {
                LOGGER.error("[Puhu] Could not read {}; using defaults", path, error);
            }
        }

        miniReplicaShrinksPlayers = bool(read, "miniReplicaShrinksPlayers", miniReplicaShrinksPlayers);
        scaleTransitionTicks = integer(read, "scaleTransitionTicks", scaleTransitionTicks, 0, 200);
        scaleUsePehkui = bool(read, "scaleUsePehkui", scaleUsePehkui);
        scaledMobPathfinding = bool(read, "scaledMobPathfinding", scaledMobPathfinding);
        scaledPathfindingThreshold = real(read, "scaledPathfindingThreshold", scaledPathfindingThreshold, 0.01, 1.0);
        grownPathfindingThreshold = real(read, "grownPathfindingThreshold", grownPathfindingThreshold, 1.01, 1024.0);
        grownPathfindingMaxUnit = integer(read, "grownPathfindingMaxUnit", grownPathfindingMaxUnit, 2, 16);
        scaledBuildingMaxEdge = integer(read, "scaledBuildingMaxEdge", scaledBuildingMaxEdge, 2, 256);
        giantBuildingThreshold = real(read, "giantBuildingThreshold", giantBuildingThreshold, 1.01, 1024.0);
        giantBuildingMaxSize = integer(read, "giantBuildingMaxSize", giantBuildingMaxSize, 2, 16);
        giantBlocksGrowPlayers = bool(read, "giantBlocksGrowPlayers", giantBlocksGrowPlayers);

        write(path);
    }

    private static void write(Path path) {
        List<Entry> entries = new ArrayList<>();
        entries.add(new Entry("miniReplicaShrinksPlayers",
                "Whether standing on a mini replica shrinks a player to its scale (1/16 on a 1/16 replica), and leaving it grows them back. Growing back waits until there is room.",
                String.valueOf(miniReplicaShrinksPlayers)));
        entries.add(new Entry("scaleTransitionTicks",
                "Ticks a shrink or grow takes when standing on or leaving a scaled structure. 0-200.",
                String.valueOf(scaleTransitionTicks)));
        entries.add(new Entry("scaleUsePehkui",
                "Whether to scale entities through Pehkui when it is installed. Without Pehkui (or with this off) vanilla's scale attribute is used, which bottoms out at 1/16 and does not scale flight speed.",
                String.valueOf(scaleUsePehkui)));
        entries.add(new Entry("scaledMobPathfinding",
                "Whether mobs scaled well away from full size plan and follow paths at their own scale, so a 1/16 mob finds its way round a mini house and a 16x mob climbs giant blocks.",
                String.valueOf(scaledMobPathfinding)));
        entries.add(new Entry("scaledPathfindingThreshold",
                "How small a mob must be, as a fraction of full size, before it pathfinds at its own scale. 0.01-1.0.",
                String.valueOf(scaledPathfindingThreshold)));
        entries.add(new Entry("grownPathfindingThreshold",
                "How big a mob must be, as a multiple of full size, before it pathfinds at its own scale. 1.01-1024.",
                String.valueOf(grownPathfindingThreshold)));
        entries.add(new Entry("grownPathfindingMaxUnit",
                "The coarsest lattice a grown mob pathfinds on, in blocks per edge (a power of two). 2-16.",
                String.valueOf(grownPathfindingMaxUnit)));
        entries.add(new Entry("scaledBuildingMaxEdge",
                "The finest grid a scaled player builds in, as cells per block edge (a power of two). 2-256.",
                String.valueOf(scaledBuildingMaxEdge)));
        entries.add(new Entry("giantBuildingThreshold",
                "How big a player must be, as a multiple of full size, before they build and mine at giant scale. 1.01-1024.",
                String.valueOf(giantBuildingThreshold)));
        entries.add(new Entry("giantBuildingMaxSize",
                "The biggest giant block a grown player places, in blocks per edge (a power of two). 2-16.",
                String.valueOf(giantBuildingMaxSize)));
        entries.add(new Entry("giantBlocksGrowPlayers",
                "Whether standing on a giant block grows a player to its scale (16x on a 16x16x16 block), and leaving it shrinks them back. Growing only happens where there is room.",
                String.valueOf(giantBlocksGrowPlayers)));

        StringBuilder out = new StringBuilder("# Puhu configuration. Delete a line to restore its default.\n");
        for (Entry entry : entries) {
            out.append('\n').append("# ").append(entry.comment()).append('\n')
                    .append(entry.key()).append('=').append(entry.value()).append('\n');
        }
        try {
            Files.createDirectories(path.getParent());
            Files.writeString(path, out.toString());
        } catch (IOException error) {
            LOGGER.error("[Puhu] Could not write {}", path, error);
        }
    }

    private static boolean bool(Map<String, String> read, String key, boolean fallback) {
        String value = read.get(key);
        if (value == null) return fallback;
        if (value.equalsIgnoreCase("true")) return true;
        if (value.equalsIgnoreCase("false")) return false;
        LOGGER.warn("[Puhu] {} is not true or false; using {}", key, fallback);
        return fallback;
    }

    private static int integer(Map<String, String> read, String key, int fallback, int min, int max) {
        return (int) Math.round(real(read, key, fallback, min, max));
    }

    private static double real(Map<String, String> read, String key, double fallback, double min, double max) {
        String value = read.get(key);
        if (value == null) return fallback;
        double parsed;
        try {
            parsed = Double.parseDouble(value);
        } catch (NumberFormatException error) {
            LOGGER.warn("[Puhu] {} is not a number; using {}", key, fallback);
            return fallback;
        }
        if (parsed < min || parsed > max) {
            LOGGER.warn("[Puhu] {} must be between {} and {}; using {}", key, min, max, fallback);
            return fallback;
        }
        return parsed;
    }
}
