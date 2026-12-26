package dev.otectus.mcaconversations.check;

import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.compat.McaCompat;
import dev.otectus.mcaconversations.disposition.DispositionAxis;
import dev.otectus.mcaconversations.disposition.Dispositions;
import dev.otectus.mcaconversations.interiority.Interiority;
import dev.otectus.mcaconversations.progress.Progress;
import dev.otectus.mcaconversations.state.ConversationState;
import dev.otectus.mcaconversations.state.MemoryIds;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.Optional;

/**
 * Assembles the pure {@link CheckInputs} for one check resolution — the only impure piece of the
 * check system. Inputs come from the disposition store, MCA hearts/mood, this mod's conversation
 * states, and the seeded roll; the resolver itself never touches the world, so identical clicks
 * inside one time bucket resolve identically no matter how many candidate results re-evaluate the
 * condition.
 *
 * <p>Returns empty — meaning <em>no tier matches and the answer's authored fallback result fires</em> —
 * when checks are disabled or when an Attraction check targets a romance-ineligible villager (the
 * structural age/romance gate, layered with the JSON gates and lint).
 */
public final class CheckContextFactory {

    private CheckContextFactory() {
    }

    public static Optional<CheckInputs> assemble(Entity villager, ServerPlayer player, CheckDefinition check) {
        if (villager == null || player == null || check == null
                || !McaConversationsConfig.COMMON.enableChecks.get()) {
            return Optional.empty();
        }
        if (check.axis() == DispositionAxis.ATTRACTION && !McaCompat.isRomanceEligible(villager, player)) {
            return Optional.empty();
        }

        boolean vectorEnabled = Dispositions.enabled();
        int axisValue = vectorEnabled ? Dispositions.axis(villager, player, check.axis()) : 0;
        int hearts = McaCompat.getHearts(player, villager);
        // How well this kind of thing lands on this personality. Bounded by the interiority profile's
        // own clamp to less than one tier margin, so it colours the outcome without deciding it.
        int personalityFit = check.stance().map(stance -> Interiority.stanceBias(villager, stance)).orElse(0);
        int vectorFit = personalityVectorModifier(villager, check.stance().orElse(null));
        personalityFit = Math.max(-dev.otectus.mcaconversations.interiority.InteriorityProfile.MAX_STANCE_BIAS,
                Math.min(dev.otectus.mcaconversations.interiority.InteriorityProfile.MAX_STANCE_BIAS,
                        personalityFit + vectorFit));
        // What the village as a whole thinks of this player, as a small additive term. Exactly 0
        // without MCA: Reputation, and only ever non-zero for TRUST and RESPECT (spec 30.3).
        int publicStandingFit = dev.otectus.mcaconversations.compat.ReputationBridge
                .publicStandingFit(player, villager, check.axis().name());
        int moodAdjust = MoodModifiers.moodAdjust(McaCompat.getMoodName(villager).orElse(null))
                + MoodModifiers.stateAdjust(
                        hasState(villager, player, ConversationState.GRIEVING),
                        hasState(villager, player, ConversationState.ANNOYED),
                        hasState(villager, player, ConversationState.GRATEFUL),
                        hasState(villager, player, ConversationState.SMITTEN),
                        hasState(villager, player, ConversationState.PROUD))
                + emotionEngineModifier(villager, check.axis());
        // The real arc stage, so re-rolling is impossible within a stage but the dice genuinely change
        // once the relationship moves on.
        int arcStage = check.arc().map(arcId -> Progress.arcStage(villager, player, arcId)).orElse(0);
        int roll = CheckSeed.roll(villager.getUUID(), player.getUUID(), check.id(), arcStage,
                villager.level().getDayTime());
        // The villager's Townstead situation, only where the check authored a fit and the operator
        // allows it; read from the same one-tick snapshot the Townstead conditions use.
        int townsteadFit = check.townsteadFit()
                .filter(fit -> dev.otectus.mcaconversations.compat.Townstead.checkFitEnabled())
                .map(fit -> fit.score(dev.otectus.mcaconversations.compat.Townstead.tagsFor(villager, player),
                        dev.otectus.mcaconversations.compat.Townstead.maxCheckFit()))
                .orElse(0);
        return Optional.of(new CheckInputs(axisValue, hearts, personalityFit, publicStandingFit,
                moodAdjust, roll, check.difficulty(),
                McaConversationsConfig.COMMON.enableCheckTiers.get(), vectorEnabled, townsteadFit));
    }

