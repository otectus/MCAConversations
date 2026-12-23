package dev.otectus.mcaconversations.client.townstead;

import dev.otectus.mcaconversations.client.dialogue.ClientChoiceController;
import dev.otectus.mcaconversations.client.dialogue.ClientChoiceMessages;
import dev.otectus.mcaconversations.client.dialogue.cinematic.McaClientScreenBridge;
import dev.otectus.mcaconversations.client.dialogue.dev.DialogueTraceLog;
import dev.otectus.mcaconversations.compat.policy.InteractionPolicy;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Single client-side decision authority for opening Talk, owning presentation on an MCA
 * {@code InteractScreen}, and coordinating modern (0.8.x) and legacy (0.7.x) Townstead coexistence.
 *
 * <p>Separates three distinct concepts:
 * <ol>
 *   <li>Server ownership ({@link InteractionPolicy.Route}: {@code GENERIC}, {@code NATIVE},
 *       {@code SILENT}, {@code DEFER}, or {@code NOT_NEEDED} when Townstead is absent).</li>
 *   <li>User's preferred interface ({@link DialogueMenuResolver.Resolution}).</li>
 *   <li>The actual visible host screen instance, bound by a monotonically increasing
 *       {@code openToken} along with connection, dimension, entity UUID, and runtime id.</li>
 * </ol>
 *
 * <p>Resolves once per host interaction. Auto-Talk and manual Talk share one client-thread
 * transition with a reentrancy guard so at most one {@code InteractionDialogueInitMessage} is
 * dispatched per Talk attempt and a late route reply can never reopen or hijack another screen.
 */
public final class TalkOwnershipCoordinator {

    /** Bounded ticks to wait for a Townstead route reply before leaving the native host usable. */
    public static final int ROUTE_WAIT_TIMEOUT_TICKS = 20;
    /** Bounded ticks to wait after sending Talk init before surfacing an explicit retry option. */
    public static final int TALK_RESPONSE_TIMEOUT_TICKS = 40;
    /** Minimum main-layout harvest frames (or fallback ticks) before auto-Talk runs. */
    public static final int MIN_HARVEST_FRAMES = 2;
    public static final int FALLBACK_HARVEST_TICKS = 6;

    public enum RouteStatus {
        NOT_NEEDED,
        PENDING,
        GENERIC,
        NATIVE,
        SILENT,
        DEFERRED,
        TIMED_OUT
    }

    public enum EffectiveOwner {
        UNRESOLVED,
        CONVERSATIONS,
        TOWNSTEAD_RPG,
        NATIVE_PASSTHROUGH
    }

    public enum TalkState {
        IDLE,
        DISPATCHING,
        AWAITING_RESPONSE,
        ACTIVE,
        FAILED_PRE_SEND,
        TIMED_OUT
    }

    public enum TalkUiState {
        IDLE,
        LOADING,
        RETRY
    }

    public enum TalkDispatchPlan {
        /** Do not dispatch right now (still waiting, already active, silent, or invalid host). */
        NONE,
        /** Modern 0.8.x or Townstead-absent path: press MCA's Talk button with scoped config override. */
        MCA_BUTTON_WITH_SCOPED_OVERRIDE,
        /** Legacy 0.7.x path: intercept before Townstead's priority-1000 mixin and send init directly. */
        LEGACY_DIRECT_INIT,
        /** User prefers Townstead RPG or villager is native-owned: press Talk without overriding Townstead. */
        NATIVE_TOWNSTEAD_BUTTON
    }

    public static final class HostContext {
        private final long openToken;
        private final Object hostScreen;
        @Nullable private final Object connection;
        @Nullable private final ResourceLocation dimension;
        @Nullable private final UUID villagerUuid;
        private final int runtimeId;
        private final boolean townsteadLoaded;
        private final boolean legacyTownstead;
        private final DialogueMenuResolver.Choice resolvedPreference;
        private final long openedAtTick;

        private boolean installed;
        private RouteStatus routeStatus;
        private EffectiveOwner effectiveOwner;
        private TalkState talkState = TalkState.IDLE;
        private int harvestFrames;
        private int ticksInstalled;
        private long talkDispatchedAtTick = -1L;
        private int initSentCount;
        private boolean autoTalkConsumed;
        private boolean manualInteractionTaken;
        private boolean released;
        @Nullable private UUID sessionId;

