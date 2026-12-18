package dev.otectus.mcaconversations.compat.werewolves;

/**
 * Immutable, privacy-preserving snapshot of Werewolves facts for a conversation speaker and viewer.
 */
public record WerewolvesSnapshot(
        boolean loaded,
        boolean speakerIsWerewolf,
        String speakerForm,
        boolean speakerHumanLike,
        boolean speakerTransformed,
        boolean speakerCanTalk,
        boolean speakerIsAlpha,
        boolean speakerIsTaskMaster,
        boolean viewerIsWerewolf,
        boolean viewerPublicWerewolf,
        String viewerForm,
        boolean viewerTransformed,
        boolean fullMoon) {

    public static final String FORM_NONE = "none";
    public static final String FORM_HUMAN = "human";
    public static final String FORM_BEAST = "beast";
    public static final String FORM_BEAST4L = "beast4l";
    public static final String FORM_SURVIVALIST = "survivalist";
    public static final String FORM_UNKNOWN = "unknown";

    public static final WerewolvesSnapshot ABSENT = new WerewolvesSnapshot(
            false,
            false, FORM_NONE, true, false, true, false, false,
            false, false, FORM_NONE, false, false);
}
