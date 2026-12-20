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
}
