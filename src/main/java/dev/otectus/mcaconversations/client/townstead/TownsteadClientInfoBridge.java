package dev.otectus.mcaconversations.client.townstead;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.client.dialogue.cinematic.CinematicLabelResolver;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;
import java.lang.reflect.Method;
import java.util.UUID;

/**
 * Reflection-only client bridge reading live Townstead character state (Hunger, Thirst, Fatigue/Energy,
 * Temperature, Life Stage, Custom Personality, Shift Schedule, Career Tier, and Heritage screen)
 * across Townstead 0.7.x and 0.8.x without static links to Townstead classes.
 */
public final class TownsteadClientInfoBridge {

    private static final String[] SHIFT_ORDINAL_KEYS = {
            "townstead.shift.activity.idle",
            "townstead.shift.activity.work",
            "townstead.shift.activity.meet",
            "townstead.shift.activity.rest"
    };

    public record TownsteadCharacterSnapshot(
            boolean modPresent,
            boolean hungerShown,
            int hunger,
            Component hungerState,
            int hungerColorArgb,
            String workBlockedReasonKey,
            boolean thirstShown,
            int thirst,
            int quenched,
            Component thirstState,
            int thirstColorArgb,
            boolean fatigueShown,
            int fatigue,
            int energy,
            boolean collapsed,
            Component fatigueState,
            int fatigueColorArgb,
            boolean temperatureShown,
            int bodyTempTenths,
            int ambientTempTenths,
            boolean wet,
            boolean seekingRelief,
            boolean tempCrisis,
            Component tempTier,
            int tempColorArgb,
            Component tempTooltip,
            boolean fahrenheit,
            Component lifeStageLabel,
            int ageYears,
            float narrativeAge,
            boolean birthdayStamped,
            int birthDay,
            Component birthMonth,
            boolean immortal,
            boolean ageless,
            Component customPersonalityName,
            Component customPersonalityDesc,
            Component scheduleActivity,
            int careerTier,
            int farmerTier,
            int farmerXp,
            int farmerXpToNext,
            int cookTier,
            int cookXp,
            int cookXpToNext,
            boolean heritageAvailable) {

        public static final TownsteadCharacterSnapshot EMPTY = new TownsteadCharacterSnapshot(
                false,
                false, 80, Component.empty(), 0xFFFFFFFF, "",
                false, 20, 5, Component.empty(), 0xFFFFFFFF,
                false, 0, 20, false, Component.empty(), 0xFFFFFFFF,
                false, 370, 200, false, false, false, Component.empty(), 0xFFFFFFFF, Component.empty(), false,
                Component.empty(), 0, 0.0F, false, 0, Component.empty(), false, false,
                Component.empty(), Component.empty(), Component.empty(),
                0, 0, 0, 0, 0, 0, 0,
                false);

        public boolean anyNeedShown() {
            return hungerShown || thirstShown || fatigueShown || temperatureShown;
        }
    }

    private static final class Handles {
        boolean resolved;
        boolean modPresent;

        @Nullable Method cfgHungerEnabled;
        @Nullable Method cfgThirstEnabled;
        @Nullable Method cfgFatigueEnabled;
        @Nullable Method cfgTempActive;
        @Nullable Method cfgTempFahrenheit;

        @Nullable Method thirstResolverActive;
        @Nullable Method clientNeedsSuppresses;

        @Nullable Method hungerGet;
        @Nullable Method hungerFarmBlocked;
        @Nullable Method hungerFishermanBlocked;
        @Nullable Method hungerButcherBlocked;
        @Nullable Method hungerFarmerTier;
        @Nullable Method hungerFarmerXp;
        @Nullable Method hungerFarmerXpToNext;
        @Nullable Method hungerCookTier;
        @Nullable Method hungerCookXp;
        @Nullable Method hungerCookXpToNext;
        @Nullable Method hungerCareerTier;
        @Nullable Method hungerStateOf;

        @Nullable Method thirstHas;
        @Nullable Method thirstGet;
        @Nullable Method thirstQuenched;
        @Nullable Method thirstStateOf;

