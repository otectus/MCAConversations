package dev.otectus.mcaconversations.compat;

import dev.otectus.mcaconversations.McaConversationsConfig;

/**
 * Authoritative simulation ownership resolver across MCA Reborn, MCA: Conversations,
 * Townstead, and Heartstead ({@code pueblovivo}).
 *
 * <p>Heartstead 1.27.x natively detects Townstead via {@code Townstead.activo()} and yields
 * hunger ({@code nec[0]}), energy ({@code nec[1]}), and the current hour of {@code agenda} to
 * Townstead while retaining social, fun, comfort, moodlets, physical activities, businesses,
 * pets/zoos, quests, and RPG. This policy keeps Conversations aligned with that runtime contract.
 */
public final class HeartsteadProviderPolicy {

    public enum NeedsAuthority {
        TOWNSTEAD_PRIMARY_HEARTSTEAD_SOCIAL,
        TOWNSTEAD_ONLY,
        HEARTSTEAD_ONLY,
        SEPARATE
    }

    public enum ScheduleAuthority {
        TOWNSTEAD_SLOT_HEARTSTEAD_ACTIVITY,
        TOWNSTEAD_ONLY,
        HEARTSTEAD_ONLY
    }

    private HeartsteadProviderPolicy() {
    }

    public static NeedsAuthority resolveNeedsAuthority(
            McaConversationsConfig.HeartsteadTownsteadPolicy policy,
            boolean townsteadActive,
            boolean heartsteadActive,
            boolean heartsteadYieldingPhysiologicalNeeds) {
        if (!heartsteadActive) {
            return NeedsAuthority.TOWNSTEAD_ONLY;
        }
        if (!townsteadActive) {
            return NeedsAuthority.HEARTSTEAD_ONLY;
        }
        McaConversationsConfig.HeartsteadTownsteadPolicy effective =
                policy == null ? McaConversationsConfig.HeartsteadTownsteadPolicy.AUTO : policy;
        return switch (effective) {
            case AUTO -> NeedsAuthority.TOWNSTEAD_PRIMARY_HEARTSTEAD_SOCIAL;
            case PREFER_TOWNSTEAD -> NeedsAuthority.TOWNSTEAD_ONLY;
            case PREFER_HEARTSTEAD -> NeedsAuthority.HEARTSTEAD_ONLY;
            case SEPARATE -> NeedsAuthority.SEPARATE;
        };
    }

    public static ScheduleAuthority resolveScheduleAuthority(
            McaConversationsConfig.HeartsteadTownsteadPolicy policy,
            boolean townsteadActive,
            boolean heartsteadActive) {
        if (!heartsteadActive) {
            return ScheduleAuthority.TOWNSTEAD_ONLY;
        }
        if (!townsteadActive) {
            return ScheduleAuthority.HEARTSTEAD_ONLY;
        }
        McaConversationsConfig.HeartsteadTownsteadPolicy effective =
                policy == null ? McaConversationsConfig.HeartsteadTownsteadPolicy.AUTO : policy;
        return switch (effective) {
            case AUTO, SEPARATE -> ScheduleAuthority.TOWNSTEAD_SLOT_HEARTSTEAD_ACTIVITY;
            case PREFER_TOWNSTEAD -> ScheduleAuthority.TOWNSTEAD_ONLY;
            case PREFER_HEARTSTEAD -> ScheduleAuthority.HEARTSTEAD_ONLY;
        };
    }

    public static boolean heartsteadOwnsSocialFunComfort(NeedsAuthority authority) {
        return authority == NeedsAuthority.HEARTSTEAD_ONLY
                || authority == NeedsAuthority.TOWNSTEAD_PRIMARY_HEARTSTEAD_SOCIAL
                || authority == NeedsAuthority.SEPARATE;
    }

    public static boolean heartsteadOwnsHungerAndEnergy(NeedsAuthority authority) {
        return authority == NeedsAuthority.HEARTSTEAD_ONLY
                || authority == NeedsAuthority.SEPARATE;
    }
}
