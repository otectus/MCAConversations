package dev.otectus.mcaconversations.compat.ecosystem;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Reflection-only ecosystem facade for the Runic suite ({@code runicskills}, {@code runicclasses},
 * {@code runic_races}, {@code runic_gods}, and {@code rpg_lore}). Respects player freedom without
 * locking social identity to starting classes or homogenizing species/roots.
 */
public final class RunicEcosystemBridge {

    private static volatile Optional<Class<?>> skillsCap = Optional.empty();
    private static volatile Optional<Class<?>> classesCap = Optional.empty();
    private static volatile Optional<Class<?>> raceHelper = Optional.empty();
    private static volatile Optional<Class<?>> godsApi = Optional.empty();
    private static volatile Optional<Class<?>> codexService = Optional.empty();
    private static volatile Method raceHelperGetRace;
    private static volatile Method godsGetDeity;

    private RunicEcosystemBridge() {
    }

    public static List<IntegrationRegistry.Entry> probeAll() {
        List<IntegrationRegistry.Entry> list = new ArrayList<>();
        list.add(probeSingle("runic_skills", "runicskills", "Runic Skills",
                c -> skillsCap = c,
                "com.otectus.runicskills.common.capability.SkillCapability",
                "com.otectus.runicskills.common.capability.LazySkillCapability",
                "com.otectus.runicskills.registry.RegistrySkills"));
        list.add(probeSingle("runic_classes", "runicclasses", "Runic Classes",
                c -> classesCap = c,
                "com.otectus.runicclasses.service.ClassHelper",
                "com.otectus.runicclasses.state.RCCapabilities"));
        list.add(probeSingle("runic_races", "runic_races", "Runic Races & Roots",
                c -> {
                    raceHelper = c;
                    raceHelperGetRace = c.flatMap(cl -> IntegrationRegistry.findMethodByNameAndArity(cl, "getRaceId", 1))
                            .or(() -> c.flatMap(cl -> IntegrationRegistry.findMethodByNameAndArity(cl, "getRace", 1)))
                            .orElse(null);
                },
                "com.otectus.runic_races.util.RaceHelper"));
        list.add(probeSingle("runic_gods", "runic_gods", "Runic Gods",
                c -> {
                    godsApi = c;
                    godsGetDeity = c.flatMap(cl -> IntegrationRegistry.findMethodByNameAndArity(cl, "getPlayerGodId", 1))
                            .or(() -> c.flatMap(cl -> IntegrationRegistry.findMethodByNameAndArity(cl, "getDeity", 1)))
                            .orElse(null);
                },
                "com.otectus.runic_gods.compat.RunicGodsAPI"));
        list.add(probeSingle("rpg_lore", "rpg_lore", "RPG Lore (Lorecraft)",
                c -> codexService = c,
                "com.rpglore.codex.CodexService",
                "com.rpglore.acquisition.LoreAcquisitionService"));
        return List.copyOf(list);
    }

    private static IntegrationRegistry.Entry probeSingle(
            String id,
            String modId,
            String displayName,
            java.util.function.Consumer<Optional<Class<?>>> setter,
            String... candidates) {
        if (!IntegrationRegistry.isModLoaded(modId)) {
            setter.accept(Optional.empty());
            return new IntegrationRegistry.Entry(id, modId, displayName,
                    IntegrationStatus.ABSENT, "Mod not installed.");
        }
        Optional<Class<?>> resolved = IntegrationRegistry.findClass(candidates);
        setter.accept(resolved);
        return resolved.map(aClass -> new IntegrationRegistry.Entry(id, modId, displayName,
                        IntegrationStatus.ACTIVE, "Reflectively bound " + aClass.getSimpleName() + "."))
                .orElseGet(() -> new IntegrationRegistry.Entry(id, modId, displayName,
                        IntegrationStatus.DEGRADED, "Mod present; expected capability/API class not found."));
    }

    public static Optional<String> playerRaceTag(ServerPlayer player) {
        if (player == null || raceHelper.isEmpty()) {
            return Optional.empty();
        }
        try {
            if (raceHelperGetRace != null) {
                Object val = raceHelperGetRace.invoke(null, player);
                if (val instanceof Optional<?> opt) {
                    val = opt.orElse(null);
                }
                if (val != null) {
                    String text = val.toString();
                    if (!text.isBlank()) {
                        return Optional.of(text);
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return Optional.empty();
    }

    public static Optional<String> playerDeityTag(ServerPlayer player) {
        if (player == null || godsApi.isEmpty()) {
            return Optional.empty();
        }
        try {
            if (godsGetDeity != null) {
                Object val = godsGetDeity.invoke(null, player);
                if (val instanceof Optional<?> opt) {
                    val = opt.orElse(null);
                }
                if (val != null) {
                    String text = val.toString();
                    if (!text.isBlank()) {
                        return Optional.of(text);
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return Optional.empty();
    }

    public static Optional<String> playerPersistentSkillHighlight(ServerPlayer player) {
        if (player == null || skillsCap.isEmpty()) {
            return Optional.empty();
        }
        try {
            CompoundTag data = player.getPersistentData();
            if (data.contains("runicskills")) {
                return Optional.of("skilled_adventurer");
            }
        } catch (Throwable ignored) {
        }
        return Optional.empty();
    }

    public static boolean hasClassesIntegration() {
        return classesCap.isPresent();
    }

    public static boolean hasCodexIntegration() {
        return codexService.isPresent();
    }
}