        @Nullable Method fatigueHas;
        @Nullable Method fatigueGet;
        @Nullable Method fatigueCollapsed;
        @Nullable Method fatigueStateOf;

        @Nullable Method tempHas;
        @Nullable Method tempBody;
        @Nullable Method tempAmbient;
        @Nullable Method tempWet;
        @Nullable Method tempSeekingRelief;
        @Nullable Method tempTier;
        @Nullable Method tempTooltip;
        @Nullable Method tierIsCrisis;

        @Nullable Method lifeGet;
        @Nullable Method lifeCurrentStageLabel;
        @Nullable Method lifeAgeYears;
        @Nullable Method lifeNarrativeAge;
        @Nullable Method lifeStamped;
        @Nullable Method lifeBirthDay;
        @Nullable Method lifeBirthMonth;
        @Nullable Method lifeImmortal;
        @Nullable Method lifeAgeless;
        @Nullable Method lifeHasCustomPersonality;
        @Nullable Method lifePersonalityName;
        @Nullable Method lifePersonalityDesc;

        @Nullable Method shiftHas;
        @Nullable Method shiftGet;

        @Nullable Method heritageOpenUuid;
    }

    private static volatile Handles handles;

    private TownsteadClientInfoBridge() {
    }

    public static TownsteadCharacterSnapshot snapshot(@Nullable Entity entity) {
        return snapshot(entity, entity != null);
    }

