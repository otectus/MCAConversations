package dev.otectus.mcaconversations.social;

import dev.otectus.mcaconversations.compat.McaCompat;
import dev.otectus.mcaconversations.compat.mobcompat.MobCompatBridge;
import dev.otectus.mcaconversations.compat.mobcompat.MobCompatResolver;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * Single canonical identity resolver for social journal, relationships, memories, and lifecycle
 * hooks across MCA villagers and MobCompat-bridged actors.
 */
public final class CanonicalActorIds {

    private static final UUID ZERO = new UUID(0L, 0L);

    private CanonicalActorIds() {
    }

    /** Returns the MobCompat canonical character UUID when bridged, otherwise {@code entity.getUUID()}. */
    public static UUID of(@Nullable Entity entity) {
        if (entity == null) {
            return ZERO;
        }
        return MobCompatBridge.canonicalCharacterUuid(entity).orElse(entity.getUUID());
    }

    /** True for either a native MCA human villager or a MobCompat-bridged social actor. */
    public static boolean isSocialActor(@Nullable Entity entity) {
        if (entity == null) {
            return false;
        }
        return McaCompat.isMcaVillager(entity) || MobCompatResolver.profileOf(entity).isPresent();
    }
}