    private static int personalityVectorModifier(Entity villager,
                                                 dev.otectus.mcaconversations.conversation.StanceFamily stance) {
        if (villager == null || stance == null) {
            return 0;
        }
        try {
            var idOpt = dev.otectus.mcaconversations.identity.Identity.of(villager);
            long seed = idOpt.map(dev.otectus.mcaconversations.identity.VillagerIdentityRecord::profileSeed)
                    .orElseGet(() -> villager.getUUID().getLeastSignificantBits());
            var vec = dev.otectus.mcaconversations.social.personality.PersonalityVector.derive(
                    McaCompat.getPersonality(villager).orElse(""), seed, idOpt.orElse(null));
            float raw = switch (stance) {
                case EMPATHY -> vec.get(dev.otectus.mcaconversations.social.personality.PersonalityDimension.EMPATHY) * 3.0F;
                case CURIOSITY -> vec.get(dev.otectus.mcaconversations.social.personality.PersonalityDimension.CURIOSITY) * 3.0F;
                case HUMOR -> (vec.humorReceptivity() - 0.5F) * 6.0F;
                case CHALLENGE -> (vec.get(dev.otectus.mcaconversations.social.personality.PersonalityDimension.CONFIDENCE)
                        - vec.get(dev.otectus.mcaconversations.social.personality.PersonalityDimension.RESERVEDNESS)) * 2.5F;
                case PRACTICAL_HELP -> vec.get(dev.otectus.mcaconversations.social.personality.PersonalityDimension.GENEROSITY) * 3.0F;
                case FLIRTATION, SELF_DISCLOSURE -> (vec.disclosurePacing() - 0.5F) * 5.0F;
                case RESTRAINT -> (vec.formalityBias() - 0.5F) * 4.0F;
                case DISMISSAL -> -vec.get(dev.otectus.mcaconversations.social.personality.PersonalityDimension.SUSPICION) * 2.5F;
                default -> 0.0F;
            };
            return Math.max(-3, Math.min(3, Math.round(raw)));
        } catch (Throwable ignored) {
            return 0;
        }
    }

    private static int emotionEngineModifier(Entity villager, DispositionAxis axis) {
        if (villager == null || villager.getServer() == null) {
            return 0;
        }
        try {
            var emo = dev.otectus.mcaconversations.social.emotion.EmotionEngine
                    .evaluate(villager.getServer(), villager);
            if (emo.intensity() < 0.40F || "contentment".equals(emo.dominantEmotion())) {
                return 0;
            }
            int delta = switch (emo.dominantEmotion()) {
                case "happiness", "gratitude", "relief", "pride", "excitement" -> 2;
                case "curiosity", "anticipation" -> axis == DispositionAxis.RESPECT ? 2 : 1;
                case "frustration", "stress", "fear", "grief", "embarrassment" -> -2;
                case "concern", "jealousy" -> -1;
                default -> 0;
            };
            return Math.max(-3, Math.min(3, delta));
        } catch (Throwable ignored) {
            return 0;
        }
    }

    private static boolean hasState(Entity villager, ServerPlayer player, ConversationState state) {
        String id = state.playerScoped()
                ? MemoryIds.playerScoped(state.memoryId(), player.getUUID())
                : state.memoryId();
        return McaCompat.hasMemory(villager, id);
    }
}
