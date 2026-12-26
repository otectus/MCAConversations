package dev.otectus.mcaconversations.compat.mobcompat;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.api.v1.model.MemoryCategory;
import dev.otectus.mcaconversations.chat.ChatDelivery;
import dev.otectus.mcaconversations.chat.ChatModeSession;
import dev.otectus.mcaconversations.compat.McaCompat;
import dev.otectus.mcaconversations.conversation.CloseReason;
import dev.otectus.mcaconversations.conversation.ConversationSessions;
import dev.otectus.mcaconversations.disposition.DispositionApply;
import dev.otectus.mcaconversations.disposition.DispositionAxis;
import dev.otectus.mcaconversations.disposition.Dispositions;
import dev.otectus.mcaconversations.gossip.GossipEvent;
import dev.otectus.mcaconversations.gossip.GossipEventType;
import dev.otectus.mcaconversations.gossip.GossipSavedData;
import dev.otectus.mcaconversations.history.Confidence;
import dev.otectus.mcaconversations.history.History;
import dev.otectus.mcaconversations.history.PrivacyLevel;
import dev.otectus.mcaconversations.history.SocialOpinionRecord;
import dev.otectus.mcaconversations.locale.LineVoice;
import dev.otectus.mcaconversations.social.clock.SocialClockGovernor;
import dev.otectus.mcaconversations.social.emotion.EmotionEngine;
import dev.otectus.mcaconversations.social.emotion.EmotionalState;
import dev.otectus.mcaconversations.social.memory.SocialMemorySavedData;
import dev.otectus.mcaconversations.social.memory.SocialMemoryService;
import dev.otectus.mcaconversations.social.relationship.RelationshipDimension;
import dev.otectus.mcaconversations.social.relationship.RelationshipService;
import dev.otectus.mcaconversations.state.ConversationState;
import dev.otectus.mcaconversations.state.MemoryIds;
import dev.otectus.mcaconversations.state.StateTracker;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.OptionalLong;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Coordinates conversation, social-memory, relationship, emotion, gossip, and village-witness
 * responses to {@code MCA: Mob Compatibility} 0.4.0 surrender and redemption lifecycle events.
 */
public final class MobCompatSurrenderDirector {

    public static final String MEM_SURRENDERED = MemoryIds.PREFIX + "mobcompat.surrendered";
    public static final String MEM_SPARED_BY = MemoryIds.PREFIX + "mobcompat.spared_by";
    public static final String MEM_BETRAYED = MemoryIds.PREFIX + "mobcompat.betrayed";
    public static final String MEM_BETRAYED_BY = MemoryIds.PREFIX + "mobcompat.betrayed_by";
    public static final String MEM_REDEEMED = MemoryIds.PREFIX + "mobcompat.redeemed";
    public static final String MEM_REDEEMED_BY = MemoryIds.PREFIX + "mobcompat.redeemed_by";
    public static final String MEM_SURRENDER_CAUSE_PREFIX = MemoryIds.PREFIX + "mobcompat.surrender_cause.";
    public static final String MEM_FORMER_CAUSE_PREFIX = MemoryIds.PREFIX + "mobcompat.former_cause.";

    private static final ResourceLocation SOURCE_MODCOMPAT =
            ResourceLocation.fromNamespaceAndPath("mcaconversations", "mobcompat");
    private static final int VILLAGE_SEARCH_RADIUS = 128;
    private static final double WITNESS_RADIUS = 16.0D;
    private static final double PLAYER_HEAR_RADIUS = 24.0D;
    private static final int MAX_WITNESS_BARKS = 2;
    private static final int MAX_WITNESS_OPINIONS = 4;
    private static final long SURRENDER_SPEECH_COOLDOWN_TICKS = 60L;
    private static final long BETRAYAL_SPEECH_COOLDOWN_TICKS = 40L;
    private static final long WITNESS_SPEECH_COOLDOWN_TICKS = 160L;

