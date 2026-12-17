package dev.otectus.mcaconversations.compat.heartstead;

import dev.otectus.mcaconversations.compat.HeartsteadCapability;
import dev.otectus.mcaconversations.compat.HeartsteadStatus;

import javax.annotation.Nullable;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Runtime name-based manifest and {@link MethodHandle} binder for Heartstead ({@code pueblovivo}).
 *
 * <p>Uses strictly dotted package/class names and erased {@link Object} parameters so zero
 * Heartstead or MCA types appear in our bytecode constant pool ({@code NoHeartsteadStaticLinkTest}).
 * Package-private Heartstead helpers are bound cleanly through {@code getDeclaredMethods()} /
 * {@code getDeclaredFields()} with {@code setAccessible(true)}.
 */
public final class HeartsteadBinding {

    private static final String PACKAGE = "com.delirium.pueblovivo.";
    private static final String PROBE_CLASS = "Api";
    private static final String VARIANT_PROBE_OWNER = "life.Life";
    private static final String VARIANT_PROBE_METHOD = "emote";

    private enum Kind {
        METHOD_STATIC,
        METHOD_VIRTUAL,
        FIELD_STATIC_GET,
        FIELD_VIRTUAL_GET,
        CTOR
    }

    private static final Member[] NO_FALLBACK = null;

    public static final class Member {
        private final Kind kind;
        private final String ownerRelative;
        private final String name;
        @Nullable
        private final String fallbackName;
        private final Class<?> valueType;
        private final int arity;
        @Nullable
        private final Class<?>[] exactParams;
        @Nullable
        private final HeartsteadCapability capability;

        private Member(Kind kind, String ownerRelative, String name, @Nullable String fallbackName,
                       Class<?> valueType, int arity,
                       @Nullable Class<?>[] exactParams, @Nullable HeartsteadCapability capability) {
            this.kind = kind;
            this.ownerRelative = ownerRelative;
            this.name = name;
            this.fallbackName = fallbackName;
            this.valueType = valueType;
            this.arity = arity;
            this.exactParams = exactParams;
            this.capability = capability;
        }

        @Nullable
        public HeartsteadCapability capability() {
            return capability;
        }

        @Override
        public String toString() {
            return switch (kind) {
                case CTOR -> ownerRelative + "#<init>/" + arity;
                case FIELD_STATIC_GET, FIELD_VIRTUAL_GET -> ownerRelative + "." + name;
                default -> ownerRelative + "#" + name + "/" + arity;
            };
        }

        private MethodType erasedType() {
            int params = switch (kind) {
                case METHOD_VIRTUAL -> arity + 1;
                case METHOD_STATIC, CTOR -> arity;
                case FIELD_STATIC_GET -> 0;
                case FIELD_VIRTUAL_GET -> 1;
            };
            return MethodType.methodType(valueType, Collections.nCopies(params, Object.class));
        }
    }

    private static Member mStatic(String owner, String name, Class<?> ret, int arity,
                                  @Nullable HeartsteadCapability cap) {
        return new Member(Kind.METHOD_STATIC, owner, name, null, ret, arity, null, cap);
    }

    private static Member mStaticWithFallback(String owner, String name, String fallbackName,
                                              Class<?> ret, int arity, @Nullable HeartsteadCapability cap) {
        return new Member(Kind.METHOD_STATIC, owner, name, fallbackName, ret, arity, null, cap);
    }

    private static Member mStaticExact(String owner, String name, Class<?> ret,
                                       @Nullable HeartsteadCapability cap, Class<?>... params) {
        return new Member(Kind.METHOD_STATIC, owner, name, null, ret, params.length, params, cap);
    }

    private static Member mVirtual(String owner, String name, Class<?> ret, int arity,
                                   @Nullable HeartsteadCapability cap) {
        return new Member(Kind.METHOD_VIRTUAL, owner, name, null, ret, arity, null, cap);
    }

    private static Member fStatic(String owner, String name, Class<?> ret,
                                  @Nullable HeartsteadCapability cap) {
        return new Member(Kind.FIELD_STATIC_GET, owner, name, null, ret, 0, null, cap);
    }

    private static Member fVirtual(String owner, String name, Class<?> ret,
                                   @Nullable HeartsteadCapability cap) {
        return new Member(Kind.FIELD_VIRTUAL_GET, owner, name, null, ret, 0, null, cap);
    }

    private static Member ctor(String owner, int arity, @Nullable HeartsteadCapability cap) {
        return new Member(Kind.CTOR, owner, "<init>", null, Object.class, arity, null, cap);
    }

