package dev.otectus.mcaconversations.compat.mobcompat;

import java.util.Locale;

/**
 * Pure, side-free stance selector for surrender, betrayal, redemption, and witness reactions
 * across all {@code MCA: Mob Compatibility} species, personalities, surrender causes, and heart
 * standings.
 *
 * <p>Kept independent of live server classes so JUnit can exhaustively verify every combination.
 */
public final class MobCompatSurrenderStance {

    public enum Posture {
        PLEADING("pleading"),
        BARGAINING("bargaining"),
        REMORSEFUL("remorseful"),
        DEFIANT("defiant");

        private final String id;

        Posture(String id) {
            this.id = id;
        }

        public String id() {
            return id;
        }
    }

    public enum BetrayalReaction {
        SHOCKED("shocked"),
        FURIOUS("furious"),
        COLD_RESIGNED("resigned");

        private final String id;

        BetrayalReaction(String id) {
            this.id = id;
        }

        public String id() {
            return id;
        }
    }

    public enum RedemptionTone {
        GRATEFUL("grateful"),
        HUMBLE("humble"),
        CAUTIOUS("cautious"),
        GRUDGING("grudging");

        private final String id;

        RedemptionTone(String id) {
            this.id = id;
        }

        public String id() {
            return id;
        }
    }

    public enum WitnessStance {
        WELCOMING("welcoming"),
        SKEPTICAL("skeptical"),
        ALARMED("alarmed"),
        DISAPPROVING("disapproving");

        private final String id;

        WitnessStance(String id) {
            this.id = id;
        }

        public String id() {
            return id;
        }
    }

    private MobCompatSurrenderStance() {
    }

    /**
     * Selects how a surrendering character voices their surrender based on species/role, MCA
     * personality, how they were forced to yield ({@code triggerReason}), prior relationship
     * hearts, and prior truce betrayals.
     */
    public static Posture choosePosture(
            MobCompatProfile profile,
            String personality,
            String triggerReason,
            int hearts,
            int priorBetrayals) {
        String p = norm(personality);
        String reason = norm(triggerReason);
        MobCompatSpecies species = profile == null ? MobCompatSpecies.ILLAGER : profile.species();
        MobCompatSubRole subRole = profile == null ? MobCompatSubRole.PILLAGER : profile.subRole();

        // Repeat betrayal or forced re-surrender after retaliation stiffens posture into defiance/guardedness.
        if (priorBetrayals > 0 || "retaliation_ended".equals(reason)) {
            if (isSoftPersonality(p)) {
                return Posture.BARGAINING;
            }
            return Posture.DEFIANT;
        }

        // Unarmed spawn or weapon loss often reflects circumstance or lost tool rather than a bloody rout.
        if ("spawn_unarmed".equals(reason)) {
            if (isSoftPersonality(p) || hearts >= 10) {
                return Posture.REMORSEFUL;
            }
            if (species == MobCompatSpecies.WITCH || isMagicOrCraftRole(subRole)) {
                return Posture.BARGAINING;
            }
            if (isProudOrMartialRole(subRole) || isSternPersonality(p)) {
                return Posture.DEFIANT;
            }
            return Posture.BARGAINING;
        }

        if ("low_health".equals(reason)) {
            if (isSoftPersonality(p) || hearts >= 5) {
                return Posture.PLEADING;
            }
            if (species == MobCompatSpecies.WITCH || "greedy".equals(p) || "odd".equals(p)) {
                return Posture.BARGAINING;
            }
            if (isProudOrMartialRole(subRole) && isSternPersonality(p)) {
                return Posture.DEFIANT;
            }
            return Posture.PLEADING;
        }

        if ("melee_disarm".equals(reason) || "weapon_loss".equals(reason)) {
            if (hearts >= 10 || "peaceful".equals(p)) {
                return Posture.REMORSEFUL;
            }
            if (isSoftPersonality(p)) {
                return Posture.PLEADING;
            }
            if (species == MobCompatSpecies.WITCH || isMagicOrCraftRole(subRole) || "greedy".equals(p) || "witty".equals(p)) {
                return Posture.BARGAINING;
            }
            return Posture.DEFIANT;
        }

        // Unknown / fallback reason
        if (hearts >= 15 || "peaceful".equals(p)) {
            return Posture.REMORSEFUL;
        }
        if (isSoftPersonality(p)) {
            return Posture.PLEADING;
        }
        if (species == MobCompatSpecies.WITCH || "greedy".equals(p)) {
            return Posture.BARGAINING;
        }
        return isSternPersonality(p) || isProudOrMartialRole(subRole) ? Posture.DEFIANT : Posture.BARGAINING;
    }

