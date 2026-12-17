package dev.otectus.mcaconversations.compat;

import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Pure-Minecraft seam to the optional Heartstead ({@code pueblovivo}) integration.
 *
 * <p>No {@code com.delirium.pueblovivo} type may appear anywhere in this interface or in any view
 * it returns. All reads are total and return {@code *View.EMPTY} / {@code false} when unavailable.
 */
public interface HeartsteadBridge {

    HeartsteadStatus status();

    Set<HeartsteadCapability> capabilities();

    String detectedVersion();

    Optional<String> variant();

    default List<String> unresolvedMembers() {
        return List.of();
    }

    default String adapter() {
        return "none";
    }

    default Set<HeartsteadCapability> declaredCapabilities() {
        return HeartsteadCapability.serverSide();
    }

    default Optional<String> degradedReason() {
        return Optional.empty();
    }

    default List<String> failedReads() {
        return List.of();
    }

    default boolean isAvailable() {
        HeartsteadStatus s = status();
        return s == HeartsteadStatus.FULL || s == HeartsteadStatus.PARTIAL;
    }

    default boolean has(HeartsteadCapability capability) {
        return capability != null && isAvailable() && capabilities().contains(capability);
    }

    // --- Reads -----------------------------------------------------------------------------------

    HeartsteadSettingsView settings(MinecraftServer server);

    HeartsteadNeedsView needs(Entity villager);

    HeartsteadScheduleView schedule(Entity villager);

    HeartsteadIdentityView identity(Entity villager);

    HeartsteadSocialView social(Entity villager);

    HeartsteadBusinessView business(Entity villager);

    HeartsteadPetZooView petZoo(Entity villager);

    HeartsteadSettlementView settlement(Entity villager, @Nullable ServerPlayer viewer);

    HeartsteadQuestView quest(Entity villager, @Nullable ServerPlayer viewer);

    HeartsteadRpgView rpg(Entity villager);

    List<String> villageGossip(ServerLevel level, double x, double y, double z, double radius, int limit);

    boolean isTalkableVillager(Entity entity);

    boolean isVillagerAsleep(Entity entity);

    boolean isVillagerBusy(Entity entity);

    // --- Validated Writes & Activity Orchestration -----------------------------------------------

    boolean applyMoodlet(Entity villager, String id, int value, float hours, String icon, String text);

    boolean triggerEmoteAndGesture(Entity villager, String emotionName, int emotionTicks, String gestureName,
                                   @Nullable Entity target);

    boolean sayInBubble(Entity villager, String text, int ticks, int colorRgb);

    boolean triggerPairGesture(Entity a, Entity b, String gestureName, int ticks);

    boolean runSocialAction(ServerPlayer player, Entity villager, String actionId);

    boolean runDialogueReply(ServerPlayer player, Entity villager, String topic, String choiceId);

    boolean questCommand(ServerPlayer player, Entity villager, String kind, String questId);

    boolean pauseForActivity(Entity villager, boolean stopCurrentActivity);

    boolean startDineOutActivity(Entity villager, @Nullable Entity partner);

    boolean startZooVisitActivity(Entity villager);

    boolean startFishingActivity(Entity villager);

    boolean startStrollActivity(Entity villager);

    boolean startPetCareOrPlayActivity(Entity villager);

    boolean walkVillagerTo(Entity villager, BlockPos targetPos, int maxTicks);

    boolean startNpcEncounter(Entity a, Entity b, String encounterKind);

    /**
     * Authoritative holder, replaced during mod setup when Heartstead is loaded.
     */
    final class Holder {
        private static volatile HeartsteadBridge current = NoopHeartsteadBridge.INSTANCE;

        private Holder() {
        }

        public static HeartsteadBridge get() {
            return current;
        }

        static void set(@Nullable HeartsteadBridge next) {
            current = next == null ? NoopHeartsteadBridge.INSTANCE : next;
        }
    }
}
