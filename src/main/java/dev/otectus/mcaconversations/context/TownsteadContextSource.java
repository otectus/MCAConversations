package dev.otectus.mcaconversations.context;

import dev.otectus.mcaconversations.compat.CapitalsCompat;
import dev.otectus.mcaconversations.compat.KingdomsIdentity;
import dev.otectus.mcaconversations.compat.Townstead;
import dev.otectus.mcaconversations.compat.TownsteadCapability;
import dev.otectus.mcaconversations.compat.TownsteadCareerView;
import dev.otectus.mcaconversations.compat.TownsteadChronicles;
import dev.otectus.mcaconversations.compat.TownsteadGovernanceView;
import dev.otectus.mcaconversations.compat.TownsteadNeedsView;
import dev.otectus.mcaconversations.compat.TownsteadSnapshot;
import dev.otectus.mcaconversations.compat.TownsteadSystems;
import dev.otectus.mcaconversations.compat.TownsteadVillagerView;

import java.util.List;
import java.util.Locale;

/**
 * What Townstead says about the speaking villager, as ordinary context fields (Townstead spec §7,
 * §16), so a topic pack's scenes can gate on a shift, a need or the village's spirit the same way
 * they gate on the weather.
 *
 * <p>Every field is UNAVAILABLE without Townstead, with the integration switched off, or with its
 * content switched off. A part Townstead could not supply for this villager — no calendar bound, not
 * standing in a building, no spirit for the village — is UNKNOWN rather than a false answer.
 * Deliberately absent: genes, carried variants, fertility and heritage fractions, which ordinary
 * content has no business reading (spec §15.2).
 *
 * <h2>API v1 fields (1.8.2)</h2>
 *
 * <p>Temperature, training, work, hangout, culture, legitimacy and what the villager has heard come
 * from Townstead's public API v1 and each is UNAVAILABLE unless that capability bound, the matching
 * Townstead system runs in this world, and Conversations' own switch for it is on. A need Townstead
 * reports switched off for this villager reads {@code disabled}, distinct from UNKNOWN, so no care
 * line is ever written for a need the villager does not have. Legitimacy is offered only where
 * Townstead itself governs and neither MCA: Capitals nor MCA: Kingdoms is installed to name a
 * different ruler.
 */
public final class TownsteadContextSource implements ConversationContextSource {
    public static final String ID = "townstead";

    private static final List<ContextKey<?>> DECLARES = List.of(
            ContextKeys.TOWNSTEAD_PRESENT, ContextKeys.TOWNSTEAD_ACTIVITY, ContextKeys.TOWNSTEAD_NEED,
            ContextKeys.TOWNSTEAD_NEED_CRISIS, ContextKeys.TOWNSTEAD_HUNGER, ContextKeys.TOWNSTEAD_THIRST,
            ContextKeys.TOWNSTEAD_FATIGUE, ContextKeys.TOWNSTEAD_LIFE_STAGE, ContextKeys.TOWNSTEAD_AGE,
            ContextKeys.TOWNSTEAD_PROFESSION_LEVEL, ContextKeys.TOWNSTEAD_SKILLS, ContextKeys.TOWNSTEAD_BUILDING,
            ContextKeys.TOWNSTEAD_SPECIES, ContextKeys.TOWNSTEAD_SPIRIT_TIER, ContextKeys.TOWNSTEAD_SPIRIT,
            ContextKeys.TOWNSTEAD_SPIRIT_KIND, ContextKeys.TOWNSTEAD_MONTH, ContextKeys.TOWNSTEAD_WEEKDAY,
            ContextKeys.TOWNSTEAD_TEMPERATURE, ContextKeys.TOWNSTEAD_THERMAL, ContextKeys.TOWNSTEAD_PROFESSION_TIER,
            ContextKeys.TOWNSTEAD_MAX_TIER, ContextKeys.TOWNSTEAD_TRAINING, ContextKeys.TOWNSTEAD_WORK,
            ContextKeys.TOWNSTEAD_HANGOUT, ContextKeys.TOWNSTEAD_VENUE, ContextKeys.TOWNSTEAD_CULTURE,
            ContextKeys.TOWNSTEAD_LEGITIMACY, ContextKeys.TOWNSTEAD_HEARD);

