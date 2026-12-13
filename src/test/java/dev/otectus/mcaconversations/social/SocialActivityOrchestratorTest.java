package dev.otectus.mcaconversations.social;

import dev.otectus.mcaconversations.api.v1.spi.SocialExtensionRegistry;
import dev.otectus.mcaconversations.api.v1.spi.SocialGameAdapter;
import dev.otectus.mcaconversations.social.activity.SocialActivityOrchestrator;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SocialActivityOrchestratorTest {

    @AfterEach
    void cleanup() {
        SocialActivityOrchestrator.reset();
        SocialExtensionRegistry.instance().clearAllForTesting();
    }

    @Test
    void builtInEightActivitiesAndChessDiceGamesRegisterCleanly() {
        SocialActivityOrchestrator.registerBuiltInAdapters();
        SocialExtensionRegistry reg = SocialExtensionRegistry.instance();

        for (SocialActivityOrchestrator.BuiltInActivityKind kind : SocialActivityOrchestrator.BuiltInActivityKind.values()) {
            ResourceLocation id = ResourceLocation.tryBuild("mcaconversations", kind.name().toLowerCase(java.util.Locale.ROOT));
            assertTrue(reg.activityAdapter(id).isPresent(), "missing built-in activity " + id);
        }

        Optional<SocialGameAdapter> chess = reg.gameAdapter(ResourceLocation.tryBuild("mcaconversations", "chess"));
        Optional<SocialGameAdapter> dice = reg.gameAdapter(ResourceLocation.tryBuild("mcaconversations", "dice"));
        assertTrue(chess.isPresent());
        assertTrue(dice.isPresent());
        assertEquals(3, chess.get().spec().defaultTargetSteps());
        assertEquals(2, dice.get().spec().defaultTargetSteps());
    }

    @Test
    void zeroStepCancellationCannotFabricateActiveOrCompletedSession() {
        SocialActivityOrchestrator.registerBuiltInAdapters();
        java.util.UUID unknownSession = java.util.UUID.randomUUID();
        assertFalse(SocialActivityOrchestrator.cancelSession(null, unknownSession, java.util.UUID.randomUUID()));
        assertTrue(SocialActivityOrchestrator.getSession(unknownSession).isEmpty());
        assertFalse(SocialActivityOrchestrator.isInActiveSession(java.util.UUID.randomUUID()));
    }
}
