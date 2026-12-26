package dev.otectus.mcaconversations.compat.ecosystem;

import net.minecraftforge.fml.ModList;

import java.lang.reflect.Method;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Central, reflection-only registry tracking every optional companion bridge and future SPI
 * contract without creating static bytecode dependencies.
 */
public final class IntegrationRegistry {

    public record Entry(
            String id,
            String modId,
            String displayName,
            IntegrationStatus status,
            String detail) {
    }

    private static final Map<String, Entry> ENTRIES = Collections.synchronizedMap(new LinkedHashMap<>());
    private static volatile boolean bootstrapped = false;

    private IntegrationRegistry() {
    }

    public static void bootstrap() {
        refresh();
        bootstrapped = true;
    }

    public static boolean isBootstrapped() {
        return bootstrapped;
    }

    public static void refresh() {
        Map<String, Entry> next = new LinkedHashMap<>();
        register(next, QuestsNarrativeBridge.probe());
        register(next, KingdomsSocialBridge.probe());
        register(next, ReputationSocialBridge.probe());
        register(next, CrimeSocialBridge.probe());
        register(next, TownsteadSocialBridge.probe());
        register(next, HeartsteadSocialBridge.probe());
        register(next, RomanticExpansionSocialBridge.probe());
        register(next, SocialExpansionSocialBridge.probe());
        register(next, dev.otectus.mcaconversations.compat.mobcompat.MobCompatSocialBridge.probe());
        register(next, new Entry(
                "vampirism",
                "vampirism",
                "Vampirism",
                dev.otectus.mcaconversations.compat.vampirism.VampirismCompat.isLoaded()
                        ? (dev.otectus.mcaconversations.compat.vampirism.VampirismCompat.isActive()
                                && !dev.otectus.mcaconversations.compat.vampirism.VampirismCompat.capabilities().isEmpty()
                                        ? IntegrationStatus.ACTIVE
                                        : IntegrationStatus.DEGRADED)
                        : IntegrationStatus.ABSENT,
                "Vampirism factions, totems, and native NPC dialogue ("
                        + dev.otectus.mcaconversations.compat.vampirism.VampirismCompat.capabilities().size()
                        + " capabilities)."));
        register(next, new Entry(
                "werewolves",
                "werewolves",
                "Werewolves",
                dev.otectus.mcaconversations.compat.werewolves.WerewolvesCompat.isLoaded()
                        ? (dev.otectus.mcaconversations.compat.werewolves.WerewolvesCompat.isActive()
                                && !dev.otectus.mcaconversations.compat.werewolves.WerewolvesCompat.capabilities().isEmpty()
                                        ? IntegrationStatus.ACTIVE
                                        : IntegrationStatus.DEGRADED)
                        : IntegrationStatus.ABSENT,
                "Werewolves forms, full-moon state, and native NPC dialogue ("
                        + dev.otectus.mcaconversations.compat.werewolves.WerewolvesCompat.capabilities().size()
                        + " capabilities)."));
        for (Entry e : RunicEcosystemBridge.probeAll()) {
            register(next, e);
        }
        for (Entry e : ImmersiveCraftingBridge.probeAll()) {
            register(next, e);
        }
        register(next, EffectiveInstrumentsBridge.probe());
        for (Entry e : FutureSocialContracts.probeAll()) {
            register(next, e);
        }
        synchronized (ENTRIES) {
            ENTRIES.clear();
            ENTRIES.putAll(next);
        }
    }

    private static void register(Map<String, Entry> target, Entry entry) {
        if (entry != null && entry.id() != null) {
            target.put(entry.id(), entry);
        }
    }

    public static Map<String, Entry> all() {
        if (ENTRIES.isEmpty()) {
            refresh();
        }
        synchronized (ENTRIES) {
            return Collections.unmodifiableMap(new LinkedHashMap<>(ENTRIES));
        }
    }

    public static Optional<Entry> get(String id) {
        return Optional.ofNullable(all().get(id));
    }

    public static boolean isModLoaded(String modId) {
        try {
            return ModList.get() != null && ModList.get().isLoaded(modId);
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** Reflection helper strictly using dotted class names — never slash-form JVM descriptors. */
    static Optional<Class<?>> findClass(String... dottedCandidates) {
        ClassLoader loader = IntegrationRegistry.class.getClassLoader();
        for (String name : dottedCandidates) {
            if (name == null || name.isBlank()) {
                continue;
            }
            try {
                return Optional.of(Class.forName(name, false, loader));
            } catch (Throwable ignored) {
            }
        }
        return Optional.empty();
    }

    static Optional<Method> findMethod(Class<?> owner, String name, Class<?>... params) {
        if (owner == null || name == null) {
            return Optional.empty();
        }
        try {
            Method m = owner.getMethod(name, params);
            m.setAccessible(true);
            return Optional.of(m);
        } catch (Throwable ignored) {
            return Optional.empty();
        }
    }

    static Optional<Method> findMethodByNameAndArity(Class<?> owner, String name, int paramCount) {
        if (owner == null || name == null) {
            return Optional.empty();
        }
        for (Method m : owner.getMethods()) {
            if (m.getName().equals(name) && m.getParameterCount() == paramCount && !m.isBridge()) {
                try {
                    m.setAccessible(true);
                    return Optional.of(m);
                } catch (Throwable ignored) {
                }
            }
        }
        return Optional.empty();
    }

    static Optional<Method> findStaticMethodByNameAndArity(Class<?> owner, String name, int paramCount) {
        if (owner == null || name == null) {
            return Optional.empty();
        }
        for (Method m : owner.getMethods()) {
            if (java.lang.reflect.Modifier.isStatic(m.getModifiers())
                    && !m.isBridge()
                    && m.getName().equals(name)
                    && m.getParameterCount() == paramCount) {
                try {
                    m.setAccessible(true);
                    return Optional.of(m);
                } catch (Throwable ignored) {
                }
            }
        }
        return Optional.empty();
    }
}
