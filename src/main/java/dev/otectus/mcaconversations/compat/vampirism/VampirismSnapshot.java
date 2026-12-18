package dev.otectus.mcaconversations.compat.vampirism;

/**
 * Immutable, privacy-preserving snapshot of Vampirism facts for a conversation speaker, viewer,
 * and surrounding village totem.
 *
 * <p>Public fields never expose hidden infections or disguised player allegiances.
 */
public record VampirismSnapshot(
        boolean loaded,
        String speakerFaction,
        String speakerPublicFaction,
        String speakerEntityKind,
        boolean speakerIsVampire,
        boolean speakerIsHunter,
        boolean speakerIsServiceNpc,
        boolean speakerIsHostileNpc,
        boolean speakerHostileToViewer,
        String viewerPublicFaction,
        String viewerTrueFaction,
        int viewerRank,
        int viewerLordLevel,
        boolean viewerDisguised,
        String villageControllingFaction,
        String villageCapturingFaction,
        boolean villageContested) {

    public static final String FACTION_NONE = "none";
    public static final String FACTION_VAMPIRE = "vampire";
    public static final String FACTION_HUNTER = "hunter";
    public static final String FACTION_WEREWOLF = "werewolf";
    public static final String FACTION_UNKNOWN = "unknown";

    public static final VampirismSnapshot ABSENT = new VampirismSnapshot(
            false,
            FACTION_NONE, FACTION_NONE, "other",
            false, false, false, false, false,
            FACTION_NONE, FACTION_NONE, 0, 0, false,
            FACTION_UNKNOWN, FACTION_NONE, false);

    public boolean samePublicFaction() {
        return !FACTION_NONE.equals(speakerPublicFaction)
                && !FACTION_UNKNOWN.equals(speakerPublicFaction)
                && speakerPublicFaction.equals(viewerPublicFaction);
    }

    public boolean opposingPublicFaction() {
        if (FACTION_NONE.equals(speakerPublicFaction) || FACTION_UNKNOWN.equals(speakerPublicFaction)) {
            return false;
        }
        if (FACTION_VAMPIRE.equals(speakerPublicFaction)) {
            return !FACTION_VAMPIRE.equals(viewerPublicFaction);
        }
        if (FACTION_HUNTER.equals(speakerPublicFaction)) {
            return FACTION_VAMPIRE.equals(viewerPublicFaction);
        }
        return false;
    }
}