        HostContext(
                long openToken,
                Object hostScreen,
                @Nullable Object connection,
                @Nullable ResourceLocation dimension,
                @Nullable UUID villagerUuid,
                int runtimeId,
                boolean townsteadLoaded,
                boolean legacyTownstead,
                DialogueMenuResolver.Choice resolvedPreference,
                long openedAtTick) {
            this.openToken = openToken;
            this.hostScreen = hostScreen;
            this.connection = connection;
            this.dimension = dimension;
            this.villagerUuid = villagerUuid;
            this.runtimeId = runtimeId;
            this.townsteadLoaded = townsteadLoaded;
            this.legacyTownstead = legacyTownstead;
            this.resolvedPreference = resolvedPreference;
            this.openedAtTick = openedAtTick;
            if (!townsteadLoaded) {
                this.routeStatus = RouteStatus.NOT_NEEDED;
                this.effectiveOwner = EffectiveOwner.CONVERSATIONS;
            } else {
                this.routeStatus = RouteStatus.PENDING;
                this.effectiveOwner = EffectiveOwner.UNRESOLVED;
            }
        }

        public long openToken() { return openToken; }
        public Object hostScreen() { return hostScreen; }
        @Nullable public Object connection() { return connection; }
        @Nullable public ResourceLocation dimension() { return dimension; }
        @Nullable public UUID villagerUuid() { return villagerUuid; }
        public int runtimeId() { return runtimeId; }
        public boolean townsteadLoaded() { return townsteadLoaded; }
        public boolean legacyTownstead() { return legacyTownstead; }
        public DialogueMenuResolver.Choice resolvedPreference() { return resolvedPreference; }
        public boolean installed() { return installed; }
        public RouteStatus routeStatus() { return routeStatus; }
        public EffectiveOwner effectiveOwner() { return effectiveOwner; }
        public TalkState talkState() { return talkState; }
        public int initSentCount() { return initSentCount; }
        public boolean released() { return released; }
        @Nullable public UUID sessionId() { return sessionId; }

        public boolean allowsConversationsPresentation() {
            return !released && effectiveOwner == EffectiveOwner.CONVERSATIONS;
        }

        public boolean isRoutePending() {
            return !released && routeStatus == RouteStatus.PENDING;
        }

        public TalkUiState talkUiState(boolean autoOpenEnabled, boolean hasOfferOrAnswers) {
            if (hasOfferOrAnswers || talkState == TalkState.ACTIVE) {
                return TalkUiState.IDLE;
            }
            if (talkState == TalkState.DISPATCHING || talkState == TalkState.AWAITING_RESPONSE) {
                return TalkUiState.LOADING;
            }
            if (talkState == TalkState.FAILED_PRE_SEND || talkState == TalkState.TIMED_OUT) {
                return TalkUiState.RETRY;
            }
            if (autoOpenEnabled && !autoTalkConsumed && !manualInteractionTaken
                    && effectiveOwner == EffectiveOwner.CONVERSATIONS) {
                return TalkUiState.LOADING;
            }
            return TalkUiState.IDLE;
        }
    }

    private static final AtomicLong NEXT_OPEN_TOKEN = new AtomicLong();
    private static final ThreadLocal<Long> APPROVED_OVERRIDE_TOKEN = new ThreadLocal<>();

    @Nullable private static HostContext activeHost;
    private static long currentTick;

    private TalkOwnershipCoordinator() {
    }

    /** Pure decision mapping server route + resolved UI preference to an effective owner. */
    public static EffectiveOwner resolveOwner(
            RouteStatus routeStatus,
            DialogueMenuResolver.Choice resolvedPreference) {
        if (routeStatus == RouteStatus.NOT_NEEDED) {
            return EffectiveOwner.CONVERSATIONS;
        }
        if (routeStatus == RouteStatus.PENDING) {
            return EffectiveOwner.UNRESOLVED;
        }
        if (routeStatus == RouteStatus.GENERIC) {
            return resolvedPreference == DialogueMenuResolver.Choice.TOWNSTEAD_RPG
                    ? EffectiveOwner.TOWNSTEAD_RPG
                    : EffectiveOwner.CONVERSATIONS;
        }
        // NATIVE (Persona / story / costume), SILENT (transformed werewolf), DEFERRED, or TIMED_OUT:
        // always leave presentation and choices to the native owner / MCA host.
        return EffectiveOwner.NATIVE_PASSTHROUGH;
    }

