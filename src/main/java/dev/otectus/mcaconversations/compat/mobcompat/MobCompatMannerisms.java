package dev.otectus.mcaconversations.compat.mobcompat;

import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.compat.McaCompat;
import dev.otectus.mcaconversations.locale.VariantPools;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

/**
 * Wraps selected non-species dialogue lines in subtle, localized, register-aware species
 * mannerisms ({@code mcaconversations.mannerism.<species>.<casual|guarded>/N}) so MobCompat NPCs
 * preserve their distinctive vocal tics even when speaking shared MCA or Conversations prose.
 *
 * <p>Skips lines already authored in species voice, baby/toddler lines, and suppresses
 * consecutive wrapping per speaker so dialogue cadence stays flavorful without feeling repetitive.
 */
public final class MobCompatMannerisms {

    private static final int MAX_TRACKED_SPEAKERS = 1024;
    private static final Map<UUID, Boolean> LAST_WRAPPED = Collections.synchronizedMap(
            new LinkedHashMap<>(128, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<UUID, Boolean> eldest) {
                    return size() > MAX_TRACKED_SPEAKERS;
                }
            });

    private MobCompatMannerisms() {
    }

    /** Live helper: conditionally wraps {@code pinnedLine} for a MobCompat villager entity. */
    public static Component maybeWrap(Component pinnedLine, Entity villager, ServerPlayer player,
                                      String rawPhraseKey, boolean solemnOrGuarded) {
        if (pinnedLine == null || villager == null || !McaConversationsConfig.mobCompatMannerismsEnabled()) {
            return pinnedLine;
        }
        if (McaCompat.isBaby(villager) || "toddler".equals(McaCompat.getAgeGroup(villager).orElse(""))) {
            return pinnedLine;
        }
        Optional<MobCompatProfile> opt = MobCompatResolver.profileOf(villager);
        if (opt.isEmpty()) {
            return pinnedLine;
        }
        UUID id = villager.getUUID();
        if (Boolean.TRUE.equals(LAST_WRAPPED.get(id))) {
            LAST_WRAPPED.put(id, false);
            return pinnedLine;
        }
        long now = villager.level() == null ? 0L : villager.level().getGameTime();
        long seed = id.getMostSignificantBits()
                ^ Long.rotateLeft(id.getLeastSignificantBits(), 19)
                ^ (player == null ? 0L : player.getUUID().getMostSignificantBits())
                ^ (now * 0x9E3779B97F4A7C15L)
                ^ (rawPhraseKey == null ? 0L : rawPhraseKey.hashCode());
        Component wrapped = apply(pinnedLine, opt.get(), rawPhraseKey, solemnOrGuarded, seed, VariantPools::poolSize);
        if (wrapped != pinnedLine) {
            LAST_WRAPPED.put(id, true);
        }
        return wrapped;
    }

    /** Pure mannerism wrapper for deterministic testing and zero-world callers. */
    public static Component apply(Component pinnedLine, MobCompatProfile profile, String rawPhraseKey,
                                  boolean solemnOrGuarded, long seed, Function<String, Integer> poolSize) {
        if (pinnedLine == null || profile == null || poolSize == null) {
            return pinnedLine;
        }
        if (!(pinnedLine.getContents() instanceof TranslatableContents contents)) {
            return pinnedLine;
        }
        String contentKey = contents.getKey();
        if (shouldSkipKey(contentKey) || shouldSkipKey(rawPhraseKey)) {
            return pinnedLine;
        }

        MobCompatTendencies.Tendency tendency = MobCompatTendencies.of(profile);
        double prob = tendency.mannerismProbability();
        if (prob <= 0.0D) {
            return pinnedLine;
        }

        long mixed = mix64(seed);
        double unit = (mixed >>> 11) * 0x1.0p-53;
        if (unit >= prob) {
            return pinnedLine;
        }

        String register = (solemnOrGuarded || tendency.solemnDefault()) ? "guarded" : "casual";
        String baseKey = "mcaconversations.mannerism." + profile.species().id() + "." + register;
        int size = poolSize.apply(baseKey);
        if (size <= 0) {
            baseKey = "mcaconversations.mannerism." + profile.species().id() + ".casual";
            size = poolSize.apply(baseKey);
        }
        if (size <= 0) {
            return pinnedLine;
        }
        int idx = 1 + Math.floorMod(mix64(mixed ^ 0x517CC1B727220A95L), size);
        return Component.translatable(baseKey + "/" + idx, pinnedLine).setStyle(pinnedLine.getStyle());
    }

    static boolean shouldSkipKey(String key) {
        if (key == null || key.isEmpty()) {
            return false;
        }
        String norm = key.toLowerCase(Locale.ROOT);
        return norm.contains("mobcompat")
                || norm.contains("mcamobcompat")
                || norm.contains("babble")
                || norm.contains(".baby")
                || norm.contains(".toddler")
                || norm.startsWith("mcaconversations.mannerism.");
    }

    private static long mix64(long z) {
        z += 0x9E3779B97F4A7C15L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    /** Clears per-speaker suppression state on server stop or test cleanup. */
    public static void reset() {
        LAST_WRAPPED.clear();
    }
}