    /** Selects the immediate reaction when a surrendered character is struck again. */
    public static BetrayalReaction chooseBetrayalReaction(
            MobCompatProfile profile,
            String personality,
            int betrayalCount,
            int hearts) {
        String p = norm(personality);
        MobCompatSpecies species = profile == null ? MobCompatSpecies.ILLAGER : profile.species();
        MobCompatSubRole subRole = profile == null ? MobCompatSubRole.PILLAGER : profile.subRole();

        if (betrayalCount >= 2) {
            if ("strong".equals(p) || "confident".equals(p) || isProudOrMartialRole(subRole)) {
                return BetrayalReaction.FURIOUS;
            }
            return BetrayalReaction.COLD_RESIGNED;
        }
        if (species == MobCompatSpecies.WITCH || "odd".equals(p) || "cranky".equals(p)) {
            return isSternPersonality(p) ? BetrayalReaction.FURIOUS : BetrayalReaction.COLD_RESIGNED;
        }
        if (hearts >= 10 || isSoftPersonality(p)) {
            return BetrayalReaction.SHOCKED;
        }
        return BetrayalReaction.FURIOUS;
    }

    /** Selects the tone a newly redeemed character speaks with upon joining the village. */
    public static RedemptionTone chooseRedemptionTone(
            MobCompatProfile profile,
            String personality,
            String initialCause,
            int priorBetrayals,
            int hearts,
            boolean fromDialogue) {
        String p = norm(personality);
        String cause = norm(initialCause);
        MobCompatSubRole subRole = profile == null ? MobCompatSubRole.PILLAGER : profile.subRole();

        if (priorBetrayals >= 2) {
            return RedemptionTone.GRUDGING;
        }
        if (priorBetrayals == 1) {
            return RedemptionTone.CAUTIOUS;
        }
        if ("cranky".equals(p) || "odd".equals(p)) {
            return fromDialogue && hearts >= 10 ? RedemptionTone.CAUTIOUS : RedemptionTone.GRUDGING;
        }
        if ("spawn_unarmed".equals(cause) && (isSoftPersonality(p) || hearts >= 5)) {
            return RedemptionTone.HUMBLE;
        }
        if ((isSoftPersonality(p) || "peppy".equals(p) || "friendly".equals(p)) && (fromDialogue || hearts >= 0)) {
            return RedemptionTone.GRATEFUL;
        }
        if (isSternPersonality(p) || isProudOrMartialRole(subRole)) {
            return hearts >= 15 ? RedemptionTone.HUMBLE : RedemptionTone.CAUTIOUS;
        }
        return fromDialogue ? RedemptionTone.GRATEFUL : RedemptionTone.HUMBLE;
    }

    /** Selects how a nearby native villager reacts aloud to witnessing surrender, betrayal, or redemption. */
    public static WitnessStance chooseWitnessStance(
            String eventKind,
            String witnessPersonality,
            MobCompatProfile subjectProfile) {
        String kind = norm(eventKind);
        String p = norm(witnessPersonality);
        boolean formerHostile = subjectProfile == null
                || subjectProfile.species().defaultHostile()
                || subjectProfile.hostileRole();

        if ("betrayal".equals(kind)) {
            if ("timid".equals(p) || "shy".equals(p) || "anxious".equals(p)) {
                return WitnessStance.ALARMED;
            }
            return WitnessStance.DISAPPROVING;
        }
        if ("surrender".equals(kind)) {
            if ("timid".equals(p) || "shy".equals(p) || "anxious".equals(p) || "sensitive".equals(p)) {
                return WitnessStance.ALARMED;
            }
            if ("cranky".equals(p) || "strong".equals(p) || "confident".equals(p) || "greedy".equals(p)) {
                return WitnessStance.SKEPTICAL;
            }
            return formerHostile ? WitnessStance.WELCOMING : WitnessStance.ALARMED;
        }
        // "redeemed"
        if ("cranky".equals(p) || "odd".equals(p) || "greedy".equals(p)
                || ("strong".equals(p) && formerHostile)) {
            return WitnessStance.SKEPTICAL;
        }
        return WitnessStance.WELCOMING;
    }

