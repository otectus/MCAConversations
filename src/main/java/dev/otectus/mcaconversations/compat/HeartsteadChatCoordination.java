package dev.otectus.mcaconversations.compat;

import dev.otectus.mcaconversations.McaConversationsConfig;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Coordinates server-side chat and gift handling between MCA: Conversations and Heartstead
 * ({@code pueblovivo}) so one player chat message or gift never double-replies or double-credits
 * provenance memories.
 */
public final class HeartsteadChatCoordination {

    private record HandledChat(long gameTime, String message) {
    }

    private record GiftEvent(long gameTime, String itemId) {
    }

    private static final Map<UUID, HandledChat> HANDLED_CHAT = new ConcurrentHashMap<>();
    private static final Map<String, GiftEvent> HEARTSTEAD_GIFTS = new ConcurrentHashMap<>();

    private HeartsteadChatCoordination() {
    }

    public static void markChatHandledByConversations(ServerPlayer player, String rawMessage) {
        if (player == null || rawMessage == null) {
            return;
        }
        if (HANDLED_CHAT.size() > 512) {
            HANDLED_CHAT.clear();
        }
        HANDLED_CHAT.put(player.getUUID(), new HandledChat(player.level().getGameTime(), rawMessage));
    }

    public static boolean shouldSuppressHeartsteadChat(ServerPlayer player, String rawMessage) {
        if (!Heartstead.active() || !McaConversationsConfig.heartsteadChatDeduplication()) {
            return false;
        }
        if (player == null || rawMessage == null) {
            return false;
        }
        HandledChat handled = HANDLED_CHAT.get(player.getUUID());
        if (handled == null) {
            return false;
        }
        long dt = Math.abs(player.level().getGameTime() - handled.gameTime());
        if (dt <= 2L && rawMessage.equals(handled.message())) {
            Heartstead.recordDeduplicatedChat();
            return true;
        }
        return false;
    }

    public static void recordGiftFromHeartstead(Entity villager, ServerPlayer player, String itemId) {
        if (villager == null || player == null) {
            return;
        }
        if (HEARTSTEAD_GIFTS.size() > 512) {
            HEARTSTEAD_GIFTS.clear();
        }
        String key = villager.getUUID() + "|" + player.getUUID();
        HEARTSTEAD_GIFTS.put(key, new GiftEvent(villager.level().getGameTime(), itemId == null ? "" : itemId));
    }

    public static boolean wasRecentlyHandledByHeartsteadGift(Entity villager, ServerPlayer player) {
        if (!Heartstead.active() || !McaConversationsConfig.heartsteadGiftDeduplication()) {
            return false;
        }
        if (villager == null || player == null) {
            return false;
        }
        String key = villager.getUUID() + "|" + player.getUUID();
        GiftEvent event = HEARTSTEAD_GIFTS.get(key);
        if (event == null) {
            return false;
        }
        long dt = Math.abs(villager.level().getGameTime() - event.gameTime());
        if (dt <= 4L) {
            Heartstead.recordDeduplicatedGift();
            return true;
        }
        return false;
    }

    public static void reset() {
        HANDLED_CHAT.clear();
        HEARTSTEAD_GIFTS.clear();
    }
}
