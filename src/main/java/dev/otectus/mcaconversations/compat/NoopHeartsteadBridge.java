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

/**
 * Total no-op fallback bridge used when Heartstead ({@code pueblovivo}) is absent or disabled.
 */
final class NoopHeartsteadBridge implements HeartsteadBridge {

    static final NoopHeartsteadBridge INSTANCE = new NoopHeartsteadBridge();

    private NoopHeartsteadBridge() {
    }

    @Override
    public HeartsteadStatus status() {
        return HeartsteadStatus.ABSENT;
    }

    @Override
    public Set<HeartsteadCapability> capabilities() {
        return Set.of();
    }

    @Override
    public String detectedVersion() {
        return "";
    }

    @Override
    public Optional<String> variant() {
        return Optional.empty();
    }

    @Override
    public HeartsteadSettingsView settings(MinecraftServer server) {
        return HeartsteadSettingsView.DEFAULT;
    }

    @Override
    public HeartsteadNeedsView needs(Entity villager) {
        return HeartsteadNeedsView.EMPTY;
    }

    @Override
    public HeartsteadScheduleView schedule(Entity villager) {
        return HeartsteadScheduleView.EMPTY;
    }

    @Override
    public HeartsteadIdentityView identity(Entity villager) {
        return HeartsteadIdentityView.EMPTY;
    }

    @Override
    public HeartsteadSocialView social(Entity villager) {
        return HeartsteadSocialView.EMPTY;
    }

    @Override
    public HeartsteadBusinessView business(Entity villager) {
        return HeartsteadBusinessView.EMPTY;
    }

    @Override
    public HeartsteadPetZooView petZoo(Entity villager) {
        return HeartsteadPetZooView.EMPTY;
    }

    @Override
    public HeartsteadSettlementView settlement(Entity villager, @Nullable ServerPlayer viewer) {
        return HeartsteadSettlementView.EMPTY;
    }

    @Override
    public HeartsteadQuestView quest(Entity villager, @Nullable ServerPlayer viewer) {
        return HeartsteadQuestView.EMPTY;
    }

    @Override
    public HeartsteadRpgView rpg(Entity villager) {
        return HeartsteadRpgView.EMPTY;
    }

    @Override
    public List<String> villageGossip(ServerLevel level, double x, double y, double z, double radius, int limit) {
        return List.of();
    }

    @Override
    public boolean isTalkableVillager(Entity entity) {
        return false;
    }

    @Override
    public boolean isVillagerAsleep(Entity entity) {
        return false;
    }

    @Override
    public boolean isVillagerBusy(Entity entity) {
        return false;
    }

    @Override
    public boolean applyMoodlet(Entity villager, String id, int value, float hours, String icon, String text) {
        return false;
    }

    @Override
    public boolean triggerEmoteAndGesture(Entity villager, String emotionName, int emotionTicks, String gestureName,
                                          @Nullable Entity target) {
        return false;
    }

    @Override
    public boolean sayInBubble(Entity villager, String text, int ticks, int colorRgb) {
        return false;
    }

    @Override
    public boolean triggerPairGesture(Entity a, Entity b, String gestureName, int ticks) {
        return false;
    }

    @Override
    public boolean runSocialAction(ServerPlayer player, Entity villager, String actionId) {
        return false;
    }

    @Override
    public boolean runDialogueReply(ServerPlayer player, Entity villager, String topic, String choiceId) {
        return false;
    }

    @Override
    public boolean questCommand(ServerPlayer player, Entity villager, String kind, String questId) {
        return false;
    }

    @Override
    public boolean pauseForActivity(Entity villager, boolean stopCurrentActivity) {
        return false;
    }

    @Override
    public boolean startDineOutActivity(Entity villager, @Nullable Entity partner) {
        return false;
    }

    @Override
    public boolean startZooVisitActivity(Entity villager) {
        return false;
    }

    @Override
    public boolean startFishingActivity(Entity villager) {
        return false;
    }

    @Override
    public boolean startStrollActivity(Entity villager) {
        return false;
    }

    @Override
    public boolean startPetCareOrPlayActivity(Entity villager) {
        return false;
    }

    @Override
    public boolean walkVillagerTo(Entity villager, BlockPos targetPos, int maxTicks) {
        return false;
    }

    @Override
    public boolean startNpcEncounter(Entity a, Entity b, String encounterKind) {
        return false;
    }
}
