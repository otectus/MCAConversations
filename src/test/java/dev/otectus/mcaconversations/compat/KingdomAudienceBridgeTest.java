package dev.otectus.mcaconversations.compat;

import dev.otectus.mcaconversations.compat.ecosystem.KingdomsSocialBridge;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies reflection-only binding, clean degradation when Kingdoms is absent, typed payload parsing,
 * and strict collection bounds on {@link KingdomAudienceBridge} and {@link KingdomsSocialBridge}.
 */
class KingdomAudienceBridgeTest {

    @AfterEach
    void cleanup() {
        KingdomAudienceBridge.reset();
        dev.otectus.mcaconversations.api.v1.spi.SocialExtensionRegistry.instance().clearAllForTesting();
    }

    @Test
    void degradesSafelyWhenKingdomsAbsent() {
        KingdomAudienceBridge.reset();
        assertFalse(KingdomAudienceBridge.isAvailable());
        assertEquals(KingdomAudienceBridge.Capabilities.UNAVAILABLE, KingdomAudienceBridge.capabilities(null));
        var page = KingdomAudienceBridge.open(null, null, UUID.randomUUID());
        assertFalse(page.ok());
        assertFalse(KingdomsSocialBridge.hasAudienceApi());
    }

    @Test
    void parsesAndBoundsPayloadFromTestProvider() {
        UUID choice1 = UUID.randomUUID();
        UUID backId = UUID.randomUUID();
        UUID opId = UUID.randomUUID();

        List<Map<String, Object>> manyOptions = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            manyOptions.add(Map.of(
                    "choiceHandle", (i == 0 ? choice1 : UUID.randomUUID()).toString(),
                    "label", "Option " + i,
                    "subtitle", "Details " + i,
                    "disabledReason", "",
                    "badgeText", i == 0 ? "NEW" : "",
                    "enabled", true,
                    "highlighted", i == 0,
                    "requiresConfirmation", i == 1));
        }

        Map<String, Object> rawPage = new LinkedHashMap<>();
        rawPage.put("ok", true);
        rawPage.put("pageRevision", 4L);
        rawPage.put("activeCategoryId", "mcakingdoms:politics");
        rawPage.put("activeSubjectKey", "staffing_review");
        rawPage.put("speakerLine", "I can take on Registrar for Oakford. Shall I take the post?");
        rawPage.put("statusLine", "");
        rawPage.put("canBack", true);
        rawPage.put("backChoiceHandle", backId.toString());
        rawPage.put("acceptsInput", true);
        rawPage.put("inputHint", "Optional note");
        rawPage.put("outcomeKind", "APPLIED");
        rawPage.put("checkOperationId", opId.toString());
        rawPage.put("categories", List.of(Map.of(
                "id", "mcakingdoms:politics",
                "titleKey", "mcakingdoms.audience.tab.politics",
                "badgeText", "1",
                "sortOrder", 82,
                "options", manyOptions)));