    // --- Owner relative names --------------------------------------------------------------------
    private static final String O_API = "Api";
    private static final String O_L = "L";
    private static final String O_AJUSTES = "Ajustes";
    private static final String O_AJUSTES_OP = "Ajustes$Op";
    private static final String O_EMOTION = "Emotion";
    private static final String O_GESTURE = "Gesture";
    private static final String O_LIFE = "life.Life";
    private static final String O_LIFE_STATE = "life.Life$State";
    private static final String O_ACTIVITY = "life.Activity";
    private static final String O_DIRECTOR = "life.Director";
    private static final String O_RUTINA = "life.Rutina";
    private static final String O_RUTINA_N = "life.Rutina$N";
    private static final String O_RUTINA_ANIMO = "life.Rutina$Animo";
    private static final String O_TOWNSTEAD = "life.Townstead";
    private static final String O_ACTIONS = "life.Actions";
    private static final String O_CMDS = "life.Cmds";
    private static final String O_CMDS_GOTO = "life.Cmds$GoTo";
    private static final String O_REPLIES = "life.Replies";
    private static final String O_COUPLE = "life.Couple";
    private static final String O_ENCOUNTER = "life.Encounter";
    private static final String O_ENCOUNTER_KIND = "life.Encounter$Kind";
    private static final String O_GROUP_STROLL = "life.Group$Stroll";
    private static final String O_JOBS = "life.Jobs";
    private static final String O_VIL = "social.Vil";
    private static final String O_SOCIAL = "social.Social";
    private static final String O_BOND = "social.Bond";
    private static final String O_MIND = "social.Mind";
    private static final String O_RELATIONS = "social.Relations";
    private static final String O_REL = "social.Rel";
    private static final String O_SKILLS = "social.Skills";
    private static final String O_SKILL_ENUM = "social.Skills$Skill";
    private static final String O_TASTES = "social.Tastes";
    private static final String O_TASTES_PROFILE = "social.Tastes$Profile";
    private static final String O_LOCALES = "life.Locales";
    private static final String O_LOCALES_SAVED = "life.Locales$Saved";
    private static final String O_LOCALES_LOCAL = "life.Locales$Local";
    private static final String O_HOME = "life.Home";
    private static final String O_PETS = "life.Pets";
    private static final String O_PET_LIFE = "life.PetLife";
    private static final String O_ZOO = "life.Zoo";
    private static final String O_ZOO_SAVED = "life.Zoo$Saved";
    private static final String O_ZOO_RECINTO = "life.Zoo$Recinto";
    private static final String O_ZOO_VISIT = "life.ZooVisit";
    private static final String O_HOUSE_INFO = "life.HouseInfo";
    private static final String O_HOUSE_STATS = "life.HouseInfo$Stats";
    private static final String O_PERKS = "life.Perks";
    private static final String O_NATION = "nation.Nation";
    private static final String O_TIER = "nation.Tier";
    private static final String O_CLAN = "nation.Clan";
    private static final String O_MISIONES = "life.Misiones";
    private static final String O_MISIONES_DATOS = "life.Misiones$Datos";
    private static final String O_MISION = "life.Misiones$Mision";
    private static final String O_RPG = "rpg.Rpg";
    private static final String O_RPG_D = "rpg.Rpg$D";
    private static final String O_RPG_SKILLS = "rpg.Skills";

    // --- Core Members ----------------------------------------------------------------------------
    public static final Member API_EMOTION = mStatic(O_API, "emotion", Object.class, 1, null);
    public static final Member API_GOSSIP = mStatic(O_API, "gossip", Object.class, 6, HeartsteadCapability.READ_RELATIONSHIPS);
    public static final Member API_DESCRIBE = mStatic(O_API, "describe", Object.class, 1, HeartsteadCapability.READ_RELATIONSHIPS);
    public static final Member L_STR = mStatic(O_L, "str", Object.class, 1, null);
    public static final Member L_ES = mStatic(O_L, "es", Object.class, 1, null);
    public static final Member L_F = mStatic(O_L, "f", Object.class, 2, null);

    public static final Member VIL_CAN_ACT = mStatic(O_VIL, "canAct", boolean.class, 1, null);
    public static final Member VIL_ASLEEP = mStatic(O_VIL, "asleep", boolean.class, 1, null);
    public static final Member VIL_BUSY = mStatic(O_VIL, "busy", boolean.class, 1, null);
    public static final Member VIL_ADULT = mStatic(O_VIL, "adult", boolean.class, 1, null);

    public static final Member LIFE_PEEK = mStatic(O_LIFE, "peek", Object.class, 1, null);
    public static final Member LIFE_EMOTION = mStatic(O_LIFE, "emotion", Object.class, 1, HeartsteadCapability.READ_NEEDS);
    public static final Member LIFE_IN_ACTIVITY = mStatic(O_LIFE, "inActivity", boolean.class, 1, HeartsteadCapability.READ_SCHEDULE);
    public static final Member LIFE_DAY = mStatic(O_LIFE, "day", long.class, 1, null);
    public static final Member LIFE_SOCIAL = mStatic(O_LIFE, "social", Object.class, 1, HeartsteadCapability.READ_RELATIONSHIPS);
    public static final Member STATE_ACTIVITY = fVirtual(O_LIFE_STATE, "activity", Object.class, HeartsteadCapability.READ_SCHEDULE);
    public static final Member EMOTION_VALUE_OF = mStatic(O_EMOTION, "valueOf", Object.class, 1, HeartsteadCapability.WRITE_MOOD_AND_REACTIONS);
    public static final Member EMOTION_LABEL = fVirtual(O_EMOTION, "label", Object.class, HeartsteadCapability.READ_NEEDS);
    public static final Member EMOTION_POSITIVE = mVirtual(O_EMOTION, "positive", boolean.class, 0, HeartsteadCapability.READ_NEEDS);
    public static final Member GESTURE_VALUE_OF = mStatic(O_GESTURE, "valueOf", Object.class, 1, HeartsteadCapability.WRITE_MOOD_AND_REACTIONS);

    // --- READ_NEEDS ------------------------------------------------------------------------------
    public static final Member RUTINA_NECESIDADES = mStatic(O_RUTINA, "necesidades", Object.class, 2, HeartsteadCapability.READ_NEEDS);
    public static final Member RUTINA_HUMOR = mStatic(O_RUTINA, "humor", int.class, 2, HeartsteadCapability.READ_NEEDS);
    public static final Member RUTINA_OF = mStatic(O_RUTINA, "of", Object.class, 2, HeartsteadCapability.READ_NEEDS);
    public static final Member RUTINA_N_ANIMOS = fVirtual(O_RUTINA_N, "animos", Object.class, HeartsteadCapability.READ_NEEDS);
    public static final Member ANIMO_ID = fVirtual(O_RUTINA_ANIMO, "id", Object.class, HeartsteadCapability.READ_NEEDS);
    public static final Member ANIMO_TEXTO = fVirtual(O_RUTINA_ANIMO, "texto", Object.class, HeartsteadCapability.READ_NEEDS);
    public static final Member ANIMO_ICONO = fVirtual(O_RUTINA_ANIMO, "icono", Object.class, HeartsteadCapability.READ_NEEDS);
    public static final Member ANIMO_VALOR = fVirtual(O_RUTINA_ANIMO, "valor", int.class, HeartsteadCapability.READ_NEEDS);
    public static final Member ANIMO_HASTA = fVirtual(O_RUTINA_ANIMO, "hasta", long.class, HeartsteadCapability.READ_NEEDS);
    public static final Member TOWNSTEAD_ACTIVO = mStatic(O_TOWNSTEAD, "activo", boolean.class, 0, HeartsteadCapability.READ_NEEDS);

