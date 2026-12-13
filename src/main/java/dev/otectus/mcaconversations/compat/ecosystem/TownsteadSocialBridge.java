package dev.otectus.mcaconversations.compat.ecosystem;

import dev.otectus.mcaconversations.compat.Townstead;
import dev.otectus.mcaconversations.compat.TownsteadRootView;
import dev.otectus.mcaconversations.compat.TownsteadStatus;
import net.minecraft.world.entity.Entity;

import java.util.Optional;

/**
 * Facade over Townstead cultural roots, settlement demographics, and lifestyle characteristics.
 * Core social identity, memory, invitations, and relationships operate standalone when absent.
 */
public final class TownsteadSocialBridge {

    private TownsteadSocialBridge() {
    }

    public static IntegrationRegistry.Entry probe() {
        if (!IntegrationRegistry.isModLoaded("townstead")) {
            return new IntegrationRegistry.Entry("townstead", "townstead", "Townstead",
                    IntegrationStatus.ABSENT, "Mod not installed; standalone core cultural roots used.");
        }
        TownsteadStatus status = Townstead.bridge().status();
        if (status == TownsteadStatus.FULL || status == TownsteadStatus.PARTIAL) {
            return new IntegrationRegistry.Entry("townstead", "townstead", "Townstead",
                    IntegrationStatus.ACTIVE, "Townstead bound (" + status + ", v" + Townstead.bridge().detectedVersion() + ").");
        }
        return new IntegrationRegistry.Entry("townstead", "townstead", "Townstead",
                IntegrationStatus.DEGRADED, "Townstead loaded with status: " + status);
    }

    public static Optional<String> culturalRootOf(Entity villager) {
        if (villager == null || !IntegrationRegistry.isModLoaded("townstead")) {
            return Optional.empty();
        }
        try {
            TownsteadRootView root = Townstead.snapshot(villager).origin();
            if (root != null && !root.isEmpty()) {
                return Optional.of(root.id());
            }
            return Optional.empty();
        } catch (Throwable ignored) {
            return Optional.empty();
        }
    }
}