    private static final Map<UUID, Long> LAST_SURRENDER_SPEECH = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> LAST_BETRAYAL_SPEECH = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> LAST_WITNESS_SPEECH = new ConcurrentHashMap<>();
    private static final Map<UUID, Long> LAST_GOSSIP_SEED = new ConcurrentHashMap<>();

    private MobCompatSurrenderDirector() {
    }

    /** Clears per-world cooldown state on server shutdown. */
    public static void reset() {
        LAST_SURRENDER_SPEECH.clear();
        LAST_BETRAYAL_SPEECH.clear();
        LAST_WITNESS_SPEECH.clear();
        LAST_GOSSIP_SEED.clear();
    }

    public static void onSurrendered(
            ServerLevel level,
            @Nullable Entity actor,
            @Nullable Entity identity,
            @Nullable ServerPlayer causePlayer,
            @Nullable UUID characterUuid,
            String adapter,
            String actorType,
            boolean initialSurrender,
            String triggerReason) {
        if (level == null || level.isClientSide() || !McaConversationsConfig.mobCompatEnabled()) {
            return;
        }
        Entity speaker = identity != null ? identity : actor;
        if (speaker == null) {
            return;
        }
        long now = level.getGameTime();
        UUID keyUuid = characterUuid != null ? characterUuid : speaker.getUUID();
        MobCompatProfile profile = resolveFallbackProfile(speaker, adapter, actorType, "surrendered");
        String personality = identity != null ? McaCompat.getPersonality(identity).orElse("") : "";
        int hearts = identity != null && causePlayer != null ? McaCompat.getHearts(causePlayer, identity) : 0;
        int priorBetrayals = profile.betrayalCount();
        MobCompatSurrenderStance.Posture posture = MobCompatSurrenderStance.choosePosture(
                profile, personality, triggerReason, hearts, priorBetrayals);

        if (McaConversationsConfig.mobCompatSurrenderDialogueEnabled()
                && offCooldown(LAST_SURRENDER_SPEECH, keyUuid, now, SURRENDER_SPEECH_COOLDOWN_TICKS)) {
            String phraseKey = MobCompatSurrenderStance.surrenderPhraseKey(posture, profile);
            ServerPlayer audience = causePlayer != null ? causePlayer : nearestPlayer(level, speaker);
            if (audience != null) {
                deliverCharacterLine(speaker, audience, phraseKey, 6);
            }
        }

        if (McaConversationsConfig.mobCompatSurrenderMemoriesEnabled() && identity != null) {
            recordSurrenderMemories(level, identity, causePlayer, posture, triggerReason);
        }

        if (initialSurrender && McaConversationsConfig.mobCompatSurrenderGossipEnabled()) {
            String subjectName = displayNameOf(speaker, profile);
            if (offCooldown(LAST_GOSSIP_SEED, keyUuid, now, SURRENDER_SPEECH_COOLDOWN_TICKS)) {
                seedGossip(level, speaker.blockPosition(), GossipEventType.OUTLAW_SURRENDERED,
                        speaker.getUUID(), subjectName,
                        causePlayer == null ? Optional.empty() : Optional.of(causePlayer.getUUID()),
                        causePlayer == null ? "" : causePlayer.getGameProfile().getName());
            }
            notifyWitnesses(level, speaker, causePlayer, "surrender", profile, "outlaw_surrendered", 0);
        }
    }