    // --- READ_SCHEDULE ---------------------------------------------------------------------------
    public static final Member RUTINA_AGENDA = mStatic(O_RUTINA, "agenda", Object.class, 2, HeartsteadCapability.READ_SCHEDULE);
    public static final Member RUTINA_HORA = mStatic(O_RUTINA, "hora", int.class, 1, HeartsteadCapability.READ_SCHEDULE);
    public static final Member ACTIVITY_DESCRIBE = mVirtual(O_ACTIVITY, "describe", Object.class, 0, HeartsteadCapability.READ_SCHEDULE);
    public static final Member ACTIVITY_INTERRUPTIBLE = mVirtual(O_ACTIVITY, "interruptible", boolean.class, 0, HeartsteadCapability.READ_SCHEDULE);
    public static final Member ACTIVITY_PARTNER = mVirtual(O_ACTIVITY, "partner", Object.class, 0, HeartsteadCapability.READ_SCHEDULE);

    // --- READ_IDENTITY ---------------------------------------------------------------------------
    public static final Member TASTES_OF = mStatic(O_TASTES, "of", Object.class, 1, HeartsteadCapability.READ_IDENTITY);
    public static final Member PROFILE_FAV1 = mVirtual(O_TASTES_PROFILE, "fav1", Object.class, 0, HeartsteadCapability.READ_IDENTITY);
    public static final Member PROFILE_FAV2 = mVirtual(O_TASTES_PROFILE, "fav2", Object.class, 0, HeartsteadCapability.READ_IDENTITY);
    public static final Member PROFILE_HATE = mVirtual(O_TASTES_PROFILE, "hate", Object.class, 0, HeartsteadCapability.READ_IDENTITY);
    public static final Member SKILLS_OF = mStatic(O_SKILLS, "of", Object.class, 2, HeartsteadCapability.READ_IDENTITY);
    public static final Member SKILLS_LEVEL_INT = mStaticExact(O_SKILLS, "level", int.class, HeartsteadCapability.READ_IDENTITY, int.class);
    public static final Member SKILL_VALUES = mStatic(O_SKILL_ENUM, "values", Object.class, 0, HeartsteadCapability.READ_IDENTITY);

    // --- READ_RELATIONSHIPS & READ_MEMORIES ------------------------------------------------------
    public static final Member SOCIAL_PEEK_MIND = mVirtual(O_SOCIAL, "peekMind", Object.class, 1, HeartsteadCapability.READ_MEMORIES);
    public static final Member SOCIAL_PEEK_BOND = mVirtual(O_SOCIAL, "peek", Object.class, 2, HeartsteadCapability.READ_RELATIONSHIPS);
    public static final Member SOCIAL_ALL = mVirtual(O_SOCIAL, "all", Object.class, 0, HeartsteadCapability.READ_RELATIONSHIPS);
    public static final Member SOCIAL_HAS = mStatic(O_SOCIAL, "has", boolean.class, 2, HeartsteadCapability.READ_RELATIONSHIPS);
    public static final Member SOCIAL_OTHER = mStatic(O_SOCIAL, "other", Object.class, 2, HeartsteadCapability.READ_RELATIONSHIPS);
    public static final Member MIND_REQUEST = fVirtual(O_MIND, "request", Object.class, HeartsteadCapability.READ_MEMORIES);
    public static final Member MIND_REQUEST_UNTIL = fVirtual(O_MIND, "requestUntil", long.class, HeartsteadCapability.READ_MEMORIES);
    public static final Member MIND_FLOWERS = fVirtual(O_MIND, "flowersForCrush", boolean.class, HeartsteadCapability.READ_MEMORIES);
    public static final Member MIND_MEMORIES = fVirtual(O_MIND, "memories", Object.class, HeartsteadCapability.READ_MEMORIES);
    public static final Member BOND_AFFINITY = fVirtual(O_BOND, "affinity", float.class, HeartsteadCapability.READ_RELATIONSHIPS);
    public static final Member BOND_FAMILIARITY = fVirtual(O_BOND, "familiarity", float.class, HeartsteadCapability.READ_RELATIONSHIPS);
    public static final Member BOND_DATING = fVirtual(O_BOND, "dating", boolean.class, HeartsteadCapability.READ_RELATIONSHIPS);
    public static final Member BOND_FIGHTS = fVirtual(O_BOND, "fights", int.class, HeartsteadCapability.READ_RELATIONSHIPS);
    public static final Member BOND_LAST_FIGHT = fVirtual(O_BOND, "lastFight", long.class, HeartsteadCapability.READ_RELATIONSHIPS);
    public static final Member RELATIONS_CLASSIFY = mStatic(O_RELATIONS, "classify", Object.class, 3, HeartsteadCapability.READ_RELATIONSHIPS);
    public static final Member RELATIONS_CRUSH_ON = mStatic(O_RELATIONS, "crushOn", boolean.class, 3, HeartsteadCapability.READ_RELATIONSHIPS);
    public static final Member REL_LABEL = fVirtual(O_REL, "label", Object.class, HeartsteadCapability.READ_RELATIONSHIPS);
    public static final Member REL_COLOR = fVirtual(O_REL, "color", int.class, HeartsteadCapability.READ_RELATIONSHIPS);
    public static final Member REL_ROMANTIC = fVirtual(O_REL, "romantic", boolean.class, HeartsteadCapability.READ_RELATIONSHIPS);
    public static final Member REL_FRIENDLY = mVirtual(O_REL, "friendly", boolean.class, 0, HeartsteadCapability.READ_RELATIONSHIPS);
    public static final Member REL_HOSTILE = mVirtual(O_REL, "hostile", boolean.class, 0, HeartsteadCapability.READ_RELATIONSHIPS);