    /**
     * Which optional groups may be read: the effective combination of Conversations' switches and the
     * world's Townstead Switchboard, computed once per contribution.
     *
     * @param heard the villager's heard band; {@code null} when unavailable, empty when unknown yet
     */
    record Gates(boolean shifts, boolean careers, boolean careerApi, boolean work, boolean hangouts,
                 boolean thermal, boolean culture, boolean politics, String heard) {

        /** Every group open, for the pure half's tests. */
        static final Gates ALL = new Gates(true, true, true, true, true, true, true, true, null);

        static Gates current(net.minecraft.world.entity.Entity villager) {
            return current(villager, false);
        }

        static Gates current(net.minecraft.world.entity.Entity villager, boolean volatileOnly) {
            TownsteadChronicles.Heard heard = TownsteadChronicles.heard(villager);
            boolean careers = !volatileOnly && Townstead.careersEnabled();
            return new Gates(Townstead.system(TownsteadSystems.SHIFTS), careers,
                    careers && Townstead.has(TownsteadCapability.READ_CAREER),
                    Townstead.workTopicsEnabled() && Townstead.has(TownsteadCapability.READ_WORK),
                    Townstead.hangoutContextEnabled() && Townstead.has(TownsteadCapability.READ_HANGOUTS),
                    Townstead.thermalDialogueEnabled() && Townstead.has(TownsteadCapability.READ_DYNAMIC_NEEDS),
                    !volatileOnly && Townstead.cultureTopicsEnabled() && Townstead.has(TownsteadCapability.READ_VILLAGE),
                    !volatileOnly && Townstead.politicsEnabled() && Townstead.has(TownsteadCapability.READ_POLITICS)
                            && !CapitalsCompat.isActive() && KingdomsIdentity.installed().isEmpty(),
                    heard.state() == TownsteadChronicles.State.UNAVAILABLE ? null : heard.band());
        }
    }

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
        return request.villager() != null && Townstead.contentEnabled();
    }

    @Override
    public void contribute(ContextSnapshotBuilder builder, ContextRequest request) {
        if (!isAvailable(request)) {
            builder.allUnavailable(DECLARES);
            builder.reportCapability(ContextCapabilities.Status.ABSENT, "Townstead not active");
            return;
        }
        contribute(builder, Townstead.snapshot(request.villager()),
                Gates.current(request.villager(), request.volatileOnly()), request.volatileOnly());
        builder.reportCapability(ContextCapabilities.Status.READY, "");
    }

    /** The pure half, so the mapping is testable with a hand-built snapshot. */
    static void contribute(ContextSnapshotBuilder builder, TownsteadSnapshot snapshot) {
        contribute(builder, snapshot, Gates.ALL, false);
    }

    static void contribute(ContextSnapshotBuilder builder, TownsteadSnapshot snapshot, Gates gates) {
        contribute(builder, snapshot, gates, false);
    }

    static void contribute(ContextSnapshotBuilder builder, TownsteadSnapshot snapshot, Gates gates,
                           boolean volatileOnly) {
        TownsteadVillagerView villager = snapshot.villager();
        boolean hasVillager = snapshot.live() && !villager.isEmpty();
        builder.put(ContextKeys.TOWNSTEAD_PRESENT, hasVillager);
        if (hasVillager) {
            TownsteadNeedsView needs = villager.needs();
            if (gates.shifts()) {
                builder.put(ContextKeys.TOWNSTEAD_ACTIVITY, villager.schedule().currentActivity());
            } else {
                builder.unavailable(ContextKeys.TOWNSTEAD_ACTIVITY);
            }
            if (needs.known()) {
                putOrUnknown(builder, ContextKeys.TOWNSTEAD_NEED, "unknown".equals(needs.primaryNeed())
                        ? "" : needs.primaryNeed());
                builder.put(ContextKeys.TOWNSTEAD_NEED_CRISIS, needs.inCrisis());
                putOrUnknown(builder, ContextKeys.TOWNSTEAD_HUNGER, needs.hungerState());
                putOrUnknown(builder, ContextKeys.TOWNSTEAD_THIRST, needs.thirstState());
                putOrUnknown(builder, ContextKeys.TOWNSTEAD_FATIGUE, needs.fatigueState());
            } else {
                for (ContextKey<?> key : List.of(ContextKeys.TOWNSTEAD_NEED, ContextKeys.TOWNSTEAD_NEED_CRISIS,
                        ContextKeys.TOWNSTEAD_HUNGER, ContextKeys.TOWNSTEAD_THIRST, ContextKeys.TOWNSTEAD_FATIGUE)) {
                    builder.unknown(key);
                }
            }
            if (gates.thermal() && needs.dynamic()) {
                putOrUnknown(builder, ContextKeys.TOWNSTEAD_TEMPERATURE, needs.temperatureState());
                putOrUnknown(builder, ContextKeys.TOWNSTEAD_THERMAL, needs.thermalSide());
            } else {
                builder.unavailable(ContextKeys.TOWNSTEAD_TEMPERATURE);
                builder.unavailable(ContextKeys.TOWNSTEAD_THERMAL);
            }
            if (!volatileOnly) {
                putOrUnknown(builder, ContextKeys.TOWNSTEAD_LIFE_STAGE, villager.life().lifeStage());
                builder.put(ContextKeys.TOWNSTEAD_AGE, villager.life().ageDescription());
                if (!gates.careers()) {
                    builder.unavailable(ContextKeys.TOWNSTEAD_PROFESSION_LEVEL);
                    builder.unavailable(ContextKeys.TOWNSTEAD_SKILLS);
                } else {
                    if (villager.profession().employed()) {
                        builder.put(ContextKeys.TOWNSTEAD_PROFESSION_LEVEL, villager.profession().level());
                    } else {
                        builder.unknown(ContextKeys.TOWNSTEAD_PROFESSION_LEVEL);
                    }
                    builder.put(ContextKeys.TOWNSTEAD_SKILLS, villager.profession().skills());
                }
            }
            builder.put(ContextKeys.TOWNSTEAD_BUILDING,
                    snapshot.building().present() ? snapshot.building().family() : "none");
        } else {
            for (ContextKey<?> key : List.of(ContextKeys.TOWNSTEAD_ACTIVITY, ContextKeys.TOWNSTEAD_NEED,
                    ContextKeys.TOWNSTEAD_NEED_CRISIS, ContextKeys.TOWNSTEAD_HUNGER, ContextKeys.TOWNSTEAD_THIRST,
                    ContextKeys.TOWNSTEAD_FATIGUE, ContextKeys.TOWNSTEAD_LIFE_STAGE, ContextKeys.TOWNSTEAD_AGE,
                    ContextKeys.TOWNSTEAD_PROFESSION_LEVEL, ContextKeys.TOWNSTEAD_SKILLS,
                    ContextKeys.TOWNSTEAD_BUILDING, ContextKeys.TOWNSTEAD_TEMPERATURE,
                    ContextKeys.TOWNSTEAD_THERMAL)) {
                builder.unknown(key);
            }
        }
        if (!volatileOnly) {
            putOrUnknown(builder, ContextKeys.TOWNSTEAD_SPECIES, snapshot.origin().effectiveSpecies());
            if (snapshot.spirit().isEmpty()) {
                builder.unknown(ContextKeys.TOWNSTEAD_SPIRIT_TIER);
                builder.unknown(ContextKeys.TOWNSTEAD_SPIRIT);
                builder.unknown(ContextKeys.TOWNSTEAD_SPIRIT_KIND);
            } else {
                builder.put(ContextKeys.TOWNSTEAD_SPIRIT_TIER, snapshot.spirit().tier());
                putOrUnknown(builder, ContextKeys.TOWNSTEAD_SPIRIT, snapshot.spirit().primaryId());
                putOrUnknown(builder, ContextKeys.TOWNSTEAD_SPIRIT_KIND, snapshot.spirit().classification());
            }
            if (snapshot.calendar().isEmpty()) {
                builder.unknown(ContextKeys.TOWNSTEAD_MONTH);
                builder.unknown(ContextKeys.TOWNSTEAD_WEEKDAY);
            } else {
                builder.put(ContextKeys.TOWNSTEAD_MONTH, snapshot.calendar().month());
                builder.put(ContextKeys.TOWNSTEAD_WEEKDAY, snapshot.calendar().dayOfWeek());
            }
        }
        contributeV1(builder, snapshot, gates, volatileOnly);
    }

    private static void contributeV1(ContextSnapshotBuilder builder, TownsteadSnapshot snapshot, Gates gates,
                                     boolean volatileOnly) {
        if (!volatileOnly) {
            TownsteadCareerView career = gates.careerApi() ? snapshot.career() : TownsteadCareerView.EMPTY;
            if (!gates.careerApi()) {
                builder.unavailable(ContextKeys.TOWNSTEAD_PROFESSION_TIER);
                builder.unavailable(ContextKeys.TOWNSTEAD_MAX_TIER);
                builder.unavailable(ContextKeys.TOWNSTEAD_TRAINING);
            } else if (!career.known()) {
                builder.unknown(ContextKeys.TOWNSTEAD_PROFESSION_TIER);
                builder.unknown(ContextKeys.TOWNSTEAD_MAX_TIER);
                builder.unknown(ContextKeys.TOWNSTEAD_TRAINING);
            } else {
                builder.put(ContextKeys.TOWNSTEAD_TRAINING, career.trainingState());
                if (career.progressive() && career.tier() > 0) {
                    builder.put(ContextKeys.TOWNSTEAD_PROFESSION_TIER, career.tier());
                    builder.put(ContextKeys.TOWNSTEAD_MAX_TIER, career.maxTier());
                } else {
                    // No track means no tier: never a substituted vanilla trade level.
                    builder.unknown(ContextKeys.TOWNSTEAD_PROFESSION_TIER);
                    builder.unknown(ContextKeys.TOWNSTEAD_MAX_TIER);
                }
            }
        }
        if (gates.work()) {
            putOrUnknown(builder, ContextKeys.TOWNSTEAD_WORK, snapshot.work().orderState());
        } else {
            builder.unavailable(ContextKeys.TOWNSTEAD_WORK);
        }
        if (gates.hangouts()) {
            putOrUnknown(builder, ContextKeys.TOWNSTEAD_HANGOUT, snapshot.hangout().state());
            putOrUnknown(builder, ContextKeys.TOWNSTEAD_VENUE,
                    snapshot.hangout().visiting() ? snapshot.hangout().venuePath() : "");
        } else {
            builder.unavailable(ContextKeys.TOWNSTEAD_HANGOUT);
            builder.unavailable(ContextKeys.TOWNSTEAD_VENUE);
        }
        if (!volatileOnly) {
            if (gates.culture()) {
                putOrUnknown(builder, ContextKeys.TOWNSTEAD_CULTURE, snapshot.village().knownCulture());
            } else {
                builder.unavailable(ContextKeys.TOWNSTEAD_CULTURE);
            }
            TownsteadGovernanceView governance = snapshot.governance();
            if (!gates.politics()) {
                builder.unavailable(ContextKeys.TOWNSTEAD_LEGITIMACY);
            } else {
                putOrUnknown(builder, ContextKeys.TOWNSTEAD_LEGITIMACY,
                        governance.townsteadGoverns() ? governance.legitimacyBand() : "");
            }
        }
        if (gates.heard() == null) {
            builder.unavailable(ContextKeys.TOWNSTEAD_HEARD);
        } else {
            putOrUnknown(builder, ContextKeys.TOWNSTEAD_HEARD, gates.heard());
        }
    }

    private static void putOrUnknown(ContextSnapshotBuilder builder, ContextKey<String> key, String value) {
        if (value == null || value.isBlank()) {
            builder.unknown(key);
        } else {
            builder.put(key, value.toLowerCase(Locale.ROOT));
        }
    }
}
