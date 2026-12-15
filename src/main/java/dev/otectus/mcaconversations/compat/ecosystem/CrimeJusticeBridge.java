package dev.otectus.mcaconversations.compat.ecosystem;

import net.minecraft.server.level.ServerPlayer;

import java.util.Optional;

/**
 * Reflection-safe witness and justice awareness facade extending {@link CrimeSocialBridge} with
 * restitution/guarantor-bail dialogue hooks while refusing to fabricate crimes, invent unverified
 * accusations, or clear official wanted state outside authoritative crime authorities (CONV-205).
 */
public final class CrimeJusticeBridge {

    public record WitnessJusticeAssessment(
            boolean witnessHasDirectKnowledge,
            boolean eligibleForRestitutionDialogue,
            boolean refusedUnverifiedAccusation,
            boolean officialRecordCleared,
            Optional<String> narrativeKey) {
    }

    private CrimeJusticeBridge() {
    }

    public static WitnessJusticeAssessment assessForPlayer(
            ServerPlayer player,
            boolean npcWitnessedIncident,
            boolean guarantorOrRestitutionReady) {
        boolean crimeModLoaded = IntegrationRegistry.isModLoaded("mcacrime");
        Optional<String> band = player == null ? Optional.empty() : CrimeSocialBridge.legalBand(player);
        long heat = player == null ? 0L : CrimeSocialBridge.heatLevel(player);
        return assessWitnessKnowledgePure(
                crimeModLoaded, npcWitnessedIncident, band, heat, guarantorOrRestitutionReady);
    }

    /**
     * Evaluates witness-scoped justice dialogue strictly honestly:
     * <ul>
     *   <li>If an NPC did not directly witness an incident and no official wanted band exists, any
     *       accusation prompt is refused ({@code refusedUnverifiedAccusation = true}).</li>
     *   <li>MCA: Conversations NEVER mutates or clears official {@code officialRecordCleared} state.</li>
     * </ul>
     */
    public static WitnessJusticeAssessment assessWitnessKnowledgePure(
            boolean crimeModLoaded,
            boolean npcWitnessedIncident,
            Optional<String> officialBand,
            long heatLevel,
            boolean guarantorOrRestitutionReady) {
        boolean hasOfficialFlag = crimeModLoaded && (heatLevel > 0L
                || (officialBand != null && officialBand.isPresent()
                && !officialBand.get().isBlank()
                && !"clear".equalsIgnoreCase(officialBand.get())));

        if (!npcWitnessedIncident && !hasOfficialFlag) {
            return new WitnessJusticeAssessment(
                    false,
                    false,
                    true,
                    false,
                    Optional.of("mcaconversations.justice.refuse_unverified"));
        }

        boolean restitutionEligible = hasOfficialFlag && guarantorOrRestitutionReady;
        return new WitnessJusticeAssessment(
                npcWitnessedIncident,
                restitutionEligible,
                false,
                false, // Never autonomously clears wanted records
                Optional.of(restitutionEligible
                        ? "mcaconversations.justice.restitution_dialogue"
                        : "mcaconversations.justice.witness_account"));
    }
}