    // --- READ_SETTINGS (1.27.2+; cleanly degrades to PARTIAL on 1.27.0) --------------------------
    public static final Member AJUSTES_VIDA_PROPIA = fStatic(O_AJUSTES, "VIDA_PROPIA", Object.class, HeartsteadCapability.READ_SETTINGS);
    public static final Member AJUSTES_FRECUENCIA = fStatic(O_AJUSTES, "FRECUENCIA", Object.class, HeartsteadCapability.READ_SETTINGS);
    public static final Member AJUSTES_NECESIDADES = fStatic(O_AJUSTES, "NECESIDADES", Object.class, HeartsteadCapability.READ_SETTINGS);
    public static final Member AJUSTES_REACCIONES = fStatic(O_AJUSTES, "REACCIONES", Object.class, HeartsteadCapability.READ_SETTINGS);
    public static final Member AJUSTES_MISIONES = fStatic(O_AJUSTES, "MISIONES", Object.class, HeartsteadCapability.READ_SETTINGS);
    public static final Member AJUSTES_LOCALES = fStatic(O_AJUSTES, "LOCALES", Object.class, HeartsteadCapability.READ_SETTINGS);
    public static final Member AJUSTES_NACIONES = fStatic(O_AJUSTES, "NACIONES", Object.class, HeartsteadCapability.READ_SETTINGS);
    public static final Member AJUSTES_MASCOTAS = fStatic(O_AJUSTES, "MASCOTAS", Object.class, HeartsteadCapability.READ_SETTINGS);
    public static final Member AJUSTES_ZOO = fStatic(O_AJUSTES, "ZOO", Object.class, HeartsteadCapability.READ_SETTINGS);
    public static final Member AJUSTES_RPG = fStatic(O_AJUSTES, "RPG", Object.class, HeartsteadCapability.READ_SETTINGS);
    public static final Member OP_ON = mVirtual(O_AJUSTES_OP, "on", boolean.class, 0, HeartsteadCapability.READ_SETTINGS);
    public static final Member OP_NUM = mVirtual(O_AJUSTES_OP, "num", float.class, 0, HeartsteadCapability.READ_SETTINGS);

    // --- READ_BUSINESSES -------------------------------------------------------------------------
    public static final Member LOCALES_SAVED = mStatic(O_LOCALES, "saved", Object.class, 1, HeartsteadCapability.READ_BUSINESSES);
    public static final Member LOCALES_DE_CHEF = mStatic(O_LOCALES, "deChef", Object.class, 2, HeartsteadCapability.READ_BUSINESSES);
    public static final Member LOCALES_EN_HORA = mStatic(O_LOCALES, "enHora", boolean.class, 3, HeartsteadCapability.READ_BUSINESSES);
    public static final Member LOCALES_MEDIR = mStatic(O_LOCALES, "medir", Object.class, 2, HeartsteadCapability.READ_BUSINESSES);
    public static final Member LOCALES_TIPOS = fStatic(O_LOCALES, "TIPOS", Object.class, HeartsteadCapability.READ_BUSINESSES);
    public static final Member LSAVED_LOCALES = fVirtual(O_LOCALES_SAVED, "locales", Object.class, HeartsteadCapability.READ_BUSINESSES);
    public static final Member LSAVED_MEMORIA = fVirtual(O_LOCALES_SAVED, "memoria", Object.class, HeartsteadCapability.READ_BUSINESSES);
    public static final Member LOCAL_POS = fVirtual(O_LOCALES_LOCAL, "pos", long.class, HeartsteadCapability.READ_BUSINESSES);
    public static final Member LOCAL_NOMBRE = fVirtual(O_LOCALES_LOCAL, "nombre", Object.class, HeartsteadCapability.READ_BUSINESSES);
    public static final Member LOCAL_TIPO = fVirtual(O_LOCALES_LOCAL, "tipo", int.class, HeartsteadCapability.READ_BUSINESSES);
    public static final Member LOCAL_RESENAS = fVirtual(O_LOCALES_LOCAL, "resenas", Object.class, HeartsteadCapability.READ_BUSINESSES);

    // --- READ_PETS_ZOO ---------------------------------------------------------------------------
    public static final Member HOME_PET_OF = mStatic(O_HOME, "petOf", Object.class, 2, HeartsteadCapability.READ_PETS_ZOO);
    public static final Member PETS_KIND = mStatic(O_PETS, "kind", Object.class, 1, HeartsteadCapability.READ_PETS_ZOO);
    public static final Member PETS_TRICKS = mStatic(O_PETS, "tricks", Object.class, 1, HeartsteadCapability.READ_PETS_ZOO);
    public static final Member PETS_TRICK_LABEL = mStatic(O_PETS, "trickLabel", Object.class, 1, HeartsteadCapability.READ_PETS_ZOO);
    public static final Member PETS_PRACTICE = mStatic(O_PETS, "practice", int.class, 2, HeartsteadCapability.READ_PETS_ZOO);
    public static final Member PETLIFE_TRAIT = mStatic(O_PET_LIFE, "trait", Object.class, 1, HeartsteadCapability.READ_PETS_ZOO);
    public static final Member PETLIFE_LOVE = mStatic(O_PET_LIFE, "love", int.class, 1, HeartsteadCapability.READ_PETS_ZOO);
    public static final Member ZOO_SAVED = mStatic(O_ZOO, "saved", Object.class, 1, HeartsteadCapability.READ_PETS_ZOO);
    public static final Member ZOO_STATE = fStatic(O_ZOO, "STATE", Object.class, HeartsteadCapability.READ_PETS_ZOO);
    public static final Member ZSAVED_PANELS = fVirtual(O_ZOO_SAVED, "panels", Object.class, HeartsteadCapability.READ_PETS_ZOO);
    public static final Member ZSAVED_MEJOR = fVirtual(O_ZOO_SAVED, "mejor", Object.class, HeartsteadCapability.READ_PETS_ZOO);
    public static final Member ZSAVED_DONADO_HOY = fVirtual(O_ZOO_SAVED, "donadoHoy", int.class, HeartsteadCapability.READ_PETS_ZOO);
    public static final Member ZRECINTO_SCORE = mVirtual(O_ZOO_RECINTO, "score", int.class, 0, HeartsteadCapability.READ_PETS_ZOO);
    public static final Member ZRECINTO_VIEWS = mVirtual(O_ZOO_RECINTO, "views", Object.class, 0, HeartsteadCapability.READ_PETS_ZOO);
    public static final Member ZRECINTO_BIOMA = mVirtual(O_ZOO_RECINTO, "bioma", Object.class, 0, HeartsteadCapability.READ_PETS_ZOO);

