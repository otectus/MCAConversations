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
import java.util.concurrent.atomic.AtomicReference;

/**
 * Always-loaded abstraction for MCA Social Expansion ({@code mcasocial}) with zero third-party
 * types in signatures.
 */
public interface SocialExpansionBridge {

    SocialExpansionStatus status();

    String detectedVersion();

    Set<SocialExpansionCapability> declaredCapabilities();

    Set<SocialExpansionCapability> capabilities();

    List<String> unresolvedMembers();

    Optional<String> degradedReason();

    default boolean isAvailable() {
        SocialExpansionStatus s = status();
        return s == SocialExpansionStatus.BOUND || s == SocialExpansionStatus.PARTIAL;
    }

    default boolean hasCapability(SocialExpansionCapability cap) {
        return capabilities().contains(cap);
    }

    record ProbeResult(SocialExpansionStatus status, int capabilityCount, List<String> unresolved) {
    }

    default ProbeResult runLiveProbe() {
        return new ProbeResult(status(), capabilities().size(), unresolvedMembers());
    }

    SocialExpansionSnapshot captureSnapshot(ServerPlayer player, Entity villager, long serverEpoch);

    /** Inspects an arbitrary contact UUID in the player's read-only contacts store (returns EMPTY if deleted/forgotten). */
    SocialExpansionSnapshot captureSnapshotById(ServerPlayer player, UUID contactUuid, long serverEpoch);

    /** Lists currently registered contact UUIDs from {@code ISocialContacts.getContacts()}. */
    Set<UUID> currentContactUuids(ServerPlayer player);

    boolean isDeceased(@Nullable MinecraftServer server, @Nullable UUID contactUuid);

    boolean isSocialDevice(@Nullable ItemStack stack);

    /** Interface id for a Social Expansion device stack ({@code -1} if not a device). */
    int deviceType(@Nullable ItemStack stack);

    /**
     * Executes a native conflict step ({@code "disculparse"} or {@code "reconciliar"}) once
     * through Social Expansion's own handler on behalf of a local player-villager conversation.
     */
    boolean executeNativeConflictStep(ServerPlayer player, Entity villager, String actionId);

    /**
     * Opens the native contact screen for {@code villager} only when the contact exists, is alive,
     * and the player actually carries a valid Social Expansion device.
     */
    boolean openNativeContactScreen(ServerPlayer player, Entity villager, int preferredDeviceType);

    final class Holder {
        private static final AtomicReference<SocialExpansionBridge> INSTANCE =
                new AtomicReference<>(NoopSocialExpansionBridge.INSTANCE);

        private Holder() {
        }

        public static SocialExpansionBridge get() {
            return INSTANCE.get();
        }

        public static void set(@Nullable SocialExpansionBridge bridge) {
            INSTANCE.set(bridge == null ? NoopSocialExpansionBridge.INSTANCE : bridge);
        }

        public static Set<SocialExpansionCapability> allCapabilities() {
            return EnumSet.allOf(SocialExpansionCapability.class);
        }
    }
}
