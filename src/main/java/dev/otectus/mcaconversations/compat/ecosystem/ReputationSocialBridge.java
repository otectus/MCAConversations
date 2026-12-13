package dev.otectus.mcaconversations.compat.ecosystem;

import dev.otectus.mcaconversations.compat.ReputationBridge;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.Optional;
import java.util.OptionalInt;

/**
 * Separates public standing from personal interpersonal trust: villagers may trust or respect
 * players despite controversial public reputation.
 */
public final class ReputationSocialBridge {

    private ReputationSocialBridge() {
    }

    public static IntegrationRegistry.Entry probe() {
        boolean loaded = IntegrationRegistry.isModLoaded("mcareputation");
        if (!loaded) {
            return new IntegrationRegistry.Entry("mca_reputation", "mcareputation", "MCA: Reputation",
                    IntegrationStatus.ABSENT, "Mod not installed; local personal relationship context only.");
        }
        if (ReputationBridge.isAvailable()) {
            return new IntegrationRegistry.Entry("mca_reputation", "mcareputation", "MCA: Reputation",
                    IntegrationStatus.ACTIVE, "Bound public reputation standing alongside separate personal trust.");
        }
        return new IntegrationRegistry.Entry("mca_reputation", "mcareputation", "MCA: Reputation",
                IntegrationStatus.DEGRADED, "MCA: Reputation loaded but query seam inactive.");
    }

    public static Optional<String> publicBandLabel(ServerPlayer player, Entity villager) {
        if (!ReputationBridge.isAvailable() || player == null || villager == null) {
            return Optional.empty();
        }
        try {
            OptionalInt score = ReputationBridge.localScore(player, villager);
            if (score.isEmpty()) {
                return Optional.empty();
            }
            int s = score.getAsInt();
            if (s >= 60) return Optional.of("renowned");
            if (s >= 20) return Optional.of("respected");
            if (s <= -60) return Optional.of("notorious");
            if (s <= -20) return Optional.of("distrusted");
            return Optional.of("neutral");
        } catch (Throwable ignored) {
            return Optional.empty();
        }
    }
}
