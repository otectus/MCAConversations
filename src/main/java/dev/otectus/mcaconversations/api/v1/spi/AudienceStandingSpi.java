package dev.otectus.mcaconversations.api.v1.spi;

import dev.otectus.mcaconversations.api.v1.model.AudienceStandingView;
import dev.otectus.mcaconversations.api.v1.model.StandingAudience;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;

import java.util.Optional;
import java.util.UUID;

/**
 * SPI allowing external reputation, guild, justice, church, or civic mods to report
 * audience-specific standing alongside personal relationships.
 */
public interface AudienceStandingSpi {

    ResourceLocation id();

    Optional<AudienceStandingView> queryStanding(
            ServerLevel level,
            UUID playerId,
            StandingAudience audience,
            Optional<String> settlementId);
}
