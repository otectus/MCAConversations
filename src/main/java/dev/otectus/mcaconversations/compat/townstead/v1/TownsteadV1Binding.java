package dev.otectus.mcaconversations.compat.townstead.v1;

import dev.otectus.mcaconversations.compat.TownsteadCapability;
import dev.otectus.mcaconversations.compat.TownsteadStatus;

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
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Resolves Townstead's <em>public, versioned</em> integration surface ({@code api.v1}, Townstead
 * 0.8.0 and later) at runtime, by name, into cached method handles (plan "Adapter and state
 * implementation").
 *
 * <h2>What this binds, and what it never touches</h2>
 *
 * <p>Only {@code com.aetherianartificer.townstead.api.v1} interfaces and their record accessors, plus
 * the one documented constant {@code Cursor.START}. Nothing under {@code api.impl.v1}, no private
 * state and no Townstead internal — with exactly one isolated exception, {@link #FALLBACK_OWNERS}:
 * the v1 facade (0.8.0 to 0.8.2) has no Persona, story, costume or by-UUID Persona lookup, so the
 * ownership capabilities ({@link TownsteadCapability#STORY_POLICY} through
 * {@link TownsteadCapability#PERSONA_REGISTRY}) bind public read methods of those classes by exact
 * signature, as the plan allows for a temporary fallback: static methods, plus the one instance read
 * {@code PersonaInstances.isPersona(UUID)} on the instance {@code PersonaInstances.get(MinecraftServer)}
 * returns. A record's canonical constructor is not part of Townstead's contract, so the one
 * constructor bound ({@code ReactionCause}, which has no tag-carrying factory in revision 2) is
 * isolated to {@link #REACTION_CAUSE_CTOR}, probed by exact parameter list, and replaced by the
 * {@code ReactionCause.context} factory when it is missing.
 *
 * <h2>Why the API names are still strings</h2>
 *
 * <p>The v1 surface names no MCA type, so it could be compiled against — but Conversations ships one
 * jar for installs with no Townstead at all and for the 0.7.x line that has no {@code api.v1}, and
 * {@code NoTownsteadStaticLinkTest} forbids any Townstead reference in our bytecode. Names are dotted
 * literals; parameter types are compared by name, so no Townstead class enters our constant pool.
 *
 * <h2>Contract</h2>
 *
 * <p>Generation (API version) and revision are probed once. Generation 1 is the only one supported;
 * any other is an {@link TownsteadStatus#INCOMPATIBLE} resolution with a precise reason, never a call
 * into an unknown contract and never a fall-back onto the legacy adapter. A supported revision is not
 * proof that every capability is present: each capability binds only when every member it declares
 * resolves. Resolution never throws.
 *
 * @see dev.otectus.mcaconversations.compat.townstead.TownsteadBinding the legacy (0.7.x) manifest
 */
public final class TownsteadV1Binding {

    /** The v1 package root, dotted on purpose (see the class javadoc). */
    static final String ROOT = "com.aetherianartificer.townstead.api.v1.";
    /** Townstead's own package root, for the {@link #FALLBACK_OWNERS} only. */
    static final String TOWNSTEAD = "com.aetherianartificer.townstead.";
    /** The class whose presence means this Townstead publishes API v1. */
    public static final String ENTRY = ROOT + "TownsteadApiV1";

    /** The only API generation this build speaks. */
    public static final int SUPPORTED_GENERATION = 1;
    /** The revision this manifest was verified against (Townstead 0.8.0). Newer revisions only add. */
    public static final int VERIFIED_REVISION = 2;

    /** Internal Townstead classes the {@link TownsteadCapability#STORY_POLICY} fallback binds. */
    public static final List<String> FALLBACK_OWNERS = List.of("persona.PersonaVoice", "persona.PersonaNameMask",
            "story.StoryService", "replace.WildCostume", "profession.career.CareerTreeOpener",
            "persona.PersonaInstances");

    enum Kind { FACADE, ACCESSOR, STATIC, CTOR, FIELD, TYPE }

    /** One thing this adapter reads or calls. Identity-compared. */
    public static final class Member {
        final Kind kind;
        /** Relative to {@link #ROOT}, or to {@link #TOWNSTEAD} for a fallback owner. */
        final String owner;
        final String name;
        final Class<?> returnType;
        /** Parameter type names: JDK and Minecraft fully qualified, Townstead ones prefixed {@code v1:}. */
        final List<String> parameters;
        @Nullable
        final TownsteadCapability capability;
        final boolean fallback;
        /** For a fallback whose result is itself a Townstead type: that exact class, relative to {@link #TOWNSTEAD}. */
        @Nullable
        final String returnOwner;

        private Member(Kind kind, String owner, String name, Class<?> returnType, List<String> parameters,
                       @Nullable TownsteadCapability capability, boolean fallback) {
            this(kind, owner, name, returnType, parameters, capability, fallback, null);
        }

        private Member(Kind kind, String owner, String name, Class<?> returnType, List<String> parameters,
                       @Nullable TownsteadCapability capability, boolean fallback, @Nullable String returnOwner) {
            this.kind = kind;
            this.owner = owner;
            this.name = name;
            this.returnType = returnType;
            this.parameters = List.copyOf(parameters);
            this.capability = capability;
            this.fallback = fallback;
            this.returnOwner = returnOwner;
        }

        @Nullable
        public TownsteadCapability capability() {
            return capability;
        }

        String ownerClassName() {
            return (fallback ? TOWNSTEAD : ROOT) + owner;
        }

        MethodType erasedType() {
            int params = switch (kind) {
                case FACADE, ACCESSOR -> parameters.size() + 1;
                case STATIC, CTOR -> parameters.size();
                case FIELD, TYPE -> 0;
            };
            return MethodType.methodType(returnType, Collections.nCopies(params, Object.class));
        }

        @Override
        public String toString() {
            return switch (kind) {
                case TYPE -> owner;
                case FIELD -> owner + "." + name;
                case CTOR -> owner + "#<init>" + parameters;
                default -> owner + "#" + name + parameters;
            };
        }
    }

    private static final List<Member> ALL = new ArrayList<>();

    private static Member add(Member member) {
        ALL.add(member);
        return member;
    }

    private static Member facade(String owner, String name, Class<?> ret, @Nullable TownsteadCapability cap,
                                 String... params) {
        return add(new Member(Kind.FACADE, owner, name, ret, List.of(params), cap, false));
    }

    private static Member get(String owner, String name, Class<?> ret, TownsteadCapability cap) {
        return add(new Member(Kind.ACCESSOR, owner, name, ret, List.of(), cap, false));
    }

    private static Member statik(String owner, String name, Class<?> ret, TownsteadCapability cap, String... params) {
        return add(new Member(Kind.STATIC, owner, name, ret, List.of(params), cap, false));
    }

    private static Member fallback(String owner, String name, TownsteadCapability cap, String... params) {
        return add(new Member(Kind.STATIC, owner, name, Object.class, List.of(params), cap, true));
    }

    /** A fallback with a primitive return, so a wrong return shape fails to bind instead of mis-reading. */
    private static Member fallbackBoolean(String owner, String name, TownsteadCapability cap, String... params) {
        return add(new Member(Kind.STATIC, owner, name, boolean.class, List.of(params), cap, true));
    }

    /** An exact-signature internal static whose result must be exactly {@code returnOwner}. */
    private static Member fallbackReturning(String owner, String name, String returnOwner, TownsteadCapability cap,
                                            String... params) {
        return add(new Member(Kind.STATIC, owner, name, Object.class, List.of(params), cap, true, returnOwner));
    }

    /** An exact-signature internal instance method returning {@code boolean}. */
    private static Member fallbackInstanceBoolean(String owner, String name, TownsteadCapability cap,
                                                  String... params) {
        return add(new Member(Kind.FACADE, owner, name, boolean.class, List.of(params), cap, true));
    }

    private static Member type(String owner, TownsteadCapability cap) {
        return add(new Member(Kind.TYPE, owner, "", Object.class, List.of(), cap, false));
    }

    // Parameter type names, so a typo is a compile error rather than a silent miss.
    private static final String ENTITY = "net.minecraft.world.entity.Entity";
    private static final String LIVING = "net.minecraft.world.entity.LivingEntity";
    private static final String PLAYER = "net.minecraft.server.level.ServerPlayer";
    private static final String SERVER = "net.minecraft.server.MinecraftServer";
    private static final String LEVEL = "net.minecraft.server.level.ServerLevel";
    private static final String POS = "net.minecraft.core.BlockPos";
    private static final String RL = "net.minecraft.resources.ResourceLocation";
    private static final String STRING = "java.lang.String";
    private static final String UUID_T = "java.util.UUID";
    private static final String V_VILLAGE_ID = "v1:model.VillageId";
    /**
     * MCA's villager class, whose package root differs by build ({@code forge.net.conczin.mca.entity}
     * on Forge, {@code net.conczin.mca.entity} on NeoForge, older roots on older builds). Matched by
     * its {@code .entity.VillagerEntityMCA} suffix; a caller must pass only an entity MCA recognises.
     */
    static final String MCA_VILLAGER = "mca:villager";

    private static final TownsteadCapability VILLAGER = TownsteadCapability.READ_VILLAGER;
    private static final TownsteadCapability NEEDS = TownsteadCapability.READ_NEEDS;
    private static final TownsteadCapability LEVELS = TownsteadCapability.READ_DYNAMIC_NEEDS;
    private static final TownsteadCapability SCHEDULE = TownsteadCapability.READ_SCHEDULE;
    private static final TownsteadCapability CALENDAR = TownsteadCapability.READ_CALENDAR;
    private static final TownsteadCapability BUILDING = TownsteadCapability.READ_BUILDING;
    private static final TownsteadCapability ROOT_CAP = TownsteadCapability.READ_ROOT;
    private static final TownsteadCapability PERSONALITY = TownsteadCapability.READ_PERSONALITY;
    private static final TownsteadCapability SKILLS = TownsteadCapability.READ_SKILLS;
    private static final TownsteadCapability SPIRIT = TownsteadCapability.READ_SPIRIT;
    private static final TownsteadCapability TAGS = TownsteadCapability.READ_CONTEXT_TAGS;
    private static final TownsteadCapability VIEWER_TAGS = TownsteadCapability.VIEWER_CONTEXT_TAGS;
    private static final TownsteadCapability REACT = TownsteadCapability.FIRE_REACTION;
    private static final TownsteadCapability HEARTS = TownsteadCapability.MARK_HEART_CHANGE;
    private static final TownsteadCapability DIALOGUE = TownsteadCapability.TRACK_DIALOGUE;
    private static final TownsteadCapability LOCK = TownsteadCapability.REACTION_LOCK;
    private static final TownsteadCapability SETTINGS = TownsteadCapability.READ_SETTINGS;
    private static final TownsteadCapability CAREER = TownsteadCapability.READ_CAREER;
    private static final TownsteadCapability WORK = TownsteadCapability.READ_WORK;
    private static final TownsteadCapability HANGOUTS = TownsteadCapability.READ_HANGOUTS;
    private static final TownsteadCapability VILLAGE = TownsteadCapability.READ_VILLAGE;
    private static final TownsteadCapability POLITICS = TownsteadCapability.READ_POLITICS;
    private static final TownsteadCapability CHRONICLES = TownsteadCapability.READ_CHRONICLES;
    private static final TownsteadCapability PUBLISH = TownsteadCapability.PUBLISH_CHRONICLE;
    private static final TownsteadCapability EVENTS = TownsteadCapability.EVENTS;
    private static final TownsteadCapability STORY = TownsteadCapability.STORY_POLICY;

    // ---------------------------------------------------------------------------------------------
    // The manifest. Verified member by member against townstead-0.8.0-1.20.1.jar by
    // TownsteadApiV1ProbeTest. Core members (capability null) are the facade accessors without
    // which nothing can be asked at all.
    // ---------------------------------------------------------------------------------------------

    // --- core: the entry point's facades (revision 1)
    public static final Member API_VERSION = facade("TownsteadApiV1", "getApiVersion", int.class, null);
    public static final Member API_REVISION = facade("TownsteadApiV1", "getApiRevision", int.class, null);
    public static final Member API_MOD_VERSION = facade("TownsteadApiV1", "getModVersion", Object.class, null);
    public static final Member API_VILLAGERS = facade("TownsteadApiV1", "villagers", Object.class, null);
    public static final Member API_VILLAGES = facade("TownsteadApiV1", "villages", Object.class, null);
    public static final Member API_PROFESSIONS = facade("TownsteadApiV1", "professions", Object.class, null);
    public static final Member API_CALENDAR = facade("TownsteadApiV1", "calendar", Object.class, null);
    public static final Member API_SOCIAL = facade("TownsteadApiV1", "social", Object.class, null);
    public static final Member API_CHRONICLES = facade("TownsteadApiV1", "chronicles", Object.class, null);
    public static final Member API_EVENTS = facade("TownsteadApiV1", "events", Object.class, null);
    public static final Member API_WORK = facade("TownsteadApiV1", "work", Object.class, null);
    public static final Member API_HANGOUTS = facade("TownsteadApiV1", "hangouts", Object.class, null);
    public static final Member API_REGISTRIES = facade("TownsteadApiV1", "registries", Object.class, null);
    // revision 2
    public static final Member API_POLITICS = facade("TownsteadApiV1", "politics", Object.class, POLITICS);
    public static final Member API_SETTINGS = facade("TownsteadApiV1", "settings", Object.class, SETTINGS);

    // --- READ_VILLAGER
    public static final Member VILLAGERS_SNAPSHOT = facade("VillagersApi", "snapshot", Object.class, VILLAGER, ENTITY);
    public static final Member V_UUID = get("model.VillagerSnapshot", "uuid", Object.class, VILLAGER);
    public static final Member V_NAME = get("model.VillagerSnapshot", "name", Object.class, VILLAGER);
    public static final Member V_ENTITY_TYPE = get("model.VillagerSnapshot", "entityType", Object.class, VILLAGER);
    public static final Member V_HOME = get("model.VillagerSnapshot", "homeVillage", Object.class, VILLAGER);
    public static final Member V_ROOT_ID = get("model.VillagerSnapshot", "rootId", Object.class, VILLAGER);
    public static final Member V_PERSONALITY_ID = get("model.VillagerSnapshot", "personalityId", Object.class, VILLAGER);
    public static final Member V_LIFE_STAGE = get("model.VillagerSnapshot", "lifeStage", Object.class, VILLAGER);
    public static final Member V_AGE_DAYS = get("model.VillagerSnapshot", "biologicalAgeDays", long.class, VILLAGER);
    public static final Member V_AGE_YEARS = get("model.VillagerSnapshot", "apparentAgeYears", int.class, VILLAGER);
    public static final Member V_IMMORTAL = get("model.VillagerSnapshot", "immortal", boolean.class, VILLAGER);
    public static final Member V_AGELESS = get("model.VillagerSnapshot", "ageless", boolean.class, VILLAGER);
    public static final Member V_SENIOR = get("model.VillagerSnapshot", "senior", boolean.class, VILLAGER);
    public static final Member V_FERTILITY = get("model.VillagerSnapshot", "fertility", float.class, VILLAGER);
    public static final Member V_PROFESSION_ID = get("model.VillagerSnapshot", "professionId", Object.class, VILLAGER);
    public static final Member V_PROFESSION_TIER = get("model.VillagerSnapshot", "professionTier", int.class, VILLAGER);
    public static final Member V_PROFESSION_XP = get("model.VillagerSnapshot", "professionXp", int.class, VILLAGER);
    public static final Member V_CARRIED = get("model.VillagerSnapshot", "carriedVariants", Object.class, VILLAGER);
    public static final Member V_ALLELES = get("model.VillagerSnapshot", "expressedAlleles", Object.class, VILLAGER);
    public static final Member V_HERITAGE = get("model.VillagerSnapshot", "heritage", Object.class, VILLAGER);

    // --- READ_NEEDS: the classic typed fields; energy is energy, converted to fatigue at the boundary
    public static final Member VILLAGERS_NEEDS = facade("VillagersApi", "needs", Object.class, NEEDS, ENTITY);
    public static final Member V_NEEDS = get("model.VillagerSnapshot", "needs", Object.class, NEEDS);
    public static final Member N_HUNGER = get("model.NeedsSnapshot", "hunger", int.class, NEEDS);
    public static final Member N_SATURATION = get("model.NeedsSnapshot", "saturation", float.class, NEEDS);
    public static final Member N_HUNGER_EXHAUSTION = get("model.NeedsSnapshot", "hungerExhaustion", float.class, NEEDS);
    public static final Member N_THIRST = get("model.NeedsSnapshot", "thirst", int.class, NEEDS);
    public static final Member N_QUENCHED = get("model.NeedsSnapshot", "quenched", int.class, NEEDS);
    public static final Member N_THIRST_EXHAUSTION = get("model.NeedsSnapshot", "thirstExhaustion", float.class, NEEDS);
    public static final Member N_ENERGY = get("model.NeedsSnapshot", "energy", int.class, NEEDS);
    public static final Member N_COLLAPSED = get("model.NeedsSnapshot", "collapsed", boolean.class, NEEDS);
    public static final Member N_THIRST_SIMULATED = get("model.NeedsSnapshot", "thirstSimulated", boolean.class, NEEDS);

    // --- READ_DYNAMIC_NEEDS
    public static final Member N_LEVELS = get("model.NeedsSnapshot", "levels", Object.class, LEVELS);
    public static final Member NL_ID = get("model.NeedLevel", "needId", Object.class, LEVELS);
    public static final Member NL_VALUE = get("model.NeedLevel", "value", int.class, LEVELS);
    public static final Member NL_MIN = get("model.NeedLevel", "min", int.class, LEVELS);
    public static final Member NL_MAX = get("model.NeedLevel", "max", int.class, LEVELS);
    public static final Member NL_NEUTRAL = get("model.NeedLevel", "neutral", int.class, LEVELS);
    public static final Member NL_BAND = get("model.NeedLevel", "band", Object.class, LEVELS);
    public static final Member NL_CRISIS = get("model.NeedLevel", "crisis", boolean.class, LEVELS);
    public static final Member NL_ENABLED = get("model.NeedLevel", "enabled", boolean.class, LEVELS);

    // --- READ_SCHEDULE
    public static final Member V_SCHEDULE = get("model.VillagerSnapshot", "schedule", Object.class, SCHEDULE);
    public static final Member S_MODE = get("model.ScheduleSnapshot", "mode", Object.class, SCHEDULE);
    public static final Member S_TEMPLATE_ID = get("model.ScheduleSnapshot", "templateId", Object.class, SCHEDULE);
    public static final Member S_CUSTOM = get("model.ScheduleSnapshot", "customShifts", boolean.class, SCHEDULE);
    public static final Member S_NON_DEFAULT = get("model.ScheduleSnapshot", "nonDefaultCustomShifts", boolean.class, SCHEDULE);
    public static final Member S_TICK_HOUR = get("model.ScheduleSnapshot", "currentTickHour", int.class, SCHEDULE);
    public static final Member S_DISPLAY_HOUR = get("model.ScheduleSnapshot", "currentDisplayHour", int.class, SCHEDULE);
    public static final Member S_ORDINAL = get("model.ScheduleSnapshot", "currentShiftOrdinal", int.class, SCHEDULE);
    public static final Member S_ACTIVITY = get("model.ScheduleSnapshot", "currentActivity", Object.class, SCHEDULE);
    public static final Member S_PLANNED = get("model.ScheduleSnapshot", "plannedActivity", Object.class, SCHEDULE);
    public static final Member S_CURRENT_TEMPLATE = get("model.ScheduleSnapshot", "currentTemplateId", Object.class, SCHEDULE);
    public static final Member S_SHIFTS = get("model.ScheduleSnapshot", "shifts", Object.class, SCHEDULE);
    public static final Member S_WEEKDAYS = get("model.ScheduleSnapshot", "weekDayTemplates", Object.class, SCHEDULE);

    // --- READ_CALENDAR
    public static final Member CALENDAR_TODAY = facade("CalendarApi", "today", Object.class, CALENDAR, SERVER);
    public static final Member K_PROFILE = get("model.CalendarSnapshot", "profileId", Object.class, CALENDAR);
    public static final Member K_WORLD_DAY = get("model.CalendarSnapshot", "worldDay", long.class, CALENDAR);
    public static final Member K_EPOCH = get("model.CalendarSnapshot", "epochYearOffset", int.class, CALENDAR);
    public static final Member K_TIME_MODE = get("model.CalendarSnapshot", "timeMode", Object.class, CALENDAR);
    public static final Member K_YEAR = get("model.CalendarSnapshot", "year", int.class, CALENDAR);
    public static final Member K_MONTH = get("model.CalendarSnapshot", "month", int.class, CALENDAR);
    public static final Member K_DAY = get("model.CalendarSnapshot", "day", int.class, CALENDAR);
    public static final Member K_DAY_OF_YEAR = get("model.CalendarSnapshot", "dayOfYear", int.class, CALENDAR);
    public static final Member K_DAY_OF_WEEK = get("model.CalendarSnapshot", "dayOfWeek", int.class, CALENDAR);
    public static final Member K_SEASON = get("model.CalendarSnapshot", "season", Object.class, CALENDAR);

    // --- READ_BUILDING
    public static final Member VILLAGES_BUILDING_AT = facade("VillagesApi", "buildingAt", Object.class, BUILDING, LEVEL, POS);
    public static final Member B_VILLAGE = get("model.BuildingSnapshot", "village", Object.class, BUILDING);
    public static final Member B_ID = get("model.BuildingSnapshot", "id", int.class, BUILDING);
    public static final Member B_TYPE = get("model.BuildingSnapshot", "type", Object.class, BUILDING);
    public static final Member B_SIZE = get("model.BuildingSnapshot", "size", int.class, BUILDING);
    public static final Member B_CENTER = get("model.BuildingSnapshot", "center", Object.class, BUILDING);
    public static final Member B_MIN = get("model.BuildingSnapshot", "min", Object.class, BUILDING);
    public static final Member B_MAX = get("model.BuildingSnapshot", "max", Object.class, BUILDING);
    public static final Member VID_DIMENSION = get("model.VillageId", "dimension", Object.class, BUILDING);
    public static final Member VID_ID = get("model.VillageId", "villageId", int.class, BUILDING);

    // --- READ_ROOT
    public static final Member SOCIAL_ROOT = facade("SocialApi", "root", Object.class, ROOT_CAP, RL);
    public static final Member R_ID = get("model.RootSnapshot", "id", Object.class, ROOT_CAP);
    public static final Member R_DISPLAY = get("model.RootSnapshot", "displayName", Object.class, ROOT_CAP);
    public static final Member R_SPECIES = get("model.RootSnapshot", "species", Object.class, ROOT_CAP);
    public static final Member R_ANCESTRY = get("model.RootSnapshot", "ancestry", Object.class, ROOT_CAP);
    public static final Member R_LINEAGE = get("model.RootSnapshot", "lineage", Object.class, ROOT_CAP);
    public static final Member R_EFFECTIVE = get("model.RootSnapshot", "effectiveSpecies", Object.class, ROOT_CAP);
    public static final Member R_GENES = get("model.RootSnapshot", "defaultGenes", Object.class, ROOT_CAP);
    public static final Member R_STAGES = get("model.RootSnapshot", "lifeStages", Object.class, ROOT_CAP);
    public static final Member LS_ID = get("model.RootSnapshot$LifeStageInfo", "id", Object.class, ROOT_CAP);
    public static final Member LS_LABEL = get("model.RootSnapshot$LifeStageInfo", "label", Object.class, ROOT_CAP);
    public static final Member LS_DAYS = get("model.RootSnapshot$LifeStageInfo", "days", int.class, ROOT_CAP);
    public static final Member LS_SCALE = get("model.RootSnapshot$LifeStageInfo", "scale", float.class, ROOT_CAP);
    public static final Member LS_PRESENTS = get("model.RootSnapshot$LifeStageInfo", "presentsAs", Object.class, ROOT_CAP);
    public static final Member LS_START = get("model.RootSnapshot$LifeStageInfo", "narrativeStart", float.class, ROOT_CAP);
    public static final Member LS_END = get("model.RootSnapshot$LifeStageInfo", "narrativeEnd", float.class, ROOT_CAP);

    // --- READ_PERSONALITY
    public static final Member SOCIAL_PERSONALITY = facade("SocialApi", "personality", Object.class, PERSONALITY, STRING);
    public static final Member P_ID = get("model.PersonalitySnapshot", "id", Object.class, PERSONALITY);
    public static final Member P_BASE = get("model.PersonalitySnapshot", "baseTemperament", Object.class, PERSONALITY);
    public static final Member P_DISPLAY = get("model.PersonalitySnapshot", "displayName", Object.class, PERSONALITY);
    public static final Member P_DESCRIPTION = get("model.PersonalitySnapshot", "description", Object.class, PERSONALITY);

    // --- READ_SKILLS: reads only. awardXp, learnSkill and forgetSkill are never bound.
    public static final Member PROF_LEARNED = facade("ProfessionsApi", "learnedSkills", Object.class, SKILLS, ENTITY);
    public static final Member PROF_HAS_SKILL = facade("ProfessionsApi", "hasSkill", boolean.class, SKILLS, ENTITY, RL);

    // --- READ_SPIRIT. A VillageId is never constructed: it is taken from Townstead's own snapshot.
    public static final Member VILLAGES_BY_INT = facade("VillagesApi", "village", Object.class, SPIRIT, LEVEL, "int");
    public static final Member VS_ID = get("model.VillageSnapshot", "id", Object.class, SPIRIT);
    public static final Member VILLAGES_SPIRIT = facade("VillagesApi", "spirit", Object.class, SPIRIT, SERVER, V_VILLAGE_ID);
    public static final Member VILLAGES_KNOWN_SPIRIT = facade("VillagesApi", "isKnownSpirit", boolean.class, SPIRIT, STRING);
    public static final Member VILLAGES_TIER_THRESHOLDS = facade("VillagesApi", "spiritTierThresholds", Object.class, SPIRIT);
    public static final Member SP_PER = get("model.SpiritSnapshot", "perSpirit", Object.class, SPIRIT);
    public static final Member SP_TOTAL = get("model.SpiritSnapshot", "total", int.class, SPIRIT);
    public static final Member SP_CONTRIBUTING = get("model.SpiritSnapshot", "contributingBuildings", int.class, SPIRIT);
    public static final Member SP_CLASSIFICATION = get("model.SpiritSnapshot", "classification", Object.class, SPIRIT);
    public static final Member SP_TIER = get("model.SpiritSnapshot", "tierIndex", int.class, SPIRIT);
    public static final Member SP_PRIMARY = get("model.SpiritSnapshot", "primarySpiritId", Object.class, SPIRIT);
    public static final Member SP_SECONDARY = get("model.SpiritSnapshot", "secondarySpiritId", Object.class, SPIRIT);
    public static final Member SP_LABEL = get("model.SpiritSnapshot", "label", Object.class, SPIRIT);

    // --- READ_CONTEXT_TAGS and VIEWER_CONTEXT_TAGS (exact overloads: arity tells them apart)
    public static final Member SOCIAL_TAGS = facade("SocialApi", "contextTags", Object.class, TAGS, LEVEL, LIVING);
    public static final Member SOCIAL_VIEWER_TAGS =
            facade("SocialApi", "contextTags", Object.class, VIEWER_TAGS, LEVEL, LIVING, PLAYER);

    // --- FIRE_REACTION
    public static final Member SOCIAL_FIRE = facade("SocialApi", "fireReaction", boolean.class, REACT,
            LEVEL, LIVING, RL, "v1:model.ReactionCause");
    public static final Member SOCIAL_PLAYABLE = facade("SocialApi", "reactionsPlayable", boolean.class, REACT);
    /**
     * The one constructor bound, isolated here: {@code ReactionCause(String, Optional<ServerPlayer>,
     * Optional<BlockPos>, Set<String>)}. Revision 2 has no factory that carries custom tags, and a
     * reaction's {@code required_tags} are matched against exactly that set. Optional: without it,
     * {@link #REACTION_CAUSE_CONTEXT} is used and tag-gated reactions decline.
     */
    public static final Member REACTION_CAUSE_CTOR = add(new Member(Kind.CTOR, "model.ReactionCause", "<init>",
            Object.class, List.of(STRING, "java.util.Optional", "java.util.Optional", "java.util.Set"), null, false));
    public static final Member REACTION_CAUSE_CONTEXT =
            statik("model.ReactionCause", "context", Object.class, REACT, PLAYER);

    // --- MARK_HEART_CHANGE, TRACK_DIALOGUE, REACTION_LOCK
    public static final Member SOCIAL_HEARTS = facade("SocialApi", "noteHeartChange", void.class, HEARTS, LIVING, "int");
    public static final Member SOCIAL_OPENED = facade("SocialApi", "dialogueOpened", void.class, DIALOGUE, LIVING, PLAYER);
    public static final Member SOCIAL_CLOSED = facade("SocialApi", "dialogueClosed", void.class, DIALOGUE, LIVING, PLAYER);
    public static final Member SOCIAL_LOCKED = facade("SocialApi", "reactionLocked", boolean.class, LOCK, LIVING);

    // --- READ_SETTINGS (revision 2)
    public static final Member SET_SYSTEMS = facade("SettingsApi", "systems", Object.class, SETTINGS);
    public static final Member SET_SYSTEM_ENABLED = facade("SettingsApi", "systemEnabled", boolean.class, SETTINGS, STRING);
    public static final Member SET_FLAG = facade("SettingsApi", "flag", boolean.class, SETTINGS, STRING, "boolean");

    // --- READ_CAREER
    public static final Member PROF_CAREER = facade("ProfessionsApi", "career", Object.class, CAREER, ENTITY);
    public static final Member PROF_PROFESSION = facade("ProfessionsApi", "profession", Object.class, CAREER, STRING);
    public static final Member PROF_PROGRESS = facade("ProfessionsApi", "progress", Object.class, CAREER, ENTITY, STRING);
    public static final Member C_VOCATION = get("model.CareerSnapshot", "primaryVocation", Object.class, CAREER);
    public static final Member C_HISTORY = get("model.CareerSnapshot", "careerHistory", Object.class, CAREER);
    public static final Member C_ACQUIRED = get("model.CareerSnapshot", "acquiredCareers", Object.class, CAREER);
    public static final Member C_SKILLS = get("model.CareerSnapshot", "learnedSkills", Object.class, CAREER);
    public static final Member C_ACTIVE = get("model.CareerSnapshot", "activeBySkillGroup", Object.class, CAREER);
    public static final Member PS_DISPLAY = get("model.ProfessionSnapshot", "displayName", Object.class, CAREER);
    public static final Member PS_TRACK = get("model.ProfessionSnapshot", "track", Object.class, CAREER);
    public static final Member PS_LEVEL_NAMES = get("model.ProfessionSnapshot", "levelNames", Object.class, CAREER);
    public static final Member PS_HIDDEN = get("model.ProfessionSnapshot", "hidden", boolean.class, CAREER);
    public static final Member PP_XP = get("model.ProfessionProgressSnapshot", "xp", int.class, CAREER);
    public static final Member PP_TIER = get("model.ProfessionProgressSnapshot", "tier", int.class, CAREER);
    public static final Member PP_MAX_TIER = get("model.ProfessionProgressSnapshot", "maxTier", int.class, CAREER);
    public static final Member PP_TO_NEXT = get("model.ProfessionProgressSnapshot", "xpToNextTier", int.class, CAREER);

    // --- READ_WORK (read-only: no order editing exists in the API, and none is bound)
    public static final Member WORK_SITES = facade("WorkApi", "worksites", Object.class, WORK, SERVER, V_VILLAGE_ID);
    public static final Member WORK_ORDERS = facade("WorkApi", "orders", Object.class, WORK, SERVER, "long");
    public static final Member WS_ID = get("model.WorksiteSnapshot", "id", long.class, WORK);
    public static final Member WS_NAME = get("model.WorksiteSnapshot", "name", Object.class, WORK);
    public static final Member WS_DRIVER = get("model.WorksiteSnapshot", "driver", Object.class, WORK);
    public static final Member O_PRODUCT_NAME = get("model.OrderSnapshot", "productName", Object.class, WORK);
    public static final Member O_OUTPUT = get("model.OrderSnapshot", "output", Object.class, WORK);
    public static final Member O_KIND = get("model.OrderSnapshot", "kind", Object.class, WORK);
    public static final Member O_MODE = get("model.OrderSnapshot", "mode", Object.class, WORK);
    public static final Member O_TARGET = get("model.OrderSnapshot", "target", int.class, WORK);
    public static final Member O_PAUSED = get("model.OrderSnapshot", "paused", boolean.class, WORK);
    public static final Member O_PROFESSION = get("model.OrderSnapshot", "profession", Object.class, WORK);
    public static final Member O_MIN_RANK = get("model.OrderSnapshot", "minRank", int.class, WORK);
    public static final Member O_VILLAGER = get("model.OrderSnapshot", "villager", Object.class, WORK);

    // --- READ_HANGOUTS
    public static final Member HANGOUT_VISIT = facade("HangoutsApi", "visit", Object.class, HANGOUTS, ENTITY);
    public static final Member HV_VENUE = get("model.HangoutVisitSnapshot", "venue", Object.class, HANGOUTS);
    public static final Member HV_PHASE = get("model.HangoutVisitSnapshot", "phase", Object.class, HANGOUTS);
    public static final Member HV_POSTURE = get("model.HangoutVisitSnapshot", "posture", Object.class, HANGOUTS);
    public static final Member HV_EXIT = get("model.HangoutVisitSnapshot", "exitReason", Object.class, HANGOUTS);

    // --- READ_VILLAGE
    public static final Member VILLAGES_HOME_OF = facade("VillagesApi", "homeOf", Object.class, VILLAGE, ENTITY);
    public static final Member VILLAGES_BY_ID = facade("VillagesApi", "village", Object.class, VILLAGE, SERVER, V_VILLAGE_ID);
    public static final Member VS_NAME = get("model.VillageSnapshot", "name", Object.class, VILLAGE);
    public static final Member VS_RESIDENTS = get("model.VillageSnapshot", "residents", Object.class, VILLAGE);
    public static final Member VS_PLAYER_FOUNDED = get("model.VillageSnapshot", "playerFounded", boolean.class, VILLAGE);
    public static final Member VS_CULTURE = get("model.VillageSnapshot", "culture", Object.class, VILLAGE);
    public static final Member REG_CULTURES = facade("RegistriesApi", "cultureIds", Object.class, VILLAGE);

    // --- READ_POLITICS (revision 2)
    public static final Member POL_FACTION = facade("PoliticsApi", "faction", Object.class, POLITICS, SERVER, V_VILLAGE_ID);
    public static final Member POL_GOVERNANCE = facade("PoliticsApi", "governance", Object.class, POLITICS, SERVER, RL);
    public static final Member F_ID = get("model.FactionSnapshot", "id", Object.class, POLITICS);
    public static final Member F_NAME = get("model.FactionSnapshot", "name", Object.class, POLITICS);
    public static final Member G_FORM = get("model.GovernanceSnapshot", "form", Object.class, POLITICS);
    public static final Member G_PROVIDER = get("model.GovernanceSnapshot", "provider", Object.class, POLITICS);
    public static final Member G_BAND = get("model.GovernanceSnapshot", "band", Object.class, POLITICS);

    // --- READ_CHRONICLES (belief side; truth pages are not read by this build)
    public static final Member CHR_AVAILABLE = facade("ChroniclesApi", "archiveAvailable", boolean.class, CHRONICLES);
    public static final Member CHR_BELIEFS = facade("ChroniclesApi", "beliefs", Object.class, CHRONICLES);
    public static final Member BEL_KNOWN = facade("ChroniclesApi$Beliefs", "knownStories", Object.class, CHRONICLES,
            UUID_T, "v1:model.Cursor", "int");
    public static final Member CURSOR_START = add(new Member(Kind.FIELD, "model.Cursor", "START", Object.class,
            List.of(), CHRONICLES, false));
    public static final Member PAGE_ITEMS = get("model.Page", "items", Object.class, CHRONICLES);
    public static final Member PAGE_HAS_MORE = get("model.Page", "hasMore", boolean.class, CHRONICLES);
    public static final Member PAGE_NEXT = get("model.Page", "next", Object.class, CHRONICLES);
    public static final Member KS_EVENT = get("model.KnownStoryView", "eventId", long.class, CHRONICLES);
    public static final Member KS_ACCOUNT = get("model.KnownStoryView", "accountId", long.class, CHRONICLES);
    public static final Member KS_FIDELITY = get("model.KnownStoryView", "fidelity", float.class, CHRONICLES);
    public static final Member KS_LEARNED = get("model.KnownStoryView", "learnedDay", long.class, CHRONICLES);
    public static final Member KS_CHANNEL = get("model.KnownStoryView", "channel", Object.class, CHRONICLES);
    public static final Member KS_TEMPLATE = get("model.KnownStoryView", "templateId", Object.class, CHRONICLES);
    public static final Member KS_EVENT_DAY = get("model.KnownStoryView", "eventDay", long.class, CHRONICLES);
    public static final Member KS_VILLAGE = get("model.KnownStoryView", "villageId", int.class, CHRONICLES);
    public static final Member KS_MAGNITUDE = get("model.KnownStoryView", "magnitude", float.class, CHRONICLES);
    public static final Member KS_REACH = get("model.KnownStoryView", "reach", Object.class, CHRONICLES);

    // --- PUBLISH_CHRONICLE
    public static final Member CHR_EMIT = facade("ChroniclesApi", "emit", Object.class, PUBLISH,
            LEVEL, LIVING, LIVING, STRING, "float", "java.util.Map");

    // --- EVENTS: the feed itself, and every event type and field this build interprets
    public static final Member EVENTS_SUBSCRIBE = facade("EventsApi", "subscribe", Object.class, EVENTS,
            "java.lang.Class", "java.util.function.Consumer");
    public static final Member SUB_CLOSE = facade("event.Subscription", "close", void.class, EVENTS);

    public static final Member E_TIER = type("event.VillagerTierChangedEvent", EVENTS);
    public static final Member E_TIER_UUID = get("event.VillagerTierChangedEvent", "uuid", Object.class, EVENTS);
    public static final Member E_TIER_WORKER = get("event.VillagerTierChangedEvent", "worker", Object.class, EVENTS);
    public static final Member E_TIER_PROFESSION = get("event.VillagerTierChangedEvent", "professionId", Object.class, EVENTS);
    public static final Member E_TIER_BEFORE = get("event.VillagerTierChangedEvent", "tierBefore", int.class, EVENTS);
    public static final Member E_TIER_AFTER = get("event.VillagerTierChangedEvent", "tierAfter", int.class, EVENTS);

    public static final Member E_PROFESSION = type("event.VillagerProfessionChangedEvent", EVENTS);
    public static final Member E_PROFESSION_UUID = get("event.VillagerProfessionChangedEvent", "uuid", Object.class, EVENTS);
    public static final Member E_PROFESSION_VILLAGER = get("event.VillagerProfessionChangedEvent", "villager", Object.class, EVENTS);
    public static final Member E_PROFESSION_BEFORE = get("event.VillagerProfessionChangedEvent", "professionBefore", Object.class, EVENTS);
    public static final Member E_PROFESSION_AFTER = get("event.VillagerProfessionChangedEvent", "professionAfter", Object.class, EVENTS);

    public static final Member E_SKILL = type("event.VillagerSkillLearnedEvent", EVENTS);
    public static final Member E_SKILL_UUID = get("event.VillagerSkillLearnedEvent", "uuid", Object.class, EVENTS);
    public static final Member E_SKILL_ENTITY = get("event.VillagerSkillLearnedEvent", "entity", Object.class, EVENTS);
    public static final Member E_SKILL_ID = get("event.VillagerSkillLearnedEvent", "skillId", Object.class, EVENTS);
    public static final Member E_SKILL_FORCED = get("event.VillagerSkillLearnedEvent", "forced", boolean.class, EVENTS);

    public static final Member E_FORGOT = type("event.VillagerSkillForgottenEvent", EVENTS);
    public static final Member E_FORGOT_UUID = get("event.VillagerSkillForgottenEvent", "uuid", Object.class, EVENTS);
    public static final Member E_FORGOT_ENTITY = get("event.VillagerSkillForgottenEvent", "entity", Object.class, EVENTS);
    public static final Member E_FORGOT_ID = get("event.VillagerSkillForgottenEvent", "skillId", Object.class, EVENTS);

    public static final Member E_STAGE = type("event.VillagerLifeStageChangedEvent", EVENTS);
    public static final Member E_STAGE_UUID = get("event.VillagerLifeStageChangedEvent", "uuid", Object.class, EVENTS);
    public static final Member E_STAGE_VILLAGER = get("event.VillagerLifeStageChangedEvent", "villager", Object.class, EVENTS);
    public static final Member E_STAGE_BEFORE = get("event.VillagerLifeStageChangedEvent", "stageBefore", Object.class, EVENTS);
    public static final Member E_STAGE_AFTER = get("event.VillagerLifeStageChangedEvent", "stageAfter", Object.class, EVENTS);
    public static final Member E_STAGE_SENIOR = get("event.VillagerLifeStageChangedEvent", "senior", boolean.class, EVENTS);

    public static final Member E_ROOT = type("event.VillagerRootChangedEvent", EVENTS);
    public static final Member E_ROOT_UUID = get("event.VillagerRootChangedEvent", "uuid", Object.class, EVENTS);
    public static final Member E_ROOT_ENTITY = get("event.VillagerRootChangedEvent", "entity", Object.class, EVENTS);
    public static final Member E_ROOT_PLAYER = get("event.VillagerRootChangedEvent", "player", boolean.class, EVENTS);
    public static final Member E_ROOT_BEFORE = get("event.VillagerRootChangedEvent", "rootBefore", Object.class, EVENTS);
    public static final Member E_ROOT_AFTER = get("event.VillagerRootChangedEvent", "rootAfter", Object.class, EVENTS);

    public static final Member E_CRISIS = type("event.VillagerCrisisEvent", EVENTS);
    public static final Member E_CRISIS_UUID = get("event.VillagerCrisisEvent", "uuid", Object.class, EVENTS);
    public static final Member E_CRISIS_VILLAGER = get("event.VillagerCrisisEvent", "villager", Object.class, EVENTS);
    public static final Member E_CRISIS_KIND = get("event.VillagerCrisisEvent", "kind", Object.class, EVENTS);

    public static final Member E_COLLAPSED = type("event.VillagerCollapsedEvent", EVENTS);
    public static final Member E_COLLAPSED_UUID = get("event.VillagerCollapsedEvent", "uuid", Object.class, EVENTS);
    public static final Member E_COLLAPSED_VILLAGER = get("event.VillagerCollapsedEvent", "villager", Object.class, EVENTS);
    public static final Member E_COLLAPSED_ENERGY = get("event.VillagerCollapsedEvent", "energy", int.class, EVENTS);

    public static final Member E_RECOVERED = type("event.VillagerRecoveredEvent", EVENTS);
    public static final Member E_RECOVERED_UUID = get("event.VillagerRecoveredEvent", "uuid", Object.class, EVENTS);
    public static final Member E_RECOVERED_VILLAGER = get("event.VillagerRecoveredEvent", "villager", Object.class, EVENTS);
    public static final Member E_RECOVERED_ENERGY = get("event.VillagerRecoveredEvent", "energy", int.class, EVENTS);

    public static final Member E_REFUELED = type("event.VillagerRefueledEvent", EVENTS);
    public static final Member E_REFUELED_UUID = get("event.VillagerRefueledEvent", "uuid", Object.class, EVENTS);
    public static final Member E_REFUELED_VILLAGER = get("event.VillagerRefueledEvent", "villager", Object.class, EVENTS);
    public static final Member E_REFUELED_ITEM = get("event.VillagerRefueledEvent", "item", Object.class, EVENTS);
    public static final Member E_REFUELED_HUNGER_BEFORE = get("event.VillagerRefueledEvent", "hungerBefore", int.class, EVENTS);
    public static final Member E_REFUELED_HUNGER_AFTER = get("event.VillagerRefueledEvent", "hungerAfter", int.class, EVENTS);
    public static final Member E_REFUELED_THIRST_BEFORE = get("event.VillagerRefueledEvent", "thirstBefore", int.class, EVENTS);
    public static final Member E_REFUELED_THIRST_AFTER = get("event.VillagerRefueledEvent", "thirstAfter", int.class, EVENTS);
    public static final Member E_REFUELED_ENERGY_BEFORE = get("event.VillagerRefueledEvent", "energyBefore", int.class, EVENTS);
    public static final Member E_REFUELED_ENERGY_AFTER = get("event.VillagerRefueledEvent", "energyAfter", int.class, EVENTS);

    public static final Member E_DIED = type("event.VillagerDiedEvent", EVENTS);
    public static final Member E_DIED_UUID = get("event.VillagerDiedEvent", "uuid", Object.class, EVENTS);
    public static final Member E_DIED_VILLAGER = get("event.VillagerDiedEvent", "villager", Object.class, EVENTS);
    public static final Member E_DIED_CAUSE = get("event.VillagerDiedEvent", "cause", Object.class, EVENTS);

    public static final Member E_VILLAGE = type("event.VillagerVillageChangedEvent", EVENTS);
    public static final Member E_VILLAGE_UUID = get("event.VillagerVillageChangedEvent", "uuid", Object.class, EVENTS);
    public static final Member E_VILLAGE_NAME = get("event.VillagerVillageChangedEvent", "name", Object.class, EVENTS);
    public static final Member E_VILLAGE_BEFORE = get("event.VillagerVillageChangedEvent", "before", Object.class, EVENTS);
    public static final Member E_VILLAGE_AFTER = get("event.VillagerVillageChangedEvent", "after", Object.class, EVENTS);

    public static final Member E_BUILT = type("event.BuildingEstablishedEvent", EVENTS);
    public static final Member E_BUILT_VILLAGE = get("event.BuildingEstablishedEvent", "village", Object.class, EVENTS);
    public static final Member E_BUILT_ID = get("event.BuildingEstablishedEvent", "buildingId", int.class, EVENTS);
    public static final Member E_BUILT_TYPE = get("event.BuildingEstablishedEvent", "type", Object.class, EVENTS);
    public static final Member E_BUILT_FAMILY = get("event.BuildingEstablishedEvent", "family", Object.class, EVENTS);
    public static final Member E_BUILT_TIER = get("event.BuildingEstablishedEvent", "tier", int.class, EVENTS);

    public static final Member E_RAZED = type("event.BuildingRemovedEvent", EVENTS);
    public static final Member E_RAZED_VILLAGE = get("event.BuildingRemovedEvent", "village", Object.class, EVENTS);
    public static final Member E_RAZED_ID = get("event.BuildingRemovedEvent", "buildingId", int.class, EVENTS);
    public static final Member E_RAZED_TYPE = get("event.BuildingRemovedEvent", "type", Object.class, EVENTS);

    public static final Member E_UPGRADED = type("event.BuildingUpgradedEvent", EVENTS);
    public static final Member E_UPGRADED_VILLAGE = get("event.BuildingUpgradedEvent", "village", Object.class, EVENTS);
    public static final Member E_UPGRADED_ID = get("event.BuildingUpgradedEvent", "buildingId", int.class, EVENTS);
    public static final Member E_UPGRADED_TYPE_BEFORE = get("event.BuildingUpgradedEvent", "typeBefore", Object.class, EVENTS);
    public static final Member E_UPGRADED_TYPE_AFTER = get("event.BuildingUpgradedEvent", "typeAfter", Object.class, EVENTS);
    public static final Member E_UPGRADED_TIER_BEFORE = get("event.BuildingUpgradedEvent", "tierBefore", int.class, EVENTS);
    public static final Member E_UPGRADED_TIER_AFTER = get("event.BuildingUpgradedEvent", "tierAfter", int.class, EVENTS);

    public static final Member E_SPIRIT = type("event.VillageSpiritChangedEvent", EVENTS);
    public static final Member E_SPIRIT_VILLAGE = get("event.VillageSpiritChangedEvent", "village", Object.class, EVENTS);
    public static final Member E_SPIRIT_AFTER = get("event.VillageSpiritChangedEvent", "after", Object.class, EVENTS);

    public static final Member E_HANGOUT_START = type("event.HangoutStartedEvent", EVENTS);
    public static final Member E_HANGOUT_START_UUID = get("event.HangoutStartedEvent", "uuid", Object.class, EVENTS);
    public static final Member E_HANGOUT_START_VILLAGER = get("event.HangoutStartedEvent", "villager", Object.class, EVENTS);
    public static final Member E_HANGOUT_START_VISIT = get("event.HangoutStartedEvent", "visit", Object.class, EVENTS);
    public static final Member E_HANGOUT_END = type("event.HangoutEndedEvent", EVENTS);
    public static final Member E_HANGOUT_END_UUID = get("event.HangoutEndedEvent", "uuid", Object.class, EVENTS);
    public static final Member E_HANGOUT_END_VISIT = get("event.HangoutEndedEvent", "visit", Object.class, EVENTS);
    public static final Member E_HANGOUT_END_SUCCESS = get("event.HangoutEndedEvent", "success", boolean.class, EVENTS);
    public static final Member HV_DIMENSION = get("model.HangoutVisitSnapshot", "dimension", Object.class, EVENTS);

    public static final Member E_ROLLOVER = type("event.CalendarRolloverEvent", EVENTS);
    public static final Member E_ROLLOVER_KIND = get("event.CalendarRolloverEvent", "kindId", Object.class, EVENTS);

    public static final Member E_SETTINGS = type("event.WorldSettingsChangedEvent", EVENTS);
    public static final Member E_SETTINGS_ON = get("event.WorldSettingsChangedEvent", "systemsOn", Object.class, EVENTS);
    public static final Member E_SETTINGS_OFF = get("event.WorldSettingsChangedEvent", "systemsOff", Object.class, EVENTS);

    public static final Member E_CHRONICLE = type("event.ChronicleEventRecordedEvent", EVENTS);
    public static final Member E_CHRONICLE_EVENT = get("event.ChronicleEventRecordedEvent", "event", Object.class, EVENTS);
    public static final Member CE_ID = get("model.ChronicleEventView", "eventId", long.class, EVENTS);
    public static final Member CE_TEMPLATE = get("model.ChronicleEventView", "templateId", Object.class, EVENTS);
    public static final Member CE_DAY = get("model.ChronicleEventView", "worldDay", long.class, EVENTS);
    public static final Member CE_DIMENSION = get("model.ChronicleEventView", "dimension", Object.class, EVENTS);
    public static final Member CE_VILLAGE = get("model.ChronicleEventView", "village", Object.class, EVENTS);
    public static final Member CE_CATEGORY = get("model.ChronicleEventView", "category", Object.class, EVENTS);
    public static final Member CE_REACH = get("model.ChronicleEventView", "reach", Object.class, EVENTS);
    public static final Member CE_KEPT = get("model.ChronicleEventView", "kept", boolean.class, EVENTS);

    public static final Member E_OPENED = type("event.DialogueOpenedEvent", EVENTS);
    public static final Member E_OPENED_UUID = get("event.DialogueOpenedEvent", "uuid", Object.class, EVENTS);
    public static final Member E_OPENED_VILLAGER = get("event.DialogueOpenedEvent", "villager", Object.class, EVENTS);
    public static final Member E_OPENED_PLAYER = get("event.DialogueOpenedEvent", "player", Object.class, EVENTS);
    public static final Member E_CLOSED = type("event.DialogueClosedEvent", EVENTS);
    public static final Member E_CLOSED_UUID = get("event.DialogueClosedEvent", "uuid", Object.class, EVENTS);
    public static final Member E_CLOSED_VILLAGER = get("event.DialogueClosedEvent", "villager", Object.class, EVENTS);
    public static final Member E_CLOSED_PLAYER = get("event.DialogueClosedEvent", "player", Object.class, EVENTS);
    public static final Member E_CLOSED_HEARTS = get("event.DialogueClosedEvent", "heartDelta", int.class, EVENTS);

    public static final Member E_HELD = type("event.ConversationHeldEvent", EVENTS);
    public static final Member E_HELD_INITIATOR = get("event.ConversationHeldEvent", "initiator", Object.class, EVENTS);
    public static final Member E_HELD_INITIATOR_UUID = get("event.ConversationHeldEvent", "initiatorUuid", Object.class, EVENTS);
    public static final Member E_HELD_RESPONDER_UUID = get("event.ConversationHeldEvent", "responderUuid", Object.class, EVENTS);
    public static final Member E_HELD_TOPIC = get("event.ConversationHeldEvent", "topic", Object.class, EVENTS);
    public static final Member E_HELD_OUTCOME = get("event.ConversationHeldEvent", "outcome", Object.class, EVENTS);

    public static final Member E_WORK = type("event.WorkCompletedEvent", EVENTS);
    public static final Member E_WORK_UUID = get("event.WorkCompletedEvent", "uuid", Object.class, EVENTS);
    public static final Member E_WORK_WORKER = get("event.WorkCompletedEvent", "worker", Object.class, EVENTS);
    public static final Member E_WORK_PROFESSION = get("event.WorkCompletedEvent", "professionId", Object.class, EVENTS);
    public static final Member E_WORK_VERB = get("event.WorkCompletedEvent", "verb", Object.class, EVENTS);
    public static final Member E_WORK_TIER_BEFORE = get("event.WorkCompletedEvent", "tierBefore", int.class, EVENTS);
    public static final Member E_WORK_TIER_AFTER = get("event.WorkCompletedEvent", "tierAfter", int.class, EVENTS);

    public static final Member E_SITE_ADDED = type("event.WorksiteRegisteredEvent", EVENTS);
    public static final Member E_SITE_ADDED_SITE = get("event.WorksiteRegisteredEvent", "worksite", Object.class, EVENTS);
    public static final Member E_SITE_REMOVED = type("event.WorksiteRemovedEvent", EVENTS);
    public static final Member E_SITE_REMOVED_SITE = get("event.WorksiteRemovedEvent", "worksite", Object.class, EVENTS);
    public static final Member WS_DIMENSION = get("model.WorksiteSnapshot", "dimension", Object.class, EVENTS);
    public static final Member WS_VILLAGE = get("model.WorksiteSnapshot", "village", Object.class, EVENTS);

    // --- Persona, story and costume ownership: the isolated, exact-signature fallbacks (see FALLBACK_OWNERS).
    // Each is its own capability, so a missing mask never withdraws recognition and a missing story
    // probe never withdraws either. Every one is a read: no mutator (play, knows, tellFamilyName...) is bound.
    public static final Member PERSONA_OF = fallback("persona.PersonaVoice", "of", STORY, ENTITY);
    public static final Member NAME_MASK_FOR_PLAYER = fallback("persona.PersonaNameMask", "forPlayer",
            TownsteadCapability.PERSONA_NAME_MASK, PLAYER);
    public static final Member NAME_MASK_FOR_ANYONE = fallback("persona.PersonaNameMask", "forAnyone",
            TownsteadCapability.PERSONA_PUBLIC_MASK, SERVER);
    public static final Member STORY_OF = fallback("story.StoryService", "storyOf",
            TownsteadCapability.STORY_CANDIDATE, PLAYER, MCA_VILLAGER);
    public static final Member STORY_ACTIVE_GIVERS = fallback("story.StoryService", "activeGivers",
            TownsteadCapability.STORY_CANDIDATE, PLAYER);
    public static final Member STORY_IN_SCENE = fallbackBoolean("story.StoryService", "inScene",
            TownsteadCapability.STORY_SCENE, MCA_VILLAGER);
    public static final Member COSTUME_HAS = fallbackBoolean("replace.WildCostume", "has",
            TownsteadCapability.COSTUME_HOST, ENTITY);
    public static final Member CAREER_IS_SCRIBE = fallbackBoolean("profession.career.CareerTreeOpener", "isScribe",
            TownsteadCapability.CAREER_TREE_LINK, MCA_VILLAGER);
    public static final Member CAREER_ON_DUTY = fallbackBoolean("profession.career.CareerTreeOpener", "isOnDuty",
            TownsteadCapability.CAREER_TREE_LINK, MCA_VILLAGER);
    // The Persona registry, for villagers known only by UUID. Both are reads on the server thread:
    // get(server) is Townstead's own SavedData accessor (computeIfAbsent; the constructor marks
    // nothing dirty), isPersona is a map lookup. remove/dismiss/add and the rest are never bound.
    public static final Member PERSONA_REGISTRY_GET = fallbackReturning("persona.PersonaInstances", "get",
            "persona.PersonaInstances", TownsteadCapability.PERSONA_REGISTRY, SERVER);
    public static final Member PERSONA_REGISTRY_IS = fallbackInstanceBoolean("persona.PersonaInstances",
            "isPersona", TownsteadCapability.PERSONA_REGISTRY, UUID_T);

    /** Every member, in declaration order: the single source of truth for what this adapter touches. */
    public static final List<Member> MANIFEST = List.copyOf(ALL);

    /** Every capability some member of this manifest declares: what "full" means for API v1. */
    public static final Set<TownsteadCapability> DECLARED_CAPABILITIES = declared();

    private static Set<TownsteadCapability> declared() {
        EnumSet<TownsteadCapability> out = EnumSet.noneOf(TownsteadCapability.class);
        for (Member member : MANIFEST) {
            if (member.capability != null) {
                out.add(member.capability);
            }
        }
        return Collections.unmodifiableSet(out);
    }

    // ---------------------------------------------------------------------------------------------
    // Resolution
    // ---------------------------------------------------------------------------------------------

    /** The outcome of binding against one classloader. Immutable. */
    public static final class Resolution {
        private final TownsteadStatus status;
        private final int generation;
        private final int revision;
        private final String modVersion;
        @Nullable
        private final Object api;
        private final Map<Member, MethodHandle> handles;
        private final Map<Member, Object> constants;
        private final Set<TownsteadCapability> capabilities;
        private final List<String> unresolved;
        @Nullable
        private final String reason;

        private Resolution(TownsteadStatus status, int generation, int revision, String modVersion,
                           @Nullable Object api, Map<Member, MethodHandle> handles, Map<Member, Object> constants,
                           Set<TownsteadCapability> capabilities, List<String> unresolved, @Nullable String reason) {
            this.status = status;
            this.generation = generation;
            this.revision = revision;
            this.modVersion = modVersion;
            this.api = api;
            this.handles = handles;
            this.constants = constants;
            this.capabilities = capabilities;
            this.unresolved = List.copyOf(unresolved);
            this.reason = reason;
        }

        static Resolution absent() {
            return new Resolution(TownsteadStatus.ABSENT, 0, 0, "", null, Map.of(), Map.of(), Set.of(), List.of(), null);
        }

        static Resolution failed(String reason, int generation, int revision, String modVersion) {
            return new Resolution(TownsteadStatus.INCOMPATIBLE, generation, revision, modVersion, null, Map.of(),
                    Map.of(), Set.of(), List.of(), reason);
        }

        public TownsteadStatus status() {
            return status;
        }

        public int generation() {
            return generation;
        }

        public int revision() {
            return revision;
        }

        public String modVersion() {
            return modVersion;
        }

        /** The live {@code TownsteadApiV1} instance, or null when it could not be obtained. */
        @Nullable
        public Object api() {
            return api;
        }

        public Set<TownsteadCapability> capabilities() {
            return capabilities;
        }

        public boolean has(TownsteadCapability capability) {
            return capabilities.contains(capability);
        }

        public boolean has(Member member) {
            return handles.containsKey(member) || constants.containsKey(member);
        }

        public List<String> unresolved() {
            return unresolved;
        }

        /** Why the resolution is degraded, or null. */
        @Nullable
        public String reason() {
            return reason;
        }

        /** Never null: an unresolved member is a stub returning its type's default. */
        public MethodHandle handle(Member member) {
            MethodHandle handle = handles.get(member);
            return handle != null ? handle : MethodHandles.empty(member.erasedType());
        }

        /** A {@link Kind#FIELD} value or {@link Kind#TYPE} class, or null when it did not resolve. */
        @Nullable
        public Object constant(Member member) {
            return constants.get(member);
        }
    }

    /** True when {@code loader} can see Townstead's API v1 entry point. Loads nothing's initialiser. */
    public static boolean present(ClassLoader loader) {
        return loadOrNull(loader, ENTRY) != null;
    }

    /**
     * Binds the manifest against {@code loader}, obtaining the API instance through
     * {@code TownsteadApiV1.get()}. Never throws.
     */
    public static Resolution resolveAgainst(ClassLoader loader) {
        Class<?> entry = loadOrNull(loader, ENTRY);
        if (entry == null) {
            return Resolution.absent();
        }
        Object api;
        try {
            Method get = entry.getMethod("get");
            if (!Modifier.isStatic(get.getModifiers())) {
                return Resolution.failed("TownsteadApiV1.get() is not static", 0, 0, "");
            }
            api = get.invoke(null);
        } catch (Throwable t) {
            Throwable cause = t instanceof java.lang.reflect.InvocationTargetException ite && ite.getCause() != null
                    ? ite.getCause() : t;
            return Resolution.failed("TownsteadApiV1.get() failed: " + cause.getClass().getSimpleName()
                    + (cause.getMessage() == null ? "" : " " + cause.getMessage()), 0, 0, "");
        }
        if (api == null) {
            return Resolution.failed("TownsteadApiV1.get() returned null", 0, 0, "");
        }
        return resolve(loader, api);
    }

    /** Binds against an API instance obtained elsewhere (a test, or {@link #resolveAgainst}). */
    public static Resolution resolve(ClassLoader loader, Object api) {
        MethodHandles.Lookup lookup = MethodHandles.lookup();
        int generation;
        int revision;
        String modVersion;
        try {
            generation = (int) bindFacade(lookup, loader, API_VERSION).invoke(api);
            revision = (int) bindFacade(lookup, loader, API_REVISION).invoke(api);
            Object version = bindFacade(lookup, loader, API_MOD_VERSION).invoke(api);
            modVersion = version == null ? "" : version.toString();
        } catch (Throwable t) {
            return Resolution.failed("the API version probe failed: " + t.getClass().getSimpleName(), 0, 0, "");
        }
        if (generation != SUPPORTED_GENERATION) {
            // A different generation is a different contract: report it, call nothing else.
            return Resolution.failed("Townstead API generation " + generation + " is not supported (this build "
                    + "speaks generation " + SUPPORTED_GENERATION + ")", generation, revision, modVersion);
        }

        Map<Member, MethodHandle> handles = new IdentityHashMap<>();
        Map<Member, Object> constants = new IdentityHashMap<>();
        List<String> unresolved = new ArrayList<>();
        for (Member member : MANIFEST) {
            try {
                switch (member.kind) {
                    case TYPE -> constants.put(member, require(loadOrNull(loader, member.ownerClassName())));
                    case FIELD -> constants.put(member, require(staticField(loader, member)));
                    case CTOR -> handles.put(member, bindConstructor(lookup, loader, member));
                    case FACADE, ACCESSOR -> handles.put(member, bindFacade(lookup, loader, member));
                    case STATIC -> handles.put(member, bindStatic(lookup, loader, member));
                }
            } catch (Throwable t) {
                unresolved.add(member + " (" + t.getClass().getSimpleName()
                        + (t.getMessage() == null ? "" : ": " + t.getMessage()) + ")");
            }
        }
        boolean core = true;
        EnumSet<TownsteadCapability> bound = EnumSet.copyOf(DECLARED_CAPABILITIES);
        for (Member member : MANIFEST) {
            boolean ok = handles.containsKey(member) || constants.containsKey(member);
            if (ok) {
                continue;
            }
            if (member.capability == null) {
                // The optional constructor is the only capability-less member allowed to miss.
                core &= member == REACTION_CAUSE_CTOR;
            } else {
                bound.remove(member.capability);
            }
        }
        if (!core) {
            return new Resolution(TownsteadStatus.INCOMPATIBLE, generation, revision, modVersion, api, handles,
                    constants, Set.of(), unresolved, "a core API v1 facade did not bind");
        }
        TownsteadStatus status = bound.isEmpty() ? TownsteadStatus.INCOMPATIBLE
                : bound.size() == DECLARED_CAPABILITIES.size() ? TownsteadStatus.FULL : TownsteadStatus.PARTIAL;
        return new Resolution(status, generation, revision, modVersion, api, handles, constants,
                Collections.unmodifiableSet(bound), unresolved, null);
    }

    /**
     * Checks that every manifest member exists on its declared owner, by name and exact parameter
     * list, without obtaining the API or initialising any Townstead class. For the probe test, which
     * runs without a Minecraft bootstrap. Returns the members that did not resolve, each with why.
     */
    public static List<String> verifyStructure(ClassLoader loader) {
        List<String> unresolved = new ArrayList<>();
        for (Member member : MANIFEST) {
            try {
                Class<?> owner = (Class<?>) require(loadOrNull(loader, member.ownerClassName()));
                switch (member.kind) {
                    case TYPE -> {
                        // present: nothing more to check
                    }
                    case FIELD -> {
                        Field field = owner.getField(member.name);
                        if (!Modifier.isStatic(field.getModifiers())) {
                            throw new NoSuchFieldException(member.name + " is not static");
                        }
                    }
                    case CTOR -> {
                        boolean found = false;
                        for (Constructor<?> candidate : owner.getConstructors()) {
                            found |= parametersMatch(candidate.getParameterTypes(), member.parameters);
                        }
                        if (!found) {
                            throw new NoSuchMethodException("no constructor " + member.parameters);
                        }
                    }
                    case FACADE, ACCESSOR -> find(owner.getMethods(), member, false);
                    case STATIC -> find(owner.getMethods(), member, true);
                }
            } catch (Throwable t) {
                unresolved.add(member + " (" + t.getClass().getSimpleName()
                        + (t.getMessage() == null ? "" : ": " + t.getMessage()) + ")");
            }
        }
        return unresolved;
    }

    private static Object require(@Nullable Object value) {
        if (value == null) {
            throw new IllegalStateException("not found");
        }
        return value;
    }

    /** An interface method or record accessor, matched by name and exact parameter type names. */
    private static MethodHandle bindFacade(MethodHandles.Lookup lookup, ClassLoader loader, Member member)
            throws Throwable {
        Class<?> owner = (Class<?>) require(loadOrNull(loader, member.ownerClassName()));
        return unreflect(lookup, find(owner.getMethods(), member, false), member);
    }

    private static MethodHandle bindStatic(MethodHandles.Lookup lookup, ClassLoader loader, Member member)
            throws Throwable {
        Class<?> owner = (Class<?>) require(loadOrNull(loader, member.ownerClassName()));
        return unreflect(lookup, find(owner.getMethods(), member, true), member);
    }

    /**
     * {@code asFixedArity()} before {@code asType()}, for the reason {@code TownsteadBinding} spells
     * out: erasing a varargs collector's trailing array to {@code Object} would re-collect our argument.
     * The members are public; {@code setAccessible} is attempted only so a module boundary behaves the
     * way the legacy binding's does, and its refusal is not an error.
     */
    private static MethodHandle unreflect(MethodHandles.Lookup lookup, Method method, Member member)
            throws Throwable {
        try {
            method.setAccessible(true);
        } catch (Throwable ignored) {
            // Public anyway.
        }
        return lookup.unreflect(method).asFixedArity().asType(member.erasedType());
    }

    private static MethodHandle bindConstructor(MethodHandles.Lookup lookup, ClassLoader loader, Member member)
            throws Throwable {
        Class<?> owner = (Class<?>) require(loadOrNull(loader, member.ownerClassName()));
        for (Constructor<?> candidate : owner.getConstructors()) {
            if (parametersMatch(candidate.getParameterTypes(), member.parameters)) {
                try {
                    candidate.setAccessible(true);
                } catch (Throwable ignored) {
                    // Public anyway.
                }
                return lookup.unreflectConstructor(candidate).asFixedArity().asType(member.erasedType());
            }
        }
        throw new NoSuchMethodException("no constructor " + member.parameters);
    }

    @Nullable
    private static Object staticField(ClassLoader loader, Member member) throws Throwable {
        Class<?> owner = (Class<?>) require(loadOrNull(loader, member.ownerClassName()));
        Field field = owner.getField(member.name);
        if (!Modifier.isStatic(field.getModifiers())) {
            throw new NoSuchFieldException(member.name + " is not static");
        }
        return field.get(null);
    }

    private static Method find(Method[] candidates, Member member, boolean wantStatic) throws NoSuchMethodException {
        for (Method candidate : candidates) {
            if (!candidate.getName().equals(member.name)
                    || Modifier.isStatic(candidate.getModifiers()) != wantStatic
                    || !parametersMatch(candidate.getParameterTypes(), member.parameters)) {
                continue;
            }
            if (member.returnType.isPrimitive() && candidate.getReturnType() != member.returnType) {
                continue;
            }
            if (member.returnOwner != null
                    && !candidate.getReturnType().getName().equals(TOWNSTEAD + member.returnOwner)) {
                continue;
            }
            return candidate;
        }
        throw new NoSuchMethodException(member.name + member.parameters);
    }

    private static boolean parametersMatch(Class<?>[] actual, List<String> expected) {
        if (actual.length != expected.size()) {
            return false;
        }
        for (int i = 0; i < actual.length; i++) {
            String want = expected.get(i);
            if (MCA_VILLAGER.equals(want)) {
                if (!actual[i].getName().endsWith(".entity.VillagerEntityMCA")) {
                    return false;
                }
                continue;
            }
            String name = want.startsWith("v1:") ? ROOT + want.substring(3) : want;
            if (!actual[i].getName().equals(name)) {
                return false;
            }
        }
        return true;
    }

    /** {@code initialize = false}: a probe never runs a Townstead static initialiser. */
    @Nullable
    static Class<?> loadOrNull(ClassLoader loader, String name) {
        try {
            return Class.forName(name, false, loader);
        } catch (Throwable t) {
            return null;
        }
    }

    private TownsteadV1Binding() {
    }
}