    // --- READ_SETTLEMENTS ------------------------------------------------------------------------
    public static final Member HOME_HOUSE = mStatic(O_HOME, "house", Object.class, 2, HeartsteadCapability.READ_SETTLEMENTS);
    public static final Member HOUSE_STATS = mStatic(O_HOUSE_INFO, "stats", Object.class, 4, HeartsteadCapability.READ_SETTLEMENTS);
    public static final Member HSTATS_LEVEL = mVirtual(O_HOUSE_STATS, "level", int.class, 0, HeartsteadCapability.READ_SETTLEMENTS);
    public static final Member HSTATS_HAPPY = mVirtual(O_HOUSE_STATS, "happy", int.class, 0, HeartsteadCapability.READ_SETTLEMENTS);
    public static final Member HSTATS_FOOD = mVirtual(O_HOUSE_STATS, "food", int.class, 0, HeartsteadCapability.READ_SETTLEMENTS);
    public static final Member HSTATS_BEDS = mVirtual(O_HOUSE_STATS, "beds", int.class, 0, HeartsteadCapability.READ_SETTLEMENTS);
    public static final Member HSTATS_KIND = mVirtual(O_HOUSE_STATS, "kind", Object.class, 0, HeartsteadCapability.READ_SETTLEMENTS);
    public static final Member HSTATS_TIP = mVirtual(O_HOUSE_STATS, "tip", Object.class, 0, HeartsteadCapability.READ_SETTLEMENTS);
    public static final Member PERKS_DESCRIBE = mStatic(O_PERKS, "describe", Object.class, 2, HeartsteadCapability.READ_SETTLEMENTS);
    public static final Member NATION_TIER = mStatic(O_NATION, "tier", Object.class, 1, HeartsteadCapability.READ_SETTLEMENTS);
    public static final Member NATION_BUILDINGS = mStatic(O_NATION, "buildings", int.class, 1, HeartsteadCapability.READ_SETTLEMENTS);
    public static final Member TIER_TITLE = fVirtual(O_TIER, "title", Object.class, HeartsteadCapability.READ_SETTLEMENTS);
    public static final Member TIER_STARS = mVirtual(O_TIER, "stars", int.class, 0, HeartsteadCapability.READ_SETTLEMENTS);
    public static final Member TIER_MISSING = mVirtual(O_TIER, "missing", Object.class, 2, HeartsteadCapability.READ_SETTLEMENTS);
    public static final Member CLAN_MEMBER_OF = mStatic(O_CLAN, "memberOf", int.class, 2, HeartsteadCapability.READ_SETTLEMENTS);

    // --- READ_QUESTS & WRITE_QUESTS --------------------------------------------------------------
    public static final Member MISIONES_DATOS = mStatic(O_MISIONES, "datos", Object.class, 1, HeartsteadCapability.READ_QUESTS);
    public static final Member MISIONES_TITULO = mStatic(O_MISIONES, "titulo", Object.class, 1, HeartsteadCapability.READ_QUESTS);
    public static final Member MISIONES_OBJETIVO = mStatic(O_MISIONES, "objetivoTxt", Object.class, 1, HeartsteadCapability.READ_QUESTS);
    public static final Member MISIONES_TIENE = mStatic(O_MISIONES, "tiene", int.class, 2, HeartsteadCapability.READ_QUESTS);
    public static final Member MISIONES_LISTA = mStatic(O_MISIONES, "lista", boolean.class, 2, HeartsteadCapability.READ_QUESTS);
    public static final Member MISIONES_ENTREGA_A = mStatic(O_MISIONES, "entregaA", Object.class, 1, HeartsteadCapability.READ_QUESTS);
    public static final Member MDATOS_OFERTAS = fVirtual(O_MISIONES_DATOS, "ofertas", Object.class, HeartsteadCapability.READ_QUESTS);
    public static final Member MDATOS_ACTIVAS = fVirtual(O_MISIONES_DATOS, "activas", Object.class, HeartsteadCapability.READ_QUESTS);
    public static final Member MDATOS_HECHAS = fVirtual(O_MISIONES_DATOS, "hechas", Object.class, HeartsteadCapability.READ_QUESTS);
    public static final Member MISION_ID = fVirtual(O_MISION, "id", Object.class, HeartsteadCapability.READ_QUESTS);
    public static final Member MISION_TIPO = fVirtual(O_MISION, "tipo", int.class, HeartsteadCapability.READ_QUESTS);
    public static final Member MISION_CANT = fVirtual(O_MISION, "cantidad", int.class, HeartsteadCapability.READ_QUESTS);
    public static final Member MISION_DIFF = fVirtual(O_MISION, "dificultad", int.class, HeartsteadCapability.READ_QUESTS);
    public static final Member MISION_EMER = fVirtual(O_MISION, "esmeraldas", int.class, HeartsteadCapability.READ_QUESTS);
    public static final Member MISION_XP = fVirtual(O_MISION, "xp", int.class, HeartsteadCapability.READ_QUESTS);
    public static final Member MISION_HEARTS = fVirtual(O_MISION, "corazones", int.class, HeartsteadCapability.READ_QUESTS);
    public static final Member MISION_PREMIO = fVirtual(O_MISION, "premio", Object.class, HeartsteadCapability.READ_QUESTS);
    public static final Member MISION_PREMIO_CANT = fVirtual(O_MISION, "premioCant", int.class, HeartsteadCapability.READ_QUESTS);
    public static final Member MISION_DADOR = fVirtual(O_MISION, "dador", Object.class, HeartsteadCapability.READ_QUESTS);
    public static final Member MISION_DESTINO = fVirtual(O_MISION, "destino", Object.class, HeartsteadCapability.READ_QUESTS);
    public static final Member MISION_DADOR_N = fVirtual(O_MISION, "dadorNombre", Object.class, HeartsteadCapability.READ_QUESTS);
    public static final Member MISION_DESTINO_N = fVirtual(O_MISION, "destinoNombre", Object.class, HeartsteadCapability.READ_QUESTS);
    public static final Member MISION_VENCE = fVirtual(O_MISION, "vence", long.class, HeartsteadCapability.READ_QUESTS);
    public static final Member MISIONES_COMMAND = mStatic(O_MISIONES, "command", void.class, 3, HeartsteadCapability.WRITE_QUESTS);

