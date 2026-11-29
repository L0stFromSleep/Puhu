package net.lostfromsleep.puhu.registry;

import net.minecraft.world.level.GameRules;

// Whether a scaled player's block break/place size follows their own scale, per world rather
// than per server: a gamerule so it shows up in /gamerule and the world's own game rule screen.
public final class GameRuleRegistry {

    /** Whether a shrunk player places and mines at cell scale instead of full-size blocks. */
    public static final GameRules.Key<GameRules.BooleanValue> SCALED_BUILDING =
            GameRules.register("puhuScaledBuilding", GameRules.Category.PLAYER, GameRules.BooleanValue.create(true));

    /** Whether a grown player places and mines at giant-block scale instead of full-size blocks. */
    public static final GameRules.Key<GameRules.BooleanValue> GIANT_BUILDING =
            GameRules.register("puhuGiantBuilding", GameRules.Category.PLAYER, GameRules.BooleanValue.create(true));

    private GameRuleRegistry() {
    }

    // Touching this class is enough to run the registrations above; call once, before any level
    // loads, so the rules exist when the first world reads its defaults.
    public static void init() {
    }
}
