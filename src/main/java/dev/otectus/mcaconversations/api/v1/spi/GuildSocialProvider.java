package dev.otectus.mcaconversations.api.v1.spi;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Future integration contract for guild/apprenticeship companion mods (e.g. MCA: Guilds).
 */
public interface GuildSocialProvider {

    record GuildContext(
            Set<String> guildIds,
            String rankId,
            boolean mentorRole,
            boolean apprenticeRole,
            Set<String> rivalGuildIds) {
        public GuildContext {
            guildIds = guildIds == null ? Set.of() : Set.copyOf(guildIds);
            rankId = rankId == null ? "" : rankId;
            rivalGuildIds = rivalGuildIds == null ? Set.of() : Set.copyOf(rivalGuildIds);
        }
    }

    ResourceLocation id();

    Optional<GuildContext> inspectGuilds(ServerLevel level, UUID villagerId, UUID playerId);
}
