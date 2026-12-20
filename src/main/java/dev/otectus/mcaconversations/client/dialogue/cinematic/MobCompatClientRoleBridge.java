package dev.otectus.mcaconversations.client.dialogue.cinematic;

import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.compat.mobcompat.MobCompatBridge;
import dev.otectus.mcaconversations.compat.mobcompat.MobCompatClassifier;
import dev.otectus.mcaconversations.compat.mobcompat.MobCompatPersons;
import dev.otectus.mcaconversations.compat.mobcompat.MobCompatProfile;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.core.registries.BuiltInRegistries;

import java.lang.reflect.Method;
import java.util.Optional;

/**
 * Client-only reflection bridge resolving authentic localized species/role titles for
 * {@code MCA: Mob Compatibility} proxy actors in cinematic dialogue screens.
 *
 * <p>Stores all external type names as dotted strings so {@code mcamobcompat} stays strictly optional.
 */
final class MobCompatClientRoleBridge {

    private static final String GUARD_PROXY_CLASS = "dev.otectus.mcamobcompat.bridge.GuardProxy";

    private static volatile boolean initialized;
    private static Method nearbyGuardOfMethod;

    private MobCompatClientRoleBridge() {
    }

    static Optional<Component> roleTitle(Entity proxyOrVillager) {
        if (proxyOrVillager == null
                || !MobCompatBridge.isLoaded()
                || !McaConversationsConfig.mobCompatEnabled()) {
            return Optional.empty();
        }
        Entity actor = resolveNativeActor(proxyOrVillager);
        if (actor == null) {
            return Optional.empty();
        }
        ResourceLocation typeKey = BuiltInRegistries.ENTITY_TYPE.getKey(actor.getType());
        String actorId = typeKey == null ? "" : typeKey.toString();
        String roleHint = MobCompatBridge.readActorRoleHint(actor, actorId);
        boolean hostile = MobCompatPersons.isHostilePerson(proxyOrVillager);
        Optional<MobCompatProfile> profile = MobCompatClassifier.classify(
                null,
                actorId,
                roleHint,
                hostile ? "hostile" : "friendly",
                "active",
                hostile,
                false,
                false);
        return profile.map(p -> Component.translatable(p.subRole().roleTitleKey()));
    }

    private static Entity resolveNativeActor(Entity entity) {
        // Authoritative client pair lookup first (never guesses a nearby lookalike when paired).
        Entity paired = dev.otectus.mcaconversations.client.speech.MobCompatClientBridge.visibleBodyOf(entity);
        if (paired != null) {
            return paired;
        }
        ensureInit();
        if (nearbyGuardOfMethod == null) {
            return null;
        }
        try {
            Object actor = nearbyGuardOfMethod.invoke(null, entity);
            return actor instanceof Entity e ? e : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void ensureInit() {
        if (initialized) {
            return;
        }
        synchronized (MobCompatClientRoleBridge.class) {
            if (initialized) {
                return;
            }
            try {
                Class<?> cls = Class.forName(GUARD_PROXY_CLASS, false, MobCompatClientRoleBridge.class.getClassLoader());
                nearbyGuardOfMethod = cls.getMethod("nearbyGuardOf", Entity.class);
            } catch (Throwable ignored) {
                nearbyGuardOfMethod = null;
            }
            initialized = true;
        }
    }
}
