package dev.otectus.mcaconversations.scene;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.chat.ChatModeSession;
import dev.otectus.mcaconversations.compat.McaCompat;
import dev.otectus.mcaconversations.history.History;
import dev.otectus.mcaconversations.history.PairHistory;
import dev.otectus.mcaconversations.social.CanonicalActorIds;
import dev.otectus.mcaconversations.social.initiative.SocialInitiativeEngine;
import dev.otectus.mcaconversations.social.journal.SocialJournalService;
import dev.otectus.mcaconversations.social.journal.SocialLifeSavedData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The single place that decides whether a villager may open a conversation (spec §11.2), and
 * coordinates shared per-recipient cooldowns across unsolicited ambient greetings and initiatives
 * so crowded villages never produce a chorus of interruptions.
 */
public final class InitiativeGate {

    public static final long COOLDOWN_TICKS = 300L;

    /** The configured per-pair cooldown, falling back to {@link #COOLDOWN_TICKS} before the world is up. */
    public static long cooldownTicks() {
        return McaConversationsConfig.initiativeCooldownTicks();
    }

    /** Shared per-recipient interval between ordinary unsolicited calls from any villager. */
    public static long sharedPlayerCooldownTicks() {
        return McaConversationsConfig.ambientPlayerCooldownTicks();
    }

    private static final int MAX_TRACKED_PAIRS = 8192;
    private static final int MAX_TRACKED_PLAYERS = 1024;

