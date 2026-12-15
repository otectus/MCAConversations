package dev.otectus.mcaconversations.client.speech;

import dev.otectus.mcaconversations.McaConversations;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.fml.ModList;

import javax.annotation.Nullable;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Method;

/**
 * Reflection-only client bridge to {@code MCA: Mob Compatibility}'s {@code ProxyPairs.clientGuardOf},
 * allowing spoken-line bubbles on hidden MCA villager proxies to anchor over their visible native
 * actor body (guards, recruits, surrendered illagers, wandering traders, etc.) without any static link.
 */
public final class MobCompatClientBridge {

    private static final String MOD_ID = "mcamobcompat";
    private static final String PROXY_PAIRS_CLASS = "dev.otectus.mcamobcompat.network.ProxyPairs";

    private static volatile boolean resolved;
    @Nullable
    private static volatile MethodHandle clientGuardOf;

    private MobCompatClientBridge() {
    }

    /**
     * Returns the visible native actor entity paired with {@code entity} when {@code entity} is a
     * hidden MobCompat proxy on the client, or {@code null} otherwise.
     */
    @Nullable
    public static Entity visibleBodyOf(@Nullable Entity entity) {
        if (entity == null) {
            return null;
        }
        MethodHandle handle = resolve();
        if (handle == null) {
            return null;
        }
        try {
            return (Entity) handle.invokeExact(entity);
        } catch (Throwable t) {
            return null;
        }
    }

    @Nullable
    private static MethodHandle resolve() {
        if (resolved) {
            return clientGuardOf;
        }
        synchronized (MobCompatClientBridge.class) {
            if (resolved) {
                return clientGuardOf;
            }
            resolved = true;
            try {
                ModList mods = ModList.get();
                if (mods != null && !mods.isLoaded(MOD_ID)) {
                    return null;
                }
                Class<?> proxyPairs = Class.forName(
                        PROXY_PAIRS_CLASS, false, MobCompatClientBridge.class.getClassLoader());
                Method method = proxyPairs.getMethod("clientGuardOf", Entity.class);
                clientGuardOf = MethodHandles.lookup().unreflect(method)
                        .asType(MethodType.methodType(Entity.class, Entity.class));
            } catch (ClassNotFoundException absent) {
                clientGuardOf = null;
            } catch (Throwable t) {
                McaConversations.LOGGER.debug("MobCompat client proxy lookup unavailable; using proxy entity directly", t);
                clientGuardOf = null;
            }
            return clientGuardOf;
        }
    }
}