    public static void onSurrenderBroken(
            ServerLevel level,
            @Nullable Entity actor,
            @Nullable Entity identity,
            @Nullable UUID characterUuid,
            String adapter,
            String actorType,
            @Nullable Entity aggressor,
            @Nullable ServerPlayer aggressorPlayer,
            int betrayalCount,
            int retaliationTicks,
            boolean alreadyRetaliating) {
        if (level == null || level.isClientSide() || !McaConversationsConfig.mobCompatEnabled()) {
            return;
        }
        Entity speaker = identity != null ? identity : actor;
        if (speaker == null) {
            return;
        }

        // Tear down any open dialogue immediately when a truce is shattered by an attack.
        if (identity != null) {
            closeActiveConversations(identity, aggressorPlayer);
        }

        long now = level.getGameTime();
        UUID keyUuid = characterUuid != null ? characterUuid : speaker.getUUID();
        MobCompatProfile profile = resolveFallbackProfile(speaker, adapter, actorType, "retaliating");
        String personality = identity != null ? McaCompat.getPersonality(identity).orElse("") : "";
        int hearts = identity != null && aggressorPlayer != null ? McaCompat.getHearts(aggressorPlayer, identity) : 0;
        MobCompatSurrenderStance.BetrayalReaction reaction = MobCompatSurrenderStance.chooseBetrayalReaction(
                profile, personality, betrayalCount, hearts);

        if (McaConversationsConfig.mobCompatSurrenderDialogueEnabled()
                && (!alreadyRetaliating || offCooldown(LAST_BETRAYAL_SPEECH, keyUuid, now, BETRAYAL_SPEECH_COOLDOWN_TICKS))) {
            LAST_BETRAYAL_SPEECH.put(keyUuid, now);
            String phraseKey = MobCompatSurrenderStance.betrayalPhraseKey(reaction, profile);
            ServerPlayer audience = aggressorPlayer != null ? aggressorPlayer : nearestPlayer(level, speaker);
            if (audience != null) {
                deliverCharacterLine(speaker, audience, phraseKey, 0);
            }
        }

        if (McaConversationsConfig.mobCompatSurrenderMemoriesEnabled() && identity != null) {
            recordBetrayalMemories(level, identity, aggressorPlayer, betrayalCount, reaction);
        }

        if (!alreadyRetaliating && McaConversationsConfig.mobCompatSurrenderGossipEnabled()) {
            String subjectName = displayNameOf(speaker, profile);
            String attackerName = aggressorPlayer != null ? aggressorPlayer.getGameProfile().getName()
                    : (aggressor != null ? aggressor.getDisplayName().getString() : "");
            Optional<UUID> attackerUuid = aggressorPlayer != null ? Optional.of(aggressorPlayer.getUUID())
                    : (aggressor != null ? Optional.of(aggressor.getUUID()) : Optional.empty());
            seedGossip(level, speaker.blockPosition(), GossipEventType.SURRENDER_BETRAYED,
                    speaker.getUUID(), subjectName, attackerUuid, attackerName);
            notifyWitnesses(level, speaker, aggressorPlayer, "betrayal", profile, "surrender_betrayed", -2);
        }
    }

    public static void onRedeemed(
            ServerLevel level,
            ServerPlayer player,
            @Nullable Entity formerActor,
            Entity redeemedPerson,
            @Nullable UUID characterUuid,
            @Nullable UUID formerActorUuid,
            String formerAdapter,
            String formerActorType,
            @Nullable UUID transactionId,
            String initialSurrenderCause,
            int priorBetrayalCount,
            boolean fromDialogue) {
        if (level == null || level.isClientSide() || player == null || redeemedPerson == null
                || !McaConversationsConfig.mobCompatEnabled()) {
            return;
        }
        // Close any lingering chat session bound to the old actor or pre-redeem proxy UUID.
        if (formerActorUuid != null) {
            ConversationSessions.clearVillager(formerActorUuid, CloseReason.COMPLETED);
        }
        closeActiveConversations(redeemedPerson, player, CloseReason.COMPLETED);

        MobCompatProfile profile = MobCompatResolver.profileOf(redeemedPerson)
                .orElseGet(() -> resolveFallbackProfile(redeemedPerson, formerAdapter, formerActorType, "none"));
        String personality = McaCompat.getPersonality(redeemedPerson).orElse("");
        int hearts = McaCompat.getHearts(player, redeemedPerson);
        MobCompatSurrenderStance.RedemptionTone tone = MobCompatSurrenderStance.chooseRedemptionTone(
                profile, personality, initialSurrenderCause, priorBetrayalCount, hearts, fromDialogue);

        if (McaConversationsConfig.mobCompatSurrenderDialogueEnabled()) {
            String phraseKey = MobCompatSurrenderStance.redemptionPhraseKey(tone, profile);
            deliverCharacterLine(redeemedPerson, player, phraseKey, 12);
        }

        if (McaConversationsConfig.mobCompatSurrenderMemoriesEnabled()) {
            recordRedemptionMemories(level, redeemedPerson, player, initialSurrenderCause, priorBetrayalCount, tone);
        }

        if (McaConversationsConfig.mobCompatSurrenderGossipEnabled()) {
            String residentName = displayNameOf(redeemedPerson, profile);
            seedGossip(level, redeemedPerson.blockPosition(), GossipEventType.OUTLAW_REDEEMED,
                    redeemedPerson.getUUID(), residentName,
                    Optional.of(player.getUUID()), player.getGameProfile().getName());
            notifyWitnesses(level, redeemedPerson, player, "redeemed", profile, "outlaw_redeemed", 1);
        }
    }