    // --- READ_RPG --------------------------------------------------------------------------------
    public static final Member RPG_PEEK = mStatic(O_RPG, "peek", Object.class, 2, HeartsteadCapability.READ_RPG);
    public static final Member RPG_CLASE = mStatic(O_RPG, "clase", Object.class, 2, HeartsteadCapability.READ_RPG);
    public static final Member RPG_HAS_ORDER = mStatic(O_RPG, "hasOrder", boolean.class, 1, HeartsteadCapability.READ_RPG);
    public static final Member RPGD_LEVEL = fVirtual(O_RPG_D, "level", int.class, HeartsteadCapability.READ_RPG);
    public static final Member RPGD_XP = fVirtual(O_RPG_D, "xp", int.class, HeartsteadCapability.READ_RPG);
    public static final Member RPGD_NODES = fVirtual(O_RPG_D, "nodes", Object.class, HeartsteadCapability.READ_RPG);
    public static final Member RPGD_SOLDIER = fVirtual(O_RPG_D, "soldier", boolean.class, HeartsteadCapability.READ_RPG);
    public static final Member RPGD_ORDER = fVirtual(O_RPG_D, "order", Object.class, HeartsteadCapability.READ_RPG);
    public static final Member RPGSKILLS_POINTS_FOR = mStatic(O_RPG_SKILLS, "pointsFor", int.class, 1, HeartsteadCapability.READ_RPG);
    public static final Member RPGSKILLS_SPENT = mStatic(O_RPG_SKILLS, "spent", int.class, 1, HeartsteadCapability.READ_RPG);

    // --- WRITES & ACTIVITY ORCHESTRATION ---------------------------------------------------------
    public static final Member RUTINA_ANIMO = mStatic(O_RUTINA, "animo", void.class, 6, HeartsteadCapability.WRITE_MOOD_AND_REACTIONS);
    public static final Member LIFE_EMOTE = mStatic(O_LIFE, "emote", void.class, 3, HeartsteadCapability.WRITE_MOOD_AND_REACTIONS);
    public static final Member LIFE_GESTURE = mStaticExact(O_LIFE, "gesture", void.class, HeartsteadCapability.WRITE_MOOD_AND_REACTIONS,
            net.minecraft.world.entity.Entity.class, null, net.minecraft.world.entity.Entity.class);
    public static final Member LIFE_SAY = mStatic(O_LIFE, "say", void.class, 4, HeartsteadCapability.WRITE_MOOD_AND_REACTIONS);
    public static final Member COUPLE_TOGETHER = mStatic(O_COUPLE, "together", void.class, 4, HeartsteadCapability.WRITE_MOOD_AND_REACTIONS);

    public static final Member ACTIONS_RUN = mStatic(O_ACTIONS, "run", void.class, 3, HeartsteadCapability.WRITE_SOCIAL_ACTIONS);
    public static final Member REPLIES_ANSWER = mStatic(O_REPLIES, "answer", void.class, 2, HeartsteadCapability.WRITE_SOCIAL_ACTIONS);

    public static final Member DIRECTOR_STOP = mStatic(O_DIRECTOR, "stop", void.class, 2, HeartsteadCapability.WRITE_ACTIVITY_CONTROL);
    public static final Member DIRECTOR_ORDEN = mStaticWithFallback(O_DIRECTOR, "orden", "start", void.class, 2, HeartsteadCapability.WRITE_ACTIVITY_CONTROL);
    public static final Member LOCALES_SALIR_FORCED = mStatic(O_LOCALES, "salir", Object.class, 5, HeartsteadCapability.WRITE_ACTIVITY_CONTROL);
    public static final Member ZOOVISIT_CTOR = ctor(O_ZOO_VISIT, 5, HeartsteadCapability.WRITE_ACTIVITY_CONTROL);
    public static final Member JOBS_FISH = mStatic(O_JOBS, "fish", Object.class, 2, HeartsteadCapability.WRITE_ACTIVITY_CONTROL);
    public static final Member STROLL_OF = mStatic(O_GROUP_STROLL, "of", Object.class, 3, HeartsteadCapability.WRITE_ACTIVITY_CONTROL);
    public static final Member HOME_CARE = mStatic(O_HOME, "care", Object.class, 2, HeartsteadCapability.WRITE_ACTIVITY_CONTROL);
    public static final Member HOME_CUDDLE = mStatic(O_HOME, "cuddle", Object.class, 2, HeartsteadCapability.WRITE_ACTIVITY_CONTROL);
    public static final Member CMDS_GOTO_CTOR = ctor(O_CMDS_GOTO, 4, HeartsteadCapability.WRITE_ACTIVITY_CONTROL);
    public static final Member ENCOUNTER_KIND_VALUE_OF = mStatic(O_ENCOUNTER_KIND, "valueOf", Object.class, 1, HeartsteadCapability.WRITE_ACTIVITY_CONTROL);
    public static final Member ENCOUNTER_CTOR = ctor(O_ENCOUNTER, 3, HeartsteadCapability.WRITE_ACTIVITY_CONTROL);