    /** Canonical species voice bucket for surrender/betrayal/redemption speech lines. */
    public static String speciesBucket(MobCompatProfile profile) {
        if (profile == null) {
            return "default";
        }
        if (profile.species() == MobCompatSpecies.WITCH) {
            return "witch";
        }
        if (profile.species() == MobCompatSpecies.ILLAGER) {
            return "illager";
        }
        return "default";
    }

    /** Translation pool key base (without {@code /N}) for surrender speech. */
    public static String surrenderPhraseKey(Posture posture, MobCompatProfile profile) {
        Posture p = posture == null ? Posture.BARGAINING : posture;
        return "dialogue.conversations.mobcompat.surrender." + p.id() + "." + speciesBucket(profile);
    }

    /** Translation pool key base (without {@code /N}) for betrayal reaction speech. */
    public static String betrayalPhraseKey(BetrayalReaction reaction, MobCompatProfile profile) {
        BetrayalReaction r = reaction == null ? BetrayalReaction.FURIOUS : reaction;
        return "dialogue.conversations.mobcompat.betrayed." + r.id() + "." + speciesBucket(profile);
    }

    /** Translation pool key base (without {@code /N}) for redemption speech. */
    public static String redemptionPhraseKey(RedemptionTone tone, MobCompatProfile profile) {
        RedemptionTone t = tone == null ? RedemptionTone.GRATEFUL : tone;
        return "dialogue.conversations.mobcompat.redeemed." + t.id() + "." + speciesBucket(profile);
    }

    /** Translation pool key base (without {@code /N}) for nearby villager witness speech. */
    public static String witnessPhraseKey(WitnessStance stance) {
        WitnessStance s = stance == null ? WitnessStance.SKEPTICAL : stance;
        return "dialogue.conversations.mobcompat.witness." + s.id();
    }

    private static boolean isSoftPersonality(String p) {
        return "timid".equals(p)
                || "shy".equals(p)
                || "sensitive".equals(p)
                || "peaceful".equals(p)
                || "anxious".equals(p)
                || "gentle".equals(p);
    }

    private static boolean isSternPersonality(String p) {
        return "strong".equals(p)
                || "confident".equals(p)
                || "cranky".equals(p)
                || "athletic".equals(p);
    }

    private static boolean isMagicOrCraftRole(MobCompatSubRole role) {
        return role == MobCompatSubRole.ILLAGER_CONJURER
                || role == MobCompatSubRole.ILLAGER_ILLUSIONIST
                || role == MobCompatSubRole.ILLAGER_NECROMANCER
                || role == MobCompatSubRole.ILLAGER_ALCHEMIST
                || role == MobCompatSubRole.ILLAGER_PYROMANCER
                || role == MobCompatSubRole.ILLAGER_CRYOMANCER
                || role == MobCompatSubRole.ILLAGER_SCHOLAR
                || role == MobCompatSubRole.ILLAGER_ENGINEER
                || role == MobCompatSubRole.WITCH_SWAMP
                || role == MobCompatSubRole.WITCH_SPECIAL;
    }

    private static boolean isProudOrMartialRole(MobCompatSubRole role) {
        return role == MobCompatSubRole.ILLAGER_BRUTE
                || role == MobCompatSubRole.ILLAGER_HEAVY
                || role == MobCompatSubRole.DWARF_KING
                || role == MobCompatSubRole.DWARF_GUARD
                || role == MobCompatSubRole.RECRUIT_NOBLE;
    }

    private static String norm(String raw) {
        return raw == null ? "" : raw.trim().toLowerCase(Locale.ROOT);
    }
}
