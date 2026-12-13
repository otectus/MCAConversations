package dev.otectus.mcaconversations.api.v1.spi;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.Map;
import java.util.UUID;

/**
 * SPI for server-validated external dialogue consequences. Implementations must verify authoritative
 * preconditions before mutating external state.
 */
public interface ValidatedConsequenceHandler {

    record ConsequenceResult(boolean applied, String reasonCode) {
    }

    ResourceLocation consequenceId();

    ConsequenceResult apply(
            ServerLevel level,
            UUID villagerId,
            ServerPlayer player,
            Map<String, String> parameters);
}