    private static void closeActiveConversations(Entity villager, @Nullable ServerPlayer player) {
        closeActiveConversations(villager, player, CloseReason.ATTACKED);
    }

    private static void closeActiveConversations(Entity villager, @Nullable ServerPlayer player, CloseReason reason) {
        if (villager == null) {
            return;
        }
        CloseReason effective = reason == null ? CloseReason.COMPLETED : reason;
        ConversationSessions.clearVillager(villager.getUUID(), effective);
        if (player != null) {
            ChatModeSession.clear(player.getUUID(), effective);
            McaCompat.stopInteractingIfOwned(villager, player.getUUID());
        }
    }

    private static void recordSurrenderMemories(
            ServerLevel level,
            Entity identity,
            @Nullable ServerPlayer causePlayer,
            MobCompatSurrenderStance.Posture posture,
            String triggerReason) {
        MinecraftServer server = level.getServer();
        String normReason = normalizeReason(triggerReason);
        McaCompat.rememberForever(identity, MEM_SURRENDERED);
        McaCompat.rememberForever(identity, MEM_SURRENDER_CAUSE_PREFIX + normReason);

        EmotionalState emotion = switch (posture) {
            case PLEADING -> EmotionalState.FEAR;
            case REMORSEFUL -> EmotionalState.CONCERN;
            case BARGAINING -> EmotionalState.STRESS;
            case DEFIANT -> EmotionalState.FRUSTRATION;
        };
        EmotionEngine.recordCause(
                server, identity, causePlayer, emotion,
                0.55F, SOURCE_MODCOMPAT, "mobcompat_surrender");

        if (causePlayer != null) {
            McaCompat.rememberForever(identity, MemoryIds.playerScoped(MEM_SPARED_BY, causePlayer.getUUID()));
            long today = SocialClockGovernor.businessDay(server);
            SocialMemoryService.recordTurningPoint(
                    SocialMemorySavedData.get(server),
                    identity.getUUID(),
                    causePlayer.getUUID(),
                    Optional.of(level.dimension().location()),
                    Optional.of(identity.blockPosition()),
                    today,
                    MemoryCategory.DANGER,
                    "mobcompat.surrender." + normReason,
                    posture.id(),
                    SOURCE_MODCOMPAT,
                    0.75F,
                    false);

            EnumMap<DispositionAxis, Integer> deltas = new EnumMap<>(DispositionAxis.class);
            switch (posture) {
                case REMORSEFUL -> {
                    deltas.put(DispositionAxis.RESPECT, 4);
                    deltas.put(DispositionAxis.TRUST, 2);
                    deltas.put(DispositionAxis.TENSION, 3);
                }
                case PLEADING -> {
                    deltas.put(DispositionAxis.TRUST, 1);
                    deltas.put(DispositionAxis.TENSION, 6);
                }
                case BARGAINING -> {
                    deltas.put(DispositionAxis.RESPECT, 2);
                    deltas.put(DispositionAxis.TENSION, 5);
                }
                case DEFIANT -> {
                    deltas.put(DispositionAxis.RESPECT, 3);
                    deltas.put(DispositionAxis.TENSION, 8);
                }
            }
            Dispositions.apply(identity, causePlayer, new DispositionApply("mobcompat.surrender", deltas));
        }
    }

