package dev.otectus.mcaconversations.compat.vampirism;

import dev.otectus.mcaconversations.McaConversationsConfig;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

import javax.annotation.Nullable;
import java.util.Set;
import java.util.function.BiFunction;

/**
 * Public facade for optional Vampirism integration.
 *
 * <p>Holds zero static bytecode links to Vampirism classes and checks feature/config switches
 * before touching bound handles.
 */
public final class VampirismCompat {

    private static volatile BiFunction<Entity, Player, VampirismSnapshot> testSnapshotSupplier;

    private VampirismCompat() {
    }

    public static void setTestSnapshotSupplier(@Nullable BiFunction<Entity, Player, VampirismSnapshot> supplier) {
        testSnapshotSupplier = supplier;
    }

    public static boolean isLoaded() {
        return testSnapshotSupplier != null || VampirismBinding.isModLoaded();
    }

    public static boolean isActive() {
        return isLoaded() && McaConversationsConfig.vampirismEnabled();
    }

    public static boolean topicsEnabled() {
        return isLoaded() && McaConversationsConfig.vampirismTopicsEnabled();
    }

    public static boolean nativeDialogueEnabled() {
        return isLoaded() && McaConversationsConfig.vampirismNativeNpcDialogueEnabled();
    }

    public static Set<VampirismCapability> capabilities() {
        return VampirismBinding.capabilities();
    }

    public static Set<VampirismCapability> probeAgainst(ClassLoader loader) {
        return VampirismBinding.probeAgainst(loader);
    }

    public static VampirismSnapshot snapshot(@Nullable Entity speaker, @Nullable Player viewer) {
        var hook = testSnapshotSupplier;
        if (hook != null) {
            return hook.apply(speaker, viewer);
        }
        if (!isActive()) {
            return VampirismSnapshot.ABSENT;
        }
        return VampirismBinding.capture(speaker, viewer);
    }

    public static boolean isServiceNpc(@Nullable Entity entity) {
        return isLoaded() && VampirismBinding.isServiceNpc(entity);
    }

    public static boolean isBossNpc(@Nullable Entity entity) {
        return isLoaded() && VampirismBinding.isBossNpc(entity);
    }

    public static String entityKind(@Nullable Entity entity) {
        return isLoaded() ? VampirismBinding.entityKind(entity) : "other";
    }
}