    public static final List<Member> MANIFEST = List.of(
            API_EMOTION, API_GOSSIP, API_DESCRIBE, L_STR, L_ES, L_F,
            VIL_CAN_ACT, VIL_ASLEEP, VIL_BUSY, VIL_ADULT,
            LIFE_PEEK, LIFE_EMOTION, LIFE_IN_ACTIVITY, LIFE_DAY, LIFE_SOCIAL,
            STATE_ACTIVITY, EMOTION_VALUE_OF, EMOTION_LABEL, EMOTION_POSITIVE, GESTURE_VALUE_OF,
            RUTINA_NECESIDADES, RUTINA_HUMOR, RUTINA_OF, RUTINA_N_ANIMOS,
            ANIMO_ID, ANIMO_TEXTO, ANIMO_ICONO, ANIMO_VALOR, ANIMO_HASTA, TOWNSTEAD_ACTIVO,
            RUTINA_AGENDA, RUTINA_HORA, ACTIVITY_DESCRIBE, ACTIVITY_INTERRUPTIBLE, ACTIVITY_PARTNER,
            TASTES_OF, PROFILE_FAV1, PROFILE_FAV2, PROFILE_HATE, SKILLS_OF, SKILLS_LEVEL_INT, SKILL_VALUES,
            SOCIAL_PEEK_MIND, SOCIAL_PEEK_BOND, SOCIAL_ALL, SOCIAL_HAS, SOCIAL_OTHER,
            MIND_REQUEST, MIND_REQUEST_UNTIL, MIND_FLOWERS, MIND_MEMORIES,
            BOND_AFFINITY, BOND_FAMILIARITY, BOND_DATING, BOND_FIGHTS, BOND_LAST_FIGHT,
            RELATIONS_CLASSIFY, RELATIONS_CRUSH_ON, REL_LABEL, REL_COLOR, REL_ROMANTIC, REL_FRIENDLY, REL_HOSTILE,
            AJUSTES_VIDA_PROPIA, AJUSTES_FRECUENCIA, AJUSTES_NECESIDADES, AJUSTES_REACCIONES,
            AJUSTES_MISIONES, AJUSTES_LOCALES, AJUSTES_NACIONES, AJUSTES_MASCOTAS, AJUSTES_ZOO, AJUSTES_RPG,
            OP_ON, OP_NUM,
            LOCALES_SAVED, LOCALES_DE_CHEF, LOCALES_EN_HORA, LOCALES_MEDIR, LOCALES_TIPOS,
            LSAVED_LOCALES, LSAVED_MEMORIA, LOCAL_POS, LOCAL_NOMBRE, LOCAL_TIPO, LOCAL_RESENAS,
            HOME_PET_OF, PETS_KIND, PETS_TRICKS, PETS_TRICK_LABEL, PETS_PRACTICE, PETLIFE_TRAIT, PETLIFE_LOVE,
            ZOO_SAVED, ZOO_STATE, ZSAVED_PANELS, ZSAVED_MEJOR, ZSAVED_DONADO_HOY,
            ZRECINTO_SCORE, ZRECINTO_VIEWS, ZRECINTO_BIOMA,
            HOME_HOUSE, HOUSE_STATS, HSTATS_LEVEL, HSTATS_HAPPY, HSTATS_FOOD, HSTATS_BEDS, HSTATS_KIND, HSTATS_TIP,
            PERKS_DESCRIBE, NATION_TIER, NATION_BUILDINGS, TIER_TITLE, TIER_STARS, TIER_MISSING, CLAN_MEMBER_OF,
            MISIONES_DATOS, MISIONES_TITULO, MISIONES_OBJETIVO, MISIONES_TIENE, MISIONES_LISTA, MISIONES_ENTREGA_A,
            MDATOS_OFERTAS, MDATOS_ACTIVAS, MDATOS_HECHAS,
            MISION_ID, MISION_TIPO, MISION_CANT, MISION_DIFF, MISION_EMER, MISION_XP, MISION_HEARTS,
            MISION_PREMIO, MISION_PREMIO_CANT, MISION_DADOR, MISION_DESTINO, MISION_DADOR_N, MISION_DESTINO_N, MISION_VENCE,
            MISIONES_COMMAND,
            RPG_PEEK, RPG_CLASE, RPG_HAS_ORDER, RPGD_LEVEL, RPGD_XP, RPGD_NODES, RPGD_SOLDIER, RPGD_ORDER,
            RPGSKILLS_POINTS_FOR, RPGSKILLS_SPENT,
            RUTINA_ANIMO, LIFE_EMOTE, LIFE_GESTURE, LIFE_SAY, COUPLE_TOGETHER,
            ACTIONS_RUN, REPLIES_ANSWER,
            DIRECTOR_STOP, DIRECTOR_ORDEN, LOCALES_SALIR_FORCED, ZOOVISIT_CTOR, JOBS_FISH, STROLL_OF,
            HOME_CARE, HOME_CUDDLE, CMDS_GOTO_CTOR, ENCOUNTER_KIND_VALUE_OF, ENCOUNTER_CTOR);

    public static final Set<HeartsteadCapability> DECLARED_CAPABILITIES = declaredCapabilities();

    private static Set<HeartsteadCapability> declaredCapabilities() {
        EnumSet<HeartsteadCapability> declared = EnumSet.noneOf(HeartsteadCapability.class);
        for (Member member : MANIFEST) {
            if (member.capability != null) {
                declared.add(member.capability);
            }
        }
        return Collections.unmodifiableSet(declared);
    }

    public static final class Resolution {
        private final HeartsteadStatus status;
        private final Set<HeartsteadCapability> capabilities;
        @Nullable
        private final String variant;
        private final Map<Member, MethodHandle> resolved;
        private final List<String> unresolved;

        private Resolution(HeartsteadStatus status, Set<HeartsteadCapability> capabilities,
                           @Nullable String variant, Map<Member, MethodHandle> resolved,
                           List<String> unresolved) {
            this.status = status;
            this.capabilities = capabilities;
            this.variant = variant;
            this.resolved = resolved;
            this.unresolved = List.copyOf(unresolved);
        }

        public HeartsteadStatus status() {
            return status;
        }

        public Set<HeartsteadCapability> capabilities() {
            return capabilities;
        }

        @Nullable
        public String variant() {
            return variant;
        }

        public List<String> unresolved() {
            return unresolved;
        }

        public MethodHandle handle(Member member) {
            MethodHandle h = resolved.get(member);
            return h != null ? h : MethodHandles.empty(member.erasedType());
        }

        public boolean has(Member member) {
            return resolved.containsKey(member);
        }

        public boolean has(HeartsteadCapability capability) {
            return capabilities.contains(capability);
        }
    }

    public static Resolution absent() {
        return new Resolution(HeartsteadStatus.ABSENT, Set.of(), null, Map.of(), List.of());
    }