    /** Pure decision choosing the exact single code path for dispatching Talk on a host. */
    public static TalkDispatchPlan decideTalkDispatch(
            EffectiveOwner owner,
            RouteStatus routeStatus,
            boolean townsteadLoaded,
            boolean legacyTownstead,
            boolean legacyDirectInitSupported) {
        if (routeStatus == RouteStatus.SILENT || routeStatus == RouteStatus.PENDING) {
            return TalkDispatchPlan.NONE;
        }
        if (owner == EffectiveOwner.CONVERSATIONS) {
            if (!townsteadLoaded) {
                return TalkDispatchPlan.MCA_BUTTON_WITH_SCOPED_OVERRIDE;
            }
            if (legacyTownstead) {
                return legacyDirectInitSupported
                        ? TalkDispatchPlan.LEGACY_DIRECT_INIT
                        : TalkDispatchPlan.NONE;
            }
            return TalkDispatchPlan.MCA_BUTTON_WITH_SCOPED_OVERRIDE;
        }
        if (owner == EffectiveOwner.TOWNSTEAD_RPG || owner == EffectiveOwner.NATIVE_PASSTHROUGH) {
            return TalkDispatchPlan.NATIVE_TOWNSTEAD_BUTTON;
        }
        return TalkDispatchPlan.NONE;
    }

    /**
     * Registers a newly constructed MCA {@code InteractScreen}. Does NOT claim presence or
     * activate presentation until the screen is actually installed, while kicking off the scoped
     * server route query when Townstead is present.
     */
    public static HostContext registerInteractScreen(Object hostScreen, @Nullable Entity villager) {
        Minecraft mc = Minecraft.getInstance();
        Object connection = mc != null ? mc.getConnection() : null;
        ResourceLocation dimension = (mc != null && mc.level != null) ? mc.level.dimension().location() : null;
        boolean townstead = DialogueMenuResolver.isTownsteadLoaded();
        boolean legacy = townstead && DialogueMenuResolver.isLegacyTownsteadNoRpgGate();
        DialogueMenuResolver.Choice pref = DialogueMenuResolver.resolveCurrent().active();
        long token = NEXT_OPEN_TOKEN.incrementAndGet();

        HostContext ctx = new HostContext(
                token,
                hostScreen,
                connection,
                dimension,
                villager != null ? villager.getUUID() : null,
                villager != null ? villager.getId() : -1,
                townstead,
                legacy,
                pref,
                currentTick);
        activeHost = ctx;

        DialogueTraceLog.record(currentTick, "host.register",
                "token=" + token + " villager=" + DialogueTraceLog.shortUuid(ctx.villagerUuid())
                        + " rid=" + ctx.runtimeId() + " townstead=" + townstead
                        + " legacy=" + legacy + " pref=" + pref + " owner=" + ctx.effectiveOwner());

        if (townstead && villager != null) {
            TownsteadSpecialActionsClient.queryForNewOpen(hostScreen, token, villager);
        }
        return ctx;
    }

