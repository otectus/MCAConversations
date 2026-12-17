package dev.otectus.mcaconversations.compat.heartstead;

import dev.otectus.mcaconversations.compat.HeartsteadBridge;
import dev.otectus.mcaconversations.compat.HeartsteadBusinessView;
import dev.otectus.mcaconversations.compat.HeartsteadCapability;
import dev.otectus.mcaconversations.compat.HeartsteadIdentityView;
import dev.otectus.mcaconversations.compat.HeartsteadNeedsView;
import dev.otectus.mcaconversations.compat.HeartsteadPetZooView;
import dev.otectus.mcaconversations.compat.HeartsteadQuestView;
import dev.otectus.mcaconversations.compat.HeartsteadRpgView;
import dev.otectus.mcaconversations.compat.HeartsteadScheduleView;
import dev.otectus.mcaconversations.compat.HeartsteadSettingsView;
import dev.otectus.mcaconversations.compat.HeartsteadSettlementView;
import dev.otectus.mcaconversations.compat.HeartsteadSocialView;
import dev.otectus.mcaconversations.compat.HeartsteadStatus;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.fml.ModList;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Concrete {@link HeartsteadBridge} implementation instantiated reflectively by {@code HeartsteadCompat}
 * only after {@link ModList} confirms {@code pueblovivo} is loaded.
 */
public final class ReflectiveHeartsteadBridge implements HeartsteadBridge {

    private final HeartsteadStatus status;
    private final Set<HeartsteadCapability> capabilities;
    private final String version;
    private final Optional<String> variant;

    public ReflectiveHeartsteadBridge() {
        HeartsteadBinding.Resolution resolution = HeartsteadHandles.resolution();
        this.status = resolution.status();
        this.capabilities = resolution.capabilities();
        this.variant = Optional.ofNullable(resolution.variant());
        this.version = ModList.get()
                .getModContainerById("pueblovivo")
                .map(c -> c.getModInfo().getVersion().toString())
                .orElse("");
    }

    @Override
    public HeartsteadStatus status() {
        return status;
    }

    @Override
    public Set<HeartsteadCapability> capabilities() {
        return capabilities;
    }

    @Override
    public String detectedVersion() {
        return version;
    }

    @Override
    public Optional<String> variant() {
        return variant;
    }

    @Override
    public List<String> unresolvedMembers() {
        return HeartsteadHandles.resolution().unresolved();
    }

    @Override
    public String adapter() {
        return "reflective";
    }

    @Override
    public Set<HeartsteadCapability> declaredCapabilities() {
        return HeartsteadBinding.DECLARED_CAPABILITIES;
    }

    @Override
    public Optional<String> degradedReason() {
        if (status == HeartsteadStatus.INCOMPATIBLE) {
            List<String> unresolved = unresolvedMembers();
            return Optional.of(unresolved.isEmpty()
                    ? "core Heartstead symbols failed to bind"
                    : "unresolved: " + unresolved.get(0));
        }
        return Optional.empty();
    }

    @Override
    public List<String> failedReads() {
        return HeartsteadHandles.failedReads();
    }

    @Override
    public HeartsteadSettingsView settings(MinecraftServer server) {
        return HeartsteadHandles.settings();
    }

    @Override
    public HeartsteadNeedsView needs(Entity villager) {
        return HeartsteadNeedsReader.readNeeds(villager);
    }

    @Override
    public HeartsteadScheduleView schedule(Entity villager) {
        return HeartsteadNeedsReader.readSchedule(villager);
    }

    @Override
    public HeartsteadIdentityView identity(Entity villager) {
        return HeartsteadNeedsReader.readIdentity(villager);
    }

    @Override
    public HeartsteadSocialView social(Entity villager) {
        return HeartsteadSocialReader.readSocial(villager);
    }

    @Override
    public HeartsteadBusinessView business(Entity villager) {
        return HeartsteadWorldReader.readBusiness(villager);
    }

    @Override
    public HeartsteadPetZooView petZoo(Entity villager) {
        return HeartsteadWorldReader.readPetZoo(villager);
    }

