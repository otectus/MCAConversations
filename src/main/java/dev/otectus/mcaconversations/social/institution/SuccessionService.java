package dev.otectus.mcaconversations.social.institution;

import dev.otectus.mcaconversations.api.v1.model.MemoryCategory;
import dev.otectus.mcaconversations.social.ambition.AmbitionKind;
import dev.otectus.mcaconversations.social.ambition.AmbitionManager;
import dev.otectus.mcaconversations.social.ambition.AmbitionRecord;
import dev.otectus.mcaconversations.social.ambition.AmbitionSavedData;
import dev.otectus.mcaconversations.social.memory.SocialMemorySavedData;
import dev.otectus.mcaconversations.social.memory.SocialMemoryService;
import dev.otectus.mcaconversations.social.relationship.RelationshipRecord;
import dev.otectus.mcaconversations.social.relationship.RelationshipRole;
import dev.otectus.mcaconversations.social.relationship.RelationshipSavedData;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Coordinates Four-Way Succession Isolation (public office, lease counter, designated property,
 * learned apprentice technique) and implements all three outcomes of <em>The Last Shift at the
 * Lantern</em> (Runecraft Ch. 06 &amp; Ch. 13: II-04, IV-03, T04).
 */
public final class SuccessionService {

    private static final ResourceLocation SOURCE = ResourceLocation.tryBuild("mcaconversations", "succession");

    public enum TransferChannel {
        PUBLIC_OFFICE,
        LEASE_COUNTER,
        DESIGNATED_PROPERTY,
        APPRENTICE_TECHNIQUE
    }

    public enum LanternSuccessionOutcome {
        TAMSIN_ACCEPTS_LEASE,
        TAMSIN_SEASONAL_CARRIER_WITH_IVO,
        TAMSIN_DECLINES_REGULAR_RECOMMENDS_TENANT
    }

    public record SuccessorGreetingResult(
            String greetingKey,
            String signatureMenuVariant,
            boolean citedHandoverLetter,
            boolean strangerToPlayer) {
    }

    private SuccessionService() {
    }

    /**
     * Executes an institutional site lease/counter transfer while explicitly isolating private
     * friendships, secrets, and {@code TURNING_POINT} memories on the retiring proprietor.
     */
    public static SiteInstitutionSocialRecord executeSiteSuccession(
            SiteInstitutionSavedData sites,
            RelationshipSavedData relationships,
            SocialMemorySavedData memories,
            String siteId,
            UUID retiringProprietor,
            UUID successorUuid,
            String newSignatureMenuVariant,
            Set<String> consentingContractIds,
            String handoverNoteKey,
            long businessDay) {
        if (sites == null || siteId == null || siteId.isBlank() || successorUuid == null) {
            throw new IllegalArgumentException("siteId and successorUuid required");
        }
        SiteInstitutionSocialRecord existing = sites.getSite(siteId)
                .orElse(new SiteInstitutionSocialRecord(
                        siteId, Optional.empty(), "inn", Optional.ofNullable(retiringProprietor),
                        Optional.empty(), List.of(), "hearth_stew", Set.of(), Map.of(), Set.of(),
                        SiteInstitutionSocialRecord.SCHEMA_VERSION));

        List<UUID> formers = new ArrayList<>(existing.formerProprietors());
        if (retiringProprietor != null && !formers.contains(retiringProprietor)) {
            formers.add(retiringProprietor);
        } else if (existing.activeProprietorUuid().isPresent()
                && !formers.contains(existing.activeProprietorUuid().get())) {
            formers.add(existing.activeProprietorUuid().get());
        }

        Map<String, String> nextNotes = new LinkedHashMap<>(existing.handoverNotes());
        if (handoverNoteKey != null && !handoverNoteKey.isBlank()) {
            nextNotes.put("handover_day_" + businessDay, handoverNoteKey.trim());
        }

        Set<String> keptContracts = consentingContractIds == null
                ? existing.consentingContractIds()
                : Set.copyOf(consentingContractIds);

        SiteInstitutionSocialRecord updated = new SiteInstitutionSocialRecord(
                existing.siteId(),
                existing.settlementId(),
                existing.buildingRole(),
                Optional.of(successorUuid),
                existing.deputyUuid(),
                formers,
                newSignatureMenuVariant == null || newSignatureMenuVariant.isBlank()
                        ? existing.signatureMenuVariant() : newSignatureMenuVariant,
                existing.recordedRegulars(),
                nextNotes,
                keptContracts,
                SiteInstitutionSocialRecord.SCHEMA_VERSION);
        sites.putSite(updated);

        // Intentionally do NOT copy retiringProprietor's RelationshipRecord or private memories onto successorUuid.
        // Record the institutional turning point separately on retiringProprietor (so retired Nell remains visitable)
        // and on successorUuid only for the transition event itself.
        if (memories != null && retiringProprietor != null) {
            for (UUID regular : existing.recordedRegulars()) {
                SocialMemoryService.recordTurningPoint(
                        memories,
                        retiringProprietor,
                        regular,
                        Optional.empty(),
                        Optional.empty(),
                        businessDay,
                        MemoryCategory.PERSONAL_ACHIEVEMENT,
                        "succession:" + siteId + ":" + businessDay,
                        "retired_from_" + siteId,
                        SOURCE,
                        0.85F,
                        false);
            }
        }
        return updated;
    }