        KingdomAudienceBridge.PageView parsed = KingdomAudienceBridge.parsePage(rawPage);
        assertTrue(parsed.ok());
        assertEquals(4L, parsed.pageRevision());
        assertEquals("mcakingdoms:politics", parsed.activeCategoryId());
        assertTrue(parsed.canBack());
        assertEquals(backId, parsed.backChoiceHandle());
        assertTrue(parsed.acceptsInput());
        assertEquals("APPLIED", parsed.outcomeKind());
        assertEquals(opId, parsed.checkOperationId());
        assertEquals(1, parsed.categories().size());
        // Strict 8-option ceiling per category
        assertEquals(KingdomAudienceBridge.MAX_OPTIONS_PER_CATEGORY, parsed.categories().get(0).options().size());
        assertEquals(choice1, parsed.categories().get(0).options().get(0).choiceHandle());
        assertTrue(parsed.categories().get(0).options().get(1).requiresConfirmation());
    }

    @Test
    void parsesExactAudienceEngineContractShapeIncludingSwitchHandlesAndHandoffs() {
        UUID switchPol = UUID.randomUUID();
        UUID optHandle = UUID.randomUUID();
        UUID handoffHandle = UUID.randomUUID();
        UUID backHandle = UUID.randomUUID();
        UUID opId = UUID.randomUUID();

        Map<String, Object> opt1 = new LinkedHashMap<>();
        opt1.put("handle", optHandle.toString());
        opt1.put("choiceHandle", optHandle.toString());
        opt1.put("label", "Appoint Mara as Registrar");
        opt1.put("detail", "Local jurisdiction");
        opt1.put("subtitle", "Local jurisdiction");
        opt1.put("badge", "Confirm");
        opt1.put("badgeText", "Confirm");
        opt1.put("enabled", true);
        opt1.put("highlighted", true);
        opt1.put("isConfirm", true);
        opt1.put("requiresConfirmation", true);
        opt1.put("acceptsInput", false);

        Map<String, Object> opt2 = new LinkedHashMap<>();
        opt2.put("choiceHandle", handoffHandle.toString());
        opt2.put("label", "Open War Room");
        opt2.put("subtitle", "Campaigns");
        opt2.put("enabled", true);
        opt2.put("handoffTarget", "war_room");
        opt2.put("handoffTaskId", "warfare.here");
        opt2.put("handoffPrefill", Map.of("settlementName", "Brookstead"));

        Map<String, Object> catPol = new LinkedHashMap<>();
        catPol.put("id", "mcakingdoms:politics");
        catPol.put("titleKey", "mcakingdoms.audience.tab.politics");
        catPol.put("badge", "1");
        catPol.put("badgeText", "1");
        catPol.put("sortOrder", 82);
        catPol.put("switchHandle", switchPol.toString());
        catPol.put("options", List.of(opt1, opt2));

        Map<String, Object> raw = new LinkedHashMap<>();
        raw.put("ok", true);
        raw.put("contractVersion", 1);
        raw.put("pageRevision", 2L);
        raw.put("activeCategory", "mcakingdoms:politics");
        raw.put("activeCategoryId", "mcakingdoms:politics");
        raw.put("subjectKey", "staffing_review");
        raw.put("activeSubjectKey", "staffing_review");
        raw.put("speakerLine", "I'd be happy to serve as Registrar.");
        raw.put("statusLine", "Brookstead · Serenum");
        raw.put("canBack", true);
        raw.put("backChoiceHandle", backHandle.toString());
        raw.put("acceptsInput", false);
        raw.put("inputHint", "");
        raw.put("categories", List.of(catPol));
        raw.put("outcome", "APPLIED");
        raw.put("outcomeKind", "APPLIED");
        raw.put("operationId", opId.toString());
        raw.put("checkOperationId", opId.toString());
        raw.put("handoffTarget", "");
        raw.put("handoffTaskId", "");
        raw.put("handoffPrefill", Map.of());

        KingdomAudienceBridge.PageView parsed = KingdomAudienceBridge.parsePage(raw);
        assertTrue(parsed.ok());
        assertEquals("mcakingdoms:politics", parsed.activeCategoryId());
        assertEquals(backHandle, parsed.backChoiceHandle());
        assertEquals("APPLIED", parsed.outcomeKind());
        assertEquals(opId, parsed.checkOperationId());
        assertEquals(1, parsed.categories().size());
        assertEquals(switchPol, parsed.categories().get(0).switchHandle());
        assertEquals(2, parsed.categories().get(0).options().size());
        assertEquals("war_room", parsed.categories().get(0).options().get(1).handoffTarget());
        assertEquals("Brookstead", parsed.categories().get(0).options().get(1).handoffPrefill().get("settlementName"));
    }

    @Test
    void projectsActiveDebatesAndWarfareStatusThroughRegisteredSocialSpis() {
        KingdomAudienceBridge.installTestProvider(new KingdomAudienceBridge.TestProvider() {
            @Override public Map<String, Object> capabilities(net.minecraft.server.MinecraftServer server) { return Map.of("available", true, "accessMode", "FULL"); }
            @Override public Map<String, Object> open(net.minecraft.server.level.ServerPlayer viewer, net.minecraft.world.entity.Entity speaker, UUID session) { return Map.of("ok", false); }
            @Override public Map<String, Object> choose(net.minecraft.server.level.ServerPlayer viewer, net.minecraft.world.entity.Entity speaker, UUID session, long pageRevision, UUID choice, String input) { return Map.of("ok", false); }
            @Override public Map<String, Object> check(net.minecraft.server.level.ServerPlayer viewer, UUID operation) { return Map.of(); }
            @Override public void close(net.minecraft.server.level.ServerPlayer viewer, UUID session) { }

            @Override
            public List<Map<String, Object>> activeDebates(net.minecraft.server.level.ServerLevel level, String settlementId) {
                return List.of(Map.of(
                        "debateId", "concern:food-1",
                        "settlementId", settlementId,
                        "subjectTag", "mcakingdoms:concern_food_shortage",
                        "motionKey", "politics.mcakingdoms.concern.food_shortage",
                        "activeFactions", List.of("mcakingdoms:yew"),
                        "openedBusinessDay", 12L,
                        "activeSession", true));
            }

            @Override
            public Map<String, Object> warfareStatus(net.minecraft.server.level.ServerLevel level, String settlementId) {
                return Map.of(
                        "settlementId", settlementId,
                        "activeHostilities", true,
                        "alertLevelKey", "contested",
                        "contestedRoutes", List.of("Yewholt - Alderford"),
                        "updatedBusinessDay", 14L);
            }
        });

        var debates = KingdomsSocialBridge.activeCouncilDebates(null, Optional.of("yewholt-1"));
        assertEquals(1, debates.size());
        assertEquals("concern:food-1", debates.get(0).debateId());
        assertEquals(Optional.of("yewholt-1"), debates.get(0).settlementId());

        var warfare = KingdomsSocialBridge.currentWarfareStatus(null, Optional.of("yewholt-1"));
        assertTrue(warfare.isPresent());
        assertTrue(warfare.get().activeHostilities());
        assertEquals("contested", warfare.get().alertLevelKey());
        assertEquals(List.of("Yewholt - Alderford"), warfare.get().contestedRoutes());
    }
}
