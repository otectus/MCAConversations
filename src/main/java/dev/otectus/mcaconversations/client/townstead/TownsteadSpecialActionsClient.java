package dev.otectus.mcaconversations.client.townstead;

import dev.otectus.mcaconversations.network.TownsteadSpecialActionsS2C;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Client-side cache of server-authorized Townstead special actions (Personas, Story offers, Career
 * Tree access) keyed by villager UUID. Cleared on disconnect and dimension/respawn transitions.
 */
public final class TownsteadSpecialActionsClient {

    public record Entry(
            UUID villagerId,
            int entityId,
            boolean persona,
            String storyId,
            String storyLabel,
            boolean canOpenCareerTree) {

        public static final Entry EMPTY = new Entry(new UUID(0L, 0L), -1, false, "", "", false);

        public boolean hasStory() {
            return !storyId.isBlank() || !storyLabel.isBlank();
        }
    }

    private static final Map<UUID, Entry> BY_VILLAGER = new ConcurrentHashMap<>();

    private TownsteadSpecialActionsClient() {
    }

    public static void accept(@Nullable TownsteadSpecialActionsS2C packet) {
        if (packet == null || packet.villagerId() == null) {
            return;
        }
        BY_VILLAGER.put(packet.villagerId(), new Entry(
                packet.villagerId(),
                packet.entityId(),
                packet.persona(),
                packet.storyId(),
                packet.storyLabel(),
                packet.canOpenCareerTree()));
    }

    public static Entry forVillager(@Nullable UUID villagerId) {
        if (villagerId == null) {
            return Entry.EMPTY;
        }
        return BY_VILLAGER.getOrDefault(villagerId, Entry.EMPTY);
    }

    public static boolean isPersona(@Nullable UUID villagerId) {
        return forVillager(villagerId).persona();
    }

    public static void clear() {
        BY_VILLAGER.clear();
    }
}