    public static TownsteadCharacterSnapshot snapshot(@Nullable Entity entity, boolean isVillager) {
        if (entity == null || !isVillager) {
            return TownsteadCharacterSnapshot.EMPTY;
        }
        Handles h = ensureHandles();
        if (!h.modPresent) {
            return TownsteadCharacterSnapshot.EMPTY;
        }
        int id = entity.getId();
        UUID uuid = entity.getUUID();

        // Hunger
        boolean hungerCfg = invokeBool(h.cfgHungerEnabled, true);
        boolean hungerSuppressed = h.clientNeedsSuppresses != null && invokeBool(h.clientNeedsSuppresses, false, id, "hunger");
        boolean hungerShown = hungerCfg && !hungerSuppressed && h.hungerGet != null;
        int hunger = hungerShown ? clamp(invokeInt(h.hungerGet, 80, id), 0, 100) : 80;
        StateInfo hungerStateInfo = resolveState(h.hungerStateOf, hunger, fallbackHungerKey(hunger), fallbackHungerColor(hunger));
        String workBlockedReason = resolveBlockedReason(h, id);

        int careerTier = invokeInt(h.hungerCareerTier, 0, id);
        int farmerTier = invokeInt(h.hungerFarmerTier, 0, id);
        int farmerXp = invokeInt(h.hungerFarmerXp, 0, id);
        int farmerXpToNext = invokeInt(h.hungerFarmerXpToNext, 0, id);
        int cookTier = invokeInt(h.hungerCookTier, 0, id);
        int cookXp = invokeInt(h.hungerCookXp, 0, id);
        int cookXpToNext = invokeInt(h.hungerCookXpToNext, 0, id);

        // Thirst
        boolean thirstModActive = invokeBool(h.thirstResolverActive, false);
        boolean thirstCfg = invokeBool(h.cfgThirstEnabled, true);
        boolean thirstSuppressed = h.clientNeedsSuppresses != null && invokeBool(h.clientNeedsSuppresses, false, id, "thirst");
        boolean hasThirst = h.thirstHas != null && invokeBool(h.thirstHas, false, id);
        boolean thirstShown = thirstModActive && thirstCfg && !thirstSuppressed && hasThirst && h.thirstGet != null;
        int thirst = thirstShown ? clamp(invokeInt(h.thirstGet, 20, id), 0, 20) : 20;
        int quenched = thirstShown ? clamp(invokeInt(h.thirstQuenched, 5, id), 0, 20) : 5;
        StateInfo thirstStateInfo = resolveState(h.thirstStateOf, thirst, fallbackThirstKey(thirst), fallbackThirstColor(thirst));

        // Fatigue / Energy
        boolean fatigueCfg = invokeBool(h.cfgFatigueEnabled, true);
        boolean fatigueSuppressed = h.clientNeedsSuppresses != null && invokeBool(h.clientNeedsSuppresses, false, id, "fatigue");
        boolean hasFatigue = h.fatigueHas != null && invokeBool(h.fatigueHas, false, id);
        boolean fatigueShown = fatigueCfg && !fatigueSuppressed && hasFatigue && h.fatigueGet != null;
        int fatigue = fatigueShown ? clamp(invokeInt(h.fatigueGet, 0, id), 0, 20) : 0;
        int energy = Math.max(0, 20 - fatigue);
        boolean collapsed = fatigueShown && invokeBool(h.fatigueCollapsed, false, id);
        StateInfo fatigueStateInfo = resolveState(h.fatigueStateOf, fatigue, fallbackFatigueKey(fatigue), fallbackFatigueColor(fatigue));

        // Temperature (0.8.x+)
        boolean tempCfg = h.tempHas != null && invokeBool(h.cfgTempActive, false);
        boolean tempSuppressed = h.clientNeedsSuppresses != null && invokeBool(h.clientNeedsSuppresses, false, id, "temperature");
        boolean tempHasData = tempCfg && !tempSuppressed && invokeBool(h.tempHas, false, id);
        boolean fahrenheit = invokeBool(h.cfgTempFahrenheit, false);
        int bodyTenths = tempHasData ? invokeInt(h.tempBody, 370, id) : 370;
        int ambientTenths = tempHasData ? invokeInt(h.tempAmbient, 200, id) : 200;
        boolean wet = tempHasData && invokeBool(h.tempWet, false, id);
        boolean seekingRelief = tempHasData && invokeBool(h.tempSeekingRelief, false, id);
        StateInfo tempStateInfo = StateInfo.EMPTY;
        boolean tempCrisis = false;
        Component tempTooltip = Component.empty();
        if (tempHasData) {
            Object tierObj = invokeObj(h.tempTier, id);
            tempStateInfo = extractStateFromEnum(tierObj, "", 0xFFE3DFD4);
            if (tierObj != null && h.tierIsCrisis != null) {
                try {
                    Object res = h.tierIsCrisis.invoke(tierObj);
                    if (res instanceof Boolean b) {
                        tempCrisis = b;
                    }
                } catch (Throwable ignored) {
                }
            }
            if (h.tempTooltip != null) {
                Object tip = invokeObj(h.tempTooltip, id, fahrenheit);
                if (tip instanceof Component c) {
                    tempTooltip = c;
                }
            }
        }

        // Life stage & custom personality
        Component lifeStageLabel = Component.empty();
        int ageYears = 0;
        float narrativeAge = 0.0F;
        boolean birthdayStamped = false;
        int birthDay = 0;
        Component birthMonth = Component.empty();
        boolean immortal = false;
        boolean ageless = false;
        Component customPersonalityName = Component.empty();
        Component customPersonalityDesc = Component.empty();
        Object lifeSnap = invokeObj(h.lifeGet, id);
        if (lifeSnap != null) {
            if (invokeMemberObj(h.lifeCurrentStageLabel, lifeSnap) instanceof Component c) {
                lifeStageLabel = c;
            }
            ageYears = invokeMemberInt(h.lifeAgeYears, lifeSnap, 0);
            narrativeAge = invokeMemberFloat(h.lifeNarrativeAge, lifeSnap, 0.0F);
            birthdayStamped = invokeMemberBool(h.lifeStamped, lifeSnap, false);
            birthDay = invokeMemberInt(h.lifeBirthDay, lifeSnap, 0);
            if (invokeMemberObj(h.lifeBirthMonth, lifeSnap) instanceof Component c) {
                birthMonth = c;
            }
            immortal = invokeMemberBool(h.lifeImmortal, lifeSnap, false);
            ageless = invokeMemberBool(h.lifeAgeless, lifeSnap, false);
            if (invokeMemberBool(h.lifeHasCustomPersonality, lifeSnap, false)) {
                Object pName = invokeMemberObj(h.lifePersonalityName, lifeSnap);
                if (pName instanceof String s && !s.isBlank()) {
                    customPersonalityName = Component.literal(s);
                }
                Object pDesc = invokeMemberObj(h.lifePersonalityDesc, lifeSnap);
                if (pDesc instanceof String s && !s.isBlank()) {
                    customPersonalityDesc = Component.literal(s);
                }
            }
        }

        // Shift schedule current activity
        Component scheduleActivity = Component.empty();
        if (uuid != null && entity.level() != null && h.shiftHas != null && h.shiftGet != null
                && invokeBool(h.shiftHas, false, uuid)) {
            Object arrObj = invokeObj(h.shiftGet, uuid);
            if (arrObj instanceof int[] shifts && shifts.length >= 24) {
                int hour = (int) ((entity.level().getDayTime() / 1000L + 6L) % 24L);
                if (hour < 0) {
                    hour += 24;
                }
                int ord = shifts[hour];
                if (ord >= 0 && ord < SHIFT_ORDINAL_KEYS.length) {
                    scheduleActivity = Component.translatable(SHIFT_ORDINAL_KEYS[ord]);
                }
            }
        }

        return new TownsteadCharacterSnapshot(
                true,
                hungerShown, hunger, hungerStateInfo.label, hungerStateInfo.colorArgb, workBlockedReason,
                thirstShown, thirst, quenched, thirstStateInfo.label, thirstStateInfo.colorArgb,
                fatigueShown, fatigue, energy, collapsed, fatigueStateInfo.label, fatigueStateInfo.colorArgb,
                tempHasData, bodyTenths, ambientTenths, wet, seekingRelief, tempCrisis,
                tempStateInfo.label, tempStateInfo.colorArgb, tempTooltip, fahrenheit,
                lifeStageLabel, ageYears, narrativeAge, birthdayStamped, birthDay, birthMonth, immortal, ageless,
                customPersonalityName, customPersonalityDesc,
                scheduleActivity,
                careerTier, farmerTier, farmerXp, farmerXpToNext, cookTier, cookXp, cookXpToNext,
                h.heritageOpenUuid != null);
    }