    private static void recordBetrayalMemories(
            ServerLevel level,
            Entity identity,
            @Nullable ServerPlayer aggressorPlayer,
            int betrayalCount,
            MobCompatSurrenderStance.BetrayalReaction reaction) {
        MinecraftServer server = level.getServer();
        McaCompat.rememberForever(identity, MEM_BETRAYED);

        EmotionalState emotion = reaction == MobCompatSurrenderStance.BetrayalReaction.SHOCKED
                ? EmotionalState.FEAR : EmotionalState.FRUSTRATION;
        EmotionEngine.recordCause(
                server, identity, aggressorPlayer, emotion,
                Math.min(1.0F, 0.70F + (betrayalCount * 0.15F)), SOURCE_MODCOMPAT, "mobcompat_surrender_betrayed");

        if (aggressorPlayer != null) {
            McaCompat.rememberForever(identity, MemoryIds.playerScoped(MEM_BETRAYED_BY, aggressorPlayer.getUUID()));
            long today = SocialClockGovernor.businessDay(server);
            SocialMemoryService.recordTurningPoint(
                    SocialMemorySavedData.get(server),
                    identity.getUUID(),
                    aggressorPlayer.getUUID(),
                    Optional.of(level.dimension().location()),
                    Optional.of(identity.blockPosition()),
                    today,
                    MemoryCategory.BETRAYAL,
                    "mobcompat.surrender_betrayed." + betrayalCount,
                    reaction.id(),
                    SOURCE_MODCOMPAT,
                    0.95F,
                    false);

            EnumMap<RelationshipDimension, Float> relDeltas = new EnumMap<>(RelationshipDimension.class);
            relDeltas.put(RelationshipDimension.TRUST, -0.30F);
            relDeltas.put(RelationshipDimension.RESPECT, -0.20F);
            relDeltas.put(RelationshipDimension.RESENTMENT, Math.min(0.85F, 0.35F + 0.15F * betrayalCount));
            RelationshipService.applyInteraction(identity, aggressorPlayer, "mobcompat.betrayal", relDeltas, false);

            EnumMap<DispositionAxis, Integer> dispDeltas = new EnumMap<>(DispositionAxis.class);
            dispDeltas.put(DispositionAxis.TRUST, -10);
            dispDeltas.put(DispositionAxis.WARMTH, -8);
            dispDeltas.put(DispositionAxis.TENSION, 10);
            Dispositions.apply(identity, aggressorPlayer, new DispositionApply("mobcompat.betrayal", dispDeltas));

            McaCompat.rewardHearts(identity, aggressorPlayer, -8);
        }
    }

