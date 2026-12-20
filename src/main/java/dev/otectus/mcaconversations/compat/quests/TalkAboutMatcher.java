package dev.otectus.mcaconversations.compat.quests;

import dev.otectus.mcaconversations.compat.mobcompat.MobCompatProfile;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * Pure, dependency-free matcher for {@code mcaconversations:talk_about} quest objectives.
 * Kept free of {@code dev.otectus.mcaquests.*} imports so both production code and unit tests
 * can verify legacy and speaker-constrained matching without optional Quests on the classpath.
 */
public final class TalkAboutMatcher {

    /** Verified server-side speaker metadata active during one {@code signalTopicTalked} dispatch. */
    public record SignalSpeakerContext(
            UUID canonicalCharacterId,
            Optional<MobCompatProfile> profile,
            boolean questGiver) {
    }

    private TalkAboutMatcher() {
    }

    public static boolean hasSpeakerConstraint(
            Optional<String> speakerUuid,
            Optional<String> speakerRole,
            Optional<String> speakerSpecies,
            Optional<String> speakerAdapter,
            boolean requireQuestGiver) {
        return (speakerUuid != null && speakerUuid.isPresent())
                || (speakerRole != null && speakerRole.isPresent())
                || (speakerSpecies != null && speakerSpecies.isPresent())
                || (speakerAdapter != null && speakerAdapter.isPresent())
                || requireQuestGiver;
    }

    public static boolean matchesSignal(
            String topic,
            Optional<String> speakerUuid,
            Optional<String> speakerRole,
            Optional<String> speakerSpecies,
            Optional<String> speakerAdapter,
            boolean requireQuestGiver,
            ResourceLocation signalId,
            @Nullable UUID villagerUuid,
            @Nullable SignalSpeakerContext ctx) {
        if (signalId == null || topic == null || topic.isBlank()
                || !"mcaconversations".equals(signalId.getNamespace())
                || !topic.equals(signalId.getPath())) {
            return false;
        }
        if (!hasSpeakerConstraint(speakerUuid, speakerRole, speakerSpecies, speakerAdapter, requireQuestGiver)) {
            return true;
        }
        UUID effectiveSpeaker = ctx != null && ctx.canonicalCharacterId() != null
                ? ctx.canonicalCharacterId() : villagerUuid;
        if (speakerUuid != null && speakerUuid.isPresent()) {
            if (effectiveSpeaker == null
                    || !speakerUuid.get().trim().equalsIgnoreCase(effectiveSpeaker.toString())) {
                return false;
            }
        }
        if (requireQuestGiver) {
            if (ctx == null || !ctx.questGiver()) {
                return false;
            }
        }
        boolean needsProfile = (speakerRole != null && speakerRole.isPresent())
                || (speakerSpecies != null && speakerSpecies.isPresent())
                || (speakerAdapter != null && speakerAdapter.isPresent());
        if (needsProfile) {
            if (ctx == null || ctx.profile().isEmpty()) {
                return false;
            }
            MobCompatProfile p = ctx.profile().get();
            if (speakerRole != null && speakerRole.isPresent()
                    && !norm(speakerRole.get()).equals(p.subRole().id())) {
                return false;
            }
            if (speakerSpecies != null && speakerSpecies.isPresent()
                    && !norm(speakerSpecies.get()).equals(p.species().id())) {
                return false;
            }
            if (speakerAdapter != null && speakerAdapter.isPresent()) {
                String wanted = norm(speakerAdapter.get());
                String actual = norm(p.adapter());
                int colon = actual.indexOf(':');
                String shortActual = colon >= 0 ? actual.substring(colon + 1) : actual;
                if (!wanted.equals(actual) && !wanted.equals(shortActual)) {
                    return false;
                }
            }
        }
        return true;
    }

    private static String norm(String raw) {
        return raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
    }
}
