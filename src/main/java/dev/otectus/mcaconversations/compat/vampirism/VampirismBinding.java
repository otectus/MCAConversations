package dev.otectus.mcaconversations.compat.vampirism;

import dev.otectus.mcaconversations.McaConversations;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * Pure reflection binding for optional {@code vampirism} APIs and entities.
 *
 * <p>Zero static bytecode references to {@code de.teamlapen.vampirism.*}. Safe across NeoForge
 * 1.21.1 and Forge 1.20.1 jars and degrades cleanly per capability when members are absent.
 */
final class VampirismBinding {

    private static final String MOD_ID = "vampirism";
    private static final String VREFERENCE_CLASS = "de.teamlapen.vampirism.api.VReference";
    private static final String VAMPIRISM_API_CLASS = "de.teamlapen.vampirism.api.VampirismAPI";
    private static final String FACTION_CLASS = "de.teamlapen.vampirism.api.entity.factions.IFaction";
    private static final String FACTION_REGISTRY_CLASS = "de.teamlapen.vampirism.api.entity.factions.IFactionRegistry";
    private static final String FACTION_HANDLER_CLASS = "de.teamlapen.vampirism.api.entity.factions.IFactionPlayerHandler";
    private static final String FACTION_PLAYER_CLASS = "de.teamlapen.vampirism.api.entity.player.IFactionPlayer";
    private static final String PLAYER_ATTRS_CLASS = "de.teamlapen.vampirism.entity.player.VampirismPlayerAttributes";
    private static final String TOTEM_HELPER_CLASS = "de.teamlapen.vampirism.util.TotemHelper";
    private static final String ITOTEM_CLASS = "de.teamlapen.vampirism.api.world.ITotem";

    private static final String IFACTION_ENTITY_CLASS = "de.teamlapen.vampirism.api.entity.factions.IFactionEntity";
    private static final String ITASK_MASTER_CLASS = "de.teamlapen.vampirism.api.entity.ITaskMasterEntity";
    private static final String BASIC_HUNTER_CLASS = "de.teamlapen.vampirism.entity.hunter.BasicHunterEntity";
    private static final String ADVANCED_HUNTER_CLASS = "de.teamlapen.vampirism.entity.hunter.AdvancedHunterEntity";
    private static final String HUNTER_TRAINER_CLASS = "de.teamlapen.vampirism.entity.hunter.HunterTrainerEntity";
    private static final String DUMMY_TRAINER_CLASS = "de.teamlapen.vampirism.entity.hunter.DummyHunterTrainerEntity";
    private static final String BASIC_VAMPIRE_CLASS = "de.teamlapen.vampirism.entity.vampire.BasicVampireEntity";
    private static final String ADVANCED_VAMPIRE_CLASS = "de.teamlapen.vampirism.entity.vampire.AdvancedVampireEntity";
    private static final String VAMPIRE_BARON_CLASS = "de.teamlapen.vampirism.entity.vampire.VampireBaronEntity";
    private static final String CONVERTED_VILLAGER_CLASS = "de.teamlapen.vampirism.entity.converted.ConvertedVillagerEntity";

    private static final String TOWNSTEAD_WILD_COSTUME = "com.aetherianartificer.townstead.replace.WildCostume";
    private static final String TOWNSTEAD_ENTITY_STATES = "com.aetherianartificer.townstead.pheno.state.EntityStates";
    private static final String TOWNSTEAD_DISPOSITIONS = "com.aetherianartificer.townstead.root.disposition.Dispositions";

    private static volatile boolean probed;
    private static volatile EnumSet<VampirismCapability> capabilities = EnumSet.noneOf(VampirismCapability.class);

    // Core faction handles
    private static Method factionRegistryMethod;
    private static Method registryGetFactionEntityMethod;
    private static Method factionGetIdMethod;
    private static Field vampireFactionField;
    private static Field hunterFactionField;

    // Player handler & disguise
    private static Method getFactionPlayerHandlerMethod;
    private static Method handlerGetCurrentFactionMethod;
    private static Method handlerGetCurrentFactionPlayerMethod;
    private static Method handlerGetCurrentLevelMethod;
    private static Method handlerGetLordLevelMethod;
    private static Method factionPlayerIsDisguisedMethod;
    private static Method factionPlayerGetDisguisedAsMethod;
    private static Method playerAttrsGetMethod;
    private static Field attrsVampireLevelField;
    private static Field attrsHunterLevelField;
    private static Field attrsLordLevelField;
    private static Field attrsFactionField;

