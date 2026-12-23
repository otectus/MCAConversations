package dev.otectus.mcaconversations.client.dialogue.cinematic;

import dev.otectus.mcaconversations.api.v1.model.CinematicCategorySpec;
import dev.otectus.mcaconversations.api.v1.model.CinematicExtensionContext;
import dev.otectus.mcaconversations.api.v1.model.CinematicOptionSpec;
import dev.otectus.mcaconversations.api.v1.spi.CinematicGuiExtensionSpi;
import dev.otectus.mcaconversations.api.v1.spi.SocialExtensionRegistry;
import dev.otectus.mcaconversations.client.kingdoms.ClientDynamicAudienceState;
import dev.otectus.mcaconversations.client.kingdoms.KingdomsCinematicExtension;
import dev.otectus.mcaconversations.network.ConversationRef;
import dev.otectus.mcaconversations.network.DynamicAudiencePageS2C;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies §9.3 CINEMATIC SPI fixes: hideWhenEmpty honored, subtitle/disabledReason carried into
 * rendered entries, highlighted confirmation options remain clickable, and Kingdoms tabs appear
 * conditionally from server-authoritative dynamic pages.
 */
class KingdomsCinematicModelTest {

    private static final ResourceLocation TEST_EXT_ID = ResourceLocation.fromNamespaceAndPath("mcaconversations", "test_hide_when_empty");
    private static final ResourceLocation CAT_KEEP = ResourceLocation.fromNamespaceAndPath("testmod", "always_shown");
    private static final ResourceLocation CAT_HIDE = ResourceLocation.fromNamespaceAndPath("testmod", "hidden_when_empty");

    @AfterEach
    void cleanup() {
        ClientDynamicAudienceState.clear();
        SocialExtensionRegistry.instance().clearAllForTesting();
    }

    @Test
    void customCategoriesHonorHideWhenEmptyAndOptionsKeepSubtitlesAndClickableConfirm() {
        UUID villagerId = UUID.randomUUID();
        SocialExtensionRegistry.instance().registerCinematicGuiExtension(new CinematicGuiExtensionSpi() {
            @Override
            public ResourceLocation id() {
                return TEST_EXT_ID;
            }

            @Override
            public List<CinematicCategorySpec> categories(CinematicExtensionContext ctx) {
                return List.of(
                        CinematicCategorySpec.simple(CAT_KEEP, "test.keep", KingdomsCinematicExtension.ICONS_TEXTURE, 90, false),
                        CinematicCategorySpec.simple(CAT_HIDE, "test.hide", KingdomsCinematicExtension.ICONS_TEXTURE, 91, true));
            }
        });
        SocialExtensionRegistry.instance().registerCinematicGuiExtension(KingdomsCinematicExtension.INSTANCE);

        UUID confirmHandle = UUID.randomUUID();
        UUID disabledHandle = UUID.randomUUID();
        var confirmOpt = new DynamicAudiencePageS2C.OptionPayload(
                confirmHandle, "Confirm appointment", "Registrar of Oakford", "", "CONFIRM",
                true, true, true, false, "", "", Map.of());
        var disabledOpt = new DynamicAudiencePageS2C.OptionPayload(
                disabledHandle, "Unavailable post", "Currently busy", "Occupied by elected leader", "",
                false, false, false, false, "", "", Map.of());
        var page = new DynamicAudiencePageS2C(
                new ConversationRef(UUID.randomUUID(), villagerId), 1L,
                "mcakingdoms:politics", "staffing_review", "I can take the post.", "",
                false, null, false, "",
                List.of(new DynamicAudiencePageS2C.CategoryPayload(
                        "mcakingdoms:politics", "mcakingdoms.audience.tab.politics", "1", 82,
                        List.of(confirmOpt, disabledOpt))),
                "", null, "", "", Map.of());
        ClientDynamicAudienceState.INSTANCE.onPage(page);

        CinematicMenuModel.Input input = new CinematicMenuModel.Input(
                villagerId, Component.literal("Alice"), "main", "", List.of(), null, null,
                Set.of(), "", "", List.of(), List.of(), List.of(), List.of(),
                null, null, null, false, false, null);
        CinematicMenuModel.Snapshot snap = CinematicMenuModel.build(input);

        // CAT_KEEP (hideWhenEmpty=false) stays visible even with 0 options; CAT_HIDE (hideWhenEmpty=true) is hidden.
        assertTrue(snap.categories().stream().anyMatch(c -> c.id().equals(CAT_KEEP.toString())));
        assertFalse(snap.categories().stream().anyMatch(c -> c.id().equals(CAT_HIDE.toString())));

        // Kingdoms Politics tab appears with clickable confirm option + subtitle + disabled reason!
        assertTrue(snap.categories().stream().anyMatch(c -> c.id().equals("mcakingdoms:politics")));
        List<CinematicMenuModel.OptionEntry> polOpts = snap.optionsFor("mcakingdoms:politics");
        assertEquals(2, polOpts.size());
        assertTrue(polOpts.get(0).enabled(), "Highlighted confirmation option MUST stay clickable");
        assertEquals(CinematicMenuModel.BadgeKind.READY_GOLD, polOpts.get(0).badgeKind());
        assertFalse(polOpts.get(0).tooltipLines().isEmpty(), "Subtitle must be carried into tooltipLines");
        assertFalse(polOpts.get(1).enabled());
        assertEquals(2, polOpts.get(1).tooltipLines().size(), "Both subtitle and disabledReason must appear");
    }