    /** Called when {@code hostScreen} is actually installed as {@code Minecraft.getInstance().screen}. */
    public static void ensureInstalled(Object hostScreen) {
        HostContext ctx = contextFor(hostScreen);
        if (ctx == null || ctx.released || ctx.installed) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.screen != hostScreen) {
            return;
        }
        ctx.installed = true;
        DialogueTraceLog.record(currentTick, "host.install",
                "token=" + ctx.openToken + " owner=" + ctx.effectiveOwner + " route=" + ctx.routeStatus);
        if (ctx.effectiveOwner == EffectiveOwner.CONVERSATIONS) {
            ClientChoiceMessages.screenOpened(hostScreen, ctx.villagerUuid);
        }
    }

    /** Records one main-layout harvest frame for widget discovery (kept separate from Talk dispatch). */
    public static void noteMainHarvestFrame(Object hostScreen) {
        HostContext ctx = contextFor(hostScreen);
        if (ctx != null && !ctx.released && ctx.installed) {
            ctx.harvestFrames++;
        }
    }

    /** Marks that the player intentionally clicked a non-Talk action or entered gift mode. */
    public static void noteManualInteraction(Object hostScreen) {
        HostContext ctx = contextFor(hostScreen);
        if (ctx != null && !ctx.released) {
            ctx.manualInteractionTaken = true;
            ctx.autoTalkConsumed = true;
        }
    }

    /** Records that an offer or MCA dialogue question arrived for this host. */
    public static void noteDialogueActive(Object hostScreen, @Nullable UUID sessionId) {
        HostContext ctx = contextFor(hostScreen);
        if (ctx == null || ctx.released) {
            return;
        }
        if (sessionId != null) {
            ctx.sessionId = sessionId;
        }
        if (ctx.talkState == TalkState.DISPATCHING || ctx.talkState == TalkState.AWAITING_RESPONSE
                || ctx.talkState == TalkState.IDLE) {
            ctx.talkState = TalkState.ACTIVE;
            ctx.autoTalkConsumed = true;
        }
    }

    /** Client-thread route reply callback from {@link TownsteadSpecialActionsClient}. */
    public static void onRouteReply(long openToken, InteractionPolicy.Route route, long revision) {
        HostContext ctx = activeHost;
        if (ctx == null || ctx.released || ctx.openToken != openToken) {
            return;
        }
        RouteStatus nextStatus = switch (route) {
            case GENERIC -> RouteStatus.GENERIC;
            case NATIVE -> RouteStatus.NATIVE;
            case SILENT -> RouteStatus.SILENT;
            case DEFER -> RouteStatus.DEFERRED;
        };
        RouteStatus prevStatus = ctx.routeStatus;
        EffectiveOwner prevOwner = ctx.effectiveOwner;
        ctx.routeStatus = nextStatus;
        ctx.effectiveOwner = resolveOwner(nextStatus, ctx.resolvedPreference);

        DialogueTraceLog.record(currentTick, "route.reply",
                "token=" + openToken + " rev=" + revision + " route=" + route
                        + " owner=" + prevOwner + "->" + ctx.effectiveOwner);

        if (ctx.installed && prevOwner != EffectiveOwner.CONVERSATIONS
                && ctx.effectiveOwner == EffectiveOwner.CONVERSATIONS) {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.screen == ctx.hostScreen) {
                ClientChoiceMessages.screenOpened(ctx.hostScreen, ctx.villagerUuid);
            }
        } else if (prevStatus == RouteStatus.GENERIC && nextStatus != RouteStatus.GENERIC
                && ctx.effectiveOwner != EffectiveOwner.CONVERSATIONS) {
            ctx.autoTalkConsumed = true;
        }
    }

    /** Unsolicited revocation callback from {@link TownsteadSpecialActionsClient}. */
    public static void onRouteRevoked(UUID villagerUuid, int runtimeId, long revision) {
        HostContext ctx = activeHost;
        if (ctx == null || ctx.released || villagerUuid == null) {
            return;
        }
        if (!villagerUuid.equals(ctx.villagerUuid)) {
            return;
        }
        if (ctx.runtimeId >= 0 && runtimeId >= 0 && ctx.runtimeId != runtimeId) {
            return;
        }
        ctx.routeStatus = RouteStatus.NATIVE;
        ctx.effectiveOwner = EffectiveOwner.NATIVE_PASSTHROUGH;
        ctx.autoTalkConsumed = true;
        DialogueTraceLog.record(currentTick, "route.revoke",
                "token=" + ctx.openToken + " rev=" + revision + " villager=" + DialogueTraceLog.shortUuid(villagerUuid));
    }

    /**
     * Client-thread tick driving bounded route waiting, bounded Talk response timeouts, and the
     * single non-render auto-Talk transition.
     */
    public static void tickHost(
            Screen hostScreen,
            boolean inGiftMode,
            @Nullable String activeQuestionId,
            boolean hasActiveOffer,
            boolean autoOpenEnabled,
            boolean subjectAliveInLevel) {
        currentTick++;
        HostContext ctx = contextFor(hostScreen);
        if (ctx == null || ctx.released) {
            return;
        }
        ensureInstalled(hostScreen);
        if (!ctx.installed) {
            return;
        }
        ctx.ticksInstalled++;

        if (hasActiveOffer || (activeQuestionId != null && !activeQuestionId.isBlank())) {
            noteDialogueActive(hostScreen, ClientChoiceMessages.currentRef().sessionId());
            return;
        }

        // Bounded route wait timeout: never spin forever or fabricate a generic grant.
        if (ctx.routeStatus == RouteStatus.PENDING
                && (currentTick - ctx.openedAtTick) >= ROUTE_WAIT_TIMEOUT_TICKS) {
            ctx.routeStatus = RouteStatus.TIMED_OUT;
            ctx.effectiveOwner = EffectiveOwner.NATIVE_PASSTHROUGH;
            ctx.autoTalkConsumed = true;
            DialogueTraceLog.record(currentTick, "route.timeout", "token=" + ctx.openToken);
            return;
        }

        // Bounded Talk response wait timeout: transition to explicit retry without auto-re-sending.
        if (ctx.talkState == TalkState.AWAITING_RESPONSE
                && ctx.talkDispatchedAtTick >= 0L
                && (currentTick - ctx.talkDispatchedAtTick) >= TALK_RESPONSE_TIMEOUT_TICKS) {
            ctx.talkState = TalkState.TIMED_OUT;
            DialogueTraceLog.record(currentTick, "talk.timeout",
                    "token=" + ctx.openToken + " inits=" + ctx.initSentCount);
            return;
        }

        // Auto-Talk: runs ONLY on the client tick (never mid-render), ONLY once authority is
        // confirmed as CONVERSATIONS, and ONLY after main-layout widgets have been harvested.
        if (!autoOpenEnabled || ctx.autoTalkConsumed || ctx.manualInteractionTaken
                || inGiftMode || !subjectAliveInLevel) {
            return;
        }
        if (ctx.effectiveOwner != EffectiveOwner.CONVERSATIONS || ctx.talkState != TalkState.IDLE) {
            return;
        }
        if (!ClientChoiceController.cinematicDialogueEnabled()) {
            return;
        }
        boolean harvestReady = ctx.harvestFrames >= MIN_HARVEST_FRAMES
                || ctx.ticksInstalled >= FALLBACK_HARVEST_TICKS;
        if (!harvestReady) {
            return;
        }
        ctx.autoTalkConsumed = true;
        dispatchTalk(hostScreen, true);
    }

    /** Explicit manual Talk trigger from Cinematic's Talk / Retry row. */
    public static boolean requestManualTalk(Screen hostScreen) {
        HostContext ctx = contextFor(hostScreen);
        if (ctx == null || ctx.released) {
            return false;
        }
        if (ctx.talkState == TalkState.DISPATCHING || ctx.talkState == TalkState.AWAITING_RESPONSE) {
            return false;
        }
        ctx.autoTalkConsumed = true;
        return dispatchTalk(hostScreen, false);
    }

    /**
     * Centralized Talk dispatcher used by auto-Talk and manual Talk alike. Guarantees at most one
     * dispatch in flight, scopes the modern Townstead config override strictly to this action, and
     * prevents automatic duplicate inits.
     */
    private static boolean dispatchTalk(Screen hostScreen, boolean automatic) {
        HostContext ctx = contextFor(hostScreen);
        if (ctx == null || ctx.released) {
            return false;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.screen != hostScreen || mc.player == null || !mc.player.isAlive()) {
            return false;
        }
        if (ctx.talkState == TalkState.DISPATCHING || ctx.talkState == TalkState.AWAITING_RESPONSE) {
            return false;
        }
        boolean legacyDirectReady = McaClientScreenBridge.canSendMcaDialogueInit(hostScreen);
        TalkDispatchPlan plan = decideTalkDispatch(
                ctx.effectiveOwner, ctx.routeStatus, ctx.townsteadLoaded, ctx.legacyTownstead, legacyDirectReady);
        if (plan == TalkDispatchPlan.NONE) {
            if (!automatic) {
                ctx.talkState = TalkState.FAILED_PRE_SEND;
            }
            return false;
        }

        // Verify Talk button exists and is valid for current constraints before sending.
        Object talkButton = findValidTalkButton(hostScreen);
        if (talkButton == null) {
            ctx.talkState = TalkState.FAILED_PRE_SEND;
            DialogueTraceLog.record(currentTick, "talk.no_button",
                    "token=" + ctx.openToken + " auto=" + automatic);
            return false;
        }

        ctx.talkState = TalkState.DISPATCHING;
        try {
            boolean sent;
            if (plan == TalkDispatchPlan.LEGACY_DIRECT_INIT) {
                // Legacy 0.7.6: dispatch via buttonPressed so our priority-900 InteractScreenLegacyTalkMixin
                // clears MCA widgets and sends the sole InteractionDialogueInitMessage before Townstead's
                // unconditional priority-1000 mixin can intercept it.
                sent = runWithApprovedOverride(ctx.openToken,
                        () -> McaClientScreenBridge.pressMcaButton(hostScreen, talkButton));
            } else if (plan == TalkDispatchPlan.MCA_BUTTON_WITH_SCOPED_OVERRIDE) {
                sent = runWithApprovedOverride(ctx.openToken,
                        () -> McaClientScreenBridge.pressMcaButton(hostScreen, talkButton));
            } else {
                sent = McaClientScreenBridge.pressMcaButton(hostScreen, talkButton);
            }
            if (!sent) {
                ctx.talkState = TalkState.FAILED_PRE_SEND;
                DialogueTraceLog.record(currentTick, "talk.pre_send_fail",
                        "token=" + ctx.openToken + " plan=" + plan);
                return false;
            }
            if (ctx.talkState == TalkState.DISPATCHING) {
                ctx.initSentCount++;
                ctx.talkState = TalkState.AWAITING_RESPONSE;
                ctx.talkDispatchedAtTick = currentTick;
            }
            DialogueTraceLog.record(currentTick, "talk.dispatched",
                    "token=" + ctx.openToken + " auto=" + automatic + " plan=" + plan
                            + " inits=" + ctx.initSentCount);
            return true;
        } catch (Throwable t) {
            ctx.talkState = TalkState.FAILED_PRE_SEND;
            DialogueTraceLog.record(currentTick, "talk.error",
                    "token=" + ctx.openToken + " ex=" + t.getClass().getSimpleName());
            return false;
        }
    }

    /**
     * Scoped authorization for {@code TownsteadConfigDialogueOverrideMixin} on modern Townstead
     * (0.8.0+). Returns true when either:
     * <ul>
     *   <li>We are inside an explicitly approved Talk dispatch for this host, OR</li>
     *   <li>The player clicked MCA's own Talk button directly on the active host screen whose server
     *       route is confirmed {@code GENERIC} and whose resolved UI choice is {@code CONVERSATIONS}.</li>
     * </ul>
     */
    public static boolean shouldOverrideModernTownsteadGate() {
        HostContext ctx = activeHost;
        if (ctx == null || ctx.released || !ctx.townsteadLoaded || ctx.legacyTownstead) {
            return false;
        }
        Long scopedToken = APPROVED_OVERRIDE_TOKEN.get();
        if (scopedToken != null && scopedToken == ctx.openToken
                && ctx.effectiveOwner == EffectiveOwner.CONVERSATIONS
                && ctx.routeStatus == RouteStatus.GENERIC) {
            return true;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.screen != ctx.hostScreen) {
            return false;
        }
        return ctx.effectiveOwner == EffectiveOwner.CONVERSATIONS
                && ctx.routeStatus == RouteStatus.GENERIC
                && TownsteadSpecialActionsClient.genericGranted(ctx.villagerUuid);
    }

    /**
     * Gate for {@code InteractScreenLegacyTalkMixin} (priority 900 on Townstead 0.7.x without
     * {@code isRpgDialogueEnabled()}). Ensures legacy Talk is handled ONCE before Townstead's
     * priority-1000 mixin sets {@code townstead$transitioning}.
     */
    public static boolean shouldInterceptLegacyTalk(Screen hostScreen, @Nullable UUID villagerUuid) {
        HostContext ctx = contextFor(hostScreen);
        if (ctx == null || ctx.released || !ctx.townsteadLoaded || !ctx.legacyTownstead) {
            return false;
        }
        if (villagerUuid != null && ctx.villagerUuid != null && !villagerUuid.equals(ctx.villagerUuid)) {
            return false;
        }
        if (ctx.effectiveOwner != EffectiveOwner.CONVERSATIONS || ctx.routeStatus != RouteStatus.GENERIC) {
            return false;
        }
        if (!TownsteadSpecialActionsClient.genericGranted(ctx.villagerUuid)) {
            return false;
        }
        return McaClientScreenBridge.canSendMcaDialogueInit(hostScreen);
    }

    /** Records that the legacy priority-900 mixin sent the single init packet directly. */
    public static void noteLegacyInitSent(Screen hostScreen) {
        HostContext ctx = contextFor(hostScreen);
        if (ctx == null || ctx.released) {
            return;
        }
        ctx.initSentCount++;
        ctx.talkState = TalkState.AWAITING_RESPONSE;
        ctx.talkDispatchedAtTick = currentTick;
        ctx.autoTalkConsumed = true;
        DialogueTraceLog.record(currentTick, "talk.legacy_init",
                "token=" + ctx.openToken + " inits=" + ctx.initSentCount);
    }

    /** Releases context when an {@code InteractScreen} truly closes (not suspended for a child). */
    public static void releaseHost(Object hostScreen) {
        HostContext ctx = activeHost;
        if (ctx == null || ctx.hostScreen != hostScreen) {
            return;
        }
        ctx.released = true;
        activeHost = null;
        TownsteadSpecialActionsClient.clearForHost(ctx.openToken);
        DialogueTraceLog.record(currentTick, "host.release",
                "token=" + ctx.openToken + " inits=" + ctx.initSentCount);
    }

    /** Full connection/world teardown. */
    public static void clearAll() {
        HostContext ctx = activeHost;
        if (ctx != null) {
            ctx.released = true;
        }
        activeHost = null;
        APPROVED_OVERRIDE_TOKEN.remove();
    }

    @Nullable
    public static HostContext contextFor(@Nullable Object hostScreen) {
        HostContext ctx = activeHost;
        return (ctx != null && hostScreen != null && ctx.hostScreen == hostScreen) ? ctx : null;
    }

    @Nullable
    public static HostContext activeHost() {
        return activeHost;
    }

    public static long currentOpenToken() {
        HostContext ctx = activeHost;
        return ctx == null ? 0L : ctx.openToken;
    }

    public static String diagnoseLine() {
        HostContext ctx = activeHost;
        if (ctx == null) {
            return "talkHost=none";
        }
        return "talkHost=token:" + ctx.openToken
                + " installed=" + ctx.installed
                + " route=" + ctx.routeStatus
                + " owner=" + ctx.effectiveOwner
                + " talk=" + ctx.talkState
                + " inits=" + ctx.initSentCount;
    }

    @Nullable
    private static Object findValidTalkButton(Screen hostScreen) {
        for (McaClientScreenBridge.McaButtonSpec spec : McaClientScreenBridge.buttonsForLayout(hostScreen, "main")) {
            if ("gui.button.talk".equals(spec.identifier()) && spec.validForConstraints()) {
                return spec.rawButton();
            }
        }
        return null;
    }

    private static boolean runWithApprovedOverride(long openToken, java.util.function.BooleanSupplier action) {
        Long prev = APPROVED_OVERRIDE_TOKEN.get();
        APPROVED_OVERRIDE_TOKEN.set(openToken);
        try {
            return action.getAsBoolean();
        } finally {
            if (prev == null) {
                APPROVED_OVERRIDE_TOKEN.remove();
            } else {
                APPROVED_OVERRIDE_TOKEN.set(prev);
            }
        }
    }

    // --- Test seams -------------------------------------------------------------------------------

    static HostContext createForTest(
            Object hostScreen,
            Object connection,
            ResourceLocation dimension,
            UUID villagerUuid,
            int runtimeId,
            boolean townsteadLoaded,
            boolean legacyTownstead,
            DialogueMenuResolver.Choice resolvedPreference,
            long openedAtTick) {
        long token = NEXT_OPEN_TOKEN.incrementAndGet();
        HostContext ctx = new HostContext(
                token, hostScreen, connection, dimension, villagerUuid, runtimeId,
                townsteadLoaded, legacyTownstead, resolvedPreference, openedAtTick);
        ctx.installed = true;
        activeHost = ctx;
        currentTick = openedAtTick;
        return ctx;
    }

    static void setTickForTest(long tick) {
        currentTick = tick;
    }

    static void resetForTest() {
        clearAll();
        currentTick = 0L;
    }
}