    public static final String LANTERN = "cinderbank:lantern_inn";

    /** Called by the story owner when Nell gives Tamsin the key. Names and professions are never identity. */
    public static void beginLanternRetirement(SiteInstitutionSavedData sites, UUID nell, UUID tamsin) {
        SiteInstitutionSocialRecord site = sites.getSite(LANTERN).orElseThrow();
        if (!site.activeProprietorUuid().filter(nell::equals).isPresent() || nell.equals(tamsin)
                || site.handoverNotes().values().stream().anyMatch(v -> v.startsWith("nell_handover_"))) {
            throw new IllegalStateException("Invalid Lantern retirement cast or stage");
        }
        Map<String, String> notes = new LinkedHashMap<>(site.handoverNotes());
        notes.put("lantern_nell", nell.toString());
        notes.put("lantern_tamsin", tamsin.toString());
        sites.putSite(new SiteInstitutionSocialRecord(site.siteId(), site.settlementId(), site.buildingRole(),
                site.activeProprietorUuid(), site.deputyUuid(), site.formerProprietors(), site.signatureMenuVariant(),
                site.recordedRegulars(), notes, site.consentingContractIds(), site.schemaVersion()));
    }

    public static Set<String> lanternTopics(SiteInstitutionSocialRecord site, UUID speaker) {
        if (site == null || !LANTERN.equals(site.siteId()) || speaker == null) return Set.of();
        var notes = site.handoverNotes();
        if (notes.values().stream().anyMatch(Set.of("nell_handover_tamsin_accepted", "nell_handover_tamsin_on_road",
                "nell_handover_regular_recommended_tenant")::contains)) {
            return !site.formerProprietors().isEmpty() && site.activeProprietorUuid().filter(speaker::equals).isPresent()
                    && !site.formerProprietors().contains(speaker) ? Set.of("social20_lantern_counter_new_lease") : Set.of();
        }
        if (!site.activeProprietorUuid().map(UUID::toString).filter(id -> id.equals(notes.get("lantern_nell"))).isPresent()) {
            return Set.of();
        }
        if (speaker.toString().equals(notes.get("lantern_nell"))) return Set.of("social20_lantern_nell_retirement");
        if (speaker.toString().equals(notes.get("lantern_tamsin"))) return Set.of("social20_lantern_tamsin_decision");
        return site.recordedRegulars().contains(speaker) ? Set.of("social20_lantern_regular_toast") : Set.of();
    }