    public static Resolution resolveAgainst(ClassLoader loader) {
        if (loadOrNull(loader, PACKAGE + PROBE_CLASS) == null) {
            return absent();
        }
        Map<Member, MethodHandle> resolved = new IdentityHashMap<>();
        List<String> unresolved = new ArrayList<>();
        MethodHandles.Lookup lookup = MethodHandles.lookup();
        Map<String, OwnerMembers> ownerCache = new HashMap<>();

        for (Member member : MANIFEST) {
            OwnerMembers owner = ownerMembersOf(loader, ownerCache, member.ownerRelative);
            MethodHandle handle = switch (member.kind) {
                case CTOR -> bindConstructor(lookup, owner, member);
                case METHOD_STATIC, METHOD_VIRTUAL -> bindMethod(lookup, owner, member);
                case FIELD_STATIC_GET, FIELD_VIRTUAL_GET -> bindFieldGetter(lookup, owner, member);
            };
            if (handle == null) {
                unresolved.add(member + " (" + owner.failure() + ")");
            } else {
                resolved.put(member, handle);
            }
        }

        EnumSet<HeartsteadCapability> bound = EnumSet.copyOf(DECLARED_CAPABILITIES);
        boolean coreMissing = false;
        for (Member member : MANIFEST) {
            if (!resolved.containsKey(member)) {
                if (member.capability == null) {
                    coreMissing = true;
                } else {
                    bound.remove(member.capability);
                }
            }
        }

        HeartsteadStatus status;
        if (coreMissing || bound.isEmpty()) {
            status = HeartsteadStatus.INCOMPATIBLE;
        } else if (bound.size() == DECLARED_CAPABILITIES.size()) {
            status = HeartsteadStatus.FULL;
        } else {
            status = HeartsteadStatus.PARTIAL;
        }

        OwnerMembers lifeOwner = ownerCache.get(VARIANT_PROBE_OWNER);
        String variant = probeVariant(lifeOwner == null ? null : lifeOwner.methods());
        return new Resolution(status, Collections.unmodifiableSet(bound), variant, resolved, unresolved);
    }

    private record OwnerMembers(Method[] methods, Field[] fields, Constructor<?>[] ctors, @Nullable String failure) {
        static OwnerMembers failed(String failure) {
            return new OwnerMembers(new Method[0], new Field[0], new Constructor[0], failure);
        }

        @Override
        public String failure() {
            return failure == null ? "no matching member" : failure;
        }
    }

    private static OwnerMembers ownerMembersOf(ClassLoader loader, Map<String, OwnerMembers> cache, String ownerRel) {
        return cache.computeIfAbsent(ownerRel, rel -> {
            Class<?> cls = loadOrNull(loader, PACKAGE + rel);
            if (cls == null) {
                return OwnerMembers.failed("class not found");
            }
            try {
                return new OwnerMembers(cls.getDeclaredMethods(), cls.getDeclaredFields(),
                        cls.getDeclaredConstructors(), null);
            } catch (Throwable t) {
                return OwnerMembers.failed(t.getClass().getSimpleName());
            }
        });
    }

    @Nullable
    private static MethodHandle bindMethod(MethodHandles.Lookup lookup, OwnerMembers owner, Member member) {
        MethodHandle primary = bindMethodByName(lookup, owner, member, member.name);
        if (primary != null || member.fallbackName == null) {
            return primary;
        }
        return bindMethodByName(lookup, owner, member, member.fallbackName);
    }

    @Nullable
    private static MethodHandle bindMethodByName(MethodHandles.Lookup lookup, OwnerMembers owner,
                                                 Member member, String targetName) {
        boolean wantStatic = member.kind == Kind.METHOD_STATIC;
        for (Method candidate : owner.methods()) {
            if (!candidate.getName().equals(targetName)
                    || candidate.getParameterCount() != member.arity
                    || Modifier.isStatic(candidate.getModifiers()) != wantStatic) {
                continue;
            }
            if (member == LIFE_GESTURE && candidate.getParameterTypes()[1] == int.class) {
                continue;
            }
            if (member.exactParams != null && !matchesExactParams(candidate.getParameterTypes(), member.exactParams)) {
                continue;
            }
            try {
                candidate.setAccessible(true);
                return lookup.unreflect(candidate).asFixedArity().asType(member.erasedType());
            } catch (Throwable t) {
                return null;
            }
        }
        return null;
    }

    private static boolean matchesExactParams(Class<?>[] actual, Class<?>[] expected) {
        if (actual.length != expected.length) {
            return false;
        }
        for (int i = 0; i < expected.length; i++) {
            if (expected[i] != null && !actual[i].equals(expected[i])) {
                return false;
            }
        }
        return true;
    }

    @Nullable
    private static MethodHandle bindFieldGetter(MethodHandles.Lookup lookup, OwnerMembers owner, Member member) {
        boolean wantStatic = member.kind == Kind.FIELD_STATIC_GET;
        for (Field field : owner.fields()) {
            if (!field.getName().equals(member.name) || Modifier.isStatic(field.getModifiers()) != wantStatic) {
                continue;
            }
            try {
                field.setAccessible(true);
                return lookup.unreflectGetter(field).asType(member.erasedType());
            } catch (Throwable t) {
                return null;
            }
        }
        return null;
    }

    @Nullable
    private static MethodHandle bindConstructor(MethodHandles.Lookup lookup, OwnerMembers owner, Member member) {
        for (Constructor<?> ctor : owner.ctors()) {
            if (ctor.getParameterCount() != member.arity) {
                continue;
            }
            try {
                ctor.setAccessible(true);
                return lookup.unreflectConstructor(ctor).asFixedArity().asType(member.erasedType());
            } catch (Throwable t) {
                return null;
            }
        }
        return null;
    }

    @Nullable
    private static String probeVariant(@Nullable Method[] methods) {
        if (methods == null) {
            return null;
        }
        for (Method m : methods) {
            if (VARIANT_PROBE_METHOD.equals(m.getName()) && m.getParameterCount() == 3) {
                try {
                    String name = m.getParameterTypes()[0].getName();
                    int idx = name.indexOf(".entity.");
                    return idx > 0 ? name.substring(0, idx) : name;
                } catch (Throwable ignored) {
                    return null;
                }
            }
        }
        return null;
    }

    @Nullable
    private static Class<?> loadOrNull(ClassLoader loader, String name) {
        try {
            return Class.forName(name, false, loader);
        } catch (Throwable t) {
            return null;
        }
    }

    private HeartsteadBinding() {
    }
}