    // Totem
    private static Method getTotemNearPosMethod;
    private static Method totemGetControllingFactionMethod;
    private static Method totemGetCapturingFactionMethod;

    // Entity classes
    private static Class<?> iFactionEntityClass;
    private static Class<?> iTaskMasterClass;
    private static Class<?> basicHunterClass;
    private static Class<?> advancedHunterClass;
    private static Class<?> hunterTrainerClass;
    private static Class<?> dummyTrainerClass;
    private static Class<?> basicVampireClass;
    private static Class<?> advancedVampireClass;
    private static Class<?> vampireBaronClass;
    private static Class<?> convertedVillagerClass;
    private static Method isAttackingVillageMethod;

    // Optional Townstead state/costume handles (never statically linked)
    private static Method wildCostumeWearerMethod;
    private static Method entityStatesResolveMethod;
    private static Method resolvedActiveMethod;
    private static Method resolvedAmountMethod;
    private static Method dispositionsBetweenMethod;

    private VampirismBinding() {
    }

    static boolean isModLoaded() {
        try {
            var mods = net.minecraftforge.fml.ModList.get();
            return mods != null && mods.isLoaded(MOD_ID);
        } catch (Throwable ignored) {
            return false;
        }
    }

    static Set<VampirismCapability> capabilities() {
        ensureProbed();
        return Set.copyOf(capabilities);
    }

    static boolean has(VampirismCapability cap) {
        ensureProbed();
        return capabilities.contains(cap);
    }

    static void resetForTest() {
        probed = false;
        capabilities = EnumSet.noneOf(VampirismCapability.class);
    }

    /** Resolves all Vampirism capabilities against an isolated probe classloader without mutating runtime state. */
    public static Set<VampirismCapability> probeAgainst(ClassLoader loader) {
        return probeInternal(loader, false).capabilities();
    }

    private record ProbeResult(EnumSet<VampirismCapability> capabilities) {
    }

    private static void ensureProbed() {
        if (probed) {
            return;
        }
        synchronized (VampirismBinding.class) {
            if (probed) {
                return;
            }
            if (!isModLoaded()) {
                capabilities = EnumSet.noneOf(VampirismCapability.class);
                probed = true;
                return;
            }
            capabilities = probeInternal(VampirismBinding.class.getClassLoader(), true).capabilities();
            probed = true;
        }
    }

