package dev.otectus.mcaconversations.social.initiative;

import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.api.v1.model.EmotionalStateView;
import dev.otectus.mcaconversations.compat.McaCompat;
import dev.otectus.mcaconversations.conversation.ConversationPresence;
import dev.otectus.mcaconversations.identity.Identity;
import dev.otectus.mcaconversations.social.emotion.EmotionEngine;
import dev.otectus.mcaconversations.social.emotion.EmotionalState;
import dev.otectus.mcaconversations.social.invitation.PlayerQuietPreferences;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.AABB;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Bounded, non-intrusive NPC social initiative evaluator. Never interrupts combat, danger, open
 * UI/crafting, or ongoing conversations, and applies zero relationship penalty when declined.
 */
public final class SocialInitiativeEngine {

    public enum InitiativeReason {
        FRIENDLY_GREETING,
        WELCOME_BACK_ABSENCE,
        APPRECIATION,
        SHARE_NEWS,
        EXPRESS_CONCERN,
        CELEBRATION,
        INVITATION_OFFER,
        ASK_ADVICE,
        INTRODUCTION
    }

    public enum PlayerDecision {
        ACCEPT,
        POSTPONE,
        DECLINE,
        IGNORE
    }

    public record InitiativeOpportunity(
            UUID villagerId,
            UUID playerId,
            InitiativeReason reason,
            String promptKey,
            float priorityScore,
            long proposedTick) {
    }

    public static final long PENDING_OFFER_TTL_TICKS = 2_400L;
    private static final int MAX_TRACKED_PLAYERS = 512;
    private static final int MAX_VILLAGERS_PER_PLAYER = 128;
    private static final long POSTPONE_COOLDOWN_TICKS = 1_200L;
    private static final long DECLINE_COOLDOWN_TICKS = 6_000L;
    private static final long IGNORE_COOLDOWN_TICKS = 2_400L;
    private static final long COMBAT_QUIET_TICKS = 200L;

    private static final Object STATE_LOCK = new Object();

    private static final Map<UUID, Map<UUID, Long>> COOLDOWN_UNTIL_BY_PLAYER =
            newBoundedPlayerMap();

    private static final Map<UUID, Map<UUID, DailyCount>> DAILY_COUNTS_BY_PLAYER =
            newBoundedPlayerMap();

    private static final Map<UUID, Map<UUID, Long>> PENDING_OFFERS_BY_PLAYER =
            newBoundedPlayerMap();

