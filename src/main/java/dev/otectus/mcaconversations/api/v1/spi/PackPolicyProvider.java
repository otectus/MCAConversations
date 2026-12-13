package dev.otectus.mcaconversations.api.v1.spi;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;

import java.util.Map;
import java.util.Optional;

/**
 * Future integration contract allowing modpack/core mods (e.g. Runecraft Core) to supply balancing,
 * policy overrides, and feature toggles without coupling Conversations to a specific pack.
 */
public interface PackPolicyProvider {

    record PolicyOverrides(
            Optional<Double> socialInitiativeMultiplier,
            Optional<Double> relationshipGainMultiplier,
            Optional<Boolean> ambientGreetingsEnabled,
            Map<String, Boolean> featureFlags) {
        public PolicyOverrides {
            socialInitiativeMultiplier = socialInitiativeMultiplier == null ? Optional.empty() : socialInitiativeMultiplier;
            relationshipGainMultiplier = relationshipGainMultiplier == null ? Optional.empty() : relationshipGainMultiplier;
            ambientGreetingsEnabled = ambientGreetingsEnabled == null ? Optional.empty() : ambientGreetingsEnabled;
            featureFlags = featureFlags == null ? Map.of() : Map.copyOf(featureFlags);
        }
    }

    ResourceLocation packId();

    PolicyOverrides resolvePolicy(MinecraftServer server);
}
