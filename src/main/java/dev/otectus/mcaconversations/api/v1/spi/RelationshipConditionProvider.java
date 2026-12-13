package dev.otectus.mcaconversations.api.v1.spi;

import dev.otectus.mcaconversations.api.v1.model.RelationshipView;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.Map;
import java.util.UUID;

/**
 * SPI for custom relationship predicate conditions referenced from dialogue definitions.
 */
public interface RelationshipConditionProvider {
    ResourceLocation id();

    boolean testCondition(
            ServerLevel level,
            UUID villagerId,
            ServerPlayer player,
            RelationshipView relationship,
            Map<String, String> params);
}
