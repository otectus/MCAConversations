package dev.otectus.mcaconversations.compat.townstead.v1;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.compat.TownsteadBridge;
import dev.otectus.mcaconversations.compat.TownsteadBuildingView;
import dev.otectus.mcaconversations.compat.TownsteadCalendarView;
import dev.otectus.mcaconversations.compat.TownsteadCapability;
import dev.otectus.mcaconversations.compat.TownsteadCareerView;
import dev.otectus.mcaconversations.compat.TownsteadGovernanceView;
import dev.otectus.mcaconversations.compat.TownsteadHangoutView;
import dev.otectus.mcaconversations.compat.TownsteadLifeStageView;
import dev.otectus.mcaconversations.compat.TownsteadLifeView;
import dev.otectus.mcaconversations.compat.TownsteadNeedLevel;
import dev.otectus.mcaconversations.compat.TownsteadNeedsView;
import dev.otectus.mcaconversations.compat.TownsteadPage;
import dev.otectus.mcaconversations.compat.TownsteadPersonaView;
import dev.otectus.mcaconversations.compat.TownsteadPersonalityView;
import dev.otectus.mcaconversations.compat.TownsteadProbe;
import dev.otectus.mcaconversations.compat.McaCompat;
import dev.otectus.mcaconversations.compat.TownsteadProfessionView;
import dev.otectus.mcaconversations.compat.TownsteadRootView;
import dev.otectus.mcaconversations.compat.TownsteadScheduleView;
import dev.otectus.mcaconversations.compat.TownsteadSettingsView;
import dev.otectus.mcaconversations.compat.TownsteadSignal;
import dev.otectus.mcaconversations.compat.TownsteadSpiritView;
import dev.otectus.mcaconversations.compat.TownsteadStatus;
import dev.otectus.mcaconversations.compat.TownsteadStoryView;
import dev.otectus.mcaconversations.compat.TownsteadSystems;
import dev.otectus.mcaconversations.compat.TownsteadVillageView;
import dev.otectus.mcaconversations.compat.TownsteadVillagerView;
import dev.otectus.mcaconversations.compat.TownsteadWorkView;
import dev.otectus.mcaconversations.compat.townstead.v1.TownsteadV1Binding.Member;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.fml.ModList;

import javax.annotation.Nullable;
import java.lang.invoke.MethodHandle;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.UnaryOperator;

/**
 * The {@link TownsteadBridge} for Townstead's public API v1 (0.8.0 and later), backed by
 * {@link TownsteadV1Binding}. Selected by {@code TownsteadCompat} only when the v1 entry point is
 * present; the legacy {@code ReflectiveTownsteadBridge} is never consulted alongside it.
 *
 * <p>Every read is total and swallows {@link Throwable} into its view's not-known value, logging once
 * per read site. Facade objects are taken from the API once, at construction: Townstead holds them in
 * final fields. No Townstead object escapes this class except as the opaque cursor of a
 * {@link TownsteadPage}, which is only ever handed back here.
 */
public final class ApiV1TownsteadBridge implements TownsteadBridge {

    private static final int MAX_PAGE = 256;

    private final TownsteadV1Binding.Resolution r;
    private final String version;
    @Nullable private final Object villagers;
    @Nullable private final Object villages;
    @Nullable private final Object professions;
    @Nullable private final Object calendar;
    @Nullable private final Object social;
    @Nullable private final Object chronicles;
    @Nullable private final Object beliefs;
    @Nullable private final Object events;
    @Nullable private final Object work;
    @Nullable private final Object hangouts;
    @Nullable private final Object registries;
    @Nullable private final Object politics;
    @Nullable private final Object settings;
    private final Map<String, String> failures = new ConcurrentHashMap<>();
    /** Per-site failure bookkeeping for {@link #bindingHealth}: cause class, count, first tick. */
    private final Map<String, SiteFailure> siteHealth = new ConcurrentHashMap<>();
    /**
     * Capabilities withdrawn at runtime because a call failed in a way that cannot heal (a linkage
     * error, a wrong method type, a class cast): checked by {@link #bound}, so a hot path never retries
     * a broken site. Cleared only at a world start, never by a settings refresh.
     */
    private final Set<TownsteadCapability> broken = ConcurrentHashMap.newKeySet();
    /** What the most recent {@link #subscribeEvents} actually installed. */
    private volatile SubscriptionReport lastSubscription = SubscriptionReport.NONE;

    public ApiV1TownsteadBridge() {
        this(TownsteadV1Binding.resolveAgainst(ApiV1TownsteadBridge.class.getClassLoader()), installedVersion());
    }

    ApiV1TownsteadBridge(TownsteadV1Binding.Resolution resolution, String installedVersion) {
        this.r = resolution;
        this.version = !installedVersion.isEmpty() ? installedVersion : resolution.modVersion();
        Object api = resolution.api();
        this.villagers = facade(api, TownsteadV1Binding.API_VILLAGERS);
        this.villages = facade(api, TownsteadV1Binding.API_VILLAGES);
        this.professions = facade(api, TownsteadV1Binding.API_PROFESSIONS);
        this.calendar = facade(api, TownsteadV1Binding.API_CALENDAR);
        this.social = facade(api, TownsteadV1Binding.API_SOCIAL);
        this.chronicles = facade(api, TownsteadV1Binding.API_CHRONICLES);
        this.beliefs = bound(TownsteadCapability.READ_CHRONICLES) ? facade(chronicles, TownsteadV1Binding.CHR_BELIEFS) : null;
        this.events = facade(api, TownsteadV1Binding.API_EVENTS);
        this.work = facade(api, TownsteadV1Binding.API_WORK);
        this.hangouts = facade(api, TownsteadV1Binding.API_HANGOUTS);
        this.registries = facade(api, TownsteadV1Binding.API_REGISTRIES);
        this.politics = bound(TownsteadCapability.READ_POLITICS) ? facade(api, TownsteadV1Binding.API_POLITICS) : null;
        this.settings = bound(TownsteadCapability.READ_SETTINGS) ? facade(api, TownsteadV1Binding.API_SETTINGS) : null;
    }

    private static String installedVersion() {
        try {
            return ModList.get().getModContainerById("townstead")
                    .map(container -> container.getModInfo().getVersion().toString()).orElse("");
        } catch (Throwable t) {
            return "";
        }
    }

    @Nullable
    private Object facade(@Nullable Object owner, Member member) {
        if (owner == null || !r.has(member)) {
            return null;
        }
        try {
            return h(member).invoke(owner);
        } catch (Throwable t) {
            report("facade " + member, t);
            return null;
        }
    }

    private MethodHandle h(Member member) {
        return r.handle(member);
    }

    private boolean bound(TownsteadCapability capability) {
        return r.has(capability) && !broken.contains(capability);
    }

    // --- identity and diagnostics ----------------------------------------------------------------

    @Override
    public TownsteadStatus status() {
        TownsteadStatus status = r.status();
        if (status == TownsteadStatus.FULL && !broken.isEmpty()) {
            return capabilities().isEmpty() ? TownsteadStatus.INCOMPATIBLE : TownsteadStatus.PARTIAL;
        }
        return status;
    }

    @Override
    public Set<TownsteadCapability> capabilities() {
        if (broken.isEmpty()) {
            return r.capabilities();
        }
        java.util.EnumSet<TownsteadCapability> live = r.capabilities().isEmpty()
                ? java.util.EnumSet.noneOf(TownsteadCapability.class) : java.util.EnumSet.copyOf(r.capabilities());
        live.removeAll(broken);
        return java.util.Collections.unmodifiableSet(live);
    }

    @Override
    public Set<TownsteadCapability> withdrawnCapabilities() {
        return Set.copyOf(broken);
    }

