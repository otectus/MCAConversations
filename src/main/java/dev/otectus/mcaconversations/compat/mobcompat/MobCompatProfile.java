package dev.otectus.mcaconversations.compat.mobcompat;

import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * Immutable classification snapshot of one {@code MCA: Mob Compatibility} character entity,
 * including live 0.4.0 surrender and redemption provenance when present.
 */
public record MobCompatProfile(
        MobCompatSpecies species,
        MobCompatSubRole subRole,
        String adapter,
        String actorType,
        String standing,
        String lifecycle,
        boolean hostileRole,
        boolean nativeTrader,
        boolean lawEnforcement,
        String surrenderStage,
        String surrenderCause,
        String initialSurrenderCause,
        int betrayalCount,
        boolean redeemed,
        String formerAdapter,
        String formerActorType,
        Optional<UUID> triggerPlayer,
        Optional<UUID> lastBetrayer,
        Optional<UUID> redeemedBy) {

    public MobCompatProfile {
        surrenderStage = surrenderStage == null || surrenderStage.isBlank()
                ? "none"
                : surrenderStage.trim().toLowerCase(Locale.ROOT);
        surrenderCause = surrenderCause == null ? "" : surrenderCause.trim().toLowerCase(Locale.ROOT);
        initialSurrenderCause = initialSurrenderCause == null
                ? ""
                : initialSurrenderCause.trim().toLowerCase(Locale.ROOT);
        betrayalCount = Math.max(0, betrayalCount);
        formerAdapter = formerAdapter == null ? "" : formerAdapter;
        formerActorType = formerActorType == null ? "" : formerActorType;
        triggerPlayer = triggerPlayer == null ? Optional.empty() : triggerPlayer;
        lastBetrayer = lastBetrayer == null ? Optional.empty() : lastBetrayer;
        redeemedBy = redeemedBy == null ? Optional.empty() : redeemedBy;
    }

    /** Backwards-compatible 9-argument constructor defaulting surrender and redemption state. */
    public MobCompatProfile(
            MobCompatSpecies species,
            MobCompatSubRole subRole,
            String adapter,
            String actorType,
            String standing,
            String lifecycle,
            boolean hostileRole,
            boolean nativeTrader,
            boolean lawEnforcement) {
        this(species, subRole, adapter, actorType, standing, lifecycle, hostileRole, nativeTrader, lawEnforcement,
                "none", "", "", 0, false, "", "", Optional.empty(), Optional.empty(), Optional.empty());
    }

    public MobCompatProfile withSurrenderSnapshot(MobCompatBridge.SurrenderSnapshot snap) {
        if (snap == null) {
            return this;
        }
        return new MobCompatProfile(
                species,
                subRole,
                adapter,
                actorType,
                standing,
                lifecycle,
                hostileRole,
                nativeTrader,
                lawEnforcement,
                snap.stage(),
                snap.cause(),
                snap.initialCause(),
                snap.betrayalCount(),
                snap.redeemed(),
                snap.formerAdapter(),
                snap.formerActorType(),
                snap.triggerPlayer(),
                snap.lastBetrayer(),
                snap.redeemedBy());
    }

    public boolean isAquatic() {
        return species.aquatic();
    }

    public boolean isSubterranean() {
        return species.subterranean();
    }

    /** True while a character is currently in a calm, non-retaliating surrendered state. */
    public boolean isCalmlySurrendered() {
        return !redeemed && "surrendered".equals(surrenderStage);
    }

    /** True while a surrendered character is actively retaliating after being attacked. */
    public boolean isRetaliating() {
        return "retaliating".equals(surrenderStage);
    }

    /** True while currently in either surrendered stage ({@code surrendered} or {@code retaliating}). */
    public boolean isSurrenderedOrRetaliating() {
        return isCalmlySurrendered() || isRetaliating();
    }

    /** True when the entity is currently surrendered, has an initial surrender cause, betrayals, or was redeemed. */
    public boolean hasSurrenderHistory() {
        return redeemed
                || isSurrenderedOrRetaliating()
                || !initialSurrenderCause.isEmpty()
                || betrayalCount > 0;
    }

    /** True if this NPC began as a hostile/surrendered character and has since been redeemed into a resident. */
    public boolean isRedeemedResident() {
        return redeemed;
    }

    /** True when the supplied player UUID triggered this character's surrender. */
    public boolean triggeredBy(UUID playerId) {
        return playerId != null && triggerPlayer.map(playerId::equals).orElse(false);
    }

    /** Effective current or initial surrender cause, defaulting to {@code "unknown"} when empty. */
    public String effectiveSurrenderCause() {
        if (!surrenderCause.isEmpty()) {
            return surrenderCause;
        }
        if (!initialSurrenderCause.isEmpty()) {
            return initialSurrenderCause;
        }
        return "unknown";
    }

    /**
     * Whether the character's MCA person is socially active rather than suspended/visual-only or
     * deceased/quarantined.
     */
    public boolean isSocialActive() {
        if (lifecycle == null || lifecycle.isBlank()) {
            return true;
        }
        String norm = lifecycle.trim().toLowerCase(Locale.ROOT);
        return !"suspended".equals(norm)
                && !"visual_only".equals(norm)
                && !"deceased".equals(norm)
                && !"quarantined".equals(norm);
    }

    /** Cultural background identifier exposed to Social Identity v2 and 2.0.0 social dialogues. */
    public String cultureId() {
        return species.cultureId();
    }
}