    public static boolean isHeritageAvailable() {
        Handles h = ensureHandles();
        return h.modPresent && h.heritageOpenUuid != null;
    }

    public static boolean openHeritage(@Nullable UUID villagerId, @Nullable Screen parent) {
        if (villagerId == null) {
            return false;
        }
        Handles h = ensureHandles();
        if (!h.modPresent || h.heritageOpenUuid == null) {
            return false;
        }
        try {
            h.heritageOpenUuid.invoke(null, villagerId, parent);
            return true;
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("Failed to open Townstead HeritageScreen", t);
            return false;
        }
    }

    private static Handles ensureHandles() {
        Handles current = handles;
        if (current != null && current.resolved) {
            return current;
        }
        synchronized (TownsteadClientInfoBridge.class) {
            current = handles;
            if (current != null && current.resolved) {
                return current;
            }
            Handles h = new Handles();
            h.resolved = true;
            ClassLoader loader = TownsteadClientInfoBridge.class.getClassLoader();
            Class<?> hungerStoreCls = loadClass("com.aetherianartificer.townstead.hunger.HungerClientStore", loader);
            if (hungerStoreCls == null) {
                h.modPresent = false;
                handles = h;
                return h;
            }
            h.modPresent = true;

            Class<?> cfgCls = loadClass("com.aetherianartificer.townstead.TownsteadConfig", loader);
            h.cfgHungerEnabled = method(cfgCls, "isVillagerHungerEnabled");
            h.cfgThirstEnabled = method(cfgCls, "isVillagerThirstEnabled");
            h.cfgFatigueEnabled = method(cfgCls, "isVillagerFatigueEnabled");
            h.cfgTempActive = method(cfgCls, "temperatureActive");
            h.cfgTempFahrenheit = method(cfgCls, "temperatureInFahrenheit");

            Class<?> thirstResCls = loadClass("com.aetherianartificer.townstead.compat.thirst.ThirstBridgeResolver", loader);
            h.thirstResolverActive = method(thirstResCls, "isActive");

            Class<?> clientNeedsCls = loadClass("com.aetherianartificer.townstead.client.root.ClientNeeds", loader);
            h.clientNeedsSuppresses = method(clientNeedsCls, "suppresses", int.class, String.class);

            h.hungerGet = method(hungerStoreCls, "get", int.class);
            h.hungerFarmBlocked = method(hungerStoreCls, "getFarmBlockedReason", int.class);
            h.hungerFishermanBlocked = method(hungerStoreCls, "getFishermanBlockedReason", int.class);
            h.hungerButcherBlocked = method(hungerStoreCls, "getButcherBlockedReason", int.class);
            h.hungerFarmerTier = method(hungerStoreCls, "getFarmerTier", int.class);
            h.hungerFarmerXp = method(hungerStoreCls, "getFarmerXp", int.class);
            h.hungerFarmerXpToNext = method(hungerStoreCls, "getFarmerXpToNext", int.class);
            h.hungerCookTier = method(hungerStoreCls, "getCookTier", int.class);
            h.hungerCookXp = method(hungerStoreCls, "getCookXp", int.class);
            h.hungerCookXpToNext = method(hungerStoreCls, "getCookXpToNext", int.class);
            h.hungerCareerTier = method(hungerStoreCls, "getCareerTier", int.class);

            Class<?> hungerDataCls = loadClass("com.aetherianartificer.townstead.hunger.HungerData", loader);
            h.hungerStateOf = method(hungerDataCls, "getState", int.class);

            Class<?> thirstStoreCls = loadClass("com.aetherianartificer.townstead.thirst.ThirstClientStore", loader);
            h.thirstHas = method(thirstStoreCls, "hasThirst", int.class);
            h.thirstGet = method(thirstStoreCls, "getThirst", int.class);
            h.thirstQuenched = method(thirstStoreCls, "getQuenched", int.class);
            Class<?> thirstDataCls = loadClass("com.aetherianartificer.townstead.thirst.ThirstData", loader);
            h.thirstStateOf = method(thirstDataCls, "getState", int.class);

            Class<?> fatigueStoreCls = loadClass("com.aetherianartificer.townstead.fatigue.FatigueClientStore", loader);
            h.fatigueHas = method(fatigueStoreCls, "hasFatigue", int.class);
            h.fatigueGet = method(fatigueStoreCls, "getFatigue", int.class);
            h.fatigueCollapsed = method(fatigueStoreCls, "isCollapsed", int.class);
            Class<?> fatigueDataCls = loadClass("com.aetherianartificer.townstead.fatigue.FatigueData", loader);
            h.fatigueStateOf = method(fatigueDataCls, "getState", int.class);

            Class<?> tempStoreCls = loadClass("com.aetherianartificer.townstead.temperature.TemperatureClientStore", loader);
            if (tempStoreCls != null) {
                h.tempHas = method(tempStoreCls, "has", int.class);
                h.tempBody = method(tempStoreCls, "getBodyTenths", int.class);
                h.tempAmbient = method(tempStoreCls, "getAmbientTenths", int.class);
                h.tempWet = method(tempStoreCls, "isWet", int.class);
                h.tempSeekingRelief = method(tempStoreCls, "isSeekingRelief", int.class);
                h.tempTier = method(tempStoreCls, "getTier", int.class);
                h.tempTooltip = method(tempStoreCls, "tooltip", int.class, boolean.class);
            }
            Class<?> tempTierCls = loadClass("com.aetherianartificer.townstead.temperature.TemperatureData$Tier", loader);
            h.tierIsCrisis = method(tempTierCls, "isCrisis");

            Class<?> lifeStoreCls = loadClass("com.aetherianartificer.townstead.calendar.LifeClientStore", loader);
            h.lifeGet = method(lifeStoreCls, "get", int.class);
            Class<?> lifeSnapCls = loadClass("com.aetherianartificer.townstead.calendar.LifeClientStore$Snapshot", loader);
            h.lifeCurrentStageLabel = method(lifeSnapCls, "currentStageLabel");
            h.lifeAgeYears = method(lifeSnapCls, "ageYears");
            h.lifeNarrativeAge = method(lifeSnapCls, "narrativeAge");
            h.lifeStamped = method(lifeSnapCls, "stamped");
            h.lifeBirthDay = method(lifeSnapCls, "birthDayOfMonth");
            h.lifeBirthMonth = method(lifeSnapCls, "birthMonthComponent");
            h.lifeImmortal = method(lifeSnapCls, "immortal");
            h.lifeAgeless = method(lifeSnapCls, "ageless");
            h.lifeHasCustomPersonality = method(lifeSnapCls, "hasCustomPersonality");
            h.lifePersonalityName = method(lifeSnapCls, "personalityName");
            h.lifePersonalityDesc = method(lifeSnapCls, "personalityDesc");

            Class<?> shiftStoreCls = loadClass("com.aetherianartificer.townstead.shift.ShiftClientStore", loader);
            h.shiftHas = method(shiftStoreCls, "has", UUID.class);
            h.shiftGet = method(shiftStoreCls, "get", UUID.class);

            Class<?> heritageCls = loadClass("com.aetherianartificer.townstead.client.gui.root.HeritageScreen", loader);
            h.heritageOpenUuid = method(heritageCls, "open", UUID.class, Screen.class);

            handles = h;
            return h;
        }
    }