    /**
     * Applies one of the three authored Chapter 06 outcomes for <em>The Last Shift at the Lantern</em>.
     */
    public static SiteInstitutionSocialRecord applyLanternOutcome(
            SiteInstitutionSavedData sites,
            RelationshipSavedData relationships,
            SocialMemorySavedData memories,
            AmbitionSavedData ambitions,
            String siteId,
            UUID nellUuid,
            UUID tamsinUuid,
            UUID alternateTenantUuid,
            LanternSuccessionOutcome outcome,
            long businessDay) {
        UUID chosenSuccessor;
        String menuVariant;
        String handoverKey;

        switch (outcome) {
            case TAMSIN_ACCEPTS_LEASE -> {
                chosenSuccessor = tamsinUuid;
                menuVariant = "tamsin_spiced_cider_supper";
                handoverKey = "nell_handover_tamsin_accepted";
            }
            case TAMSIN_SEASONAL_CARRIER_WITH_IVO -> {
                // Tamsin takes a seasonal carrier job with Ivo while an interim tenant/deputy keeps the inn open.
                chosenSuccessor = alternateTenantUuid;
                menuVariant = "caravan_rye_potage";
                handoverKey = "nell_handover_tamsin_on_road";
                if (ambitions != null && tamsinUuid != null) {
                    AmbitionRecord tamsinAmbition = ambitions.peek(tamsinUuid)
                            .orElse(new AmbitionRecord(
                                    AmbitionKind.TRAVEL_SETTLEMENT, AmbitionRecord.Stage.PURSUING,
                                    businessDay, businessDay, Optional.empty()));
                    ambitions.put(tamsinUuid, tamsinAmbition
                            .withCommitment("seasonal_carrier_with_ivo", businessDay)
                            .withProgress(AmbitionRecord.Stage.PURSUING, "seasonal_road_contract",
                                    "traveling_with_ivo_before_decision", "lantern_succession", businessDay));
                }
            }
            case TAMSIN_DECLINES_REGULAR_RECOMMENDS_TENANT -> {
                chosenSuccessor = alternateTenantUuid;
                menuVariant = "barley_herb_roast";
                handoverKey = "nell_handover_regular_recommended_tenant";
                if (ambitions != null && tamsinUuid != null) {
                    AmbitionRecord tamsinAmbition = ambitions.peek(tamsinUuid)
                            .orElse(new AmbitionRecord(
                                    AmbitionKind.ESTABLISH_BUSINESS, AmbitionRecord.Stage.PURSUING,
                                    businessDay, businessDay, Optional.empty()));
                    ambitions.put(tamsinUuid, tamsinAmbition.withCommitment("exclusive:declined_inn_lease", businessDay));
                }
            }
            default -> throw new IllegalArgumentException("Unhandled outcome: " + outcome);
        }

        if (ambitions != null && nellUuid != null) {
            AmbitionRecord nellAmb = ambitions.peek(nellUuid)
                    .orElse(new AmbitionRecord(
                            AmbitionKind.RETIRE, AmbitionRecord.Stage.PURSUING,
                            businessDay, businessDay, Optional.empty()));
            ambitions.put(nellUuid, new AmbitionRecord(
                    AmbitionKind.RETIRE,
                    AmbitionRecord.Stage.WORLD_CONFIRMED_REALIZED,
                    nellAmb.startedDay(),
                    businessDay,
                    Optional.of("mcaconversations|lantern_retirement_" + outcome.name().toLowerCase()),
                    nellAmb.practicalObstacle(),
                    nellAmb.autonomousStep(),
                    nellAmb.playerContactTopic(),
                    nellAmb.activeCommitments()));
        }

        return executeSiteSuccession(
                sites, relationships, memories, siteId, nellUuid, chosenSuccessor,
                menuVariant, Set.of("cinderbank_daily_bread_supply"), handoverKey, businessDay);
    }

    /**
     * Resolves the successor's counter greeting reflecting their OWN {@link RelationshipRecord}
     * plus optional handover letter recognition — never falsely claiming prior personal friendship.
     */
    public static SuccessorGreetingResult resolveCounterGreeting(
            SiteInstitutionSocialRecord site,
            RelationshipSavedData relationships,
            UUID playerId) {
        if (site == null || site.activeProprietorUuid().isEmpty()) {
            return new SuccessorGreetingResult(
                    "mcaconversations.social20.lantern.counter.newcomer",
                    "standard_fare", false, true);
        }
        UUID proprietor = site.activeProprietorUuid().get();
        Optional<RelationshipRecord> relOpt = relationships == null
                ? Optional.empty() : relationships.peek(proprietor, playerId);
        boolean stranger = relOpt.isEmpty() || relOpt.get().hasRole(RelationshipRole.STRANGER);
        boolean regularInBook = playerId != null && site.recordedRegulars().contains(playerId);

        if (stranger && regularInBook && !site.handoverNotes().isEmpty()) {
            return new SuccessorGreetingResult(
                    "mcaconversations.social20.lantern.counter.handover_regular",
                    site.signatureMenuVariant(), true, true);
        }
        if (stranger) {
            return new SuccessorGreetingResult(
                    "mcaconversations.social20.lantern.counter.newcomer",
                    site.signatureMenuVariant(), false, true);
        }
        return new SuccessorGreetingResult(
                "mcaconversations.social20.lantern.counter.familiar",
                site.signatureMenuVariant(), false, false);
    }
}