    @Test
    void retainsActiveLeafCategoryNormalizesWorkAndSeparatesScopeFromSpeechAndBadges() {
        UUID villagerId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();
        UUID backHandle = UUID.randomUUID();
        UUID jobHandle = UUID.randomUUID();
        UUID spyHandle = UUID.randomUUID();
        SocialExtensionRegistry.instance().registerCinematicGuiExtension(KingdomsCinematicExtension.INSTANCE);

        // 1. Active leaf answer page (0 non-back options) MUST keep mcakingdoms:politics visible and preserve speakerLine!
        var leafPage = new DynamicAudiencePageS2C(
                new ConversationRef(sessionId, villagerId), 2L,
                "mcakingdoms:politics", "staffing_council",
                "Yewholt is ruled by Milomir (4 of 11 court posts staffed).", "",
                true, backHandle, false, "",
                List.of(
                        new DynamicAudiencePageS2C.CategoryPayload(
                                "mcakingdoms:politics", "mcakingdoms.audience.tab.politics", "", 82, List.of()),
                        new DynamicAudiencePageS2C.CategoryPayload(
                                "mcakingdoms:espionage", "mcakingdoms.audience.tab.espionage", "!", 87,
                                List.of(new DynamicAudiencePageS2C.OptionPayload(
                                        spyHandle, "Case this settlement quietly", "Observe watch strength", "", "",
                                        true, false, false, false, "", "", Map.of()))),
                        new DynamicAudiencePageS2C.CategoryPayload(
                                "mcaconversations:work", "mcaconversations.cinematic.category.work", "", 30,
                                List.of(new DynamicAudiencePageS2C.OptionPayload(
                                        jobHandle, "Do you have paid work? (2)", "Inspect named jobs", "", "",
                                        true, true, false, false, "", "", Map.of())))),
                "READ", null, "", "",
                Map.of("_scope", "Yewholt", "_role", "Ruler", "_culture", "Yew", "_homeland", "Yew Homeland"));
        ClientDynamicAudienceState.INSTANCE.onPage(leafPage);

        CinematicMenuModel.Input input = new CinematicMenuModel.Input(
                villagerId, Component.literal("Milomir"), "main", "", List.of(), null, null,
                Set.of(), "", "", List.of(), List.of(), List.of(), List.of(),
                null, null, null, false, false, null);
        CinematicMenuModel.Snapshot snap = CinematicMenuModel.build(input);

        var polCat = snap.categories().stream().filter(c -> c.id().equals("mcakingdoms:politics")).findFirst();
        assertTrue(polCat.isPresent(), "Active leaf Kingdoms category MUST NOT vanish when non-back options are empty");
        assertFalse(polCat.get().hasNewBadge(), "Category without badgeText MUST NOT show a false '+' New badge");

        var espCat = snap.categories().stream().filter(c -> c.id().equals("mcakingdoms:espionage")).findFirst();
        assertTrue(espCat.isPresent(), "Espionage category must render when qualified");
        assertEquals(192, espCat.get().customU());
        assertEquals(224, espCat.get().texW());
        assertTrue(espCat.get().hasNewBadge(), "Espionage category with '!' badgeText must show unread badge");

        // Spoken prompt must NOT append stray "Yewholt" scope onto speakerLine!
        assertEquals(Optional.of("Yewholt is ruled by Milomir (4 of 11 court posts staffed)."),
                ClientDynamicAudienceState.spokenPromptFor(villagerId, "mcakingdoms:politics"));
        assertEquals(Optional.of("Ruler"), ClientDynamicAudienceState.speakerRoleFor(villagerId));
        assertTrue(ClientDynamicAudienceState.breadcrumbFor(villagerId, "mcakingdoms:politics").isPresent());

        // 2. Normalized built-in "work" tab ownership & speech routing when activeCategoryId is mcaconversations:work!
        assertTrue(ClientDynamicAudienceState.ownsCategory(villagerId, "work"));
        var workActivePage = new DynamicAudiencePageS2C(
                new ConversationRef(sessionId, villagerId), 3L,
                "mcaconversations:work", "root",
                "Here's the real work waiting around Yewholt.", "",
                false, null, false, "",
                leafPage.categories(), "READ", null, "", "", Map.of("_scope", "Yewholt"));
        ClientDynamicAudienceState.INSTANCE.onPage(workActivePage);
        assertEquals(Optional.of("Here's the real work waiting around Yewholt."),
                ClientDynamicAudienceState.spokenPromptFor(villagerId, "work"));

        // 3. Semantic option IDs stay deterministic across page revisions with fresh choiceHandle UUIDs!
        List<CinematicMenuModel.OptionEntry> espOptsRev3 = CinematicMenuModel.build(input).optionsFor("mcakingdoms:espionage");
        var freshUuidPage = new DynamicAudiencePageS2C(
                new ConversationRef(sessionId, villagerId), 4L,
                "mcakingdoms:espionage", "root",
                "Keep your voice low.", "",
                false, null, false, "",
                List.of(new DynamicAudiencePageS2C.CategoryPayload(
                        "mcakingdoms:espionage", "mcakingdoms.audience.tab.espionage", "", 87,
                        List.of(new DynamicAudiencePageS2C.OptionPayload(
                                UUID.randomUUID(), "Case this settlement quietly", "Observe watch strength", "", "",
                                true, false, false, false, "", "", Map.of())))),
                "READ", null, "", "", Map.of("_scope", "Yewholt"));
        ClientDynamicAudienceState.INSTANCE.onPage(freshUuidPage);
        List<CinematicMenuModel.OptionEntry> espOptsRev4 = CinematicMenuModel.build(input).optionsFor("mcakingdoms:espionage");
        assertEquals(espOptsRev3.get(0).id(), espOptsRev4.get(0).id(),
                "Option IDs must remain stable across page revisions so focus never snaps back to index 0");
    }
}