    private static ProbeResult probeInternal(ClassLoader loader, boolean assignStatics) {
        EnumSet<VampirismCapability> found = EnumSet.noneOf(VampirismCapability.class);
        try {
            Class<?> apiClass = Class.forName(VAMPIRISM_API_CLASS, false, loader);
            Class<?> factionClass = Class.forName(FACTION_CLASS, false, loader);
            Class<?> registryClass = Class.forName(FACTION_REGISTRY_CLASS, false, loader);
            Class<?> vrefClass = Class.forName(VREFERENCE_CLASS, false, loader);

            Method facRegM = apiClass.getMethod("factionRegistry");
            Method getFacM = registryClass.getMethod("getFaction", Entity.class);
            Method facIdM = factionClass.getMethod("getID");
            Field vampF = null;
            Field huntF = null;
            try {
                vampF = vrefClass.getField("VAMPIRE_FACTION");
                huntF = vrefClass.getField("HUNTER_FACTION");
            } catch (Throwable ignored) {
            }
            if (assignStatics) {
                factionRegistryMethod = facRegM;
                registryGetFactionEntityMethod = getFacM;
                factionGetIdMethod = facIdM;
                vampireFactionField = vampF;
                hunterFactionField = huntF;
            }
            found.add(VampirismCapability.FACTIONS);

            try {
                Class<?> handlerClass = Class.forName(FACTION_HANDLER_CLASS, false, loader);
                Method getHandlerM = apiClass.getMethod("getFactionPlayerHandler", Player.class);
                Method curFacM = handlerClass.getMethod("getCurrentFaction");
                Method curFpM = handlerClass.getMethod("getCurrentFactionPlayer");
                Method curLvlM = handlerClass.getMethod("getCurrentLevel");
                Method lordLvlM = handlerClass.getMethod("getLordLevel");
                if (assignStatics) {
                    getFactionPlayerHandlerMethod = getHandlerM;
                    handlerGetCurrentFactionMethod = curFacM;
                    handlerGetCurrentFactionPlayerMethod = curFpM;
                    handlerGetCurrentLevelMethod = curLvlM;
                    handlerGetLordLevelMethod = lordLvlM;
                }
                found.add(VampirismCapability.PLAYER_HANDLER);
            } catch (Throwable t) {
                McaConversations.LOGGER.debug("Vampirism PLAYER_HANDLER capability incomplete: {}", t.toString());
            }

            try {
                Class<?> fpClass = Class.forName(FACTION_PLAYER_CLASS, false, loader);
                Method isDisgM = fpClass.getMethod("isDisguised");
                Method disgAsM = fpClass.getMethod("getDisguisedAs");
                if (assignStatics) {
                    factionPlayerIsDisguisedMethod = isDisgM;
                    factionPlayerGetDisguisedAsMethod = disgAsM;
                }
                found.add(VampirismCapability.DISGUISE);
            } catch (Throwable t) {
                McaConversations.LOGGER.debug("Vampirism DISGUISE capability incomplete: {}", t.toString());
            }

            try {
                Class<?> attrsClass = Class.forName(PLAYER_ATTRS_CLASS, false, loader);
                Method attrsGetM = attrsClass.getMethod("get", Player.class);
                Field vampLvlF = attrsClass.getField("vampireLevel");
                Field huntLvlF = attrsClass.getField("hunterLevel");
                Field lordLvlF = attrsClass.getField("lordLevel");
                Field facF = attrsClass.getField("faction");
                if (assignStatics) {
                    playerAttrsGetMethod = attrsGetM;
                    attrsVampireLevelField = vampLvlF;
                    attrsHunterLevelField = huntLvlF;
                    attrsLordLevelField = lordLvlF;
                    attrsFactionField = facF;
                }
            } catch (Throwable ignored) {
            }

            try {
                Class<?> totemHelperClass = Class.forName(TOTEM_HELPER_CLASS, false, loader);
                Class<?> iTotemClass = Class.forName(ITOTEM_CLASS, false, loader);
                Method totemNearM = totemHelperClass.getMethod(
                        "getTotemNearPos", ServerLevel.class, BlockPos.class, boolean.class);
                Method ctrlFacM = iTotemClass.getMethod("getControllingFaction");
                Method capFacM = iTotemClass.getMethod("getCapturingFaction");
                if (assignStatics) {
                    getTotemNearPosMethod = totemNearM;
                    totemGetControllingFactionMethod = ctrlFacM;
                    totemGetCapturingFactionMethod = capFacM;
                }
                found.add(VampirismCapability.TOTEM);
            } catch (Throwable t) {
                McaConversations.LOGGER.debug("Vampirism TOTEM capability incomplete: {}", t.toString());
            }

            try {
                Class<?> iFacC = Class.forName(IFACTION_ENTITY_CLASS, false, loader);
                Class<?> iTmC = Class.forName(ITASK_MASTER_CLASS, false, loader);
                Class<?> bhC = Class.forName(BASIC_HUNTER_CLASS, false, loader);
                Class<?> ahC = Class.forName(ADVANCED_HUNTER_CLASS, false, loader);
                Class<?> htC = Class.forName(HUNTER_TRAINER_CLASS, false, loader);
                Class<?> dtC = loadOptional(DUMMY_TRAINER_CLASS, loader);
                Class<?> bvC = Class.forName(BASIC_VAMPIRE_CLASS, false, loader);
                Class<?> avC = Class.forName(ADVANCED_VAMPIRE_CLASS, false, loader);
                Class<?> vbC = Class.forName(VAMPIRE_BARON_CLASS, false, loader);
                Class<?> cvC = Class.forName(CONVERTED_VILLAGER_CLASS, false, loader);
                Method atkM = findNoArgMethod(bhC, "isAttackingVillage");
                if (assignStatics) {
                    iFactionEntityClass = iFacC;
                    iTaskMasterClass = iTmC;
                    basicHunterClass = bhC;
                    advancedHunterClass = ahC;
                    hunterTrainerClass = htC;
                    dummyTrainerClass = dtC;
                    basicVampireClass = bvC;
                    advancedVampireClass = avC;
                    vampireBaronClass = vbC;
                    convertedVillagerClass = cvC;
                    isAttackingVillageMethod = atkM;
                }
                found.add(VampirismCapability.ENTITIES);
            } catch (Throwable t) {
                McaConversations.LOGGER.debug("Vampirism ENTITIES capability incomplete: {}", t.toString());
            }

            if (assignStatics) {
                probeTownsteadHelpers(loader);
            }
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("Vampirism API bind failed; degrading gracefully", t);
        }
        return new ProbeResult(found);
    }

