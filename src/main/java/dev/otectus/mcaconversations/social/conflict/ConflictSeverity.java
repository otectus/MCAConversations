package dev.otectus.mcaconversations.social.conflict;

/**
 * Graduated severity distinguishing minor misunderstandings from breaches of trust or crimes.
 */
public enum ConflictSeverity {
    MINOR_DISAGREEMENT(0.20F, -0.08F, 0.00F),
    BROKEN_PROMISE(0.35F, -0.22F, -0.25F),
    BETRAYAL(0.70F, -0.55F, -0.40F),
    CRIMINAL_OFFENSE(0.85F, -0.70F, -0.50F);

    private final float resentmentDelta;
    private final float trustDelta;
    private final float reliabilityDelta;

    ConflictSeverity(float resentmentDelta, float trustDelta, float reliabilityDelta) {
        this.resentmentDelta = resentmentDelta;
        this.trustDelta = trustDelta;
        this.reliabilityDelta = reliabilityDelta;
    }

    public float resentmentDelta() {
        return resentmentDelta;
    }

    public float trustDelta() {
        return trustDelta;
    }

    public float reliabilityDelta() {
        return reliabilityDelta;
    }
}