    private static void recordRedemptionMemories(
            ServerLevel level,
            Entity redeemedPerson,
            ServerPlayer player,
            String initialSurrenderCause,
            int priorBetrayalCount,
            MobCompatSurrenderStance.RedemptionTone tone) {
        MinecraftServer server = level.getServer();
        String normCause = normalizeReason(initialSurrenderCause);
        McaCompat.rememberForever(redeemedPerson, MEM_REDEEMED);
        McaCompat.rememberForever(redeemedPerson, MEM_FORMER_CAUSE_PREFIX + normCause);
        McaCompat.rememberForever(redeemedPerson, MemoryIds.playerScoped(MEM_REDEEMED_BY, player.getUUID()));
        if (priorBetrayalCount > 0) {
            McaCompat.rememberForever(redeemedPerson, MEM_BETRAYED);
        }

        StateTracker.apply(redeemedPerson, player, ConversationState.GRATEFUL);
        EmotionalState emotion = (tone == MobCompatSurrenderStance.RedemptionTone.GRATEFUL
                || tone == MobCompatSurrenderStance.RedemptionTone.HUMBLE)
                ? EmotionalState.RELIEF
                : EmotionalState.CONCERN;
        EmotionEngine.recordCause(
                server, redeemedPerson, player, emotion,
                0.75F, SOURCE_MODCOMPAT, "mobcompat_redemption");

        long today = SocialClockGovernor.businessDay(server);
        SocialMemoryService.recordTurningPoint(
                SocialMemorySavedData.get(server),
                redeemedPerson.getUUID(),
                player.getUUID(),
                Optional.of(level.dimension().location()),
                Optional.of(redeemedPerson.blockPosition()),
                today,
                MemoryCategory.ACT_OF_KINDNESS,
                "mobcompat.redeemed." + normCause,
                tone.id(),
                SOURCE_MODCOMPAT,
                0.90F,
                false);

        float forgivenessScale = priorBetrayalCount > 0 ? 0.45F : 1.0F;
        EnumMap<RelationshipDimension, Float> relDeltas = new EnumMap<>(RelationshipDimension.class);
        relDeltas.put(RelationshipDimension.GRATITUDE, 0.22F * forgivenessScale);
        relDeltas.put(RelationshipDimension.TRUST, 0.10F * forgivenessScale);
        relDeltas.put(RelationshipDimension.RESPECT, 0.10F * forgivenessScale);
        relDeltas.put(RelationshipDimension.FAMILIARITY, 0.04F);
        RelationshipService.applyInteraction(redeemedPerson, player, "mobcompat.redemption", relDeltas, false);

        EnumMap<DispositionAxis, Integer> dispDeltas = new EnumMap<>(DispositionAxis.class);
        dispDeltas.put(DispositionAxis.TRUST, priorBetrayalCount > 0 ? 3 : 5);
        dispDeltas.put(DispositionAxis.WARMTH, priorBetrayalCount > 0 ? 1 : 3);
        dispDeltas.put(DispositionAxis.RESPECT, 4);
        dispDeltas.put(DispositionAxis.TENSION, -6);
        Dispositions.apply(redeemedPerson, player, new DispositionApply("mobcompat.redemption", dispDeltas));
    }

    private static void seedGossip(
            ServerLevel level,
            BlockPos pos,
            GossipEventType type,
            UUID aUuid,
            String aName,
            Optional<UUID> bUuid,
            String bName) {
        if (!McaConversationsConfig.COMMON.enableGossip.get()) {
            return;
        }
        MinecraftServer server = level.getServer();
        OptionalInt villageId = McaCompat.findNearestVillageId(level, pos, VILLAGE_SEARCH_RADIUS);
        if (villageId.isEmpty()) {
            return;
        }
        GossipEvent event = new GossipEvent(
                UUID.randomUUID(),
                type,
                villageId.getAsInt(),
                level.getGameTime(),
                aUuid,
                aName == null || aName.isBlank() ? "Outsider" : aName,
                bUuid == null ? Optional.empty() : bUuid,
                bName == null ? "" : bName)
                .inDimension(level.dimension().location().toString());
        GossipSavedData.get(server).addEvent(event, McaConversationsConfig.COMMON.maxEventsPerVillage.get());
    }

    private static void notifyWitnesses(
            ServerLevel level,
            Entity subject,
            @Nullable ServerPlayer player,
            String eventKind,
            MobCompatProfile subjectProfile,
            String opinionCause,
            int baseOpinionDelta) {
        List<LivingEntity> witnesses = findWitnessVillagers(level, subject);
        if (witnesses.isEmpty()) {
            return;
        }
        long now = level.getGameTime();
        long today = dev.otectus.mcaconversations.util.WorldClock.gameDay(level.getServer());
        ServerPlayer targetPlayer = player != null ? player : nearestPlayer(level, subject);
        Component subjectName = Component.literal(displayNameOf(subject, subjectProfile));

        int barks = 0;
        int opinions = 0;
        for (LivingEntity witness : witnesses) {
            String witnessPersonality = McaCompat.getPersonality(witness).orElse("");
            MobCompatSurrenderStance.WitnessStance stance = MobCompatSurrenderStance.chooseWitnessStance(
                    eventKind, witnessPersonality, subjectProfile);

            if (opinions < MAX_WITNESS_OPINIONS && McaConversationsConfig.mobCompatSurrenderMemoriesEnabled()) {
                recordWitnessOpinion(witness, subject, targetPlayer, opinionCause, stance, baseOpinionDelta, today);
                opinions++;
            }

            if (barks < MAX_WITNESS_BARKS
                    && targetPlayer != null
                    && McaConversationsConfig.mobCompatSurrenderDialogueEnabled()
                    && offCooldown(LAST_WITNESS_SPEECH, witness.getUUID(), now, WITNESS_SPEECH_COOLDOWN_TICKS)) {
                String phraseKey = MobCompatSurrenderStance.witnessPhraseKey(stance);
                deliverCharacterLine(witness, targetPlayer, phraseKey, 18 + barks * 16, subjectName);
                barks++;
            }
        }
    }