    private static void probeTownsteadHelpers(ClassLoader loader) {
        try {
            var mods = net.minecraftforge.fml.ModList.get();
            if (mods == null || !mods.isLoaded("townstead")) {
                return;
            }
            Class<?> wc = Class.forName(TOWNSTEAD_WILD_COSTUME, false, loader);
            wildCostumeWearerMethod = wc.getMethod("wearer", net.minecraft.world.entity.LivingEntity.class);
        } catch (Throwable ignored) {
        }
        try {
            Class<?> es = Class.forName(TOWNSTEAD_ENTITY_STATES, false, loader);
            entityStatesResolveMethod = es.getMethod(
                    "resolve", net.minecraft.world.entity.LivingEntity.class, net.minecraft.resources.ResourceLocation.class);
            Class<?> resolvedClass = Class.forName(TOWNSTEAD_ENTITY_STATES + "$Resolved", false, loader);
            resolvedActiveMethod = resolvedClass.getMethod("active");
            resolvedAmountMethod = resolvedClass.getMethod("amount");
        } catch (Throwable ignored) {
        }
        try {
            Class<?> disp = Class.forName(TOWNSTEAD_DISPOSITIONS, false, loader);
            dispositionsBetweenMethod = disp.getMethod(
                    "between", net.minecraft.world.entity.LivingEntity.class, net.minecraft.world.entity.LivingEntity.class);
        } catch (Throwable ignored) {
        }
    }

    static VampirismSnapshot capture(Entity speaker, Player viewer) {
        ensureProbed();
        if (!isModLoaded() || capabilities.isEmpty()) {
            return VampirismSnapshot.ABSENT;
        }

        Entity subject = unwrapTownsteadWearer(speaker);
        String speakerFaction = resolveEntityFaction(subject);
        if (VampirismSnapshot.FACTION_NONE.equals(speakerFaction) && speaker != subject) {
            speakerFaction = resolveEntityFaction(speaker);
        }
        if (VampirismSnapshot.FACTION_NONE.equals(speakerFaction)) {
            speakerFaction = resolvePublicTownsteadStateFaction(speaker);
        }

        String speakerPublicFaction = speakerFaction;
        String entityKind = classifyEntityKind(subject != null ? subject : speaker);
        boolean speakerIsVampire = VampirismSnapshot.FACTION_VAMPIRE.equals(speakerPublicFaction)
                || "basic_vampire".equals(entityKind)
                || "advanced_vampire".equals(entityKind)
                || "vampire_baron".equals(entityKind)
                || "converted_villager".equals(entityKind);
        boolean speakerIsHunter = VampirismSnapshot.FACTION_HUNTER.equals(speakerPublicFaction)
                || "basic_hunter".equals(entityKind)
                || "advanced_hunter".equals(entityKind)
                || "hunter_trainer".equals(entityKind);
        boolean isServiceNpc = "task_master".equals(entityKind)
                || "hunter_trainer".equals(entityKind)
                || "converted_villager".equals(entityKind);
        boolean isBossOrHostileType = "vampire_baron".equals(entityKind);

        ViewerFacts vf = readViewerFacts(viewer);
        VillageFacts village = readVillageFacts(speaker != null ? speaker : viewer);

        boolean hostileToViewer = computeHostileToViewer(
                speaker, subject, speakerPublicFaction, isBossOrHostileType, viewer, vf.publicFaction());

        return new VampirismSnapshot(
                true,
                speakerFaction,
                speakerPublicFaction,
                entityKind,
                speakerIsVampire,
                speakerIsHunter,
                isServiceNpc,
                isBossOrHostileType,
                hostileToViewer,
                vf.publicFaction(),
                vf.trueFaction(),
                vf.rank(),
                vf.lordLevel(),
                vf.disguised(),
                village.controllingFaction(),
                village.capturingFaction(),
                village.contested());
    }

    static String entityKind(Entity entity) {
        ensureProbed();
        return classifyEntityKind(unwrapTownsteadWearer(entity));
    }

