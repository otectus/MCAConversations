package dev.otectus.mcaconversations.compat.quests;

import dev.otectus.mcaquests.api.McaQuestsApi;
import dev.otectus.mcaquests.api.QuestDialogueHooks;
import dev.otectus.mcaquests.quest.QuestDefinition;
import dev.otectus.mcaquests.quest.QuestManager;
import dev.otectus.mcaquests.quest.situation.QuestDefinitions;
import dev.otectus.mcaquests.state.ActiveQuest;
import dev.otectus.mcaquests.state.PlayerQuestData;
// PORT: MCA: Quests replaced its Forge capability with a NeoForge data attachment. The accessor
// kept its Optional-returning shape, so this is a rename and nothing more.
import dev.otectus.mcaquests.state.QuestAttachments;
import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.compat.QuestsBridge;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.neoforged.neoforge.common.NeoForge;

import java.util.Optional;

/**
 * The single class that imports {@code dev.otectus.mcaquests.*} — the exact sibling of
 * {@code compat.McaCompat}. Only loaded through {@link QuestsBridge#tryRegister()} (after the
 * mod-present check), so an MCA-only install never touches a Quests class. Implements the pure
 * {@link QuestsBridge.QuestQueries} SPI so the MCA-importing registrar can reach Quests without
 * importing it. Every method fails safe: {@code try/catch (Throwable)} + a documented default, because
 * the query methods are invoked during MCA dialogue evaluation.
 */
public final class ConversationsQuestsCompat implements QuestsBridge.QuestQueries {

    private ConversationsQuestsCompat() {
    }

    /**
     * Sole entry point from {@link QuestsBridge#tryRegister()}: installs the query façade, registers the
     * {@code mcaconversations:talk_about} objective + {@code mcaconversations:unlock_topic} reward into Quests'
     * registries, installs the personality-voice dialogue resolver, and subscribes to quest lifecycle
     * events for gossip/memory.
     */
    public static void register() {
        ConversationsQuestsEvents events = new ConversationsQuestsEvents();
        try {
            TalkAboutObjective.TYPE = McaQuestsApi.registerObjective(
                    ResourceLocation.fromNamespaceAndPath("mcaconversations", "talk_about"), TalkAboutObjective.CODEC);
            UnlockTopicReward.TYPE = McaQuestsApi.registerReward(
                    ResourceLocation.fromNamespaceAndPath("mcaconversations", "unlock_topic"), UnlockTopicReward.CODEC);
            QuestDialogueHooks.setResolver(new QuestVoiceResolver());
            NeoForge.EVENT_BUS.register(events);
            QuestsBridge.setQueries(new ConversationsQuestsCompat());
        } catch (Throwable t) {
            try {
                NeoForge.EVENT_BUS.unregister(events);
            } catch (Throwable ignored) {
            }
            QuestsBridge.setQueries(null);
            throw t;
        }
        McaConversations.LOGGER.info("MCA: Quests integration: registered talk_about objective, unlock_topic reward, "
                + "voice resolver, and quest-event subscriber.");
    }

    // ------------------------------------------------------------------ QuestQueries (read + drive)

    @Override
    public boolean hasEligibleOffer(ServerPlayer player, Entity villager) {
        try {
            if (!isAuthorizedQuestGiver(player, villager)) {
                return false;
            }
            return QuestManager.hasEligibleOffer(player, villager);
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("Quests hasEligibleOffer failed; defaulting false", t);
            return false;
        }
    }

    private static java.util.UUID canonicalGiverId(Entity villager) {
        return dev.otectus.mcaconversations.compat.mobcompat.MobCompatBridge
                .canonicalCharacterUuid(villager).orElse(villager.getUUID());
    }

    @Override
    public boolean hasActive(ServerPlayer player, Entity villager, boolean thisVillagerOnly, int min) {
        try {
            Optional<PlayerQuestData> data = QuestAttachments.get(player);
            if (data.isEmpty()) {
                return false;
            }
            int count;
            if (!thisVillagerOnly) {
                count = data.get().activeCount();
            } else {
                java.util.UUID canonical = canonicalGiverId(villager);
                count = data.get().byVillager(canonical).size();
                if (count == 0 && !canonical.equals(villager.getUUID())) {
                    count = data.get().byVillager(villager.getUUID()).size();
                }
            }
            return count >= min;
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("Quests hasActive failed; defaulting false", t);
            return false;
        }
    }

    @Override
    public boolean hasReadyTurnIn(ServerPlayer player, Entity villager, boolean thisVillagerOnly) {
        try {
            if (thisVillagerOnly) {
                return QuestManager.hasReadyTurnIn(player, villager);
            }
            Optional<PlayerQuestData> data = QuestAttachments.get(player);
            if (data.isEmpty()) {
                return false;
            }
            for (ActiveQuest active : data.get().active()) {
                QuestDefinition base = QuestDefinitions.resolve(active.questId()).orElse(null);
                if (base != null && QuestManager.isComplete(player, active.resolve(base), active)) {
                    return true;
                }
            }
            return false;
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("Quests hasReadyTurnIn failed; defaulting false", t);
            return false;
        }
    }