    private static void recordWitnessOpinion(
            LivingEntity witness,
            Entity subject,
            @Nullable ServerPlayer player,
            String cause,
            MobCompatSurrenderStance.WitnessStance stance,
            int baseDelta,
            long today) {
        if ("surrender_betrayed".equals(cause) && player != null) {
            History.recordOpinion(witness, new SocialOpinionRecord(
                    player.getUUID(), "fairness", -2, "surrender_betrayed",
                    Confidence.WITNESSED, PrivacyLevel.PUBLIC, today, OptionalLong.empty()));
            EmotionEngine.recordCause(
                    witness.getServer(), witness, player,
                    stance == MobCompatSurrenderStance.WitnessStance.ALARMED
                            ? EmotionalState.FEAR : EmotionalState.CONCERN,
                    0.50F, SOURCE_MODCOMPAT, "mobcompat_witness_betrayal");
            return;
        }
        int delta = switch (stance) {
            case WELCOMING -> Math.max(1, baseDelta + 1);
            case SKEPTICAL -> -1;
            case ALARMED, DISAPPROVING -> -1;
        };
        String axis = stance == MobCompatSurrenderStance.WitnessStance.WELCOMING ? "warmth" : "trust";
        History.recordOpinion(witness, new SocialOpinionRecord(
                subject.getUUID(), axis, delta, cause,
                Confidence.WITNESSED, PrivacyLevel.PUBLIC, today, OptionalLong.empty()));
        if ("outlaw_redeemed".equals(cause) && player != null
                && stance == MobCompatSurrenderStance.WitnessStance.WELCOMING) {
            EmotionEngine.recordCause(
                    witness.getServer(), witness, player,
                    EmotionalState.RELIEF, 0.35F, SOURCE_MODCOMPAT, "mobcompat_witness_redemption");
        }
    }

