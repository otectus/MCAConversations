package dev.otectus.mcaconversations.compat.werewolves;

import dev.otectus.mcaconversations.McaConversationsConfig;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

import javax.annotation.Nullable;
import java.util.Set;
import java.util.function.BiFunction;

/**
 * Public facade for optional Werewolves integration.
 */
public final class WerewolvesCompat {

    private static volatile BiFunction<Entity, Player, WerewolvesSnapshot> testSnapshotSupplier;

    private WerewolvesCompat() {
    }

    public static void setTestSnapshotSupplier(@Nullable BiFunction<Entity, Player, WerewolvesSnapshot> supplier) {
        testSnapshotSupplier = supplier;
    }

    public static boolean isLoaded() {
        return testSnapshotSupplier != null || WerewolvesBinding.isModLoaded();
    }

    public static boolean isActive() {
        return isLoaded() && McaConversationsConfig.werewolvesEnabled();
    }

    public static boolean topicsEnabled() {
        return isLoaded() && McaConversationsConfig.werewolvesTopicsEnabled();
    }

    public static boolean nativeDialogueEnabled() {
        return isLoaded() && McaConversationsConfig.werewolvesNativeNpcDialogueEnabled();
    }

    public static Set<WerewolvesCapability> capabilities() {
        return WerewolvesBinding.capabilities();
    }

    public static Set<WerewolvesCapability> probeAgainst(ClassLoader loader) {
        return WerewolvesBinding.probeAgainst(loader);
    }

    public static WerewolvesSnapshot snapshot(@Nullable Entity speaker, @Nullable Player viewer) {
        var hook = testSnapshotSupplier;
        if (hook != null) {
            return hook.apply(speaker, viewer);
        }
        if (!isActive()) {
            return WerewolvesSnapshot.ABSENT;
        }
        return WerewolvesBinding.capture(speaker, viewer);
    }

    public static boolean isHumanFormWerewolfNpc(@Nullable Entity entity) {
        return isLoaded() && WerewolvesBinding.isHumanFormWerewolfNpc(entity);
    }
}
