package dev.otectus.mcaconversations.compat.quests;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.otectus.mcaconversations.compat.McaCompat;
import dev.otectus.mcaconversations.compat.mobcompat.MobCompatBridge;
import dev.otectus.mcaconversations.social.journal.SocialLifeSavedData;
import dev.otectus.mcaconversations.state.MemoryIds;
import dev.otectus.mcaquests.quest.reward.QuestReward;
import dev.otectus.mcaquests.quest.reward.QuestRewardType;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;
import java.util.Optional;
import java.util.UUID;

/**
 * MCA: Quests reward {@code mcaconversations:unlock_topic} — completing the quest writes a permanent
 * player-scoped Conversations unlock flag both to the character's MCA identity memory (resolving
 * native MobCompat actors to their persistent identity first!) AND to {@link SocialLifeSavedData}
 * under the canonical character UUID so unloaded/remote turn-ins never silently drop a promised unlock.
 */
public record UnlockTopicReward(String topic, Optional<String> characterUuid) implements QuestReward {

    public UnlockTopicReward(String topic) {
        this(topic, Optional.empty());
    }

    public static final Codec<UnlockTopicReward> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.STRING.fieldOf("topic").forGetter(UnlockTopicReward::topic),
            Codec.STRING.optionalFieldOf("character_uuid").forGetter(UnlockTopicReward::characterUuid)
    ).apply(instance, UnlockTopicReward::new));

    /** Set once by {@code ConversationsQuestsCompat.register()} so {@link #type()} returns the registered type. */
    static QuestRewardType<UnlockTopicReward> TYPE;

    @Override
    public QuestRewardType<?> type() {
        return TYPE;
    }

    @Override
    public Component describe() {
        return Component.translatable("mcaconversations.quests.reward.unlock_topic",
                Component.translatableWithFallback("mcaconversations.topic." + topic, topic));
    }

    @Override
    public void grant(ServerPlayer player, @Nullable Entity villager) {
        if (player == null || topic == null || topic.isBlank()) {
            return;
        }
        // Resolve native MobCompat actors to their hidden MCA identity before writing entity memory.
        Entity identity = MobCompatBridge.resolveIdentityEntity(villager);
        UUID canonicalId = null;
        if (villager != null) {
            canonicalId = MobCompatBridge.canonicalCharacterUuid(villager)
                    .orElse(identity != null ? identity.getUUID() : villager.getUUID());
        } else if (characterUuid.isPresent()) {
            try {
                canonicalId = UUID.fromString(characterUuid.get().trim());
            } catch (IllegalArgumentException ignored) {
            }
        }
        if (identity != null && McaCompat.isMcaVillager(identity)) {
            McaCompat.rememberForever(identity, MemoryIds.playerScoped(MemoryIds.unlock(topic), player.getUUID()));
        }
        if (canonicalId != null && player.getServer() != null) {
            SocialLifeSavedData.get(player.getServer())
                    .recordTopicUnlock(player.getUUID(), canonicalId, topic);
        }
    }
}