    /** (villager, player) -> the game tick an initiative last landed (bounded LRU). */
    private static final Map<String, Long> LAST_INITIATIVE = Collections.synchronizedMap(
            new LinkedHashMap<>(128, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Long> eldest) {
                    return size() > MAX_TRACKED_PAIRS;
                }
            });

    /** player -> the game tick ANY ordinary unsolicited line last landed for this recipient. */
    private static final Map<UUID, Long> LAST_PLAYER_AMBIENT = Collections.synchronizedMap(
            new LinkedHashMap<>(64, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<UUID, Long> eldest) {
                    return size() > MAX_TRACKED_PLAYERS;
                }
            });

    /** player -> last villager UUID that spoke unsolicited, for fair crowd rotation. */
    private static final Map<UUID, UUID> LAST_SPEAKER = Collections.synchronizedMap(
            new LinkedHashMap<>(64, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<UUID, UUID> eldest) {
                    return size() > MAX_TRACKED_PLAYERS;
                }
            });

    /** Bounded per-player diagnostic trace for {@code /conversations attention inspect} and {@code /conversations quiet}. */
    public record TraceEntry(
            long gameTick,
            String source,
            String purpose,
            String speakerShortId,
            boolean permitted,
            boolean quietSuppressed,
            String outcome,
            String reason) {
    }

    private static final Map<UUID, TraceEntry> LAST_TRACE = Collections.synchronizedMap(
            new LinkedHashMap<>(64, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<UUID, TraceEntry> eldest) {
                    return size() > MAX_TRACKED_PLAYERS;
                }
            });

    private InitiativeGate() {
    }

    public static Optional<TraceEntry> lastTrace(UUID playerId) {
        return playerId == null ? Optional.empty() : Optional.ofNullable(LAST_TRACE.get(playerId));
    }

    public static void recordTrace(UUID playerId, long tick, String source, String purpose,
                                   boolean permitted, String reason) {
        String r = reason == null ? "" : reason;
        recordTrace(
                playerId,
                tick,
                source,
                purpose,
                null,
                permitted,
                r.contains("quiet"),
                permitted ? ("delivered".equalsIgnoreCase(r) ? "DELIVERED" : "PERMITTED")
                        : (r.startsWith("dropped") ? "DROPPED" : "SUPPRESSED"),
                r);
    }

    public static void recordTrace(UUID playerId, long tick, String source, String purpose,
                                   UUID canonicalSpeakerId, boolean permitted, boolean quietSuppressed,
                                   String outcome, String reason) {
        if (playerId != null) {
            String shortSpeaker = canonicalSpeakerId == null ? ""
                    : canonicalSpeakerId.toString().substring(0, 8);
            LAST_TRACE.put(playerId, new TraceEntry(
                    tick,
                    source == null ? "" : source,
                    purpose == null ? "" : purpose,
                    shortSpeaker,
                    permitted,
                    quietSuppressed,
                    outcome == null ? "" : outcome,
                    reason == null ? "" : reason));
        }
    }

    /**
     * Whether {@code villager} may open {@code purpose} with {@code player} right now.
     */
    public static Decision decide(Entity villager, ServerPlayer player, ScenePurpose purpose,
                                  boolean concernsBusyState, Weight weight, long today, long now) {
        if (villager == null || player == null || purpose == null) {
            return Decision.refuse("no villager, player or purpose");
        }
        if (!purpose.isInitiative()) {
            return Decision.permit();
        }
        if (purpose != ScenePurpose.ACUTE && !McaConversationsConfig.enableSocialInitiative()) {
            return Decision.refuse("social initiative is disabled");
        }
        double packMult = packInitiativeMultiplier(player.getServer());
        if (purpose != ScenePurpose.ACUTE && packMult <= 0.0D) {
            return Decision.refuse("pack policy disabled social initiative");
        }
        int baseCap = dailyCap();
        int dailyCap = packMult == 1.0D ? baseCap : Math.max(0, (int) Math.round(baseCap * packMult));
        if (dailyCap <= 0) {
            return Decision.refuse("villager initiative is switched off");
        }
        if (isMuted(villager, player, now)) {
            return Decision.refuse("this pairing was asked to stop talking");
        }
        if (purpose != ScenePurpose.ACUTE && isQuietSuppressed(villager, player)) {
            return Decision.refuse("player quiet preferences suppress unsolicited speech");
        }
        if (McaConversationsConfig.romanticExpansionQuietDuringPairedActivity()
                && dev.otectus.mcaconversations.compat.RomanticExpansion.isPlayerInPairedActivity(player)) {
            return Decision.refuse("player is in a paired romantic activity");
        }
        if (purpose != ScenePurpose.ACUTE && !isPlayerAvailableForUnsolicited(player)) {
            return Decision.refuse("player is busy, in a screen, sleeping, or in combat");
        }
        BusyState busy = BusyState.of(villager, player.getUUID());
        if (busy.isBusy() && busy.suppresses(purpose) && !concernsBusyState) {
            return Decision.refuse("villager is " + busy.key());
        }
        if (purpose != ScenePurpose.ACUTE && isPlayerOnSharedCooldown(player.getUUID(), now)) {
            return Decision.refuse("another villager spoke to this player moments ago");
        }
        if (onCooldown(villager, player, now)) {
            return Decision.refuse("spoke to this player moments ago");
        }
        if (weight == Weight.FULL && purpose.countsAgainstDailyCap()
                && initiativesToday(villager, player, today) >= dailyCap) {
            return Decision.refuse("daily initiative budget already spent");
        }
        return Decision.permit();
    }

    /** Records that an initiative or ambient greeting actually landed. */
    public static void record(Entity villager, ServerPlayer player, ScenePurpose purpose,
                              Weight weight, long today, long now) {
        if (villager == null || player == null || purpose == null || !purpose.isInitiative()) {
            return;
        }
        touch(villager, player, now);
        recordPlayerAmbient(player.getUUID(), CanonicalActorIds.of(villager), now);
        if (weight == Weight.FULL && purpose.countsAgainstDailyCap()) {
            try {
                History.recordInitiative(villager, player, today);
            } catch (Throwable t) {
                McaConversations.LOGGER.debug("initiative record failed; ignoring", t);
            }
        }
    }

    /** True when the recipient already heard an unsolicited line inside {@code ambientPlayerCooldownTicks}. */
    public static boolean isPlayerOnSharedCooldown(UUID playerId, long now) {
        if (playerId == null) {
            return false;
        }
        long shared = sharedPlayerCooldownTicks();
        if (shared <= 0L) {
            return false;
        }
        Long last = LAST_PLAYER_AMBIENT.get(playerId);
        return last != null && now >= last && (now - last) < shared;
    }

    public static void recordPlayerAmbient(UUID playerId, UUID speakerId, long now) {
        if (playerId != null) {
            LAST_PLAYER_AMBIENT.put(playerId, now);
            if (speakerId != null) {
                LAST_SPEAKER.put(playerId, speakerId);
            }
        }
    }

    public static Optional<UUID> lastSpeakerFor(UUID playerId) {
        return playerId == null ? Optional.empty() : Optional.ofNullable(LAST_SPEAKER.get(playerId));
    }

    public static Optional<Long> lastPlayerAmbientTick(UUID playerId) {
        return playerId == null ? Optional.empty() : Optional.ofNullable(LAST_PLAYER_AMBIENT.get(playerId));
    }

    public static long sharedCooldownRemainingTicks(UUID playerId, long now) {
        if (playerId == null) {
            return 0L;
        }
        Long last = LAST_PLAYER_AMBIENT.get(playerId);
        if (last == null || now < last) {
            return 0L;
        }
        return Math.max(0L, sharedPlayerCooldownTicks() - (now - last));
    }

    public static boolean isQuietSuppressedFor(Entity villager, ServerPlayer player) {
        return isQuietSuppressed(villager, player);
    }

    public static void clearPlayer(UUID playerId) {
        if (playerId == null) {
            return;
        }
        LAST_PLAYER_AMBIENT.remove(playerId);
        LAST_SPEAKER.remove(playerId);
        LAST_TRACE.remove(playerId);
    }

    public static Optional<ScenePurpose> mostImportant(Iterable<ScenePurpose> candidates) {
        if (candidates == null) {
            return Optional.empty();
        }
        ScenePurpose best = null;
        for (ScenePurpose purpose : candidates) {
            if (purpose == null || !purpose.isInitiative()) {
                continue;
            }
            if (best == null || COMPARATOR.compare(purpose, best) < 0) {
                best = purpose;
            }
        }
        return Optional.ofNullable(best);
    }

    private static final Comparator<ScenePurpose> COMPARATOR =
            Comparator.comparingInt(ScenePurpose::interruptionCost)
                    .thenComparingInt(Enum::ordinal);

    public enum Weight {
        /** One line, no page, no budget. */
        BARK,
        /** A full initiative. Spends the day's allowance. */
        FULL
    }

    /** Clears every remembered real-time cooldown (server stop and tests). */
    public static void reset() {
        LAST_INITIATIVE.clear();
        LAST_PLAYER_AMBIENT.clear();
        LAST_SPEAKER.clear();
        LAST_TRACE.clear();
    }

    /** Test seam: forgets every real-time cooldown. */
    public static void clearCooldownsForTesting() {
        reset();
    }

    /** Test seam: the cooldown state for one pair, in ticks, when one is held. */
    public static Optional<Long> lastInitiativeTick(Entity villager, ServerPlayer player) {
        return Optional.ofNullable(LAST_INITIATIVE.get(key(villager, player)));
    }

    // --- The individual rules ---------------------------------------------------------------------

    private static int dailyCap() {
        return McaConversationsConfig.maxInitiativesPerVillagerPlayerDay();
    }

    private static double packInitiativeMultiplier(net.minecraft.server.MinecraftServer server) {
        var providers = dev.otectus.mcaconversations.api.v1.spi.SocialExtensionRegistry
                .instance().packPolicyProviders();
        if (providers.isEmpty() || server == null) {
            return 1.0D;
        }
        double mult = 1.0D;
        for (var provider : providers) {
            try {
                var policy = provider.resolvePolicy(server);
                if (policy != null && policy.socialInitiativeMultiplier().isPresent()) {
                    mult *= Math.max(0.0D, Math.min(4.0D, policy.socialInitiativeMultiplier().get()));
                }
            } catch (Throwable ignored) {
            }
        }
        return mult;
    }

    private static boolean isMuted(Entity villager, ServerPlayer player, long now) {
        try {
            ChatModeSession.Session session = ChatModeSession.peek(player.getUUID());
            return session != null && session.isMuted(villager.getUUID(), now);
        } catch (Throwable t) {
            return true;
        }
    }

    private static boolean isQuietSuppressed(Entity villager, ServerPlayer player) {
        try {
            if (player.getServer() == null) {
                return false;
            }
            var quiet = SocialLifeSavedData.get(player.getServer()).quietPreferences().get(player.getUUID());
            UUID canonicalId = SocialJournalService.resolveCanonicalCharacterId(villager);
            Optional<String> settlement = McaCompat.getHomeVillageName(villager).filter(s -> !s.isBlank());
            long dayTime = player.level() == null ? 0L : Math.floorMod(player.level().getDayTime(), 24000L);
            boolean nightQuiet = dayTime >= 13000L && dayTime < 23000L;
            return quiet.isSuppressedFor(canonicalId, settlement, nightQuiet)
                    || quiet.isSuppressedFor(villager.getUUID(), settlement, nightQuiet);
        } catch (Throwable t) {
            return false;
        }
    }

    private static boolean isPlayerAvailableForUnsolicited(ServerPlayer player) {
        try {
            return SocialInitiativeEngine.isPlayerSafeAndAvailable(player);
        } catch (Throwable t) {
            return true;
        }
    }

    private static boolean onCooldown(Entity villager, ServerPlayer player, long now) {
        Long last = LAST_INITIATIVE.get(key(villager, player));
        return last != null && now - last < cooldownTicks() && now >= last;
    }

    private static int initiativesToday(Entity villager, ServerPlayer player, long today) {
        try {
            return History.of(villager)
                    .flatMap(history -> history.peekPair(player.getUUID()))
                    .map(PairHistory::recency)
                    .map(recency -> recency.initiativesOn(today))
                    .orElse(0);
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("initiative budget read failed; assuming spent", t);
            return Integer.MAX_VALUE;
        }
    }

    private static void touch(Entity villager, ServerPlayer player, long now) {
        LAST_INITIATIVE.put(key(villager, player), now);
    }

    private static String key(Entity villager, ServerPlayer player) {
        return (villager == null ? "?" : CanonicalActorIds.of(villager).toString()) + "/"
                + (player == null ? "?" : player.getUUID().toString());
    }

    public record Decision(boolean allowed, String reason) {

        private static final Decision PERMITTED = new Decision(true, "");

        public static Decision permit() {
            return PERMITTED;
        }

        public static Decision refuse(String reason) {
            return new Decision(false, reason == null ? "" : reason);
        }

        public boolean refused() {
            return !allowed;
        }
    }
}
