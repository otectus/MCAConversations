package dev.otectus.mcaconversations.compat.ecosystem;

import dev.otectus.mcaconversations.api.v1.model.SkillVerbDiscipline;
import dev.otectus.mcaconversations.social.progression.SkillVerbRegistry;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;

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
    private static volatile Method skillsGetLevel;
    private static volatile Method codexGetDiscovered;
    private static volatile Method codexUnlockEntry;
    private static final net.minecraft.resources.ResourceLocation LORE_INFO_SPI_ID =
            net.minecraft.resources.ResourceLocation.tryParse("mcaconversations:rpg_lore_rumors");

    private RunicEcosystemBridge() {
    }

    public static List<IntegrationRegistry.Entry> probeAll() {
        List<IntegrationRegistry.Entry> list = new ArrayList<>();
        list.add(probeSingle("runic_skills", "runicskills", "Runic Skills",
                c -> {
                    skillsCap = c;
                    skillsGetLevel = c.flatMap(cl -> IntegrationRegistry.findStaticMethodByNameAndArity(cl, "getSkillLevel", 2))
                            .or(() -> c.flatMap(cl -> IntegrationRegistry.findStaticMethodByNameAndArity(cl, "getLevel", 2)))
                            .orElse(null);
                },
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
                    raceHelperGetRace = c.flatMap(cl -> IntegrationRegistry.findStaticMethodByNameAndArity(cl, "getRaceId", 1))
                            .or(() -> c.flatMap(cl -> IntegrationRegistry.findStaticMethodByNameAndArity(cl, "getRace", 1)))
                            .orElse(null);
                },
                "com.otectus.runic_races.util.RaceHelper"));
        list.add(probeSingle("runic_gods", "runic_gods", "Runic Gods",
                c -> {
                    godsApi = c;
                    godsGetDeity = c.flatMap(cl -> IntegrationRegistry.findStaticMethodByNameAndArity(cl, "getPlayerGodId", 1))
                            .or(() -> c.flatMap(cl -> IntegrationRegistry.findStaticMethodByNameAndArity(cl, "getDeity", 1)))
                            .orElse(null);
                },
                "com.otectus.runic_gods.compat.RunicGodsAPI"));
        list.add(probeSingle("rpg_lore", "rpg_lore", "RPG Lore (Lorecraft)",
                c -> {
                    codexService = c;
                    codexGetDiscovered = c.flatMap(cl -> IntegrationRegistry.findStaticMethodByNameAndArity(cl, "getUnlockedEntries", 1))
                            .or(() -> c.flatMap(cl -> IntegrationRegistry.findStaticMethodByNameAndArity(cl, "getDiscoveredEntries", 1)))
                            .or(() -> c.flatMap(cl -> IntegrationRegistry.findStaticMethodByNameAndArity(cl, "getDiscoveredLore", 1)))
                            .orElse(null);
                    codexUnlockEntry = c.flatMap(cl -> IntegrationRegistry.findStaticMethodByNameAndArity(cl, "unlockEntry", 2))
                            .or(() -> c.flatMap(cl -> IntegrationRegistry.findStaticMethodByNameAndArity(cl, "grantLore", 2)))
                            .orElse(null);
                },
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
            if (skillsGetLevel != null) {
                for (SkillVerbDiscipline d : SkillVerbDiscipline.values()) {
                    Object res = skillsGetLevel.invoke(null, player, d.key());
                    if (res instanceof Number num && num.intValue() > 0) {
                        return Optional.of("skilled_" + d.key());
                    }
                }
            }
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

    /** Queries discovered RPG Lore / Lorecraft codex entry ids reflectively when {@code rpg_lore} is installed. */
    public static java.util.Set<String> playerDiscoveredLoreEntries(ServerPlayer player) {
        if (player == null || codexService.isEmpty()) {
            return java.util.Set.of();
        }
        java.util.Set<String> out = new java.util.LinkedHashSet<>();
        try {
            if (codexGetDiscovered != null) {
                Object raw = codexGetDiscovered.invoke(null, player);
                if (raw instanceof Iterable<?> iterable) {
                    for (Object item : iterable) {
                        if (item != null && !item.toString().isBlank() && out.size() < 64) {
                            out.add(item.toString().trim());
                        }
                    }
                }
            }
            if (out.isEmpty()) {
                CompoundTag data = player.getPersistentData();
                if (data.contains("rpglore", Tag.TAG_COMPOUND)) {
                    CompoundTag sub = data.getCompound("rpglore");
                    if (sub.contains("unlocked", Tag.TAG_LIST)) {
                        var list = sub.getList("unlocked", Tag.TAG_STRING);
                        for (int i = 0; i < list.size() && out.size() < 64; i++) {
                            String v = list.getString(i).trim();
                            if (!v.isEmpty()) {
                                out.add(v);
                            }
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return java.util.Set.copyOf(out);
    }

    /** Reflectively unlocks a regional Lorecraft entry when a scholar/villager shares lore. */
    public static boolean tryUnlockRegionalLore(ServerPlayer player, String entryId) {
        if (player == null || entryId == null || entryId.isBlank() || codexUnlockEntry == null) {
            return false;
        }
        try {
            Object res = codexUnlockEntry.invoke(null, player, entryId.trim());
            return !(res instanceof Boolean b) || b;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** Registers a soft-coupled Lorecraft {@code InformationSourceProvider} when {@code rpg_lore} is active. */
    public static void ensureLoreSpiRegistered() {
        if (!hasCodexIntegration() || LORE_INFO_SPI_ID == null) {
            return;
        }
        var reg = dev.otectus.mcaconversations.api.v1.spi.SocialExtensionRegistry.instance();
        boolean exists = reg.informationProviders().stream().anyMatch(p -> LORE_INFO_SPI_ID.equals(p.id()));
        if (exists) {
            return;
        }
        reg.registerInformationProvider(new dev.otectus.mcaconversations.api.v1.spi.InformationSourceProvider() {
            @Override
            public net.minecraft.resources.ResourceLocation id() {
                return LORE_INFO_SPI_ID;
            }

            @Override
            public List<dev.otectus.mcaconversations.api.v1.model.InformationView> collectInformation(
                    net.minecraft.server.level.ServerLevel level, Optional<Integer> settlementId,
                    java.util.UUID listenerVillagerId) {
                if (level == null || level.getServer() == null) {
                    return List.of();
                }
                long today = dev.otectus.mcaconversations.social.clock.SocialClockGovernor.businessDay(level.getServer());
                List<dev.otectus.mcaconversations.api.v1.model.InformationView> news = new ArrayList<>();
                for (ServerPlayer p : level.players()) {
                    for (String loreId : playerDiscoveredLoreEntries(p)) {
                        net.minecraft.resources.ResourceLocation claim =
                                net.minecraft.resources.ResourceLocation.tryParse(
                                        loreId.contains(":") ? loreId : "rpg_lore:" + loreId);
                        if (claim == null) {
                            continue;
                        }
                        news.add(new dev.otectus.mcaconversations.api.v1.model.InformationView(
                                java.util.UUID.nameUUIDFromBytes(("rpg_lore:" + loreId).getBytes(java.nio.charset.StandardCharsets.UTF_8)),
                                dev.otectus.mcaconversations.api.v1.model.EpistemicLevel.RUMOR,
                                LORE_INFO_SPI_ID,
                                Optional.of(p.getUUID()),
                                java.util.Set.of(p.getUUID()),
                                settlementId,
                                0.70F,
                                today,
                                today + 14L,
                                false,
                                claim,
                                java.util.Map.of("lore_id", loreId)));
                        if (news.size() >= 8) {
                            return List.copyOf(news);
                        }
                    }
                }
                return List.copyOf(news);
            }
        });
    }

    public static OptionalInt querySkillDisciplineLevel(ServerPlayer player, SkillVerbDiscipline discipline) {
        OptionalInt spiLevel = SkillVerbRegistry.highestLevel(player, discipline);
        if (spiLevel.isPresent() || player == null || discipline == null || skillsCap.isEmpty()) {
            return spiLevel;
        }
        try {
            if (skillsGetLevel != null) {
                Object res = skillsGetLevel.invoke(null, player, discipline.key());
                if (res instanceof Number num && num.intValue() > 0) {
                    return OptionalInt.of(num.intValue());
                }
            }
            CompoundTag data = player.getPersistentData();
            if (data.contains("runicskills", Tag.TAG_COMPOUND)) {
                CompoundTag skills = data.getCompound("runicskills");
                String key = discipline.key();
                if (skills.contains(key, Tag.TAG_ANY_NUMERIC)) {
                    return OptionalInt.of(skills.getInt(key));
                }
            }
        } catch (Throwable ignored) {
        }
        return OptionalInt.empty();
    }

    /** Honors player narrative freedom: never locks NPC social access to starting class tags. */
    public static boolean locksSocialAccessToStartingClass() {
        return false;
    }
}
