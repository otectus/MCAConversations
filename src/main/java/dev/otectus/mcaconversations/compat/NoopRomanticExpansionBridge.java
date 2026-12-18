package dev.otectus.mcaconversations.compat;

import net.minecraft.server.level.ServerPlayer;

import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Safe no-op implementation used when Romantic Expansion is absent or disabled. */
final class NoopRomanticExpansionBridge implements RomanticExpansionBridge {

    static final NoopRomanticExpansionBridge INSTANCE = new NoopRomanticExpansionBridge();

    private volatile RomanticExpansionStatus currentStatus = RomanticExpansionStatus.ABSENT;
    private volatile Optional<String> reason = Optional.empty();

    private NoopRomanticExpansionBridge() {
    }

    void markDisabled() {
        currentStatus = RomanticExpansionStatus.DISABLED;
        reason = Optional.of("Disabled in [romantic_expansion].enabled config");
    }

    void markAbsent() {
        currentStatus = RomanticExpansionStatus.ABSENT;
        reason = Optional.empty();
    }

    @Override
    public RomanticExpansionStatus status() {
        return currentStatus;
    }

    @Override
    public String detectedVersion() {
        return "none";
    }

    @Override
    public Optional<String> apiVersion() {
        return Optional.empty();
    }

    @Override
    public Set<RomanticExpansionCapability> declaredCapabilities() {
        return RomanticExpansionBridge.Holder.allCapabilities();
    }

    @Override
    public Set<RomanticExpansionCapability> capabilities() {
        return EnumSet.noneOf(RomanticExpansionCapability.class);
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
    public RomanticExpansionSnapshot captureSnapshot(ServerPlayer player, long serverEpoch) {
        return RomanticExpansionSnapshot.EMPTY;
    }

    @Override
    public boolean isInSharedUmbrella(@Nullable ServerPlayer player) {
        return false;
    }

    @Override
    public boolean isCarryingOrCarried(@Nullable ServerPlayer player) {
        return false;
    }

    @Override
    public boolean isPregnant(@Nullable ServerPlayer player) {
        return false;
    }

    @Override
    public boolean isPregnancyMarriageRequired(@Nullable ServerPlayer player) {
        return true;
    }

    @Override
    public boolean isSameGenderMarriageAllowed(@Nullable ServerPlayer player) {
        return false;
    }

    @Override
    public long remainingCooldownSeconds(@Nullable UUID playerUuid, String interactionKey) {
        return 0L;
    }

    @Override
    public int getAffection(@Nullable ServerPlayer observer, @Nullable ServerPlayer target) {
        return -1;
    }
}
