package dev.otectus.mcaconversations.api.v1.spi;

import dev.otectus.mcaconversations.api.v1.model.EmotionalStateView;
import dev.otectus.mcaconversations.api.v1.model.RelationshipView;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * SPI allowing external systems to propose dynamic conversation topics.
 */
public interface SocialTopicProvider {

    record TopicProposal(
            ResourceLocation topicId,
            Component label,
            int priority,
            String domainKey,
            Map<String, String> variables) {
        public TopicProposal {
            variables = variables == null ? Map.of() : Map.copyOf(variables);
        }
    }

    ResourceLocation id();

    List<TopicProposal> proposeTopics(
            ServerLevel level,
            UUID villagerId,
            ServerPlayer player,
            RelationshipView relationship,
            EmotionalStateView emotion);
}
