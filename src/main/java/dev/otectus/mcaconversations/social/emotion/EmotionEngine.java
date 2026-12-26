package dev.otectus.mcaconversations.social.emotion;

import dev.otectus.mcaconversations.api.v1.model.EmotionalStateView;
import dev.otectus.mcaconversations.compat.McaCompat;
import dev.otectus.mcaconversations.state.ConversationState;
import dev.otectus.mcaconversations.state.StateTracker;
import dev.otectus.mcaconversations.util.WorldClock;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Lazy, cause-backed emotional context evaluator. Mundane days evaluate calmly to
 * {@link EmotionalState#CONTENTMENT} without inventing artificial mood swings.
 */
public final class EmotionEngine {

    private EmotionEngine() {
    }

    /** Lazily evaluates an NPC's live emotional state without mutating world storage. */
    public static EmotionalStateView evaluate(MinecraftServer server, Entity villager) {
        if (villager == null) {
            return new EmotionalStateView(new UUID(0L, 0L), EmotionalState.CONTENTMENT.key(),
                    0.2F, Map.of(EmotionalState.CONTENTMENT.key(), 0.2F), "", 0L, false, false);
        }
        MinecraftServer resolvedServer = server != null ? server : villager.getServer();
        long gameTime = WorldClock.gameTime(resolvedServer);
        long gameDay = WorldClock.gameDay(resolvedServer);
        boolean panicking = McaCompat.isPanicking(villager);
        boolean grieving = McaCompat.isGrieving(villager);
        boolean injured = villager instanceof LivingEntity living && living.getHealth() < living.getMaxHealth() * 0.5F;

        EmotionRecord stored = server == null ? null
                : EmotionSavedData.get(server).peek(villager.getUUID()).orElse(null);
        EnumMap<EmotionalState, Float> active = new EnumMap<>(EmotionalState.class);
        if (stored != null) {
            active.putAll(stored.evaluateAt(gameTime));
        }

        if (panicking) {
            active.merge(EmotionalState.FEAR, 0.90F, Math::max);
        }
        if (grieving) {
            active.merge(EmotionalState.GRIEF, 0.85F, Math::max);
        }
        if (injured) {
            active.merge(EmotionalState.CONCERN, 0.55F, Math::max);
        }

        EmotionalState dominant = EmotionalState.CONTENTMENT;
        float topIntensity = 0.20F;
        if (!active.isEmpty()) {
            float best = EmotionRecord.MUNDANE_THRESHOLD;
            for (Map.Entry<EmotionalState, Float> e : active.entrySet()) {
                if (e.getValue() > best) {
                    best = e.getValue();
                    dominant = e.getKey();
                    topIntensity = best;
                }
            }
        }

        // Derive primaryCause from whichever emotional state actually won dominance.
        String primaryCause = stored == null ? "" : stored.causeKeyFor(dominant, gameTime);
        if (dominant == EmotionalState.FEAR && panicking && (primaryCause.isEmpty() || topIntensity >= 0.90F)) {
            primaryCause = "mca:panic";
        } else if (dominant == EmotionalState.GRIEF && grieving && (primaryCause.isEmpty() || topIntensity >= 0.85F)) {
            primaryCause = "mca:grief";
        } else if (dominant == EmotionalState.CONCERN && injured && primaryCause.isEmpty()) {
            primaryCause = "minecraft:injured";
        }

        Map<String, Float> byKey = new LinkedHashMap<>();
        active.forEach((k, v) -> byKey.put(k.key(), v));
        if (!byKey.containsKey(EmotionalState.CONTENTMENT.key()) && dominant == EmotionalState.CONTENTMENT) {
            byKey.put(EmotionalState.CONTENTMENT.key(), 0.20F);
        }

        return new EmotionalStateView(
                villager.getUUID(),
                dominant.key(),
                topIntensity,
                byKey,
                primaryCause,
                gameDay,
                panicking,
                grieving);
    }

    /** Lazily evaluates an unloaded villager by UUID from saved emotion causes. */
    public static EmotionalStateView evaluateById(MinecraftServer server, UUID villagerId) {
        if (server == null || villagerId == null) {
            return new EmotionalStateView(villagerId == null ? new UUID(0L, 0L) : villagerId,
                    EmotionalState.CONTENTMENT.key(), 0.2F,
                    Map.of(EmotionalState.CONTENTMENT.key(), 0.2F), "", 0L, false, false);
        }
        Entity loaded = null;
        for (var lvl : server.getAllLevels()) {
            loaded = lvl.getEntity(villagerId);
            if (loaded != null) {
                break;
            }
        }
        if (loaded != null) {
            return evaluate(server, loaded);
        }
        long gameTime = WorldClock.gameTime(server);
        long gameDay = WorldClock.gameDay(server);
        EmotionRecord stored = EmotionSavedData.get(server).peek(villagerId).orElse(null);
        if (stored == null) {
            return new EmotionalStateView(villagerId, EmotionalState.CONTENTMENT.key(), 0.2F,
                    Map.of(EmotionalState.CONTENTMENT.key(), 0.2F), "", gameDay, false, false);
        }
        Map<EmotionalState, Float> eval = stored.evaluateAt(gameTime);
        EmotionalState dominant = stored.dominantAt(gameTime);
        float intensity = eval.getOrDefault(dominant, 0.20F);
        Map<String, Float> byKey = new LinkedHashMap<>();
        eval.forEach((k, v) -> byKey.put(k.key(), v));
        return new EmotionalStateView(villagerId, dominant.key(), intensity, byKey,
                stored.dominantCauseKeyAt(gameTime), gameDay, false, false);
    }

    /**
     * Records a cause-backed emotion and mirrors major shifts onto {@link StateTracker} when a
     * villager entity is supplied. Returns false if the cause is missing or invalid.
     */
    public static boolean recordCause(
            MinecraftServer server,
            Entity villager,
            ServerPlayer player,
            EmotionalState state,
            float deltaIntensity,
            ResourceLocation causeId,
            String causeCategory) {
        if (server == null || villager == null || state == null || causeId == null
                || causeCategory == null || causeCategory.isBlank() || deltaIntensity <= 0.0F) {
            return false;
        }
        long gameTime = WorldClock.gameTime(server);
        EmotionCause cause = new EmotionCause(
                causeId,
                causeCategory,
                gameTime,
                deltaIntensity,
                Optional.ofNullable(player).map(ServerPlayer::getUUID));
        if (!cause.isValid()) {
            return false;
        }
        EmotionSavedData.get(server).record(villager.getUUID(), state, deltaIntensity, cause, gameTime);
        syncStateTracker(villager, player, state);
        return true;
    }

    private static void syncStateTracker(Entity villager, ServerPlayer player, EmotionalState state) {
        switch (state) {
            case GRIEF -> StateTracker.apply(villager, player, ConversationState.GRIEVING);
            case PRIDE -> StateTracker.apply(villager, player, ConversationState.PROUD);
            case FRUSTRATION, STRESS -> StateTracker.apply(villager, player, ConversationState.ANNOYED);
            case HAPPINESS, EXCITEMENT, RELIEF -> StateTracker.apply(villager, player, ConversationState.ELATED);
            default -> {
                // Other 2.0 emotional states remain conversational without overwriting discrete MCA memory slots.
            }
        }
    }
}
