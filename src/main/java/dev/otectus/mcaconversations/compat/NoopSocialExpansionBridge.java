package dev.otectus.mcaconversations.compat;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Safe no-op bridge used when Social Expansion is absent or disabled. */
final class NoopSocialExpansionBridge implements SocialExpansionBridge {

    static final NoopSocialExpansionBridge INSTANCE = new NoopSocialExpansionBridge();

    private volatile SocialExpansionStatus currentStatus = SocialExpansionStatus.ABSENT;
    private volatile Optional<String> reason = Optional.empty();

    private NoopSocialExpansionBridge() {
    }

    void markDisabled() {
        currentStatus = SocialExpansionStatus.DISABLED;
        reason = Optional.of("Disabled in [social_expansion].enabled config");
    }

    void markAbsent() {
        currentStatus = SocialExpansionStatus.ABSENT;
        reason = Optional.empty();
    }

    @Override
    public SocialExpansionStatus status() {
        return currentStatus;
    }

    @Override
    public String detectedVersion() {
        return "none";
    }

    @Override
    public Set<SocialExpansionCapability> declaredCapabilities() {
        return SocialExpansionBridge.Holder.allCapabilities();
    }

    @Override
    public Set<SocialExpansionCapability> capabilities() {
        return EnumSet.noneOf(SocialExpansionCapability.class);
    }

    @Override
    public List<String> unresolvedMembers() {
        return List.of();
    }

    @Override
    public Optional<String> degradedReason() {
        return reason;
    }

    @Override
    public SocialExpansionSnapshot captureSnapshot(ServerPlayer player, Entity villager, long serverEpoch) {
        return SocialExpansionSnapshot.EMPTY;
    }

    @Override
    public SocialExpansionSnapshot captureSnapshotById(ServerPlayer player, UUID contactUuid, long serverEpoch) {
        return SocialExpansionSnapshot.EMPTY;
    }

    @Override
    public Set<UUID> currentContactUuids(ServerPlayer player) {
        return Set.of();
    }

    @Override
    public boolean isDeceased(@Nullable MinecraftServer server, @Nullable UUID contactUuid) {
        return false;
    }

    @Override
    public boolean isSocialDevice(@Nullable ItemStack stack) {
        return false;
    }

    @Override
    public int deviceType(@Nullable ItemStack stack) {
        return -1;
    }

    @Override
    public boolean executeNativeConflictStep(ServerPlayer player, Entity villager, String actionId) {
        return false;
    }

    @Override
    public boolean openNativeContactScreen(ServerPlayer player, Entity villager, int preferredDeviceType) {
        return false;
    }
}
