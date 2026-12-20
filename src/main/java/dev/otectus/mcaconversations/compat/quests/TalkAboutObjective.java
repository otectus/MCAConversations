package dev.otectus.mcaconversations.compat.quests;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaconversations.compat.mobcompat.MobCompatProfile;
import dev.otectus.mcaquests.api.ExternalSignalObjective;
import dev.otectus.mcaquests.quest.objective.ObjectiveProgress;
import dev.otectus.mcaquests.quest.objective.QuestObjective;
import dev.otectus.mcaquests.quest.objective.QuestObjectiveType;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ExtraCodecs;

import javax.annotation.Nullable;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * MCA: Quests objective {@code mcaconversations:talk_about} — completes when the player has a
 * Conversations conversation about {@code topic} with a villager {@code count} times.
 *
 * <p>Preserves full legacy unrestricted matching when optional speaker constraints are omitted.
 * When any optional constraint ({@code speaker_uuid}, {@code speaker_role}, {@code speaker_species},
 * {@code speaker_adapter}, or {@code require_quest_giver}) is supplied, validates the server-side
 * canonical speaker context captured at real topic completion.
 */
public record TalkAboutObjective(
        String topic,
        int count,
        Optional<String> speakerUuid,
        Optional<String> speakerRole,
        Optional<String> speakerSpecies,
        Optional<String> speakerAdapter,
        boolean requireQuestGiver) implements QuestObjective, ExternalSignalObjective {

    public TalkAboutObjective(String topic, int count) {
        this(topic, count, Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(), false);
    }

    public static final Codec<TalkAboutObjective> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.STRING.fieldOf("topic").forGetter(TalkAboutObjective::topic),
            ExtraCodecs.POSITIVE_INT.optionalFieldOf("count", 1).forGetter(TalkAboutObjective::count),
            Codec.STRING.optionalFieldOf("speaker_uuid").forGetter(TalkAboutObjective::speakerUuid),
            Codec.STRING.optionalFieldOf("speaker_role").forGetter(TalkAboutObjective::speakerRole),
            Codec.STRING.optionalFieldOf("speaker_species").forGetter(TalkAboutObjective::speakerSpecies),
            Codec.STRING.optionalFieldOf("speaker_adapter").forGetter(TalkAboutObjective::speakerAdapter),
            Codec.BOOL.optionalFieldOf("require_quest_giver", false).forGetter(TalkAboutObjective::requireQuestGiver)
    ).apply(instance, TalkAboutObjective::new));

    /** Verified server-side speaker metadata active during one {@code signalTopicTalked} dispatch. */
    public record SignalSpeakerContext(
            UUID canonicalCharacterId,
            Optional<MobCompatProfile> profile,
            boolean questGiver) {
    }

    private static final ThreadLocal<SignalSpeakerContext> CURRENT_CONTEXT = new ThreadLocal<>();

    /** Set once by {@code ConversationsQuestsCompat.register()} so {@link #type()} returns the registered type. */
    static QuestObjectiveType<TalkAboutObjective> TYPE;

    public static AutoCloseable openSignalContext(SignalSpeakerContext ctx) {
        SignalSpeakerContext prev = CURRENT_CONTEXT.get();
        CURRENT_CONTEXT.set(ctx);
        return () -> {
            if (prev == null) {
                CURRENT_CONTEXT.remove();
            } else {
                CURRENT_CONTEXT.set(prev);
            }
        };
    }

    public boolean hasSpeakerConstraint() {
        return speakerUuid.isPresent()
                || speakerRole.isPresent()
                || speakerSpecies.isPresent()
                || speakerAdapter.isPresent()
                || requireQuestGiver;
    }

    @Override
    public QuestObjectiveType<?> type() {
        return TYPE;
    }

    @Override
    public Component describe() {
        return Component.translatable("mcaconversations.quests.objective.talk_about", count,
                Component.translatableWithFallback("mcaconversations.topic." + topic, topic));
    }

    @Override
    public int required() {
        return count;
    }

    @Override
    public int current(ServerPlayer player, ObjectiveProgress progress) {
        return Math.min(progress.count(), count);
    }

    @Override
    public boolean isSatisfied(ServerPlayer player, ObjectiveProgress progress) {
        return progress.count() >= count;
    }

    @Override
    public boolean isEventDriven() {
        return true;
    }

    @Override
    public boolean matchesSignal(ResourceLocation signalId, @Nullable UUID villagerUuid) {
        return matchesSignalPure(signalId, villagerUuid, CURRENT_CONTEXT.get());
    }

    /** Pure matching seam for deterministic tests covering legacy and speaker-constrained objectives. */
    public boolean matchesSignalPure(ResourceLocation signalId, @Nullable UUID villagerUuid,
                                     @Nullable SignalSpeakerContext ctx) {
        TalkAboutMatcher.SignalSpeakerContext bridged = ctx == null ? null
                : new TalkAboutMatcher.SignalSpeakerContext(
                        ctx.canonicalCharacterId(), ctx.profile(), ctx.questGiver());
        return TalkAboutMatcher.matchesSignal(
                topic, speakerUuid, speakerRole, speakerSpecies, speakerAdapter, requireQuestGiver,
                signalId, villagerUuid, bridged);
    }
}
