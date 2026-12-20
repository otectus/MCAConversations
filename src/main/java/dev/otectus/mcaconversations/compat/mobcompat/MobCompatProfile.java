package dev.otectus.mcaconversations.compat.mobcompat;

import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * Immutable classification snapshot of one {@code MCA: Mob Compatibility} character entity,
 * including live 0.4.0+ surrender/redemption provenance and 0.4.3 identity/permission metadata.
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
        Optional<UUID> redeemedBy,
        Optional<UUID> canonicalCharacterUuid,
        Optional<UUID> actorUuid,
        int associationGeneration,
        boolean civilian,
        boolean questGiver,
        boolean temporaryEncounter,
        String factionAlignment) {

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
        canonicalCharacterUuid = canonicalCharacterUuid == null ? Optional.empty() : canonicalCharacterUuid;
        actorUuid = actorUuid == null ? Optional.empty() : actorUuid;
        associationGeneration = Math.max(0, associationGeneration);
        factionAlignment = factionAlignment == null ? "" : factionAlignment.trim().toLowerCase(Locale.ROOT);
    }

    /** Backwards-compatible 19-argument constructor defaulting 0.4.3 identity/permission fields. */
    public MobCompatProfile(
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
        this(species, subRole, adapter, actorType, standing, lifecycle, hostileRole, nativeTrader, lawEnforcement,
                surrenderStage, surrenderCause, initialSurrenderCause, betrayalCount, redeemed,
                formerAdapter, formerActorType, triggerPlayer, lastBetrayer, redeemedBy,
                Optional.empty(), Optional.empty(), 0,
                !hostileRole && !lawEnforcement,
                !hostileRole && !lawEnforcement && isActiveLifecycle(lifecycle),
                "visitor".equalsIgnoreCase(standing),
                deriveFactionAlignment(species, subRole, standing, hostileRole));
    }

    /** Backwards-compatible 9-argument constructor defaulting surrender, redemption, and 0.4.3 fields. */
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
                species, subRole, adapter, actorType, standing, lifecycle,
                hostileRole, nativeTrader, lawEnforcement,
                snap.stage(), snap.cause(), snap.initialCause(), snap.betrayalCount(), snap.redeemed(),
                snap.formerAdapter(), snap.formerActorType(),
                snap.triggerPlayer(), snap.lastBetrayer(), snap.redeemedBy(),
                canonicalCharacterUuid, actorUuid, associationGeneration,
                civilian, questGiver, temporaryEncounter, factionAlignment);
    }

    public MobCompatProfile withIdentityMetadata(
            Optional<UUID> canonicalUuid,
            Optional<UUID> actorId,
            int generation,
            boolean isCivilian,
            boolean isQuestGiver,
            boolean isTemporary,
            String alignment) {
        return new MobCompatProfile(
                species, subRole, adapter, actorType, standing, lifecycle,
                hostileRole, nativeTrader, lawEnforcement,
                surrenderStage, surrenderCause, initialSurrenderCause, betrayalCount, redeemed,
                formerAdapter, formerActorType, triggerPlayer, lastBetrayer, redeemedBy,
                canonicalUuid, actorId, generation,
                isCivilian, isQuestGiver, isTemporary,
                (alignment == null || alignment.isBlank()) ? factionAlignment : alignment);
    }

    public boolean isAquatic() {
        return species.aquatic();
    }

    public boolean isSubterranean() {
        return species.subterranean();
    }

    public boolean isCalmlySurrendered() {
        return !redeemed && "surrendered".equals(surrenderStage);
    }

    public boolean isRetaliating() {
        return "retaliating".equals(surrenderStage);
    }

    public boolean isSurrenderedOrRetaliating() {
        return isCalmlySurrendered() || isRetaliating();
    }

    public boolean hasSurrenderHistory() {
        return redeemed
                || isSurrenderedOrRetaliating()
                || !initialSurrenderCause.isEmpty()
                || betrayalCount > 0;
    }

    public boolean isRedeemedResident() {
        return redeemed;
    }

    /** True when the character transitioned cleanly out of its native role into an ordinary resident. */
    public boolean isReleasedResident() {
        return "released".equalsIgnoreCase(lifecycle);
    }

    public boolean triggeredBy(UUID playerId) {
        return playerId != null && triggerPlayer.map(playerId::equals).orElse(false);
    }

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
     * Whether the character's MCA person is socially active (including RELEASED residents whose
     * former-role history survives, while excluding waiting, suspended, visual_only, departed,
     * deceased, and quarantined states).
     */
    public boolean isSocialActive() {
        if (lifecycle == null || lifecycle.isBlank()) {
            return true;
        }
        String norm = lifecycle.trim().toLowerCase(Locale.ROOT);
        return !"suspended".equals(norm)
                && !"visual_only".equals(norm)
                && !"deceased".equals(norm)
                && !"quarantined".equals(norm)
                && !"waiting".equals(norm)
                && !"departed".equals(norm);
    }

    public String cultureId() {
        return species.cultureId();
    }

    private static boolean isActiveLifecycle(String lifecycle) {
        if (lifecycle == null || lifecycle.isBlank()) {
            return true;
        }
        return "active".equalsIgnoreCase(lifecycle.trim());
    }

    private static String deriveFactionAlignment(
            MobCompatSpecies species, MobCompatSubRole subRole, String standing, boolean hostile) {
        if (hostile || "hostile".equalsIgnoreCase(standing)) {
            return "opposing";
        }
        if ("service".equalsIgnoreCase(standing) || "resident".equalsIgnoreCase(standing)) {
            return "allied";
        }
        if (species == MobCompatSpecies.MILLAGER) {
            return "allied";
        }
        if (species == MobCompatSpecies.FANTASY_FACTION && subRole != null) {
            return switch (subRole) {
                case FACTION_KNIGHT, FACTION_KNIGHT_LEADER, FACTION_VILLAGE_GUARD,
                        FACTION_HEALER, FACTION_WIZARD -> "allied";
                case FACTION_EVIL_KNIGHT, FACTION_BANDIT, FACTION_ORC,
                        FACTION_OUTLAW_MAGE, FACTION_ILLAGER_MERCENARY -> "opposing";
                default -> "neutral";
            };
        }
        return "neutral";
    }
}