    @Override
    public void resetRuntimeHealth() {
        broken.clear();
        siteHealth.clear();
    }

    @Override
    public BindingHealth bindingHealth(long generation) {
        java.util.List<SiteFailure> sites = new java.util.ArrayList<>(siteHealth.values());
        sites.sort(java.util.Comparator.comparing(SiteFailure::site));
        return new BindingHealth(declaredCapabilities(), r.capabilities(), capabilities(), withdrawnCapabilities(),
                lastSubscription, sites, generation);
    }

    @Override
    public SubscriptionReport lastSubscription() {
        return lastSubscription;
    }

    @Override
    public Set<TownsteadCapability> declaredCapabilities() {
        return TownsteadV1Binding.DECLARED_CAPABILITIES;
    }

    @Override
    public String detectedVersion() {
        return version;
    }

    /** The v1 surface names no MCA type, so there is no MCA root to report. */
    @Override
    public Optional<String> variant() {
        return Optional.empty();
    }

    @Override
    public String adapter() {
        return "api-v1";
    }

    @Override
    public int apiVersion() {
        return r.generation();
    }

    @Override
    public int apiRevision() {
        return r.revision();
    }

    @Override
    public Optional<String> degradedReason() {
        return Optional.ofNullable(r.reason());
    }

    @Override
    public List<String> unresolvedMembers() {
        return r.unresolved();
    }

    @Override
    public List<String> failedReads() {
        return new TreeMap<>(failures).entrySet().stream().map(e -> e.getKey() + ": " + e.getValue()).toList();
    }

    @Override
    public int reactionBackendCount() {
        return reactionsPlayable() ? 1 : 0;
    }

    @Override
    public boolean reactionsPlayable() {
        if (social == null || !bound(TownsteadCapability.FIRE_REACTION)) {
            return false;
        }
        try {
            return (boolean) h(TownsteadV1Binding.SOCIAL_PLAYABLE).invoke(social);
        } catch (Throwable t) {
            report("reactionsPlayable", t);
            return false;
        }
    }

    // --- villager ---------------------------------------------------------------------------------

    @Override
    public TownsteadVillagerView villager(Entity entity) {
        if (entity == null || villagers == null || !bound(TownsteadCapability.READ_VILLAGER)) {
            return TownsteadVillagerView.EMPTY;
        }
        try {
            Object snapshot = optional(h(TownsteadV1Binding.VILLAGERS_SNAPSHOT).invoke(villagers, entity));
            if (snapshot == null) {
                return TownsteadVillagerView.EMPTY;
            }
            return new TownsteadVillagerView(
                    uuid(h(TownsteadV1Binding.V_UUID).invoke(snapshot)),
                    str(h(TownsteadV1Binding.V_NAME).invoke(snapshot)),
                    str(h(TownsteadV1Binding.V_ENTITY_TYPE).invoke(snapshot)),
                    new TownsteadLifeView(
                            str(h(TownsteadV1Binding.V_ROOT_ID).invoke(snapshot)),
                            str(h(TownsteadV1Binding.V_LIFE_STAGE).invoke(snapshot)),
                            (long) h(TownsteadV1Binding.V_AGE_DAYS).invoke(snapshot),
                            (int) h(TownsteadV1Binding.V_AGE_YEARS).invoke(snapshot),
                            (boolean) h(TownsteadV1Binding.V_IMMORTAL).invoke(snapshot),
                            (boolean) h(TownsteadV1Binding.V_AGELESS).invoke(snapshot),
                            (boolean) h(TownsteadV1Binding.V_SENIOR).invoke(snapshot),
                            (float) h(TownsteadV1Binding.V_FERTILITY).invoke(snapshot) > 0f),
                    // professionTier is v1's name; the view keeps the pre-1.8.2 "level" field for it.
                    new TownsteadProfessionView(
                            str(h(TownsteadV1Binding.V_PROFESSION_ID).invoke(snapshot)),
                            (int) h(TownsteadV1Binding.V_PROFESSION_TIER).invoke(snapshot),
                            (int) h(TownsteadV1Binding.V_PROFESSION_XP).invoke(snapshot),
                            learnedSkills(entity)),
                    personality(str(h(TownsteadV1Binding.V_PERSONALITY_ID).invoke(snapshot))),
                    schedule(bound(TownsteadCapability.READ_SCHEDULE) ? h(TownsteadV1Binding.V_SCHEDULE).invoke(snapshot) : null),
                    needsOf(bound(TownsteadCapability.READ_NEEDS) ? h(TownsteadV1Binding.V_NEEDS).invoke(snapshot) : null),
                    stringMap(h(TownsteadV1Binding.V_CARRIED).invoke(snapshot)),
                    stringList(h(TownsteadV1Binding.V_ALLELES).invoke(snapshot)),
                    floatMap(h(TownsteadV1Binding.V_HERITAGE).invoke(snapshot)));
        } catch (Throwable t) {
            report("villager", t);
            return TownsteadVillagerView.EMPTY;
        }
    }

    /** The needs-only read: cheaper than the full snapshot, for attention and gift checks. */
    @Override
    public TownsteadNeedsView needs(Entity entity) {
        if (entity == null || villagers == null || !bound(TownsteadCapability.READ_NEEDS)) {
            return TownsteadNeedsView.EMPTY;
        }
        try {
            return needsOf(optional(h(TownsteadV1Binding.VILLAGERS_NEEDS).invoke(villagers, entity)));
        } catch (Throwable t) {
            report("needs", t);
            return TownsteadNeedsView.EMPTY;
        }
    }

    private TownsteadNeedsView needsOf(@Nullable Object needs) {
        if (needs == null) {
            return TownsteadNeedsView.EMPTY;
        }
        try {
            // The compatibility boundary: v1 publishes energy (higher is better); every pre-1.8.2 field
            // and datapack path speaks fatigue, which runs the other way.
            int fatigue = TownsteadNeedsView.fatigueFromEnergy((int) h(TownsteadV1Binding.N_ENERGY).invoke(needs));
            Map<String, TownsteadNeedLevel> levels = bound(TownsteadCapability.READ_DYNAMIC_NEEDS)
                    ? levels(h(TownsteadV1Binding.N_LEVELS).invoke(needs)) : Map.of();
            if (bound(TownsteadCapability.READ_DYNAMIC_NEEDS) && levels.isEmpty()) {
                // A build that publishes per-need levels and returned none (missing or malformed map)
                // is an unknown reading, not a classic one: the classic fallback would read a disabled
                // or unreported need as comfort.
                return TownsteadNeedsView.EMPTY;
            }
            return new TownsteadNeedsView(
                    (int) h(TownsteadV1Binding.N_HUNGER).invoke(needs),
                    (float) h(TownsteadV1Binding.N_SATURATION).invoke(needs),
                    (float) h(TownsteadV1Binding.N_HUNGER_EXHAUSTION).invoke(needs),
                    (int) h(TownsteadV1Binding.N_THIRST).invoke(needs),
                    (int) h(TownsteadV1Binding.N_QUENCHED).invoke(needs),
                    (float) h(TownsteadV1Binding.N_THIRST_EXHAUSTION).invoke(needs),
                    fatigue,
                    (boolean) h(TownsteadV1Binding.N_COLLAPSED).invoke(needs),
                    !(boolean) h(TownsteadV1Binding.N_THIRST_SIMULATED).invoke(needs),
                    levels,
                    true);
        } catch (Throwable t) {
            report("needs", t);
            return TownsteadNeedsView.EMPTY;
        }
    }

