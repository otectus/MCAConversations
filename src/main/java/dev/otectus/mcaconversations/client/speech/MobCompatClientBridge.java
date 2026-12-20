package dev.otectus.mcaconversations.client.speech;

import dev.otectus.mcaconversations.McaConversations;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.fml.ModList;

import javax.annotation.Nullable;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Method;

/**
 * Reflection-only client bridge to {@code MCA: Mob Compatibility}'s {@code ProxyPairs},
 * allowing spoken-line bubbles, role titles, and speaker portraits to resolve the authoritative
 * paired native actor body without static links or nearest-entity lookalike guessing.
 */
public final class MobCompatClientBridge {

    private static final String MOD_ID = "mcamobcompat";
    private static final String PROXY_PAIRS_CLASS = "dev.otectus.mcamobcompat.network.ProxyPairs";
    private static final String APPEARANCE_POLICY_CLASS = "dev.otectus.mcamobcompat.client.ClientAppearancePolicy";

    private static volatile boolean resolved;
    @Nullable
    private static volatile MethodHandle clientGuardOf;
    @Nullable
    private static volatile Method isClientProxyMethod;
    @Nullable
    private static volatile Method clientPairOfMethod;
    @Nullable
    private static volatile Method pairMcaAppearanceMethod;
    @Nullable
    private static volatile Method policyShouldSkipMethod;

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

    /**
     * Resolves the authoritative client entity to render inside a Conversations GUI portrait.
     *
     * <p>When {@code speaker} is a hidden MobCompat proxy whose viewer appearance is native
     * (e.g. a native Ribbit, Guard Ribbit, Kobold, or original-model recruit), returns the paired
     * visible native {@link LivingEntity} so the native model renders upright and face-centered.
     * When MCA appearance is active for this viewer, returns {@code speaker} so MobCompat's
     * portrait renderer draws the individual MCA appearance with its equipment.
     */
    @Nullable
    public static LivingEntity portraitTargetOf(@Nullable LivingEntity speaker) {
        if (speaker == null) {
            return null;
        }
        resolve();
        Entity actor = visibleBodyOf(speaker);
        if (!(actor instanceof LivingEntity livingActor) || !livingActor.isAlive()) {
            return speaker;
        }
        if (shouldUseNativePortrait(livingActor)) {
            return livingActor;
        }
        return speaker;
    }

    private static boolean shouldUseNativePortrait(LivingEntity actor) {
        try {
            if (policyShouldSkipMethod != null) {
                Object skip = policyShouldSkipMethod.invoke(null, actor);
                if (Boolean.TRUE.equals(skip)) {
                    return true;
                }
            }
            if (clientPairOfMethod != null && pairMcaAppearanceMethod != null) {
                Object pair = clientPairOfMethod.invoke(null, actor);
                if (pair != null) {
                    Object mcaApp = pairMcaAppearanceMethod.invoke(pair);
                    if (Boolean.FALSE.equals(mcaApp)) {
                        return true;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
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
                ClassLoader loader = MobCompatClientBridge.class.getClassLoader();
                Class<?> proxyPairs = Class.forName(PROXY_PAIRS_CLASS, false, loader);
                Method method = proxyPairs.getMethod("clientGuardOf", Entity.class);
                clientGuardOf = MethodHandles.lookup().unreflect(method)
                        .asType(MethodType.methodType(Entity.class, Entity.class));
                isClientProxyMethod = optionalMethod(proxyPairs, "isClientProxy", Entity.class);
                clientPairOfMethod = optionalMethod(proxyPairs, "clientPairOf", Entity.class);
                if (clientPairOfMethod != null) {
                    pairMcaAppearanceMethod = optionalMethod(clientPairOfMethod.getReturnType(), "mcaAppearance");
                }
                try {
                    Class<?> policyCls = Class.forName(APPEARANCE_POLICY_CLASS, false, loader);
                    policyShouldSkipMethod = optionalMethod(policyCls, "shouldSkipAppearance", Entity.class);
                    if (policyShouldSkipMethod == null) {
                        policyShouldSkipMethod = optionalMethod(policyCls, "shouldSkipAppearance", LivingEntity.class);
                    }
                } catch (Throwable ignored) {
                }
            } catch (ClassNotFoundException absent) {
                clientGuardOf = null;
            } catch (Throwable t) {
                McaConversations.LOGGER.debug("MobCompat client proxy lookup unavailable; using proxy entity directly", t);
                clientGuardOf = null;
            }
            return clientGuardOf;
        }
    }

    @Nullable
    private static Method optionalMethod(Class<?> cls, String name, Class<?>... params) {
        try {
            return cls.getMethod(name, params);
        } catch (NoSuchMethodException | LinkageError ignored) {
            return null;
        }
    }
}