    static boolean isServiceNpc(Entity entity) {
        String kind = entityKind(entity);
        return "task_master".equals(kind)
                || "hunter_trainer".equals(kind)
                || "converted_villager".equals(kind);
    }

    static boolean isBossNpc(Entity entity) {
        return "vampire_baron".equals(entityKind(entity));
    }

    private static Entity unwrapTownsteadWearer(Entity entity) {
        if (entity instanceof net.minecraft.world.entity.LivingEntity living && wildCostumeWearerMethod != null) {
            try {
                Object wearer = wildCostumeWearerMethod.invoke(null, living);
                if (wearer instanceof Entity mob) {
                    return mob;
                }
            } catch (Throwable ignored) {
            }
        }
        return entity;
    }

    private static String resolvePublicTownsteadStateFaction(Entity entity) {
        if (!(entity instanceof net.minecraft.world.entity.LivingEntity living)
                || entityStatesResolveMethod == null
                || resolvedActiveMethod == null
                || resolvedAmountMethod == null) {
            return VampirismSnapshot.FACTION_NONE;
        }
        // Only reveal full supernatural conversion (amount >= 1.0); never expose latent turning/infection (< 1.0).
        if (isPublicStateActive(living, "vampire")) {
            return VampirismSnapshot.FACTION_VAMPIRE;
        }
        if (isPublicStateActive(living, "werewolf")) {
            return VampirismSnapshot.FACTION_WEREWOLF;
        }
        return VampirismSnapshot.FACTION_NONE;
    }

