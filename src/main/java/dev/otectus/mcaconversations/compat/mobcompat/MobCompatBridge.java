package dev.otectus.mcaconversations.compat.mobcompat;

import dev.otectus.mcaconversations.McaConversations;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.ForgeRegistries;

import java.lang.reflect.Method;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * Reflection-only runtime bridge into {@code MCA: Mob Compatibility}'s public read-only API.
 *
 * <p>Stores all external type names as dotted strings so {@code mcamobcompat} remains strictly
 * optional and never appears in static bytecode references. Also falls back cleanly to MobCompat's
 * {@code mcamobcompat:guard} persistent UUID link when reading a proxy's live native body.
 */
public final class MobCompatBridge {

    public static final String MOD_ID = "mcamobcompat";
    public static final String PROXY_TAG = "mcamobcompat_proxy";
    public static final String PERSISTENT_GUARD_UUID = "mcamobcompat:guard";

    private static final String API_CLASS = "dev.otectus.mcamobcompat.api.MobCompatibilityAPI";
    private static final String SURRENDER_INFO_CLASS = "dev.otectus.mcamobcompat.api.SurrenderInfo";
    private static final String REDEMPTION_RESULT_CLASS =
            "dev.otectus.mcamobcompat.api.MobCompatibilityAPI$RedemptionResult";

    /** Hardcoded non-NPC entities (constructs, projectiles, seats, spawn helpers) excluded from social creation. */
    private static final java.util.Set<String> NON_NPC_EXCLUSIONS = java.util.Set.of(
            "millager:bee_golem",
            "millager:explosive_arrow",
            "millager:molotov_cocktail",
            "millager:molotov_cocktail_plus",
            "millager:tnt_projectile",
            "villagerpatrols:camping_seat",
            "villagerpatrols:wizard_magic_projectile",
            "villagerpatrols:shadow_rider_spawn");

    public record SurrenderSnapshot(
            String stage,
            String cause,
            String initialCause,
            Optional<UUID> triggerPlayer,
            int betrayalCount,
            Optional<UUID> lastBetrayer,
            boolean redeemed,
            Optional<UUID> redeemedBy,
            String formerAdapter,
            String formerActorType,
            String redemptionItemId) {

        public static final SurrenderSnapshot EMPTY = new SurrenderSnapshot(
                "none", "", "", Optional.empty(), 0, Optional.empty(),
                false, Optional.empty(), "", "", "");

        public boolean isCalmlySurrendered() {
            return !redeemed && "surrendered".equalsIgnoreCase(stage);
        }

        public boolean isRetaliating() {
            return "retaliating".equalsIgnoreCase(stage);
        }

        public boolean hasHistory() {
            return redeemed
                    || isCalmlySurrendered()
                    || isRetaliating()
                    || (initialCause != null && !initialCause.isBlank())
                    || betrayalCount > 0;
        }
    }

    public record DialogueRedeemResult(boolean succeeded, String messageKey, Optional<UUID> residentUuid) {
        public static final DialogueRedeemResult FAILED = new DialogueRedeemResult(false, "", Optional.empty());
    }

    private static volatile boolean initialized = false;
    private static volatile boolean apiBound = false;
    private static volatile boolean surrenderApiBound = false;
    private static volatile String initDetail = "Unchecked";

    private static Method characterInfoMethod;
    private static Method characterActorMethod;
    private static Method characterIdentityMethod;
    private static Method characterUuidMethod;
    private static Method isProxyMethod;
    private static Method isCharacterActorMethod;
    private static Method maySocializeMethod;
    private static Method isHostileCharacterMethod;

    private static Method infoCharacterMethod;
    private static Method infoActorMethod;
    private static Method infoGenerationMethod;
    private static Method infoAdapterMethod;
    private static Method infoActorTypeMethod;
    private static Method infoStandingMethod;
    private static Method infoLifecycleMethod;
    private static Method infoLawEnforcementMethod;
    private static Method infoNativeTradingMethod;
    private static Method infoCivilianMethod;
    private static Method infoQuestGiverMethod;