    private Map<String, TownsteadNeedLevel> levels(@Nullable Object raw) throws Throwable {
        if (!(raw instanceof Map<?, ?> map)) {
            return Map.of();
        }
        Map<String, TownsteadNeedLevel> out = new LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : map.entrySet()) {
            Object level = entry.getValue();
            if (level == null) {
                continue;
            }
            String id = str(h(TownsteadV1Binding.NL_ID).invoke(level));
            out.put(id.isEmpty() ? str(entry.getKey()) : id, new TownsteadNeedLevel(
                    id.isEmpty() ? str(entry.getKey()) : id,
                    (int) h(TownsteadV1Binding.NL_VALUE).invoke(level),
                    (int) h(TownsteadV1Binding.NL_MIN).invoke(level),
                    (int) h(TownsteadV1Binding.NL_MAX).invoke(level),
                    (int) h(TownsteadV1Binding.NL_NEUTRAL).invoke(level),
                    str(h(TownsteadV1Binding.NL_BAND).invoke(level)),
                    (boolean) h(TownsteadV1Binding.NL_CRISIS).invoke(level),
                    (boolean) h(TownsteadV1Binding.NL_ENABLED).invoke(level)));
        }
        return out;
    }

    private TownsteadScheduleView schedule(@Nullable Object schedule) {
        if (schedule == null) {
            return TownsteadScheduleView.EMPTY;
        }
        try {
            return new TownsteadScheduleView(
                    lower(str(h(TownsteadV1Binding.S_MODE).invoke(schedule))),
                    str(h(TownsteadV1Binding.S_TEMPLATE_ID).invoke(schedule)),
                    (boolean) h(TownsteadV1Binding.S_CUSTOM).invoke(schedule),
                    (boolean) h(TownsteadV1Binding.S_NON_DEFAULT).invoke(schedule),
                    (int) h(TownsteadV1Binding.S_TICK_HOUR).invoke(schedule),
                    (int) h(TownsteadV1Binding.S_DISPLAY_HOUR).invoke(schedule),
                    (int) h(TownsteadV1Binding.S_ORDINAL).invoke(schedule),
                    lower(str(h(TownsteadV1Binding.S_ACTIVITY).invoke(schedule))),
                    lower(str(h(TownsteadV1Binding.S_PLANNED).invoke(schedule))),
                    str(h(TownsteadV1Binding.S_CURRENT_TEMPLATE).invoke(schedule)),
                    intList(h(TownsteadV1Binding.S_SHIFTS).invoke(schedule)),
                    stringList(h(TownsteadV1Binding.S_WEEKDAYS).invoke(schedule)));
        } catch (Throwable t) {
            report("schedule", t);
            return TownsteadScheduleView.EMPTY;
        }
    }

    // --- calendar, building, root, personality, spirit, skills, tags ------------------------------

    @Override
    public TownsteadCalendarView calendar(MinecraftServer server) {
        if (server == null || calendar == null || !bound(TownsteadCapability.READ_CALENDAR)) {
            return TownsteadCalendarView.EMPTY;
        }
        try {
            Object snapshot = h(TownsteadV1Binding.CALENDAR_TODAY).invoke(calendar, server);
            if (snapshot == null) {
                return TownsteadCalendarView.EMPTY;
            }
            return new TownsteadCalendarView(
                    str(h(TownsteadV1Binding.K_PROFILE).invoke(snapshot)),
                    (long) h(TownsteadV1Binding.K_WORLD_DAY).invoke(snapshot),
                    (int) h(TownsteadV1Binding.K_EPOCH).invoke(snapshot),
                    lower(str(h(TownsteadV1Binding.K_TIME_MODE).invoke(snapshot))),
                    (int) h(TownsteadV1Binding.K_YEAR).invoke(snapshot),
                    (int) h(TownsteadV1Binding.K_MONTH).invoke(snapshot),
                    (int) h(TownsteadV1Binding.K_DAY).invoke(snapshot),
                    (int) h(TownsteadV1Binding.K_DAY_OF_YEAR).invoke(snapshot),
                    (int) h(TownsteadV1Binding.K_DAY_OF_WEEK).invoke(snapshot),
                    lower(str(h(TownsteadV1Binding.K_SEASON).invoke(snapshot))));
        } catch (Throwable t) {
            report("calendar", t);
            return TownsteadCalendarView.EMPTY;
        }
    }

    @Override
    public TownsteadBuildingView buildingAt(ServerLevel level, BlockPos pos) {
        if (level == null || pos == null || villages == null || !bound(TownsteadCapability.READ_BUILDING)) {
            return TownsteadBuildingView.EMPTY;
        }
        try {
            Object snapshot = optional(h(TownsteadV1Binding.VILLAGES_BUILDING_AT).invoke(villages, level, pos));
            if (snapshot == null) {
                return TownsteadBuildingView.EMPTY;
            }
            BlockPos center = pos(h(TownsteadV1Binding.B_CENTER).invoke(snapshot));
            BlockPos min = pos(h(TownsteadV1Binding.B_MIN).invoke(snapshot));
            BlockPos max = pos(h(TownsteadV1Binding.B_MAX).invoke(snapshot));
            Object village = h(TownsteadV1Binding.B_VILLAGE).invoke(snapshot);
            return new TownsteadBuildingView(true,
                    (int) h(TownsteadV1Binding.B_ID).invoke(snapshot),
                    village == null ? -1 : (int) h(TownsteadV1Binding.VID_ID).invoke(village),
                    str(h(TownsteadV1Binding.B_TYPE).invoke(snapshot)),
                    (int) h(TownsteadV1Binding.B_SIZE).invoke(snapshot),
                    center.getX(), center.getY(), center.getZ(),
                    min.getX(), min.getY(), min.getZ(),
                    max.getX(), max.getY(), max.getZ());
        } catch (Throwable t) {
            report("buildingAt", t);
            return TownsteadBuildingView.EMPTY;
        }
    }

    @Override
    public TownsteadRootView root(ResourceLocation id) {
        if (id == null || social == null || !bound(TownsteadCapability.READ_ROOT)) {
            return TownsteadRootView.EMPTY;
        }
        try {
            Object root = optional(h(TownsteadV1Binding.SOCIAL_ROOT).invoke(social, id));
            if (root == null) {
                return TownsteadRootView.EMPTY;
            }
            List<TownsteadLifeStageView> stages = new ArrayList<>();
            if (h(TownsteadV1Binding.R_STAGES).invoke(root) instanceof List<?> list) {
                for (Object stage : list) {
                    if (stage == null) {
                        continue;
                    }
                    stages.add(new TownsteadLifeStageView(
                            str(h(TownsteadV1Binding.LS_ID).invoke(stage)),
                            str(h(TownsteadV1Binding.LS_LABEL).invoke(stage)),
                            (int) h(TownsteadV1Binding.LS_DAYS).invoke(stage),
                            (float) h(TownsteadV1Binding.LS_SCALE).invoke(stage),
                            lower(str(h(TownsteadV1Binding.LS_PRESENTS).invoke(stage))),
                            (float) h(TownsteadV1Binding.LS_START).invoke(stage),
                            (float) h(TownsteadV1Binding.LS_END).invoke(stage)));
                }
            }
            return new TownsteadRootView(
                    str(h(TownsteadV1Binding.R_ID).invoke(root)),
                    str(h(TownsteadV1Binding.R_DISPLAY).invoke(root)),
                    str(h(TownsteadV1Binding.R_SPECIES).invoke(root)),
                    str(h(TownsteadV1Binding.R_ANCESTRY).invoke(root)),
                    str(h(TownsteadV1Binding.R_LINEAGE).invoke(root)),
                    str(h(TownsteadV1Binding.R_EFFECTIVE).invoke(root)),
                    stringList(h(TownsteadV1Binding.R_GENES).invoke(root)),
                    List.copyOf(stages));
        } catch (Throwable t) {
            report("root", t);
            return TownsteadRootView.EMPTY;
        }
    }

    /**
     * A custom definition answers with its own snapshot; a plain MCA personality has none and is its
     * own base, which is what the legacy {@code PersonalityResolver.baseOf} answered for it.
     */
    @Override
    public TownsteadPersonalityView personality(String personalityId) {
        if (personalityId == null || personalityId.isEmpty() || social == null
                || !bound(TownsteadCapability.READ_PERSONALITY)) {
            return TownsteadPersonalityView.EMPTY;
        }
        try {
            Object def = optional(h(TownsteadV1Binding.SOCIAL_PERSONALITY).invoke(social, personalityId));
            if (def == null) {
                return new TownsteadPersonalityView(lower(personalityId), false, lower(personalityId), null, null);
            }
            String id = str(h(TownsteadV1Binding.P_ID).invoke(def));
            String base = str(h(TownsteadV1Binding.P_BASE).invoke(def));
            return new TownsteadPersonalityView(lower(id.isEmpty() ? personalityId : id), true,
                    lower(base.isEmpty() ? personalityId : base),
                    component(h(TownsteadV1Binding.P_DISPLAY).invoke(def)),
                    component(h(TownsteadV1Binding.P_DESCRIPTION).invoke(def)));
        } catch (Throwable t) {
            report("personality", t);
            return TownsteadPersonalityView.EMPTY;
        }
    }

    @Override
    public TownsteadSpiritView spiritForVillage(ServerLevel level, int villageId) {
        if (level == null || villageId < 0 || villages == null || !bound(TownsteadCapability.READ_SPIRIT)) {
            return TownsteadSpiritView.EMPTY;
        }
        try {
            Object id = villageIdOf(level, villageId);
            if (id == null) {
                return TownsteadSpiritView.EMPTY;
            }
            Object spirit = optional(h(TownsteadV1Binding.VILLAGES_SPIRIT).invoke(villages, level.getServer(), id));
            if (spirit == null) {
                return TownsteadSpiritView.EMPTY;
            }
            return new TownsteadSpiritView(villageId,
                    intMap(h(TownsteadV1Binding.SP_PER).invoke(spirit)),
                    (int) h(TownsteadV1Binding.SP_TOTAL).invoke(spirit),
                    (int) h(TownsteadV1Binding.SP_CONTRIBUTING).invoke(spirit),
                    (int) h(TownsteadV1Binding.SP_TIER).invoke(spirit),
                    lower(str(h(TownsteadV1Binding.SP_CLASSIFICATION).invoke(spirit))),
                    str(optional(h(TownsteadV1Binding.SP_PRIMARY).invoke(spirit))),
                    str(optional(h(TownsteadV1Binding.SP_SECONDARY).invoke(spirit))),
                    component(h(TownsteadV1Binding.SP_LABEL).invoke(spirit)));
        } catch (Throwable t) {
            report("spirit", t);
            return TownsteadSpiritView.EMPTY;
        }
    }

    /** Townstead's own {@code VillageId} for an MCA village, taken from its snapshot, never built. */
    @Nullable
    private Object villageIdOf(ServerLevel level, int villageId) throws Throwable {
        Object snapshot = optional(h(TownsteadV1Binding.VILLAGES_BY_INT).invoke(villages, level, villageId));
        return snapshot == null ? null : h(TownsteadV1Binding.VS_ID).invoke(snapshot);
    }

    @Override
    public boolean isKnownSpirit(String spiritId) {
        if (spiritId == null || spiritId.isEmpty() || villages == null || !bound(TownsteadCapability.READ_SPIRIT)) {
            return false;
        }
        try {
            return (boolean) h(TownsteadV1Binding.VILLAGES_KNOWN_SPIRIT).invoke(villages, spiritId);
        } catch (Throwable t) {
            report("isKnownSpirit", t);
            return false;
        }
    }

    @Override
    public Set<String> contextTags(Entity villager) {
        if (!(villager instanceof LivingEntity living) || !(villager.level() instanceof ServerLevel level)
                || social == null || !bound(TownsteadCapability.READ_CONTEXT_TAGS)) {
            return Set.of();
        }
        try {
            return stringSet(h(TownsteadV1Binding.SOCIAL_TAGS).invoke(social, level, living));
        } catch (Throwable t) {
            report("contextTags", t);
            return Set.of();
        }
    }

    @Override
    public Set<String> contextTags(Entity villager, ServerPlayer viewer) {
        if (viewer == null) {
            return contextTags(villager);
        }
        if (!(villager instanceof LivingEntity living) || !(villager.level() instanceof ServerLevel level)
                || social == null || !bound(TownsteadCapability.VIEWER_CONTEXT_TAGS)) {
            return Set.of();
        }
        try {
            return stringSet(h(TownsteadV1Binding.SOCIAL_VIEWER_TAGS).invoke(social, level, living, viewer));
        } catch (Throwable t) {
            report("contextTags(viewer)", t);
            return Set.of();
        }
    }

    @Override
    public Set<String> learnedSkills(Entity villager) {
        if (villager == null || professions == null || !bound(TownsteadCapability.READ_SKILLS)) {
            return Set.of();
        }
        try {
            return stringSet(h(TownsteadV1Binding.PROF_LEARNED).invoke(professions, villager));
        } catch (Throwable t) {
            report("learnedSkills", t);
            return Set.of();
        }
    }

    @Override
    public boolean hasSkill(Entity villager, String skillId) {
        ResourceLocation id = skillId == null ? null : ResourceLocation.tryParse(skillId);
        if (villager == null || id == null || professions == null || !bound(TownsteadCapability.READ_SKILLS)) {
            return false;
        }
        try {
            return (boolean) h(TownsteadV1Binding.PROF_HAS_SKILL).invoke(professions, villager, id);
        } catch (Throwable t) {
            report("hasSkill", t);
            return false;
        }
    }

    @Override
    public boolean isReactionLocked(Entity villager, long gameTime) {
        if (!(villager instanceof LivingEntity living) || social == null || !bound(TownsteadCapability.REACTION_LOCK)) {
            return false;
        }
        try {
            return (boolean) h(TownsteadV1Binding.SOCIAL_LOCKED).invoke(social, living);
        } catch (Throwable t) {
            report("reactionLocked", t);
            return false;
        }
    }

    // --- writes -----------------------------------------------------------------------------------

    /**
     * Fires with the {@code context} source so Townstead's cooldown, lock, chance and movement gates
     * all stay in force, and with the outcome's tags in the cause because a reaction's
     * {@code required_tags} are matched against exactly that set. The tag-carrying cause needs the
     * pinned revision-2 constructor; without it the tagless {@code ReactionCause.context} factory is
     * used and a tag-gated reaction declines, which is ordinary.
     */
    @Override
    public boolean fireReaction(ServerLevel level, Entity villager, ServerPlayer player,
                                ResourceLocation reaction, Set<String> tags) {
        if (level == null || !(villager instanceof LivingEntity living) || reaction == null || social == null
                || !bound(TownsteadCapability.FIRE_REACTION) || !reactionsPlayable()) {
            return false;
        }
        try {
            Object cause;
            if (r.has(TownsteadV1Binding.REACTION_CAUSE_CTOR)) {
                cause = h(TownsteadV1Binding.REACTION_CAUSE_CTOR).invoke("context", Optional.ofNullable(player),
                        Optional.of(villager.blockPosition()), Set.copyOf(tags == null ? Set.of() : tags));
            } else {
                cause = h(TownsteadV1Binding.REACTION_CAUSE_CONTEXT).invoke(player);
            }
            return (boolean) h(TownsteadV1Binding.SOCIAL_FIRE).invoke(social, level, living, reaction, cause);
        } catch (Throwable t) {
            report("fireReaction", t);
            return false;
        }
    }

    @Override
    public void markHeartChange(Entity villager, int measuredDelta, long gameTime) {
        if (!(villager instanceof LivingEntity living) || measuredDelta == 0 || social == null
                || !bound(TownsteadCapability.MARK_HEART_CHANGE)) {
            return;
        }
        try {
            h(TownsteadV1Binding.SOCIAL_HEARTS).invoke(social, living, measuredDelta);
        } catch (Throwable t) {
            report("noteHeartChange", t);
        }
    }

    @Override
    public void dialogueOpen(Entity villager, ServerPlayer player, long gameTime) {
        if (!(villager instanceof LivingEntity living) || player == null || social == null
                || !bound(TownsteadCapability.TRACK_DIALOGUE)) {
            return;
        }
        try {
            h(TownsteadV1Binding.SOCIAL_OPENED).invoke(social, living, player);
        } catch (Throwable t) {
            report("dialogueOpened", t);
        }
    }

    @Override
    public void dialogueClose(Entity villager, ServerPlayer player, long gameTime) {
        if (!(villager instanceof LivingEntity living) || player == null || social == null
                || !bound(TownsteadCapability.TRACK_DIALOGUE)) {
            return;
        }
        try {
            h(TownsteadV1Binding.SOCIAL_CLOSED).invoke(social, living, player);
        } catch (Throwable t) {
            report("dialogueClosed", t);
        }
    }

    // --- settings ---------------------------------------------------------------------------------

    @Override
    public TownsteadSettingsView settings(MinecraftServer server) {
        long time = server == null ? 0L : server.overworld() == null ? 0L : server.overworld().getGameTime();
        if (settings == null || !bound(TownsteadCapability.READ_SETTINGS)) {
            return TownsteadSettingsView.NONE;
        }
        try {
            Set<String> systems = new LinkedHashSet<>(stringList(h(TownsteadV1Binding.SET_SYSTEMS).invoke(settings)));
            Set<String> disabled = new LinkedHashSet<>();
            for (String system : systems) {
                if (!(boolean) h(TownsteadV1Binding.SET_SYSTEM_ENABLED).invoke(settings, system)) {
                    disabled.add(system);
                }
            }
            boolean conversations = (boolean) h(TownsteadV1Binding.SET_FLAG)
                    .invoke(settings, TownsteadSystems.CONVERSATIONS_ENABLED_KEY, true);
            return new TownsteadSettingsView(TownsteadSettingsView.Source.KNOWN, systems, disabled, conversations, time);
        } catch (Throwable t) {
            report("settings", t);
            return TownsteadSettingsView.failed(time);
        }
    }

    // --- careers, work, hangouts, village, politics ---------------------------------------------

    @Override
    public TownsteadCareerView career(Entity villager) {
        if (villager == null || professions == null || villagers == null || !bound(TownsteadCapability.READ_CAREER)) {
            return TownsteadCareerView.EMPTY;
        }
        try {
            Object snapshot = optional(h(TownsteadV1Binding.VILLAGERS_SNAPSHOT).invoke(villagers, villager));
            if (snapshot == null) {
                return TownsteadCareerView.EMPTY;
            }
            String professionId = str(h(TownsteadV1Binding.V_PROFESSION_ID).invoke(snapshot));
            Object career = optional(h(TownsteadV1Binding.PROF_CAREER).invoke(professions, villager));
            String vocation = "";
            Set<String> history = Set.of();
            Set<String> acquired = Set.of();
            Set<String> skills = Set.of();
            Map<String, String> active = Map.of();
            if (career != null) {
                vocation = str(optional(h(TownsteadV1Binding.C_VOCATION).invoke(career)));
                history = stringSet(h(TownsteadV1Binding.C_HISTORY).invoke(career));
                acquired = stringSet(h(TownsteadV1Binding.C_ACQUIRED).invoke(career));
                skills = stringSet(h(TownsteadV1Binding.C_SKILLS).invoke(career));
                active = stringMap(h(TownsteadV1Binding.C_ACTIVE).invoke(career));
            }
            Component display = null;
            boolean hidden = false;
            boolean progressive = false;
            List<String> levelNames = List.of();
            int tier = 0;
            int maxTier = 0;
            int xp = 0;
            int toNext = 0;
            if (!professionId.isEmpty()) {
                Object def = optional(h(TownsteadV1Binding.PROF_PROFESSION).invoke(professions, professionId));
                if (def != null) {
                    display = component(h(TownsteadV1Binding.PS_DISPLAY).invoke(def));
                    hidden = (boolean) h(TownsteadV1Binding.PS_HIDDEN).invoke(def);
                    progressive = optional(h(TownsteadV1Binding.PS_TRACK).invoke(def)) != null;
                    levelNames = stringList(h(TownsteadV1Binding.PS_LEVEL_NAMES).invoke(def));
                }
                Object progress = optional(h(TownsteadV1Binding.PROF_PROGRESS).invoke(professions, villager, professionId));
                if (progress != null) {
                    progressive = true;
                    tier = (int) h(TownsteadV1Binding.PP_TIER).invoke(progress);
                    maxTier = (int) h(TownsteadV1Binding.PP_MAX_TIER).invoke(progress);
                    xp = (int) h(TownsteadV1Binding.PP_XP).invoke(progress);
                    toNext = (int) h(TownsteadV1Binding.PP_TO_NEXT).invoke(progress);
                } else {
                    // No track means no tier progression. Never substitute a vanilla trade level.
                    progressive = false;
                }
            }
            return new TownsteadCareerView(true, professionId, display, hidden, progressive, tier, maxTier, xp,
                    toNext, levelNames, vocation, history, acquired, skills, active);
        } catch (Throwable t) {
            report("career", t);
            return TownsteadCareerView.EMPTY;
        }
    }

    /**
     * The worksite this villager is Townstead's current driver of, found among its home village's
     * worksites. A villager without a home village is unknown rather than unassigned: the API lists
     * worksites per village, so one elsewhere cannot be ruled out.
     */
    @Override
    public TownsteadWorkView work(Entity villager) {
        if (villager == null || villager.getServer() == null || work == null || villagers == null
                || !bound(TownsteadCapability.READ_WORK)) {
            return TownsteadWorkView.EMPTY;
        }
        try {
            Object snapshot = optional(h(TownsteadV1Binding.VILLAGERS_SNAPSHOT).invoke(villagers, villager));
            Object home = snapshot == null ? null : optional(h(TownsteadV1Binding.V_HOME).invoke(snapshot));
            if (home == null) {
                return TownsteadWorkView.EMPTY;
            }
            MinecraftServer server = villager.getServer();
            UUID self = villager.getUUID();
            if (!(h(TownsteadV1Binding.WORK_SITES).invoke(work, server, home) instanceof List<?> sites)) {
                return TownsteadWorkView.EMPTY;
            }
            for (Object site : sites) {
                if (site == null || !self.equals(optional(h(TownsteadV1Binding.WS_DRIVER).invoke(site)))) {
                    continue;
                }
                long id = (long) h(TownsteadV1Binding.WS_ID).invoke(site);
                List<TownsteadWorkView.Order> orders = new ArrayList<>();
                if (h(TownsteadV1Binding.WORK_ORDERS).invoke(work, server, id) instanceof List<?> list) {
                    for (Object order : list) {
                        if (order == null) {
                            continue;
                        }
                        Object restricted = optional(h(TownsteadV1Binding.O_VILLAGER).invoke(order));
                        orders.add(new TownsteadWorkView.Order(
                                str(h(TownsteadV1Binding.O_PRODUCT_NAME).invoke(order)),
                                str(h(TownsteadV1Binding.O_OUTPUT).invoke(order)),
                                lower(str(h(TownsteadV1Binding.O_KIND).invoke(order))),
                                lower(str(h(TownsteadV1Binding.O_MODE).invoke(order))),
                                (int) h(TownsteadV1Binding.O_TARGET).invoke(order),
                                (boolean) h(TownsteadV1Binding.O_PAUSED).invoke(order),
                                str(optional(h(TownsteadV1Binding.O_PROFESSION).invoke(order))),
                                (int) h(TownsteadV1Binding.O_MIN_RANK).invoke(order),
                                self.equals(restricted),
                                restricted != null && !self.equals(restricted)));
                    }
                }
                return new TownsteadWorkView(true, true, id, str(h(TownsteadV1Binding.WS_NAME).invoke(site)), orders);
            }
            return TownsteadWorkView.UNASSIGNED;
        } catch (Throwable t) {
            report("work", t);
            return TownsteadWorkView.EMPTY;
        }
    }

    @Override
    public TownsteadHangoutView hangout(Entity villager) {
        if (villager == null || hangouts == null || !bound(TownsteadCapability.READ_HANGOUTS)) {
            return TownsteadHangoutView.EMPTY;
        }
        try {
            Object visit = optional(h(TownsteadV1Binding.HANGOUT_VISIT).invoke(hangouts, villager));
            if (visit == null) {
                return TownsteadHangoutView.NONE;
            }
            return new TownsteadHangoutView(true, true,
                    str(h(TownsteadV1Binding.HV_VENUE).invoke(visit)),
                    str(h(TownsteadV1Binding.HV_PHASE).invoke(visit)),
                    str(h(TownsteadV1Binding.HV_POSTURE).invoke(visit)),
                    str(h(TownsteadV1Binding.HV_EXIT).invoke(visit)));
        } catch (Throwable t) {
            report("hangout", t);
            return TownsteadHangoutView.EMPTY;
        }
    }

    @Override
    public TownsteadVillageView village(Entity villager) {
        if (villager == null || villager.getServer() == null || villages == null
                || !bound(TownsteadCapability.READ_VILLAGE)) {
            return TownsteadVillageView.EMPTY;
        }
        try {
            Object id = optional(h(TownsteadV1Binding.VILLAGES_HOME_OF).invoke(villages, villager));
            if (id == null) {
                return TownsteadVillageView.EMPTY;
            }
            Object snapshot = optional(h(TownsteadV1Binding.VILLAGES_BY_ID).invoke(villages, villager.getServer(), id));
            if (snapshot == null) {
                return TownsteadVillageView.EMPTY;
            }
            String culture = str(optional(h(TownsteadV1Binding.VS_CULTURE).invoke(snapshot)));
            boolean resident = h(TownsteadV1Binding.VS_RESIDENTS).invoke(snapshot) instanceof List<?> residents
                    && residents.contains(villager.getUUID());
            return new TownsteadVillageView(true,
                    str(h(TownsteadV1Binding.VID_DIMENSION).invoke(id)),
                    (int) h(TownsteadV1Binding.VID_ID).invoke(id),
                    str(h(TownsteadV1Binding.VS_NAME).invoke(snapshot)),
                    culture,
                    !culture.isEmpty() && cultureIds().contains(culture),
                    (boolean) h(TownsteadV1Binding.VS_PLAYER_FOUNDED).invoke(snapshot),
                    resident);
        } catch (Throwable t) {
            report("village", t);
            return TownsteadVillageView.EMPTY;
        }
    }

    @Override
    public Set<String> cultureIds() {
        if (registries == null || !bound(TownsteadCapability.READ_VILLAGE)) {
            return Set.of();
        }
        try {
            return stringSet(h(TownsteadV1Binding.REG_CULTURES).invoke(registries));
        } catch (Throwable t) {
            report("cultureIds", t);
            return Set.of();
        }
    }

    @Override
    public TownsteadGovernanceView governance(ServerLevel level, int villageId) {
        if (level == null || villageId < 0 || politics == null || villages == null
                || !bound(TownsteadCapability.READ_POLITICS) || !bound(TownsteadCapability.READ_SPIRIT)) {
            return TownsteadGovernanceView.EMPTY;
        }
        try {
            Object id = villageIdOf(level, villageId);
            if (id == null) {
                return TownsteadGovernanceView.EMPTY;
            }
            Object faction = optional(h(TownsteadV1Binding.POL_FACTION).invoke(politics, level.getServer(), id));
            if (faction == null) {
                return TownsteadGovernanceView.EMPTY;
            }
            Object factionId = h(TownsteadV1Binding.F_ID).invoke(faction);
            Object governance = factionId == null ? null
                    : optional(h(TownsteadV1Binding.POL_GOVERNANCE).invoke(politics, level.getServer(), factionId));
            return new TownsteadGovernanceView(true, str(factionId), str(h(TownsteadV1Binding.F_NAME).invoke(faction)),
                    governance == null ? "" : str(h(TownsteadV1Binding.G_FORM).invoke(governance)),
                    governance == null ? "" : str(optional(h(TownsteadV1Binding.G_PROVIDER).invoke(governance))),
                    governance == null ? "" : lower(str(optional(h(TownsteadV1Binding.G_BAND).invoke(governance)))));
        } catch (Throwable t) {
            report("governance", t);
            return TownsteadGovernanceView.EMPTY;
        }
    }

    // --- Chronicles -------------------------------------------------------------------------------

    @Override
    public boolean archiveAvailable() {
        if (chronicles == null || !bound(TownsteadCapability.READ_CHRONICLES)) {
            return false;
        }
        try {
            return (boolean) h(TownsteadV1Binding.CHR_AVAILABLE).invoke(chronicles);
        } catch (Throwable t) {
            report("archiveAvailable", t);
            return false;
        }
    }

    @Override
    public CompletableFuture<TownsteadPage<TownsteadStoryView>> knownStories(UUID knower, Object cursor, int limit) {
        if (knower == null || beliefs == null || !bound(TownsteadCapability.READ_CHRONICLES)) {
            return CompletableFuture.failedFuture(new IllegalStateException("Chronicles are not bound"));
        }
        try {
            Object start = cursor != null ? cursor : r.constant(TownsteadV1Binding.CURSOR_START);
            int bounded = Math.max(1, Math.min(MAX_PAGE, limit));
            Object raw = h(TownsteadV1Binding.BEL_KNOWN).invoke(beliefs, knower, start, bounded);
            if (!(raw instanceof CompletableFuture<?> future)) {
                return CompletableFuture.failedFuture(new IllegalStateException("knownStories returned no future"));
            }
            // Runs on Townstead's reader thread: it reads immutable records and touches no game state.
            return future.thenApply(this::storyPage);
        } catch (Throwable t) {
            report("knownStories", t);
            return CompletableFuture.failedFuture(t);
        }
    }

    private TownsteadPage<TownsteadStoryView> storyPage(Object page) {
        if (page == null) {
            return TownsteadPage.empty();
        }
        try {
            List<TownsteadStoryView> items = new ArrayList<>();
            if (h(TownsteadV1Binding.PAGE_ITEMS).invoke(page) instanceof List<?> list) {
                for (Object story : list) {
                    if (story == null) {
                        continue;
                    }
                    items.add(new TownsteadStoryView(
                            (long) h(TownsteadV1Binding.KS_EVENT).invoke(story),
                            (long) h(TownsteadV1Binding.KS_ACCOUNT).invoke(story),
                            (float) h(TownsteadV1Binding.KS_FIDELITY).invoke(story),
                            (long) h(TownsteadV1Binding.KS_LEARNED).invoke(story),
                            str(h(TownsteadV1Binding.KS_CHANNEL).invoke(story)),
                            str(h(TownsteadV1Binding.KS_TEMPLATE).invoke(story)),
                            (long) h(TownsteadV1Binding.KS_EVENT_DAY).invoke(story),
                            (int) h(TownsteadV1Binding.KS_VILLAGE).invoke(story),
                            (float) h(TownsteadV1Binding.KS_MAGNITUDE).invoke(story),
                            lower(str(h(TownsteadV1Binding.KS_REACH).invoke(story)))));
                }
            }
            boolean more = (boolean) h(TownsteadV1Binding.PAGE_HAS_MORE).invoke(page);
            return new TownsteadPage<>(items, more, more ? h(TownsteadV1Binding.PAGE_NEXT).invoke(page) : null);
        } catch (Throwable t) {
            throw new IllegalStateException("could not read a knownStories page", t);
        }
    }

    @Override
    public OptionalLong emitChronicle(ServerLevel level, Entity actor, Entity other, String triggerKey,
                                      float magnitude, Map<String, String> params) {
        if (level == null || !(actor instanceof LivingEntity living) || triggerKey == null || chronicles == null
                || !bound(TownsteadCapability.PUBLISH_CHRONICLE)) {
            return OptionalLong.empty();
        }
        try {
            Object result = h(TownsteadV1Binding.CHR_EMIT).invoke(chronicles, level, living,
                    other instanceof LivingEntity counterpart ? counterpart : null, triggerKey, magnitude,
                    params == null ? Map.of() : Map.copyOf(params));
            return result instanceof OptionalLong id ? id : OptionalLong.empty();
        } catch (Throwable t) {
            report("emitChronicle", t);
            return OptionalLong.empty();
        }
    }

    // --- Persona, story and costume ownership fallbacks -----------------------------------------

    @Override
    public TownsteadPersonaView persona(Entity villager) {
        if (villager == null || !bound(TownsteadCapability.STORY_POLICY)) {
            return TownsteadPersonaView.UNKNOWN;
        }
        try {
            Object id = h(TownsteadV1Binding.PERSONA_OF).invoke(villager);
            return id == null ? TownsteadPersonaView.ORDINARY : new TownsteadPersonaView(true, true, id.toString());
        } catch (Throwable t) {
            report("persona", TownsteadCapability.STORY_POLICY, t);
            return TownsteadPersonaView.UNKNOWN;
        }
    }

    @Override
    @Nullable
    public UnaryOperator<String> nameMask(ServerPlayer viewer) {
        return mask(TownsteadV1Binding.NAME_MASK_FOR_PLAYER, TownsteadCapability.PERSONA_NAME_MASK, viewer, "nameMask");
    }

    @Override
    @Nullable
    public UnaryOperator<String> publicNameMask(MinecraftServer server) {
        return mask(TownsteadV1Binding.NAME_MASK_FOR_ANYONE, TownsteadCapability.PERSONA_PUBLIC_MASK, server,
                "publicNameMask");
    }

    /**
     * {@code null} when the mask cannot be obtained, and an operator that answers {@code null} for a
     * text it failed to mask: this adapter has Personas, so the raw text is never a safe fallback.
     */
    @Nullable
    @SuppressWarnings("unchecked")
    private UnaryOperator<String> mask(Member member, TownsteadCapability capability, @Nullable Object argument,
                                       String site) {
        if (argument == null || !bound(capability)) {
            return null;
        }
        try {
            Object raw = h(member).invoke(argument);
            if (!(raw instanceof Function<?, ?> function)) {
                return null;
            }
            Function<String, String> typed = (Function<String, String>) function;
            return text -> {
                if (text == null || text.isEmpty()) {
                    return text;
                }
                try {
                    return typed.apply(text);
                } catch (Throwable t) {
                    report(site, capability, t);
                    return null;
                }
            };
        } catch (Throwable t) {
            report(site, capability, t);
            return null;
        }
    }

    @Override
    public TownsteadProbe storyOwns(ServerPlayer viewer, Entity villager) {
        if (viewer == null || villager == null || !bound(TownsteadCapability.STORY_CANDIDATE)) {
            return TownsteadProbe.UNKNOWN;
        }
        try {
            Object givers = h(TownsteadV1Binding.STORY_ACTIVE_GIVERS).invoke(viewer);
            if (givers instanceof java.util.Collection<?> set && set.contains(villager.getUUID())) {
                return TownsteadProbe.YES;
            }
            if (!McaCompat.isMcaVillager(villager)) {
                // storyOf takes MCA's villager type: anything else cannot carry a story offer.
                return TownsteadProbe.NO;
            }
            return TownsteadProbe.of(h(TownsteadV1Binding.STORY_OF).invoke(viewer, villager) != null);
        } catch (Throwable t) {
            report("storyOwns", TownsteadCapability.STORY_CANDIDATE, t);
            return TownsteadProbe.UNKNOWN;
        }
    }

    @Override
    public TownsteadProbe personaById(MinecraftServer server, UUID villager) {
        if (server == null || villager == null || !bound(TownsteadCapability.PERSONA_REGISTRY)
                || !server.isSameThread()) {
            return TownsteadProbe.UNKNOWN;
        }
        try {
            Object registry = h(TownsteadV1Binding.PERSONA_REGISTRY_GET).invoke(server);
            if (registry == null) {
                return TownsteadProbe.UNKNOWN;
            }
            return TownsteadProbe.of((boolean) h(TownsteadV1Binding.PERSONA_REGISTRY_IS).invoke(registry, villager));
        } catch (Throwable t) {
            report("personaById", TownsteadCapability.PERSONA_REGISTRY, t);
            return TownsteadProbe.UNKNOWN;
        }
    }

    @Override
    public Optional<Set<UUID>> storyGivers(ServerPlayer player) {
        if (player == null || !bound(TownsteadCapability.STORY_CANDIDATE)
                || player.getServer() == null || !player.getServer().isSameThread()) {
            return Optional.empty();
        }
        try {
            Object givers = h(TownsteadV1Binding.STORY_ACTIVE_GIVERS).invoke(player);
            if (!(givers instanceof java.util.Collection<?> collection)) {
                return Optional.empty();
            }
            Set<UUID> out = new LinkedHashSet<>();
            for (Object id : collection) {
                if (id instanceof UUID uuid) {
                    out.add(uuid);
                }
            }
            return Optional.of(Set.copyOf(out));
        } catch (Throwable t) {
            report("storyGivers", TownsteadCapability.STORY_CANDIDATE, t);
            return Optional.empty();
        }
    }

    @Override
    public TownsteadProbe inScene(Entity villager) {
        if (villager == null || !bound(TownsteadCapability.STORY_SCENE)) {
            return TownsteadProbe.UNKNOWN;
        }
        if (!McaCompat.isMcaVillager(villager)) {
            return TownsteadProbe.NO;
        }
        try {
            return TownsteadProbe.of((boolean) h(TownsteadV1Binding.STORY_IN_SCENE).invoke(villager));
        } catch (Throwable t) {
            report("inScene", TownsteadCapability.STORY_SCENE, t);
            return TownsteadProbe.UNKNOWN;
        }
    }

    @Override
    public TownsteadProbe careerTreeLink(Entity villager) {
        if (villager == null || !bound(TownsteadCapability.CAREER_TREE_LINK)) {
            return TownsteadProbe.UNKNOWN;
        }
        if (!McaCompat.isMcaVillager(villager)) {
            return TownsteadProbe.NO;
        }
        try {
            return TownsteadProbe.of((boolean) h(TownsteadV1Binding.CAREER_IS_SCRIBE).invoke(villager)
                    && (boolean) h(TownsteadV1Binding.CAREER_ON_DUTY).invoke(villager));
        } catch (Throwable t) {
            report("careerTreeLink", TownsteadCapability.CAREER_TREE_LINK, t);
            return TownsteadProbe.UNKNOWN;
        }
    }

    @Override
    public TownsteadProbe costumeHost(Entity entity) {
        if (entity == null || !bound(TownsteadCapability.COSTUME_HOST)) {
            return TownsteadProbe.UNKNOWN;
        }
        try {
            return TownsteadProbe.of((boolean) h(TownsteadV1Binding.COSTUME_HAS).invoke(entity));
        } catch (Throwable t) {
            report("costumeHost", TownsteadCapability.COSTUME_HOST, t);
            return TownsteadProbe.UNKNOWN;
        }
    }

    // --- Events -----------------------------------------------------------------------------------

    @Override
    public AutoCloseable subscribeEvents(Consumer<TownsteadSignal> sink) {
        if (sink == null || events == null || !bound(TownsteadCapability.EVENTS)) {
            lastSubscription = SubscriptionReport.NONE;
            return () -> {
            };
        }
        List<Object> subscriptions = new ArrayList<>();
        List<String> failedKinds = new ArrayList<>();
        V1EventTranslator translator = new V1EventTranslator(r, this::report);
        for (Map.Entry<Member, Function<Object, TownsteadSignal>> entry : translator.translators().entrySet()) {
            Object type = r.constant(entry.getKey());
            if (!(type instanceof Class<?>)) {
                continue;
            }
            Function<Object, TownsteadSignal> translate = entry.getValue();
            Consumer<Object> listener = event -> {
                TownsteadSignal signal;
                try {
                    signal = translate.apply(event);
                } catch (Throwable t) {
                    report("event " + entry.getKey(), t);
                    return;
                }
                if (signal != null) {
                    sink.accept(signal);
                }
            };
            try {
                Object subscription = h(TownsteadV1Binding.EVENTS_SUBSCRIBE).invoke(events, type, listener);
                if (subscription != null) {
                    subscriptions.add(subscription);
                } else {
                    failedKinds.add(((Class<?>) type).getSimpleName());
                }
            } catch (Throwable t) {
                failedKinds.add(((Class<?>) type).getSimpleName());
                report("subscribe " + entry.getKey(), t);
            }
        }
        lastSubscription = new SubscriptionReport(subscriptions.size(), failedKinds.size(), List.copyOf(failedKinds));
        return () -> {
            for (Object subscription : subscriptions) {
                try {
                    h(TownsteadV1Binding.SUB_CLOSE).invoke(subscription);
                } catch (Throwable t) {
                    report("unsubscribe", t);
                }
            }
            subscriptions.clear();
        };
    }

    // --- conversions ------------------------------------------------------------------------------

    /** An {@code Optional}'s value, or null; anything else passes through. */
    @Nullable
    static Object optional(@Nullable Object value) {
        if (value instanceof Optional<?> optional) {
            return optional.orElse(null);
        }
        return value;
    }

    static String str(@Nullable Object value) {
        return value == null ? "" : value.toString();
    }

    static String lower(String value) {
        return value.toLowerCase(Locale.ROOT);
    }

    @Nullable
    private static Component component(@Nullable Object value) {
        return value instanceof Component text ? text : null;
    }

    private static BlockPos pos(@Nullable Object value) {
        return value instanceof BlockPos pos ? pos : BlockPos.ZERO;
    }

    private static UUID uuid(@Nullable Object value) {
        if (value instanceof UUID uuid) {
            return uuid;
        }
        try {
            String raw = str(value);
            return raw.isEmpty() ? new UUID(0L, 0L) : UUID.fromString(raw);
        } catch (IllegalArgumentException e) {
            return new UUID(0L, 0L);
        }
    }

    static List<String> stringList(@Nullable Object value) {
        if (!(value instanceof List<?> list)) {
            return List.of();
        }
        List<String> out = new ArrayList<>(list.size());
        for (Object entry : list) {
            out.add(str(entry));
        }
        return List.copyOf(out);
    }

    private static List<Integer> intList(@Nullable Object value) {
        if (!(value instanceof List<?> list)) {
            return List.of();
        }
        List<Integer> out = new ArrayList<>(list.size());
        for (Object entry : list) {
            out.add(entry instanceof Number number ? number.intValue() : 0);
        }
        return List.copyOf(out);
    }

    static Set<String> stringSet(@Nullable Object value) {
        if (!(value instanceof Iterable<?> items)) {
            return Set.of();
        }
        Set<String> out = new LinkedHashSet<>();
        for (Object entry : items) {
            String text = str(entry);
            if (!text.isEmpty()) {
                out.add(text);
            }
        }
        return Set.copyOf(out);
    }

    private static Map<String, String> stringMap(@Nullable Object value) {
        if (!(value instanceof Map<?, ?> map)) {
            return Map.of();
        }
        Map<String, String> out = new HashMap<>();
        for (Map.Entry<?, ?> entry : map.entrySet()) {
            out.put(str(entry.getKey()), str(entry.getValue()));
        }
        return Map.copyOf(out);
    }

    private static Map<String, Float> floatMap(@Nullable Object value) {
        if (!(value instanceof Map<?, ?> map)) {
            return Map.of();
        }
        Map<String, Float> out = new HashMap<>();
        for (Map.Entry<?, ?> entry : map.entrySet()) {
            if (entry.getValue() instanceof Number number) {
                out.put(str(entry.getKey()), number.floatValue());
            }
        }
        return Map.copyOf(out);
    }

    private static Map<String, Integer> intMap(@Nullable Object value) {
        if (!(value instanceof Map<?, ?> map)) {
            return Map.of();
        }
        Map<String, Integer> out = new HashMap<>();
        for (Map.Entry<?, ?> entry : map.entrySet()) {
            if (entry.getValue() instanceof Number number) {
                out.put(str(entry.getKey()), number.intValue());
            }
        }
        return Map.copyOf(out);
    }

    /**
     * As {@link #report(String, Throwable)}, and a failure that cannot heal withdraws {@code capability}
     * for the rest of this world (see {@link #broken}). Fatal VM errors are rethrown, never swallowed.
     */
    void report(String site, TownsteadCapability capability, Throwable t) {
        Throwable cause = t instanceof java.lang.reflect.InvocationTargetException ite && ite.getCause() != null
                ? ite.getCause() : t;
        if (cause instanceof VirtualMachineError fatal) {
            throw fatal;
        }
        if (permanent(cause) && broken.add(capability)) {
            McaConversations.LOGGER.warn("Townstead capability '{}' is withdrawn for this world after '{}' failed with "
                    + "{}; anything depending on it now yields to Townstead.", capability.key(), site,
                    cause.getClass().getSimpleName());
            dev.otectus.mcaconversations.compat.Townstead.bumpGeneration();
        }
        report(site, t);
    }

    /** A failure the same call would repeat: the binding itself is wrong for this build. */
    static boolean permanent(Throwable cause) {
        return cause instanceof LinkageError
                || cause instanceof java.lang.invoke.WrongMethodTypeException
                || cause instanceof ClassCastException;
    }

    /** One WARN per failing site per session; the status command lists them all. */
    void report(String site, Throwable t) {
        Throwable cause = t instanceof java.lang.reflect.InvocationTargetException ite && ite.getCause() != null
                ? ite.getCause() : t;
        String causeClass = cause.getClass().getSimpleName();
        long tick = dev.otectus.mcaconversations.compat.policy.PersonaAccess.serverTick();
        siteHealth.compute(site, (key, prior) -> prior == null ? new SiteFailure(key, causeClass, 1, tick)
                : new SiteFailure(key, prior.causeClass(), prior.count() + 1, prior.firstTick()));
        if (failures.putIfAbsent(site, cause.getClass().getSimpleName()
                + (cause.getMessage() == null ? "" : " " + cause.getMessage())) == null) {
            McaConversations.LOGGER.warn("Townstead API v1 read '{}' failed; falling back to the neutral value for "
                    + "the rest of this session. Please report this with your Townstead version.", site, t);
        }
    }
}