    @Override
    public HeartsteadSettlementView settlement(Entity villager, @Nullable ServerPlayer viewer) {
        return HeartsteadWorldReader.readSettlement(villager, viewer);
    }

    @Override
    public HeartsteadQuestView quest(Entity villager, @Nullable ServerPlayer viewer) {
        return HeartsteadQuestRpgReader.readQuest(villager, viewer);
    }

    @Override
    public HeartsteadRpgView rpg(Entity villager) {
        return HeartsteadQuestRpgReader.readRpg(villager);
    }

    @Override
    public List<String> villageGossip(ServerLevel level, double x, double y, double z, double radius, int limit) {
        return HeartsteadSocialReader.readVillageGossip(level, x, y, z, radius, limit);
    }

    @Override
    public boolean isTalkableVillager(Entity entity) {
        return HeartsteadNeedsReader.isTalkable(entity);
    }

    @Override
    public boolean isVillagerAsleep(Entity entity) {
        return HeartsteadNeedsReader.isAsleep(entity);
    }

    @Override
    public boolean isVillagerBusy(Entity entity) {
        return HeartsteadNeedsReader.isBusy(entity);
    }

    @Override
    public boolean applyMoodlet(Entity villager, String id, int value, float hours, String icon, String text) {
        return HeartsteadActionExecutor.applyMoodlet(villager, id, value, hours, icon, text);
    }

    @Override
    public boolean triggerEmoteAndGesture(Entity villager, String emotionName, int emotionTicks, String gestureName,
                                          @Nullable Entity target) {
        return HeartsteadActionExecutor.triggerEmoteAndGesture(villager, emotionName, emotionTicks, gestureName, target);
    }

    @Override
    public boolean sayInBubble(Entity villager, String text, int ticks, int colorRgb) {
        return HeartsteadActionExecutor.sayInBubble(villager, text, ticks, colorRgb);
    }

    @Override
    public boolean triggerPairGesture(Entity a, Entity b, String gestureName, int ticks) {
        return HeartsteadActionExecutor.triggerPairGesture(a, b, gestureName, ticks);
    }

    @Override
    public boolean runSocialAction(ServerPlayer player, Entity villager, String actionId) {
        return HeartsteadActionExecutor.runSocialAction(player, villager, actionId);
    }

    @Override
    public boolean runDialogueReply(ServerPlayer player, Entity villager, String topic, String choiceId) {
        return HeartsteadActionExecutor.runDialogueReply(player, villager, topic, choiceId);
    }

    @Override
    public boolean questCommand(ServerPlayer player, Entity villager, String kind, String questId) {
        return HeartsteadActionExecutor.questCommand(player, villager, kind, questId);
    }

    @Override
    public boolean pauseForActivity(Entity villager, boolean stopCurrentActivity) {
        return HeartsteadActionExecutor.pauseForActivity(villager, stopCurrentActivity);
    }

    @Override
    public boolean startDineOutActivity(Entity villager, @Nullable Entity partner) {
        return HeartsteadActionExecutor.startDineOut(villager, partner);
    }

    @Override
    public boolean startZooVisitActivity(Entity villager) {
        return HeartsteadActionExecutor.startZooVisit(villager);
    }

    @Override
    public boolean startFishingActivity(Entity villager) {
        return HeartsteadActionExecutor.startFishing(villager);
    }

    @Override
    public boolean startStrollActivity(Entity villager) {
        return HeartsteadActionExecutor.startStroll(villager);
    }

    @Override
    public boolean startPetCareOrPlayActivity(Entity villager) {
        return HeartsteadActionExecutor.startPetCare(villager);
    }

    @Override
    public boolean walkVillagerTo(Entity villager, BlockPos targetPos, int maxTicks) {
        return HeartsteadActionExecutor.walkTo(villager, targetPos, maxTicks);
    }

    @Override
    public boolean startNpcEncounter(Entity a, Entity b, String encounterKind) {
        return HeartsteadActionExecutor.startNpcEncounter(a, b, encounterKind);
    }
}