    @Nullable
    private static Class<?> loadClass(String name, ClassLoader loader) {
        try {
            return Class.forName(name, false, loader);
        } catch (Throwable ignored) {
            return null;
        }
    }

    @Nullable
    private static Method method(@Nullable Class<?> cls, String name, Class<?>... paramTypes) {
        if (cls == null) {
            return null;
        }
        try {
            Method m = cls.getMethod(name, paramTypes);
            m.setAccessible(true);
            return m;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static String resolveBlockedReason(Handles h, int entityId) {
        for (Method m : new Method[]{h.hungerFarmBlocked, h.hungerFishermanBlocked, h.hungerButcherBlocked}) {
            if (m == null) {
                continue;
            }
            Object reason = invokeObj(m, entityId);
            if (reason instanceof Enum<?> e && !"NONE".equalsIgnoreCase(e.name())) {
                Object keyObj = invokeZeroByName(reason, "translationKey");
                if (!(keyObj instanceof String s) || s.isBlank()) {
                    keyObj = invokeZeroByName(reason, "getTranslationKey");
                }
                if (keyObj instanceof String k && !k.isBlank()) {
                    return k;
                }
                return e.name().toLowerCase(java.util.Locale.ROOT);
            }
        }
        return "";
    }

    private record StateInfo(Component label, int colorArgb) {
        static final StateInfo EMPTY = new StateInfo(Component.empty(), 0xFFE3DFD4);
    }

    private static StateInfo resolveState(@Nullable Method factory, int value, String fallbackKey, int fallbackColor) {
        if (factory != null) {
            Object enumObj = invokeObj(factory, value);
            if (enumObj != null) {
                return extractStateFromEnum(enumObj, fallbackKey, fallbackColor);
            }
        }
        return new StateInfo(CinematicLabelResolver.resolveKeyOrHumanize(fallbackKey), fallbackColor);
    }

    private static StateInfo extractStateFromEnum(@Nullable Object stateObj, String fallbackKey, int fallbackColor) {
        if (stateObj == null) {
            return fallbackKey.isEmpty() ? StateInfo.EMPTY
                    : new StateInfo(CinematicLabelResolver.resolveKeyOrHumanize(fallbackKey), fallbackColor);
        }
        String key = fallbackKey;
        Object rawKey = invokeZeroByName(stateObj, "getTranslationKey");
        if (!(rawKey instanceof String s) || s.isBlank()) {
            rawKey = invokeZeroByName(stateObj, "translationKey");
        }
        if (rawKey instanceof String s && !s.isBlank()) {
            key = s;
        }
        int color = fallbackColor;
        Object rawColor = invokeZeroByName(stateObj, "getColor");
        if (rawColor instanceof Integer c) {
            color = 0xFF000000 | c;
        }
        Component comp = key.isEmpty()
                ? Component.literal(CinematicLabelResolver.humanizeIdentifier(stateObj.toString()))
                : CinematicLabelResolver.resolveKeyOrHumanize(key);
        return new StateInfo(comp, color);
    }

    private static Object invokeObj(@Nullable Method m, Object... args) {
        if (m == null) {
            return null;
        }
        try {
            return m.invoke(null, args);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static boolean invokeBool(@Nullable Method m, boolean fallback, Object... args) {
        if (m == null) {
            return fallback;
        }
        try {
            Object res = m.invoke(null, args);
            return res instanceof Boolean b ? b : fallback;
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    private static int invokeInt(@Nullable Method m, int fallback, Object... args) {
        if (m == null) {
            return fallback;
        }
        try {
            Object res = m.invoke(null, args);
            return res instanceof Number n ? n.intValue() : fallback;
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    private static Object invokeMemberObj(@Nullable Method m, Object target) {
        if (m == null || target == null) {
            return null;
        }
        try {
            return m.invoke(target);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static boolean invokeMemberBool(@Nullable Method m, Object target, boolean fallback) {
        Object res = invokeMemberObj(m, target);
        return res instanceof Boolean b ? b : fallback;
    }

    private static int invokeMemberInt(@Nullable Method m, Object target, int fallback) {
        Object res = invokeMemberObj(m, target);
        return res instanceof Number n ? n.intValue() : fallback;
    }

    private static float invokeMemberFloat(@Nullable Method m, Object target, float fallback) {
        Object res = invokeMemberObj(m, target);
        return res instanceof Number n ? n.floatValue() : fallback;
    }

    @Nullable
    private static Object invokeZeroByName(Object target, String name) {
        if (target == null) {
            return null;
        }
        try {
            Method m = target.getClass().getMethod(name);
            m.setAccessible(true);
            return m.invoke(target);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static String fallbackHungerKey(int hunger) {
        if (hunger >= 80) return "townstead.hunger.well_fed";
        if (hunger >= 50) return "townstead.hunger.adequate";
        if (hunger >= 30) return "townstead.hunger.hungry";
        if (hunger >= 15) return "townstead.hunger.famished";
        return "townstead.hunger.starving";
    }

    private static int fallbackHungerColor(int hunger) {
        if (hunger >= 80) return 0xFF55FF55;
        if (hunger >= 50) return 0xFFE3DFD4;
        if (hunger >= 30) return 0xFFFFAA00;
        if (hunger >= 15) return 0xFFFF5555;
        return 0xFFAA0000;
    }

    private static String fallbackThirstKey(int thirst) {
        if (thirst >= 16) return "townstead.thirst.quenched";
        if (thirst >= 12) return "townstead.thirst.hydrated";
        if (thirst >= 6) return "townstead.thirst.thirsty";
        if (thirst >= 3) return "townstead.thirst.parched";
        return "townstead.thirst.dehydrated";
    }

    private static int fallbackThirstColor(int thirst) {
        if (thirst >= 16) return 0xFF55FF55;
        if (thirst >= 12) return 0xFFE3DFD4;
        if (thirst >= 6) return 0xFFFFAA00;
        if (thirst >= 3) return 0xFFFF5555;
        return 0xFFAA0000;
    }

    private static String fallbackFatigueKey(int fatigue) {
        if (fatigue < 8) return "townstead.energy.energized";
        if (fatigue < 12) return "townstead.energy.alert";
        if (fatigue < 16) return "townstead.energy.tired";
        if (fatigue < 19) return "townstead.energy.drowsy";
        return "townstead.energy.exhausted";
    }

    private static int fallbackFatigueColor(int fatigue) {
        if (fatigue < 8) return 0xFF55FF55;
        if (fatigue < 12) return 0xFFE3DFD4;
        if (fatigue < 16) return 0xFFFFAA00;
        if (fatigue < 19) return 0xFFFF5555;
        return 0xFFAA0000;
    }
}