    private static boolean isPublicStateActive(net.minecraft.world.entity.LivingEntity living, String path) {
        try {
            var id = net.minecraft.resources.ResourceLocation.tryBuild("townstead_state", path);
            if (id == null) {
                return false;
            }
            Object resolved = entityStatesResolveMethod.invoke(null, living, id);
            if (resolved == null) {
                return false;
            }
            boolean active = Boolean.TRUE.equals(resolvedActiveMethod.invoke(resolved));
            double amount = ((Number) resolvedAmountMethod.invoke(resolved)).doubleValue();
            return active && amount >= 1.0D;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static String resolveEntityFaction(Entity entity) {
        if (entity == null || factionRegistryMethod == null || registryGetFactionEntityMethod == null) {
            return VampirismSnapshot.FACTION_NONE;
        }
        try {
            Object registry = factionRegistryMethod.invoke(null);
            if (registry == null) {
                return VampirismSnapshot.FACTION_UNKNOWN;
            }
            Object faction = registryGetFactionEntityMethod.invoke(registry, entity);
            return normalizeFactionObject(faction);
        } catch (Throwable t) {
            return VampirismSnapshot.FACTION_UNKNOWN;
        }
    }

    private static String classifyEntityKind(Entity entity) {
        if (entity == null) {
            return "other";
        }
        if (iTaskMasterClass != null && iTaskMasterClass.isInstance(entity)) {
            return "task_master";
        }
        if ((hunterTrainerClass != null && hunterTrainerClass.isInstance(entity))
                || (dummyTrainerClass != null && dummyTrainerClass.isInstance(entity))) {
            return "hunter_trainer";
        }
        if (convertedVillagerClass != null && convertedVillagerClass.isInstance(entity)) {
            return "converted_villager";
        }
        if (vampireBaronClass != null && vampireBaronClass.isInstance(entity)) {
            return "vampire_baron";
        }
        if (advancedHunterClass != null && advancedHunterClass.isInstance(entity)) {
            return "advanced_hunter";
        }
        if (basicHunterClass != null && basicHunterClass.isInstance(entity)) {
            return "basic_hunter";
        }
        if (advancedVampireClass != null && advancedVampireClass.isInstance(entity)) {
            return "advanced_vampire";
        }
        if (basicVampireClass != null && basicVampireClass.isInstance(entity)) {
            return "basic_vampire";
        }
        return dev.otectus.mcaconversations.compat.McaCompat.isMcaVillager(entity) ? "mca_villager" : "other";
    }

    private record ViewerFacts(String publicFaction, String trueFaction, int rank, int lordLevel, boolean disguised) {
        static final ViewerFacts NONE = new ViewerFacts(
                VampirismSnapshot.FACTION_NONE, VampirismSnapshot.FACTION_NONE, 0, 0, false);
    }

    private static ViewerFacts readViewerFacts(Player viewer) {
        if (viewer == null) {
            return ViewerFacts.NONE;
        }
        String trueFaction = VampirismSnapshot.FACTION_NONE;
        String publicFaction = VampirismSnapshot.FACTION_NONE;
        int rank = 0;
        int lordLevel = 0;
        boolean disguised = false;

        try {
            if (getFactionPlayerHandlerMethod != null && handlerGetCurrentFactionMethod != null) {
                Object handler = unwrapResult(getFactionPlayerHandlerMethod.invoke(null, viewer));
                if (handler != null) {
                    Object curFaction = handlerGetCurrentFactionMethod.invoke(handler);
                    trueFaction = normalizeFactionObject(curFaction);
                    publicFaction = trueFaction;
                    if (handlerGetCurrentLevelMethod != null) {
                        rank = ((Number) handlerGetCurrentLevelMethod.invoke(handler)).intValue();
                    }
                    if (handlerGetLordLevelMethod != null) {
                        lordLevel = ((Number) handlerGetLordLevelMethod.invoke(handler)).intValue();
                    }
                    if (handlerGetCurrentFactionPlayerMethod != null
                            && factionPlayerIsDisguisedMethod != null
                            && factionPlayerGetDisguisedAsMethod != null) {
                        Object fp = unwrapResult(handlerGetCurrentFactionPlayerMethod.invoke(handler));
                        if (fp != null && Boolean.TRUE.equals(factionPlayerIsDisguisedMethod.invoke(fp))) {
                            disguised = true;
                            Object disguisedAs = factionPlayerGetDisguisedAsMethod.invoke(fp);
                            publicFaction = normalizeFactionObject(disguisedAs);
                        }
                    }
                }
            } else if (playerAttrsGetMethod != null) {
                Object attrs = playerAttrsGetMethod.invoke(null, viewer);
                if (attrs != null) {
                    Object curFaction = attrsFactionField != null ? attrsFactionField.get(attrs) : null;
                    trueFaction = normalizeFactionObject(curFaction);
                    publicFaction = trueFaction;
                    int vampLvl = attrsVampireLevelField != null ? attrsVampireLevelField.getInt(attrs) : 0;
                    int huntLvl = attrsHunterLevelField != null ? attrsHunterLevelField.getInt(attrs) : 0;
                    rank = Math.max(vampLvl, huntLvl);
                    lordLevel = attrsLordLevelField != null ? attrsLordLevelField.getInt(attrs) : 0;
                }
            }
        } catch (Throwable ignored) {
        }
        return new ViewerFacts(publicFaction, trueFaction, rank, lordLevel, disguised);
    }

    private record VillageFacts(String controllingFaction, String capturingFaction, boolean contested) {
        static final VillageFacts UNKNOWN = new VillageFacts(
                VampirismSnapshot.FACTION_UNKNOWN, VampirismSnapshot.FACTION_NONE, false);
    }

    private static VillageFacts readVillageFacts(Entity anchor) {
        if (anchor == null || !(anchor.level() instanceof ServerLevel serverLevel)
                || getTotemNearPosMethod == null
                || totemGetControllingFactionMethod == null
                || totemGetCapturingFactionMethod == null) {
            return VillageFacts.UNKNOWN;
        }
        try {
            Object optTotem = getTotemNearPosMethod.invoke(null, serverLevel, anchor.blockPosition(), Boolean.TRUE);
            Object totem = unwrapResult(optTotem);
            if (totem == null) {
                return new VillageFacts(VampirismSnapshot.FACTION_NONE, VampirismSnapshot.FACTION_NONE, false);
            }
            String controlling = normalizeFactionObject(totemGetControllingFactionMethod.invoke(totem));
            String capturing = normalizeFactionObject(totemGetCapturingFactionMethod.invoke(totem));
            boolean contested = !VampirismSnapshot.FACTION_NONE.equals(capturing)
                    && !VampirismSnapshot.FACTION_UNKNOWN.equals(capturing);
            return new VillageFacts(controlling, capturing, contested);
        } catch (Throwable t) {
            return VillageFacts.UNKNOWN;
        }
    }

    private static boolean computeHostileToViewer(
            Entity speaker,
            Entity subject,
            String speakerPublicFaction,
            boolean isBossOrHostileType,
            Player viewer,
            String viewerPublicFaction) {
        if (isBossOrHostileType) {
            return true;
        }
        if (viewer == null) {
            return false;
        }
        if (speaker instanceof Mob mob && (mob.getTarget() == viewer || mob.getLastHurtByMob() == viewer)) {
            return true;
        }
        if (subject != null && subject != speaker && subject instanceof Mob mob
                && (mob.getTarget() == viewer || mob.getLastHurtByMob() == viewer)) {
            return true;
        }
        if (subject != null && isAttackingVillageMethod != null
                && iFactionEntityClass != null && iFactionEntityClass.isInstance(subject)) {
            try {
                Method m = subject.getClass().getMethod("isAttackingVillage");
                if (Boolean.TRUE.equals(m.invoke(subject))) {
                    return true;
                }
            } catch (Throwable ignored) {
            }
        }
        // Only apply Townstead/native faction hostility rules against non-MCA native mobs or opposing factions.
        if (speaker instanceof net.minecraft.world.entity.LivingEntity living
                && !dev.otectus.mcaconversations.compat.McaCompat.isMcaVillager(speaker)
                && dispositionsBetweenMethod != null) {
            try {
                Object disp = dispositionsBetweenMethod.invoke(null, living, viewer);
                if (disp != null && "HOSTILE".equals(disp.toString())) {
                    return true;
                }
            } catch (Throwable ignored) {
            }
        }
        if (VampirismSnapshot.FACTION_HUNTER.equals(speakerPublicFaction)
                && (VampirismSnapshot.FACTION_VAMPIRE.equals(viewerPublicFaction)
                || VampirismSnapshot.FACTION_WEREWOLF.equals(viewerPublicFaction))) {
            return true;
        }
        if (VampirismSnapshot.FACTION_VAMPIRE.equals(speakerPublicFaction)
                && !VampirismSnapshot.FACTION_VAMPIRE.equals(viewerPublicFaction)) {
            // Native wild vampires are hostile to humans/hunters/werewolves (unless disguised as vampire
            // or non-hostile MCA resident). Peaceful world mode still disables wild combat hostility.
            if (!dev.otectus.mcaconversations.compat.McaCompat.isMcaVillager(speaker)
                    && viewer.level().getDifficulty() != net.minecraft.world.Difficulty.PEACEFUL) {
                return true;
            }
        }
        return false;
    }

    static String normalizeFactionObject(Object faction) {
        if (faction == null) {
            return VampirismSnapshot.FACTION_NONE;
        }
        if (factionGetIdMethod != null) {
            try {
                Object id = factionGetIdMethod.invoke(faction);
                if (id != null) {
                    return normalizeFactionId(id.toString());
                }
            } catch (Throwable ignored) {
            }
        }
        return VampirismSnapshot.FACTION_UNKNOWN;
    }

    static String normalizeFactionId(String raw) {
        if (raw == null || raw.isBlank()) {
            return VampirismSnapshot.FACTION_NONE;
        }
        String norm = raw.trim().toLowerCase(Locale.ROOT);
        if ("vampirism:vampire".equals(norm) || "vampire".equals(norm)) {
            return VampirismSnapshot.FACTION_VAMPIRE;
        }
        if ("vampirism:hunter".equals(norm) || "hunter".equals(norm)) {
            return VampirismSnapshot.FACTION_HUNTER;
        }
        if ("werewolves:werewolf".equals(norm) || "werewolf".equals(norm)) {
            return VampirismSnapshot.FACTION_WEREWOLF;
        }
        return norm;
    }

    public static Object unwrapResult(Object result) {
        if (result == null) {
            return null;
        }
        if (result instanceof Optional<?> opt) {
            return opt.orElse(null);
        }
        try {
            Method resolve = result.getClass().getMethod("resolve");
            if (Optional.class.isAssignableFrom(resolve.getReturnType())) {
                Object inner = resolve.invoke(result);
                return inner instanceof Optional<?> opt ? opt.orElse(null) : null;
            }
        } catch (NoSuchMethodException ignored) {
            return result;
        } catch (Throwable ignored) {
            return null;
        }
        return result;
    }

    private static Class<?> loadOptional(String name, ClassLoader loader) {
        try {
            return Class.forName(name, false, loader);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Method findNoArgMethod(Class<?> type, String name) {
        try {
            return type.getMethod(name);
        } catch (Throwable ignored) {
            return null;
        }
    }
}
