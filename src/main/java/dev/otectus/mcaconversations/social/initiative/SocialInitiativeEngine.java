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

import java.util.Collections;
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

    private record PairKey(UUID villagerId, UUID playerId) {
    }

    private static final int MAX_STATE_ENTRIES = 2048;
    private static final long POSTPONE_COOLDOWN_TICKS = 1_200L;
    private static final long DECLINE_COOLDOWN_TICKS = 6_000L;
    private static final long IGNORE_COOLDOWN_TICKS = 2_400L;
    private static final long COMBAT_QUIET_TICKS = 200L;

    private static final Map<PairKey, Long> COOLDOWN_UNTIL_TICK = Collections.synchronizedMap(
            new LinkedHashMap<>(64, 0.75F, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<PairKey, Long> eldest) {
                    return size() > MAX_STATE_ENTRIES;
                }
            });

    private static final Map<PairKey, DailyCount> DAILY_COUNTS = Collections.synchronizedMap(
            new LinkedHashMap<>(64, 0.75F, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<PairKey, DailyCount> eldest) {
                    return size() > MAX_STATE_ENTRIES;
                }
            });

    private static final Map<UUID, Long> PLAYER_LAST_INITIATIVE = Collections.synchronizedMap(
            new LinkedHashMap<>(64, 0.75F, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<UUID, Long> eldest) {
                    return size() > 512;
                }
            });

    private record DailyCount(long day, int count) {
    }

    private SocialInitiativeEngine() {
    }

    public static void reset() {
        COOLDOWN_UNTIL_TICK.clear();
        DAILY_COUNTS.clear();
        PLAYER_LAST_INITIATIVE.clear();
    }

    public static void clearPlayer(UUID playerId) {
        if (playerId == null) {
            return;
        }
        PLAYER_LAST_INITIATIVE.remove(playerId);
        synchronized (COOLDOWN_UNTIL_TICK) {
            COOLDOWN_UNTIL_TICK.keySet().removeIf(k -> playerId.equals(k.playerId()));
        }
        synchronized (DAILY_COUNTS) {
            DAILY_COUNTS.keySet().removeIf(k -> playerId.equals(k.playerId()));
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
        Long playerLast = PLAYER_LAST_INITIATIVE.get(playerId);
        if (playerLast != null && nowTick - playerLast < globalCooldown) {
            return Optional.empty();
        }
        PairKey key = new PairKey(villagerId, playerId);
        Long blockedUntil = COOLDOWN_UNTIL_TICK.get(key);
        if (blockedUntil != null && nowTick < blockedUntil) {
            return Optional.empty();
        }
        DailyCount dc = DAILY_COUNTS.get(key);
        if (dc != null && dc.day() == today && dc.count() >= dailyCap) {
            return Optional.empty();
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
        return Optional.of(new InitiativeOpportunity(
                villagerId,
                playerId,
                reason,
                "conversations.initiative." + reason.name().toLowerCase(java.util.Locale.ROOT),
                Math.min(1.0F, score),
                nowTick));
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
        PairKey key = new PairKey(villagerId, playerId);
        PLAYER_LAST_INITIATIVE.put(playerId, nowTick);
        DailyCount prev = DAILY_COUNTS.get(key);
        int nextCount = (prev != null && prev.day() == today) ? prev.count() + 1 : 1;
        DAILY_COUNTS.put(key, new DailyCount(today, nextCount));

        switch (decision) {
            case ACCEPT -> COOLDOWN_UNTIL_TICK.remove(key);
            case POSTPONE -> COOLDOWN_UNTIL_TICK.put(key, nowTick + POSTPONE_COOLDOWN_TICKS);
            case DECLINE -> COOLDOWN_UNTIL_TICK.put(key, nowTick + DECLINE_COOLDOWN_TICKS);
            case IGNORE -> COOLDOWN_UNTIL_TICK.put(key, nowTick + IGNORE_COOLDOWN_TICKS);
        }
    }
}
