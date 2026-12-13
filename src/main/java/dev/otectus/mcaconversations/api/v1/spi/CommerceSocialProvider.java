package dev.otectus.mcaconversations.api.v1.spi;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Future integration contract for commerce/merchant companion mods (e.g. MCA: Commerce).
 */
public interface CommerceSocialProvider {

    record CommerceContext(
            boolean activeMerchant,
            boolean regularCustomer,
            int completedTrades,
            float creditTrust,
            boolean activeDispute,
            List<String> recentCommissionKeys) {
        public CommerceContext {
            recentCommissionKeys = recentCommissionKeys == null ? List.of() : List.copyOf(recentCommissionKeys);
        }
    }

    ResourceLocation id();

    Optional<CommerceContext> inspectCommerce(ServerLevel level, UUID villagerId, UUID playerId);
}