    private static List<LivingEntity> findWitnessVillagers(ServerLevel level, Entity subject) {
        AABB box = subject.getBoundingBox().inflate(WITNESS_RADIUS);
        List<LivingEntity> candidates = new ArrayList<>();
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, box)) {
            if (e == subject
                    || !e.isAlive()
                    || e.isSleeping()
                    || !McaCompat.isMcaVillager(e)
                    || MobCompatPersons.isNonSocialPerson(e)) {
                continue;
            }
            candidates.add(e);
        }
        candidates.sort(Comparator.comparingDouble(e -> e.distanceToSqr(subject)));
        return candidates;
    }

    private static void deliverCharacterLine(
            Entity speaker,
            ServerPlayer player,
            String basePhraseKey,
            int extraDelayTicks,
            Object... args) {
        Component raw = Component.translatable(basePhraseKey, args);
        double chatRadius = McaConversationsConfig.chatModeAddressedRadius();
        if (speaker.distanceToSqr(player) <= chatRadius * chatRadius) {
            ChatDelivery.villagerSays(speaker, player, raw, extraDelayTicks);
            return;
        }
        if (speaker.distanceToSqr(player) <= PLAYER_HEAR_RADIUS * PLAYER_HEAR_RADIUS) {
            Component resolved = LineVoice.pinned(raw, speaker, player);
            Component stamped = dev.otectus.mcaconversations.conversation.UtteranceStamp.stamp(
                    player, resolved,
                    dev.otectus.mcaconversations.conversation.UtteranceTag.Kind.NPC_LINE,
                    dev.otectus.mcaconversations.conversation.ConversationSession.Frontend.CHAT,
                    speaker.getUUID());
            Component name = McaCompat.getVillagerName(speaker)
                    .filter(n -> !n.isBlank())
                    .<Component>map(Component::literal)
                    .orElseGet(speaker::getDisplayName);
            MutableComponent msg = Component.literal("<").append(name).append("> ")
                    .append(stamped.copy().withStyle(style ->
                            style.getColor() == null ? style.withColor(ChatFormatting.GRAY) : style));
            player.sendSystemMessage(msg);
        }
    }

    @Nullable
    private static ServerPlayer nearestPlayer(ServerLevel level, Entity subject) {
        ServerPlayer best = null;
        double bestDist = PLAYER_HEAR_RADIUS * PLAYER_HEAR_RADIUS;
        for (ServerPlayer player : level.players()) {
            if (!player.isAlive() || player.isSpectator()) {
                continue;
            }
            double dist = player.distanceToSqr(subject);
            if (dist <= bestDist) {
                bestDist = dist;
                best = player;
            }
        }
        return best;
    }

    private static MobCompatProfile resolveFallbackProfile(
            Entity entity,
            String adapter,
            String actorType,
            String surrenderStage) {
        Optional<MobCompatProfile> existing = MobCompatResolver.profileOf(entity);
        if (existing.isPresent()) {
            return existing.get();
        }
        return MobCompatClassifier.classify(
                        adapter,
                        actorType,
                        "",
                        "hostile",
                        "active",
                        true,
                        false,
                        false)
                .map(p -> new MobCompatProfile(
                        p.species(), p.subRole(), p.adapter(), p.actorType(),
                        p.standing(), p.lifecycle(), p.hostileRole(), p.nativeTrader(), p.lawEnforcement(),
                        surrenderStage, "", "", 0, false, "", "",
                        Optional.empty(), Optional.empty(), Optional.empty()))
                .orElseGet(() -> new MobCompatProfile(
                        MobCompatSpecies.ILLAGER, MobCompatSubRole.PILLAGER,
                        adapter == null ? "" : adapter, actorType == null ? "" : actorType,
                        "hostile", "active", true, false, false,
                        surrenderStage, "", "", 0, false, "", "",
                        Optional.empty(), Optional.empty(), Optional.empty()));
    }

    private static String displayNameOf(Entity entity, MobCompatProfile profile) {
        if (entity != null) {
            Optional<String> mcaName = McaCompat.getVillagerName(entity).filter(s -> !s.isBlank());
            if (mcaName.isPresent()) {
                return mcaName.get();
            }
            String display = entity.getDisplayName().getString();
            if (!display.isBlank()) {
                return display;
            }
        }
        String roleKey = profile.subRole().roleTitleKey();
        String fallback = dev.otectus.mcaconversations.compat.AudienceTextSanitizer.humanizeKey(
                profile.subRole().id(), false);
        return Component.translatableWithFallback(roleKey, fallback).getString();
    }

    private static String normalizeReason(String triggerReason) {
        if (triggerReason == null || triggerReason.isBlank()) {
            return "unknown";
        }
        return triggerReason.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_]", "_");
    }

    private static boolean offCooldown(Map<UUID, Long> map, UUID id, long now, long cooldownTicks) {
        Long prev = map.get(id);
        if (prev != null && (now - prev) >= 0L && (now - prev) < cooldownTicks) {
            return false;
        }
        if (map.size() >= 512) {
            map.entrySet().removeIf(e -> (now - e.getValue()) < 0L || (now - e.getValue()) >= cooldownTicks * 4L);
        }
        map.put(id, now);
        return true;
    }
}