    // 0.4.0 surrender & redemption optional bindings
    private static Method surrenderInfoMethod;
    private static Method isCalmlySurrenderedMethod;
    private static Method isRedeemedMethod;
    private static Method redemptionItemDisplayNameMethod;
    private static Method redemptionItemIdMethod;
    private static Method redeemFromDialogueMethod;

    private static Method siStageMethod;
    private static Method siCauseMethod;
    private static Method siInitialCauseMethod;
    private static Method siTriggerPlayerMethod;
    private static Method siBetrayalCountMethod;
    private static Method siLastBetrayerMethod;
    private static Method siRedeemedMethod;
    private static Method siRedeemedByMethod;
    private static Method siFormerAdapterMethod;
    private static Method siFormerActorTypeMethod;
    private static Method siRedemptionItemIdMethod;

    private static Method rrSucceededMethod;
    private static Method rrMessageKeyMethod;
    private static Method rrResidentUuidMethod;

    private MobCompatBridge() {
    }

    public static boolean isLoaded() {
        try {
            ModList mods = ModList.get();
            return mods != null && mods.isLoaded(MOD_ID);
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean isBound() {
        ensureInit();
        return apiBound;
    }

    public static String statusDetail() {
        ensureInit();
        return initDetail;
    }

    private static void ensureInit() {
        if (initialized) {
            return;
        }
        synchronized (MobCompatBridge.class) {
            if (initialized) {
                return;
            }
            if (!isLoaded()) {
                apiBound = false;
                initDetail = "Mod not installed";
                initialized = true;
                return;
            }
            try {
                ClassLoader loader = MobCompatBridge.class.getClassLoader();
                Class<?> api = Class.forName(API_CLASS, false, loader);
                characterInfoMethod = api.getMethod("characterInfo", Entity.class);
                characterActorMethod = api.getMethod("characterActor", Entity.class);
                characterIdentityMethod = optionalMethod(api, "characterIdentity", Entity.class);
                characterUuidMethod = optionalMethod(api, "characterUuid", Entity.class);
                isProxyMethod = optionalMethod(api, "isProxy", Entity.class);
                isCharacterActorMethod = optionalMethod(api, "isCharacterActor", Entity.class);
                maySocializeMethod = api.getMethod("maySocialize", Entity.class, Player.class);
                isHostileCharacterMethod = api.getMethod("isHostileCharacter", Entity.class);

                Class<?> infoClass = Class.forName("dev.otectus.mcamobcompat.api.CharacterInfo", false, loader);
                infoCharacterMethod = optionalMethod(infoClass, "character");
                infoActorMethod = optionalMethod(infoClass, "actor");
                infoGenerationMethod = optionalMethod(infoClass, "generation");
                infoAdapterMethod = infoClass.getMethod("adapter");
                infoActorTypeMethod = infoClass.getMethod("actorType");
                infoStandingMethod = infoClass.getMethod("standing");
                infoLifecycleMethod = infoClass.getMethod("lifecycle");
                infoLawEnforcementMethod = infoClass.getMethod("lawEnforcement");
                infoNativeTradingMethod = infoClass.getMethod("nativeTrading");
                infoCivilianMethod = optionalMethod(infoClass, "civilian");
                infoQuestGiverMethod = optionalMethod(infoClass, "questGiver");

                apiBound = true;
                bindSurrenderApi(loader, api);
                initDetail = surrenderApiBound
                        ? "Bound to MobCompatibilityAPI (0.4.1+ surrender/redemption active)"
                        : "Bound to MobCompatibilityAPI (pre-0.4.1)";
            } catch (Throwable t) {
                apiBound = false;
                surrenderApiBound = false;
                initDetail = "Binding failed (" + t.getClass().getSimpleName() + ")";
                McaConversations.LOGGER.debug("MobCompatibilityAPI reflection init failed; falling back to NBT tags", t);
            }
            initialized = true;
        }
    }

    private static void bindSurrenderApi(ClassLoader loader, Class<?> api) {
        try {
            surrenderInfoMethod = api.getMethod("surrenderInfo", Entity.class);
            isCalmlySurrenderedMethod = api.getMethod("isCalmlySurrendered", Entity.class);
            try {
                isRedeemedMethod = api.getMethod("isRedeemedCharacter", Entity.class);
            } catch (NoSuchMethodException fallback) {
                isRedeemedMethod = api.getMethod("isRedeemed", Entity.class);
            }
            redemptionItemDisplayNameMethod = api.getMethod("redemptionItemDisplayName");
            redemptionItemIdMethod = api.getMethod("redemptionItemId");
            redeemFromDialogueMethod = api.getMethod("redeemFromDialogue", ServerPlayer.class, Entity.class);

            Class<?> siClass = Class.forName(SURRENDER_INFO_CLASS, false, loader);
            siStageMethod = siClass.getMethod("stage");
            siCauseMethod = siClass.getMethod("cause");
            siInitialCauseMethod = siClass.getMethod("initialCause");
            siTriggerPlayerMethod = siClass.getMethod("triggerPlayer");
            siBetrayalCountMethod = siClass.getMethod("betrayalCount");
            siLastBetrayerMethod = siClass.getMethod("lastBetrayer");
            siRedeemedMethod = siClass.getMethod("redeemed");
            siRedeemedByMethod = siClass.getMethod("redeemedBy");
            siFormerAdapterMethod = siClass.getMethod("formerAdapter");
            siFormerActorTypeMethod = siClass.getMethod("formerActorType");
            siRedemptionItemIdMethod = siClass.getMethod("redemptionItemId");

            Class<?> rrClass = Class.forName(REDEMPTION_RESULT_CLASS, false, loader);
            rrSucceededMethod = rrClass.getMethod("succeeded");
            rrMessageKeyMethod = rrClass.getMethod("messageKey");
            rrResidentUuidMethod = rrClass.getMethod("residentUuid");

            surrenderApiBound = true;
        } catch (Throwable t) {
            surrenderApiBound = false;
            McaConversations.LOGGER.debug("MobCompat 0.4.1+ surrender API not bound ({}); continuing with 0.3/0.4.0 bindings",
                    t.getClass().getSimpleName());
        }
    }

    public static boolean hasSurrenderApi() {
        ensureInit();
        return surrenderApiBound;
    }

    private static Method optionalMethod(Class<?> cls, String name, Class<?>... params) {
        try {
            return cls.getMethod(name, params);
        } catch (NoSuchMethodException | LinkageError ignored) {
            return null;
        }
    }

    /** True when {@code actorType} is a construct, projectile, seat, vehicle, or config-excluded type. */
    public static boolean isExcludedActorType(String actorType) {
        if (actorType == null || actorType.isBlank()) {
            return false;
        }
        String norm = actorType.trim().toLowerCase(Locale.ROOT);
        if (NON_NPC_EXCLUSIONS.contains(norm) || norm.startsWith("smallships:")) {
            return true;
        }
        return dev.otectus.mcaconversations.McaConversationsConfig.mobCompatExcludedActorTypes().contains(norm);
    }

    /**
     * Resolves the persistent canonical character UUID shared across actor, hidden MCA identity,
     * and released/redeemed resident forms. Returns empty for ordinary non-MobCompat entities.
     */
    public static Optional<UUID> canonicalCharacterUuid(Entity entity) {
        if (entity == null || !isLoaded()) {
            return Optional.empty();
        }
        ensureInit();
        if (apiBound && characterUuidMethod != null) {
            try {
                Object res = characterUuidMethod.invoke(null, entity);
                if (res instanceof Optional<?> opt && opt.isPresent() && opt.get() instanceof UUID id) {
                    return Optional.of(id);
                }
            } catch (Throwable ignored) {
            }
        }
        if (apiBound && characterInfoMethod != null && infoCharacterMethod != null) {
            try {
                Object optInfo = characterInfoMethod.invoke(null, entity);
                if (optInfo instanceof Optional<?> opt && opt.isPresent()) {
                    Object id = infoCharacterMethod.invoke(opt.get());
                    if (id instanceof UUID uuid) {
                        return Optional.of(uuid);
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        Entity identity = resolveIdentityEntity(entity);
        return identity != null ? Optional.of(identity.getUUID()) : Optional.empty();
    }

    /**
     * Resolves the hidden MCA identity entity for a native MobCompat actor, or returns {@code entity}
     * itself when it is already an MCA villager. Never runs speculative reflection on arbitrary mobs.
     */
    public static Entity resolveIdentityEntity(Entity entity) {
        if (entity == null) {
            return null;
        }
        if (dev.otectus.mcaconversations.compat.McaCompat.isMcaVillager(entity)) {
            return entity;
        }
        if (!isLoaded()) {
            return null;
        }
        ensureInit();
        if (apiBound && characterIdentityMethod != null) {
            try {
                Object res = characterIdentityMethod.invoke(null, entity);
                if (res instanceof Optional<?> opt && opt.isPresent() && opt.get() instanceof Entity id) {
                    return id;
                }
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    /**
     * Returns MobCompat's authoritative {@code CharacterInfo.questGiver()} check when bound and the
     * entity is a MobCompat character; empty for ordinary non-MobCompat villagers.
     */
    public static Optional<Boolean> isQuestGiver(Entity entity) {
        if (entity == null || !isLoaded()) {
            return Optional.empty();
        }
        ensureInit();
        if (!apiBound || characterInfoMethod == null) {
            return Optional.empty();
        }
        try {
            Object optInfo = characterInfoMethod.invoke(null, entity);
            if (!(optInfo instanceof Optional<?> opt) || opt.isEmpty()) {
                return Optional.empty();
            }
            Object info = opt.get();
            if (infoQuestGiverMethod != null) {
                Object val = infoQuestGiverMethod.invoke(info);
                if (val instanceof Boolean b) {
                    return Optional.of(b);
                }
            }
            String standing = stringValue(infoStandingMethod.invoke(info));
            String lifecycle = stringValue(infoLifecycleMethod.invoke(info));
            boolean law = Boolean.TRUE.equals(infoLawEnforcementMethod.invoke(info));
            boolean ok = "ACTIVE".equalsIgnoreCase(lifecycle)
                    && !"HOSTILE".equalsIgnoreCase(standing)
                    && !law;
            return Optional.of(ok);
        } catch (Throwable ignored) {
            return Optional.empty();
        }
    }

    /** Resolves an MCA proxy entity (or native actor) into its {@link MobCompatProfile}. */
    public static Optional<MobCompatProfile> resolve(Entity entity) {
        if (entity == null || !isLoaded()) {
            return Optional.empty();
        }
        ensureInit();
        boolean hostileTag = MobCompatPersons.isHostilePerson(entity);

        String adapter = "";
        String actorType = "";
        String standing = "";
        String lifecycle = "";
        boolean hostileRole = hostileTag;
        boolean nativeTrading = false;
        boolean lawEnforcement = false;
        boolean civilian = !hostileTag;
        boolean questGiver = !hostileTag;
        Optional<UUID> canonicalUuid = Optional.empty();
        Optional<UUID> actorUuid = Optional.empty();
        int generation = 0;

        if (apiBound) {
            try {
                Object optInfo = characterInfoMethod.invoke(null, entity);
                if (optInfo instanceof Optional<?> opt && opt.isPresent()) {
                    Object info = opt.get();
                    adapter = stringValue(infoAdapterMethod.invoke(info));
                    actorType = stringValue(infoActorTypeMethod.invoke(info));
                    standing = stringValue(infoStandingMethod.invoke(info));
                    lifecycle = stringValue(infoLifecycleMethod.invoke(info));
                    nativeTrading = Boolean.TRUE.equals(infoNativeTradingMethod.invoke(info));
                    lawEnforcement = Boolean.TRUE.equals(infoLawEnforcementMethod.invoke(info));
                    hostileRole = hostileRole || "HOSTILE".equalsIgnoreCase(standing);
                    if (infoCharacterMethod != null && infoCharacterMethod.invoke(info) instanceof UUID cu) {
                        canonicalUuid = Optional.of(cu);
                    }
                    if (infoActorMethod != null && infoActorMethod.invoke(info) instanceof UUID au) {
                        actorUuid = Optional.of(au);
                    }
                    if (infoGenerationMethod != null && infoGenerationMethod.invoke(info) instanceof Integer gen) {
                        generation = Math.max(0, gen);
                    }
                    civilian = infoCivilianMethod != null
                            ? Boolean.TRUE.equals(infoCivilianMethod.invoke(info))
                            : (!hostileRole && !lawEnforcement);
                    questGiver = infoQuestGiverMethod != null
                            ? Boolean.TRUE.equals(infoQuestGiverMethod.invoke(info))
                            : (civilian && "ACTIVE".equalsIgnoreCase(lifecycle));
                }
            } catch (Throwable t) {
                McaConversations.LOGGER.debug("MobCompat characterInfo failed", t);
            }
        }

        Entity actor = resolveNativeActor(entity);
        if (actor != null && actorType.isBlank()) {
            ResourceLocation key = ForgeRegistries.ENTITY_TYPES.getKey(actor.getType());
            if (key != null) {
                actorType = key.toString();
            }
        }
        if (actor == null && actorType.isBlank()
                && !dev.otectus.mcaconversations.compat.McaCompat.isMcaVillager(entity)) {
            ResourceLocation key = ForgeRegistries.ENTITY_TYPES.getKey(entity.getType());
            if (key != null && (key.getNamespace().equals("villagerpatrols") || key.getNamespace().equals("millager"))) {
                actorType = key.toString();
                actor = entity;
            }
        }

        if (isExcludedActorType(actorType)) {
            return Optional.empty();
        }
        if (adapter.isBlank() && actorType.isBlank()) {
            return Optional.empty();
        }

        String roleHint = readActorRoleHint(actor, actorType);
        if (roleHint.isBlank() && dev.otectus.mcaconversations.compat.McaCompat.isMcaVillager(entity)) {
            String profId = dev.otectus.mcaconversations.compat.McaCompat.getProfessionId(entity).orElse("");
            if ("millager:commander".equalsIgnoreCase(profId)) {
                roleHint = "millager:commander";
            }
        }
        Optional<MobCompatProfile> profile = MobCompatClassifier.classify(
                adapter, actorType, roleHint, standing, lifecycle, hostileRole, nativeTrading, lawEnforcement);
        if (profile.isEmpty()) {
            return Optional.empty();
        }
        SurrenderSnapshot snap = surrenderInfo(entity);
        boolean temporary = "visitor".equalsIgnoreCase(standing)
                || profile.get().species() == MobCompatSpecies.FANTASY_FACTION
                && ("visitor".equalsIgnoreCase(standing) || adapter.contains("patrol"));
        return Optional.of(profile.get()
                .withSurrenderSnapshot(snap)
                .withIdentityMetadata(canonicalUuid, actorUuid, generation, civilian, questGiver, temporary, ""));
    }

    /** Reads MobCompat 0.4.0 surrender and redemption provenance for {@code entity}, or {@link SurrenderSnapshot#EMPTY}. */
    @SuppressWarnings("unchecked")
    public static SurrenderSnapshot surrenderInfo(Entity entity) {
        if (entity == null || !isLoaded()) {
            return SurrenderSnapshot.EMPTY;
        }
        ensureInit();
        if (!surrenderApiBound || surrenderInfoMethod == null) {
            return SurrenderSnapshot.EMPTY;
        }
        try {
            Object optInfo = surrenderInfoMethod.invoke(null, entity);
            if (!(optInfo instanceof Optional<?> opt) || opt.isEmpty()) {
                return SurrenderSnapshot.EMPTY;
            }
            Object si = opt.get();
            String stage = stringValue(siStageMethod.invoke(si));
            String cause = stringValue(siCauseMethod.invoke(si));
            String initialCause = stringValue(siInitialCauseMethod.invoke(si));
            Optional<UUID> triggerPlayer = optionalUuid(siTriggerPlayerMethod.invoke(si));
            int betrayalCount = siBetrayalCountMethod.invoke(si) instanceof Integer n ? n : 0;
            Optional<UUID> lastBetrayer = optionalUuid(siLastBetrayerMethod.invoke(si));
            boolean redeemed = Boolean.TRUE.equals(siRedeemedMethod.invoke(si));
            Optional<UUID> redeemedBy = optionalUuid(siRedeemedByMethod.invoke(si));
            String formerAdapter = stringValue(siFormerAdapterMethod.invoke(si));
            String formerActorType = stringValue(siFormerActorTypeMethod.invoke(si));
            String redemptionItemId = stringValue(siRedemptionItemIdMethod.invoke(si));
            return new SurrenderSnapshot(
                    stage.isBlank() ? "none" : stage,
                    cause,
                    initialCause,
                    triggerPlayer,
                    betrayalCount,
                    lastBetrayer,
                    redeemed,
                    redeemedBy,
                    formerAdapter,
                    formerActorType,
                    redemptionItemId);
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("MobCompat surrenderInfo failed", t);
            return SurrenderSnapshot.EMPTY;
        }
    }

    /** True only when MobCompat reports the entity is currently calmly surrendered (not retaliating). */
    public static boolean isCalmlySurrendered(Entity entity) {
        if (entity == null || !isLoaded()) {
            return false;
        }
        ensureInit();
        if (!surrenderApiBound || isCalmlySurrenderedMethod == null) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(isCalmlySurrenderedMethod.invoke(null, entity));
        } catch (Throwable t) {
            return false;
        }
    }

    /** True when the villager has MobCompat redemption provenance. */
    public static boolean isRedeemedCharacter(Entity entity) {
        if (entity == null || !isLoaded()) {
            return false;
        }
        ensureInit();
        if (!surrenderApiBound || isRedeemedMethod == null) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(isRedeemedMethod.invoke(null, entity));
        } catch (Throwable t) {
            return false;
        }
    }

    /** Localized display component of MobCompat's configured redemption item. */
    public static Optional<Component> redemptionItemDisplayName() {
        if (!isLoaded()) {
            return Optional.empty();
        }
        ensureInit();
        if (!surrenderApiBound || redemptionItemDisplayNameMethod == null) {
            return Optional.empty();
        }
        try {
            Object res = redemptionItemDisplayNameMethod.invoke(null);
            return res instanceof Component c ? Optional.of(c) : Optional.empty();
        } catch (Throwable t) {
            return Optional.empty();
        }
    }

    /** Registry ID string of MobCompat's configured redemption item. */
    public static Optional<String> redemptionItemId() {
        if (!isLoaded()) {
            return Optional.empty();
        }
        ensureInit();
        if (!surrenderApiBound || redemptionItemIdMethod == null) {
            return Optional.empty();
        }
        try {
            String res = stringValue(redemptionItemIdMethod.invoke(null));
            return res.isBlank() ? Optional.empty() : Optional.of(res);
        } catch (Throwable t) {
            return Optional.empty();
        }
    }

    /** Executes MobCompat's atomic in-dialogue redemption for {@code player} and {@code entity}. */
    public static DialogueRedeemResult redeemFromDialogue(ServerPlayer player, Entity entity) {
        if (player == null || entity == null || !isLoaded()) {
            return DialogueRedeemResult.FAILED;
        }
        ensureInit();
        if (!surrenderApiBound || redeemFromDialogueMethod == null) {
            return DialogueRedeemResult.FAILED;
        }
        try {
            Object res = redeemFromDialogueMethod.invoke(null, player, entity);
            if (res == null) {
                return DialogueRedeemResult.FAILED;
            }
            boolean succeeded = Boolean.TRUE.equals(rrSucceededMethod.invoke(res));
            String messageKey = stringValue(rrMessageKeyMethod.invoke(res));
            Optional<UUID> residentUuid = optionalUuid(rrResidentUuidMethod.invoke(res));
            return new DialogueRedeemResult(succeeded, messageKey, residentUuid);
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("MobCompat redeemFromDialogue failed", t);
            return DialogueRedeemResult.FAILED;
        }
    }

    private static Optional<UUID> optionalUuid(Object value) {
        if (value instanceof Optional<?> opt && opt.isPresent() && opt.get() instanceof UUID id) {
            return Optional.of(id);
        }
        return Optional.empty();
    }

    /** True if MobCompat reports the proxy's lifecycle as suspended, visual-only, deceased, or quarantined. */
    public static boolean isSuspendedOrVisualOnly(Entity entity) {
        if (entity == null || !isLoaded()) {
            return false;
        }
        ensureInit();
        if (!apiBound) {
            return false;
        }
        try {
            Object optInfo = characterInfoMethod.invoke(null, entity);
            if (!(optInfo instanceof Optional<?> opt) || opt.isEmpty()) {
                return false;
            }
            String lifecycle = stringValue(infoLifecycleMethod.invoke(opt.get())).toLowerCase(Locale.ROOT);
            return "suspended".equals(lifecycle)
                    || "visual_only".equals(lifecycle)
                    || "deceased".equals(lifecycle)
                    || "quarantined".equals(lifecycle)
                    || "waiting".equals(lifecycle)
                    || "departed".equals(lifecycle);
        } catch (Throwable t) {
            return false;
        }
    }

    /** Checks MobCompat's live socialization permission for {@code player} if bound. */
    public static Optional<Boolean> maySocialize(Entity entity, Player player) {
        if (entity == null || player == null || !isLoaded()) {
            return Optional.empty();
        }
        ensureInit();
        if (!apiBound || maySocializeMethod == null) {
            return Optional.empty();
        }
        try {
            Object result = maySocializeMethod.invoke(null, entity, player);
            return result instanceof Boolean b ? Optional.of(b) : Optional.empty();
        } catch (Throwable t) {
            return Optional.empty();
        }
    }

    /**
     * Defense-in-depth dialogue permission check alongside {@code McaDialogueHook} (priority 1200).
     * Returns {@code true} whenever MobCompat is absent, unbound, or allows socializing with this
     * villager/proxy; returns {@code false} only when MobCompat explicitly denies access (XM-001).
     */
    public static boolean mayDialogue(Entity entity, Player player) {
        if (entity == null || player == null || !isLoaded()) {
            return true;
        }
        return maySocialize(entity, player).orElse(true);
    }

    /** Resolves the native actor Entity linked to a hidden proxy entity, when loaded on server. */
    public static Entity resolveNativeActor(Entity entity) {
        if (entity == null || !isLoaded()) {
            return null;
        }
        ensureInit();
        if (apiBound && characterActorMethod != null) {
            try {
                Object optActor = characterActorMethod.invoke(null, entity);
                if (optActor instanceof Optional<?> opt && opt.isPresent() && opt.get() instanceof Entity actor) {
                    return actor;
                }
            } catch (Throwable ignored) {
            }
        }
        if (entity.level() instanceof ServerLevel serverLevel && entity.getTags().contains(PROXY_TAG)) {
            CompoundTag nbt = entity.getPersistentData();
            if (nbt.hasUUID(PERSISTENT_GUARD_UUID)) {
                UUID guardUuid = nbt.getUUID(PERSISTENT_GUARD_UUID);
                return serverLevel.getEntity(guardUuid);
            }
        }
        return null;
    }

    /**
     * Reads unobfuscated per-entity profession/variant hints from a live native actor (e.g.
     * {@code ribbits:ribbit} profession or {@code seadwellers:mermorph} variant). Pure best-effort;
     * never throws.
     */
    public static String readActorRoleHint(Entity actor, String actorType) {
        if (actor == null) {
            return "";
        }
        String normType = actorType == null ? "" : actorType.toLowerCase(Locale.ROOT);
        try {
            if ("ribbits:ribbit".equals(normType) || actor.getClass().getName().toLowerCase(Locale.ROOT).contains("ribbit")) {
                Method getData = actor.getClass().getMethod("getRibbitData");
                Object data = getData.invoke(actor);
                if (data != null) {
                    Object prof = data.getClass().getMethod("getProfession").invoke(data);
                    if (prof != null) {
                        Object id = prof.getClass().getMethod("getId").invoke(prof);
                        if (id != null) {
                            return id.toString();
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        try {
            if (normType.startsWith("seadwellers:")) {
                for (String methodName : new String[]{"getVariant", "getMermorphVariant"}) {
                    try {
                        Object v = actor.getClass().getMethod(methodName).invoke(actor);
                        if (v != null) {
                            return v.toString();
                        }
                    } catch (NoSuchMethodException ignored) {
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return "";
    }

    private static String stringValue(Object value) {
        return value == null ? "" : value.toString();
    }
}
