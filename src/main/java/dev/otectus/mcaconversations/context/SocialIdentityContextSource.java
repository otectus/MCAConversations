package dev.otectus.mcaconversations.context;

import dev.otectus.mcaconversations.identity.Identity;
import dev.otectus.mcaconversations.identity.VillagerIdentityRecord;
import dev.otectus.mcaconversations.social.personality.PersonalityDimension;
import dev.otectus.mcaconversations.social.personality.PersonalityVector;

import java.util.List;
import java.util.Optional;

/**
 * Exposes Social Identity v2 attributes (hobbies, cultural background, religious interest,
 * familiar locations, and 15-dimension personality summary).
 */
public final class SocialIdentityContextSource implements ConversationContextSource {

    public static final String ID = "social_identity";

    private static final List<ContextKey<?>> DECLARES = List.of(
            ContextKeys.SOCIAL_IDENTITY_HOBBIES,
            ContextKeys.SOCIAL_IDENTITY_CULTURAL_BACKGROUND,
            ContextKeys.SOCIAL_IDENTITY_RELIGIOUS_INTEREST,
            ContextKeys.SOCIAL_IDENTITY_FAMILIAR_LOCATIONS,
            ContextKeys.SOCIAL_IDENTITY_PERSONALITY_SUMMARY);

    @Override
    public String id() {
        return ID;
    }

    @Override
    public List<ContextKey<?>> declares() {
        return DECLARES;
    }

    @Override
    public boolean isAvailable(ContextRequest request) {
        return Identity.enabled() && request.villager() != null;
    }

    @Override
    public void contribute(ContextSnapshotBuilder builder, ContextRequest request) {
        if (request.villager() == null) {
            builder.allUnavailable(DECLARES);
            builder.reportCapability(ContextCapabilities.Status.ABSENT, "no villager");
            return;
        }
        if (request.volatileOnly()) {
            builder.reportCapability(ContextCapabilities.Status.READY, "");
            return;
        }
        Optional<VillagerIdentityRecord> profile = Identity.of(request.villager());
        if (profile.isEmpty()) {
            builder.allUnavailable(DECLARES);
            builder.reportCapability(ContextCapabilities.Status.DEGRADED, "villager unprofiled");
            return;
        }
        VillagerIdentityRecord record = profile.get();
        builder.put(ContextKeys.SOCIAL_IDENTITY_HOBBIES, record.hobbies());
        Optional<String> culturalBackground = dev.otectus.mcaconversations.compat.mobcompat.MobCompatResolver
                .profileOf(request.villager())
                .map(dev.otectus.mcaconversations.compat.mobcompat.MobCompatProfile::cultureId)
                .or(record::culturalBackground);
        builder.put(ContextKeys.SOCIAL_IDENTITY_CULTURAL_BACKGROUND, culturalBackground);
        builder.put(ContextKeys.SOCIAL_IDENTITY_RELIGIOUS_INTEREST, record.religiousInterest());
        builder.put(ContextKeys.SOCIAL_IDENTITY_FAMILIAR_LOCATIONS, record.familiarLocations());

        PersonalityVector vec = Identity.personalityVector(request.villager());
        builder.put(ContextKeys.SOCIAL_IDENTITY_PERSONALITY_SUMMARY, summarize(vec));
        builder.reportCapability(ContextCapabilities.Status.READY, "");
    }

    private static String summarize(PersonalityVector vec) {
        boolean warm = vec.get(PersonalityDimension.EMPATHY) > 0.2F || vec.get(PersonalityDimension.GENEROSITY) > 0.2F;
        boolean reserved = vec.get(PersonalityDimension.RESERVEDNESS) > 0.2F;
        boolean curious = vec.get(PersonalityDimension.CURIOSITY) > 0.25F;
        if (warm && reserved) {
            return "warm_reserved";
        }
        if (curious) {
            return "curious_engaged";
        }
        if (vec.get(PersonalityDimension.FORMALITY) > 0.25F) {
            return "measured_formal";
        }
        if (vec.get(PersonalityDimension.SOCIABILITY) > 0.25F) {
            return "open_sociable";
        }
        return "balanced";
    }
}