    @Override
    public int completedCount(ServerPlayer player, Entity villager, boolean thisVillagerOnly) {
        try {
            Optional<PlayerQuestData> data = QuestAttachments.get(player);
            if (data.isEmpty()) {
                return 0;
            }
            if (!thisVillagerOnly) {
                return data.get().history().totalCompletions();
            }
            java.util.UUID canonical = canonicalGiverId(villager);
            int count = data.get().history().completionCountByGiver(canonical);
            if (!canonical.equals(villager.getUUID())) {
                count += data.get().history().completionCountByGiver(villager.getUUID());
            }
            return count;
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("Quests completedCount failed; defaulting 0", t);
            return 0;
        }
    }

    @Override
    public int completedCountForQuest(ServerPlayer player, Entity villager, String questId, boolean thisVillagerOnly) {
        try {
            ResourceLocation id = ResourceLocation.tryParse(questId);
            if (id == null) {
                return 0;
            }
            Optional<PlayerQuestData> data = QuestAttachments.get(player);
            if (data.isEmpty()) {
                return 0;
            }
            if (!thisVillagerOnly) {
                return data.get().history().completionCount(id);
            }
            java.util.UUID canonical = canonicalGiverId(villager);
            int count = data.get().history().completionCountByGiver(id, canonical);
            if (!canonical.equals(villager.getUUID())) {
                count += data.get().history().completionCountByGiver(id, villager.getUUID());
            }
            return count;
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("Quests completedCountForQuest({}) failed; defaulting 0", questId, t);
            return 0;
        }
    }

    @Override
    public void openMenu(ServerPlayer player, Entity villager) {
        try {
            if (!isLiveReachableForQuestAction(player, villager) || !isAuthorizedQuestGiver(player, villager)) {
                return;
            }
            QuestManager.open(player, villager);
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("Quests openMenu failed; ignoring", t);
        }
    }

    @Override
    public void accept(ServerPlayer player, Entity villager, String questId) {
        try {
            if (!isLiveReachableForQuestAction(player, villager) || !isAuthorizedQuestGiver(player, villager)) {
                return;
            }
            ResourceLocation id = ResourceLocation.tryParse(questId);
            if (id != null) {
                QuestManager.accept(player, villager, id);
            }
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("Quests accept({}) failed; ignoring", questId, t);
        }
    }

    @Override
    public void signalTopicTalked(ServerPlayer player, Entity villager, String topic) {
        try {
            if (player == null || villager == null || topic == null || topic.isBlank()
                    || !isLiveReachableForQuestAction(player, villager)) {
                return;
            }
            ResourceLocation signal = ResourceLocation.tryParse("mcaconversations:" + topic);
            if (signal != null) {
                java.util.UUID canonicalId = dev.otectus.mcaconversations.compat.mobcompat.MobCompatBridge
                        .canonicalCharacterUuid(villager).orElse(villager.getUUID());
                var profile = dev.otectus.mcaconversations.compat.mobcompat.MobCompatResolver.profileOf(villager);
                boolean questGiver = isAuthorizedQuestGiver(player, villager);
                try (AutoCloseable ignored = TalkAboutObjective.openSignalContext(
                        new TalkAboutObjective.SignalSpeakerContext(canonicalId, profile, questGiver))) {
                    QuestManager.notifyExternalObjective(player, signal, canonicalId);
                }
            }
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("Quests signalTopicTalked({}) failed; ignoring", topic, t);
        }
    }

    private static boolean isLiveReachableForQuestAction(ServerPlayer player, Entity villager) {
        if (player == null || villager == null || player.hasDisconnected()
                || !player.isAlive() || player.isSpectator()
                || !villager.isAlive() || villager.isRemoved()
                || player.level() != villager.level()) {
            return false;
        }
        return player.distanceToSqr(villager) <= 144.0D;
    }

    private static boolean isAuthorizedQuestGiver(ServerPlayer player, Entity villager) {
        if (player == null || villager == null) {
            return false;
        }
        if (dev.otectus.mcaconversations.compat.mobcompat.MobCompatPersons.isNonSocialPerson(villager)
                && !dev.otectus.mcaconversations.compat.mobcompat.MobCompatBridge.isCalmlySurrendered(villager)) {
            return false;
        }
        Optional<Boolean> maySoc = dev.otectus.mcaconversations.compat.mobcompat.MobCompatBridge
                .maySocialize(villager, player);
        if (maySoc.isPresent() && !maySoc.get()) {
            return false;
        }
        Optional<Boolean> giver = dev.otectus.mcaconversations.compat.mobcompat.MobCompatBridge
                .isQuestGiver(villager);
        return giver.orElse(true);
    }
}
