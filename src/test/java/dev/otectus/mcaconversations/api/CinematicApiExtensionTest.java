package dev.otectus.mcaconversations.api;

import dev.otectus.mcaconversations.api.v1.model.CinematicCategorySpec;
import dev.otectus.mcaconversations.api.v1.model.CinematicExtensionContext;
import dev.otectus.mcaconversations.api.v1.model.CinematicHeaderActionSpec;
import dev.otectus.mcaconversations.api.v1.model.CinematicNotificationSpec;
import dev.otectus.mcaconversations.api.v1.model.CinematicOptionSpec;
import dev.otectus.mcaconversations.api.v1.spi.CinematicGuiExtensionSpi;
import dev.otectus.mcaconversations.api.v1.spi.SocialExtensionRegistry;
import dev.otectus.mcaconversations.client.dialogue.cinematic.CinematicMenuModel;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CinematicApiExtensionTest {

    @AfterEach
    void cleanup() {
        SocialExtensionRegistry.instance().clearAllForTesting();
    }

    @Test
    void registeredCinematicExtensionContributesCategoryOptionHeaderAndNotification() {
        ResourceLocation extId = ResourceLocation.tryBuild("samplemod", "civic_ext");
        ResourceLocation catId = ResourceLocation.tryBuild("samplemod", "charter");
        ResourceLocation icon = ResourceLocation.tryBuild("samplemod", "textures/gui/charter.png");

        SocialExtensionRegistry.instance().registerCinematicGuiExtension(new CinematicGuiExtensionSpi() {
            @Override
            public ResourceLocation id() {
                return extId;
            }

            @Override
            public List<CinematicCategorySpec> categories(CinematicExtensionContext context) {
                return List.of(CinematicCategorySpec.simple(
                        catId, "samplemod.cat.charter", icon, 55, true));
            }

            @Override
            public List<CinematicOptionSpec> options(CinematicExtensionContext context) {
                return List.of(new CinematicOptionSpec(
                        ResourceLocation.tryBuild("samplemod", "sign_decree"),
                        catId,
                        Component.literal("Sign charter"),
                        null,
                        Component.literal("Requires council quorum"),
                        icon, 0, 0, 16, 16,
                        false, false, false, 1, ""));
            }

            @Override
            public List<CinematicHeaderActionSpec> headerActions(CinematicExtensionContext context) {
                return List.of(CinematicHeaderActionSpec.simple(
                        ResourceLocation.tryBuild("samplemod", "charter_summary"),
                        Component.literal("Charter Summary"),
                        icon, true, 10));
            }

            @Override
            public Optional<List<Component>> supplementalPanelLines(
                    ResourceLocation panelId, CinematicExtensionContext context) {
                return Optional.of(List.of(Component.literal("Active Charter: Oakbridge")));
            }

            @Override
            public List<CinematicNotificationSpec> notifications(CinematicExtensionContext context) {
                return List.of(new CinematicNotificationSpec(
                        ResourceLocation.tryBuild("samplemod", "notif"),
                        Component.literal("Charter updated"),
                        icon, 0xFF7BE8FF, 80));
            }
        });

        CinematicMenuModel.Snapshot snap = CinematicMenuModel.build(new CinematicMenuModel.Input(
                UUID.randomUUID(),
                Component.literal("Councilor"),
                "main",
                "",
                List.of(),
                null,
                null,
                Set.of("adult"),
                "",
                "",
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                null,
                null,
                null,
                false,
                false,
                null));

        assertTrue(snap.categories().stream().anyMatch(c -> c.id().equals(catId.toString())));
        List<CinematicMenuModel.OptionEntry> opts = snap.optionsFor(catId.toString());
        assertEquals(1, opts.size());
        assertEquals(CinematicMenuModel.OptionState.DISABLED, opts.get(0).state());
        assertEquals("Requires council quorum", opts.get(0).disabledReason().getString());
        assertEquals(1, snap.headerActions().size());
        assertTrue(snap.headerActions().get(0).spec().hasBadge());
        assertEquals(1, snap.notifications().size());
    }

    @Test
    void specConstructorsPreserveExplicitAndLegacySourceIconDimensions() {
        ResourceLocation icon = ResourceLocation.tryBuild("samplemod", "textures/gui/icons.png");
        ResourceLocation catId = ResourceLocation.tryBuild("samplemod", "cat");

        CinematicHeaderActionSpec sizedHeader = new CinematicHeaderActionSpec(
                ResourceLocation.tryBuild("samplemod", "h1"),
                Component.literal("Header"),
                icon, 32, 0, 32, 32, 512, 512, true, 5);
        assertEquals(32, sizedHeader.iconWidth());
        assertEquals(32, sizedHeader.iconHeight());

        CinematicHeaderActionSpec legacyHeader = new CinematicHeaderActionSpec(
                ResourceLocation.tryBuild("samplemod", "h2"),
                Component.literal("Legacy"),
                icon, 16, 0, 256, 256, false, 6);
        assertEquals(16, legacyHeader.iconWidth());
        assertEquals(16, legacyHeader.iconHeight());

        CinematicOptionSpec sizedOption = new CinematicOptionSpec(
                ResourceLocation.tryBuild("samplemod", "o1"),
                catId, Component.literal("Opt"), null, null,
                icon, 64, 32, 32, 32, 512, 512,
                true, false, false, 1, "");
        assertEquals(32, sizedOption.iconWidth());
        assertEquals(32, sizedOption.iconHeight());

        CinematicOptionSpec legacyOption = new CinematicOptionSpec(
                ResourceLocation.tryBuild("samplemod", "o2"),
                catId, Component.literal("Legacy Opt"), null, null,
                icon, 16, 16, 256, 256,
                true, false, false, 2, "");
        assertEquals(16, legacyOption.iconWidth());
        assertEquals(16, legacyOption.iconHeight());
    }
}
