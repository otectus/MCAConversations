package dev.otectus.mcaconversations.compat;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Always-loaded abstraction for MCA: Romantic Expansion ({@code mcaromanticexpansion}) with zero
 * third-party types in its signatures.
 */
public interface RomanticExpansionBridge {

    RomanticExpansionStatus status();

    String detectedVersion();

    Optional<String> apiVersion();

    Set<RomanticExpansionCapability> declaredCapabilities();

    Set<RomanticExpansionCapability> capabilities();

    List<String> unresolvedMembers();

    Optional<String> degradedReason();

    default boolean isAvailable() {
        RomanticExpansionStatus s = status();
        return s == RomanticExpansionStatus.BOUND || s == RomanticExpansionStatus.PARTIAL;
    }

    default boolean hasCapability(RomanticExpansionCapability cap) {
        return capabilities().contains(cap);
    }

    default void serverStarted(@Nullable MinecraftServer server) {
    }

    default void serverStopped() {
    }

    record ProbeResult(RomanticExpansionStatus status, int capabilityCount, List<String> unresolved) {
    }

    default ProbeResult runLiveProbe() {
        return new ProbeResult(status(), capabilities().size(), unresolvedMembers());
    }

    RomanticExpansionSnapshot captureSnapshot(ServerPlayer player, long serverEpoch);

    boolean isInSharedUmbrella(@Nullable ServerPlayer player);

    boolean isCarryingOrCarried(@Nullable ServerPlayer player);

    boolean isPregnant(@Nullable ServerPlayer player);

    boolean isPregnancyMarriageRequired(@Nullable ServerPlayer player);

    boolean isSameGenderMarriageAllowed(@Nullable ServerPlayer player);

    long remainingCooldownSeconds(@Nullable UUID playerUuid, String interactionKey);

    /** Convenience test/runtime check of directed affection (-1 if unavailable/undiscovered). */
    int getAffection(@Nullable ServerPlayer observer, @Nullable ServerPlayer target);

    final class Holder {
        private static final AtomicReference<RomanticExpansionBridge> INSTANCE =
                new AtomicReference<>(NoopRomanticExpansionBridge.INSTANCE);

        private Holder() {
        }

        public static RomanticExpansionBridge get() {
            return INSTANCE.get();
        }

        public static void set(@Nullable RomanticExpansionBridge bridge) {
            INSTANCE.set(bridge == null ? NoopRomanticExpansionBridge.INSTANCE : bridge);
        }

        public static Set<RomanticExpansionCapability> allCapabilities() {
            return EnumSet.allOf(RomanticExpansionCapability.class);
        }
    }
}