    private static final Map<UUID, Long> PLAYER_LAST_INITIATIVE =
            new LinkedHashMap<>(64, 0.75F, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<UUID, Long> eldest) {
                    return size() > MAX_TRACKED_PLAYERS;
                }
            };

    private static <V> Map<UUID, Map<UUID, V>> newBoundedPlayerMap() {
        return new LinkedHashMap<>(64, 0.75F, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<UUID, Map<UUID, V>> eldest) {
                return size() > MAX_TRACKED_PLAYERS;
            }
        };
    }

    private static <V> Map<UUID, V> newBoundedVillagerMap() {
        return new LinkedHashMap<>(16, 0.75F, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<UUID, V> eldest) {
                return size() > MAX_VILLAGERS_PER_PLAYER;
            }
        };
    }

    private record DailyCount(long day, int count) {
    }

    private SocialInitiativeEngine() {
    }

    public static void reset() {
        synchronized (STATE_LOCK) {
            COOLDOWN_UNTIL_BY_PLAYER.clear();
            DAILY_COUNTS_BY_PLAYER.clear();
            PENDING_OFFERS_BY_PLAYER.clear();
            PLAYER_LAST_INITIATIVE.clear();
        }
    }

    public static void clearPlayer(UUID playerId) {
        if (playerId == null) {
            return;
        }
        synchronized (STATE_LOCK) {
            PLAYER_LAST_INITIATIVE.remove(playerId);
            COOLDOWN_UNTIL_BY_PLAYER.remove(playerId);
            DAILY_COUNTS_BY_PLAYER.remove(playerId);
            PENDING_OFFERS_BY_PLAYER.remove(playerId);
        }
    }

    /** Records that the server offered an initiative from {@code villagerId} to {@code playerId}. */
    public static void registerPendingOffer(UUID villagerId, UUID playerId, long nowTick) {
        if (villagerId == null || playerId == null) {
            return;
        }
        synchronized (STATE_LOCK) {
            PENDING_OFFERS_BY_PLAYER
                    .computeIfAbsent(playerId, ignored -> newBoundedVillagerMap())
                    .put(villagerId, nowTick + PENDING_OFFER_TTL_TICKS);
        }
    }

    /** True if {@code playerId} currently holds a live, unexpired server-issued initiative offer from {@code villagerId}. */
    public static boolean hasPendingOffer(UUID villagerId, UUID playerId, long nowTick) {
        if (villagerId == null || playerId == null) {
            return false;
        }
        synchronized (STATE_LOCK) {
            Map<UUID, Long> offers = PENDING_OFFERS_BY_PLAYER.get(playerId);
            if (offers == null) {
                return false;
            }
            Long expiresAt = offers.get(villagerId);
            if (expiresAt == null) {
                return false;
            }
            if (nowTick > expiresAt) {
                offers.remove(villagerId);
                return false;
            }
            return true;
        }
    }

    /** True when the player is calm, awake, idle from menus/combat/items, and unengaged in another dialogue. */
    public static boolean isPlayerSafeAndAvailable(ServerPlayer player) {
        if (player == null || !player.isAlive() || player.isSpectator() || player.isSleeping()) {
            return false;
        }
        if (player.containerMenu != player.inventoryMenu || player.isUsingItem()) {
            return false;
        }
        if (ConversationPresence.ofPlayer(player.getUUID()).isPresent()) {
            return false;
        }
        if (McaConversationsConfig.romanticExpansionQuietDuringPairedActivity()
                && dev.otectus.mcaconversations.compat.RomanticExpansion.isPlayerInPairedActivity(player)) {
            return false;
        }
        int lastHurt = player.getLastHurtByMobTimestamp();
        if (lastHurt > 0 && (player.tickCount - lastHurt) < COMBAT_QUIET_TICKS) {
            return false;
        }
        AABB combatBox = player.getBoundingBox().inflate(10.0D);
        List<Mob> nearby = player.level().getEntitiesOfClass(Mob.class, combatBox,
                mob -> mob.isAlive() && player.equals(mob.getTarget()));
        return nearby.isEmpty();
    }

    public static Optional<InitiativeOpportunity> evaluate(
            MinecraftServer server,
            Entity villager,
            ServerPlayer player,
            long daysSinceLastTalk,
            float resentment,
            long nowTick,
            long today) {
        if (villager == null || player == null || !isPlayerSafeAndAvailable(player)) {
            return Optional.empty();
        }
        EmotionalStateView emotion = EmotionEngine.evaluate(server, villager);
        float willingness = Identity.personalityVector(villager).greetingWillingness();
        return evaluatePure(
                villager.getUUID(),
                player.getUUID(),
                willingness,
                emotion.dominantEmotion(),
                emotion.panicking() || McaCompat.isPanicking(villager),
                emotion.grieving() || McaCompat.isGrieving(villager),
                resentment,
                daysSinceLastTalk,
                true,
                nowTick,
                today);
    }

    /** Quiet-preference-aware wrapper suppressing voluntary initiatives when player muted or DND is active. */
    public static Optional<InitiativeOpportunity> evaluateWithQuietPrefsPure(
            PlayerQuietPreferences.Entry quietPrefs,
            UUID villagerId,
            UUID playerId,
            Optional<String> settlementId,
            boolean inNightQuietHours,
            float greetingWillingness,
            String dominantEmotion,
            boolean panicking,
            boolean grieving,
            float resentment,
            long daysSinceLastTalk,
            boolean playerSafeAndAvailable,
            long nowTick,
            long today) {
        if (quietPrefs != null && quietPrefs.isSuppressedFor(villagerId, settlementId, inNightQuietHours)) {
            return Optional.empty();
        }
        return evaluatePure(
                villagerId, playerId, greetingWillingness, dominantEmotion, panicking, grieving,
                resentment, daysSinceLastTalk, playerSafeAndAvailable, nowTick, today);
    }

    /** Pure deterministic evaluator for social initiative selection and non-intrusion gating. */
    public static Optional<InitiativeOpportunity> evaluatePure(
            UUID villagerId,
            UUID playerId,
            float greetingWillingness,
            String dominantEmotion,
            boolean panicking,
            boolean grieving,
            float resentment,
            long daysSinceLastTalk,
            boolean playerSafeAndAvailable,
            long nowTick,
            long today) {
        int dailyCap = Math.max(0, McaConversationsConfig.maxInitiativesPerVillagerPlayerDay());
        if (villagerId == null || playerId == null || !playerSafeAndAvailable || dailyCap <= 0) {
            return Optional.empty();
        }
        if (panicking || grieving || EmotionalState.FEAR.key().equalsIgnoreCase(dominantEmotion)) {
            return Optional.empty();
        }
        long globalCooldown = Math.max(20L, McaConversationsConfig.initiativeCooldownTicks());
        synchronized (STATE_LOCK) {
            Long playerLast = PLAYER_LAST_INITIATIVE.get(playerId);
            if (playerLast != null && nowTick - playerLast < globalCooldown) {
                return Optional.empty();
            }
            Map<UUID, Long> cooldowns = COOLDOWN_UNTIL_BY_PLAYER.get(playerId);
            Long blockedUntil = cooldowns == null ? null : cooldowns.get(villagerId);
            if (blockedUntil != null && nowTick < blockedUntil) {
                return Optional.empty();
            }
            Map<UUID, DailyCount> daily = DAILY_COUNTS_BY_PLAYER.get(playerId);
            DailyCount dc = daily == null ? null : daily.get(villagerId);
            if (dc != null && dc.day() == today && dc.count() >= dailyCap) {
                return Optional.empty();
            }
        }

        if (resentment >= 0.45F) {
            return Optional.empty();
        }

        InitiativeReason reason;
        float score = greetingWillingness;
        if (daysSinceLastTalk >= 14L) {
            reason = InitiativeReason.WELCOME_BACK_ABSENCE;
            score += 0.30F;
        } else if (EmotionalState.CONCERN.key().equalsIgnoreCase(dominantEmotion)) {
            reason = InitiativeReason.EXPRESS_CONCERN;
            score += 0.25F;
        } else if (EmotionalState.PRIDE.key().equalsIgnoreCase(dominantEmotion)
                || EmotionalState.EXCITEMENT.key().equalsIgnoreCase(dominantEmotion)) {
            reason = InitiativeReason.CELEBRATION;
            score += 0.20F;
        } else if (EmotionalState.LONELINESS.key().equalsIgnoreCase(dominantEmotion)) {
            reason = InitiativeReason.ASK_ADVICE;
            score += 0.15F;
        } else {
            if (greetingWillingness < 0.30F) {
                return Optional.empty();
            }
            reason = InitiativeReason.FRIENDLY_GREETING;
        }

        if (score < 0.35F) {
            return Optional.empty();
        }
        registerPendingOffer(villagerId, playerId, nowTick);
        return Optional.of(new InitiativeOpportunity(
                villagerId,
                playerId,
                reason,
                "conversations.initiative." + reason.name().toLowerCase(java.util.Locale.ROOT),
                Math.min(1.0F, score),
                nowTick));
    }

    /**
     * Validates that the server issued a live initiative offer for {@code (villagerId, playerId)},
     * consumes it atomically so it cannot be replayed, and records the player's decision.
     *
     * @return {@code true} if a live server-issued offer was consumed and recorded
     */
    public static boolean consumePendingOfferAndRecordDecision(
            UUID villagerId,
            UUID playerId,
            PlayerDecision decision,
            long nowTick,
            long today) {
        if (villagerId == null || playerId == null || decision == null) {
            return false;
        }
        synchronized (STATE_LOCK) {
            Map<UUID, Long> offers = PENDING_OFFERS_BY_PLAYER.get(playerId);
            if (offers == null) {
                return false;
            }
            Long expiresAt = offers.get(villagerId);
            if (expiresAt == null) {
                return false;
            }
            offers.remove(villagerId);
            if (nowTick > expiresAt) {
                return false;
            }
            recordDecisionLocked(villagerId, playerId, decision, nowTick, today);
            return true;
        }
    }

    /**
     * Records the player's response to an initiative. Declining, postponing, or ignoring never inflicts
     * any relationship penalty — it only respects social boundaries via a polite cooldown.
     */
    public static void recordDecision(UUID villagerId, UUID playerId, PlayerDecision decision,
                                      long nowTick, long today) {
        if (villagerId == null || playerId == null || decision == null) {
            return;
        }
        synchronized (STATE_LOCK) {
            recordDecisionLocked(villagerId, playerId, decision, nowTick, today);
        }
    }

    private static void recordDecisionLocked(UUID villagerId, UUID playerId, PlayerDecision decision,
                                             long nowTick, long today) {
        PLAYER_LAST_INITIATIVE.put(playerId, nowTick);
        Map<UUID, DailyCount> daily = DAILY_COUNTS_BY_PLAYER
                .computeIfAbsent(playerId, ignored -> newBoundedVillagerMap());
        DailyCount prev = daily.get(villagerId);
        int nextCount = (prev != null && prev.day() == today) ? prev.count() + 1 : 1;
        daily.put(villagerId, new DailyCount(today, nextCount));

        Map<UUID, Long> cooldowns = COOLDOWN_UNTIL_BY_PLAYER
                .computeIfAbsent(playerId, ignored -> newBoundedVillagerMap());
        switch (decision) {
            case ACCEPT -> cooldowns.remove(villagerId);
            case POSTPONE -> cooldowns.put(villagerId, nowTick + POSTPONE_COOLDOWN_TICKS);
            case DECLINE -> cooldowns.put(villagerId, nowTick + DECLINE_COOLDOWN_TICKS);
            case IGNORE -> cooldowns.put(villagerId, nowTick + IGNORE_COOLDOWN_TICKS);
        }
    }
}
