package dev.otectus.mcaconversations.client.kingdoms;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.client.dialogue.ClientChoiceMessages;
import dev.otectus.mcaconversations.client.dialogue.ClientDialogueHistory;
import dev.otectus.mcaconversations.client.dialogue.DialogueUiSounds;
import dev.otectus.mcaconversations.network.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;

import javax.annotation.Nullable;
import java.lang.reflect.Method;
import java.util.*;
import java.util.function.Consumer;

/**
 * Physical-client state for protocol 12 dynamic conversational governance pages (MCA: Kingdoms 0.6.0+).
 *
 * <p>Strictly scoped to the active connection, live authorized {@code (sessionId, villagerId)}, and
 * strictly increasing {@code pageRevision} (C07):
 * <ul>
 *   <li>Equal-revision duplicate pages are ignored idempotently without clearing {@code inputBuffer}
 *       or re-opening specialist screens.</li>
 *   <li>Late pages arriving after session retirement or without an open authorized host screen are
 *       dropped and never launch specialist screens.</li>
 *   <li>Early pages arriving before session confirmation while an authorized host screen for the
 *       same villager is open are deferred for a bounded monotonic TTL ({@link #DEFERRED_TTL_NANOS})
 *       and promoted automatically by {@link #onSessionOpened(ConversationRef)}.</li>
 *   <li>Specialist handoffs are deduplicated per {@code (sessionId, pageRevision, target, taskId)}
 *       and cleared on disconnect/world-change.</li>
 * </ul>
 */
@EventBusSubscriber(modid = McaConversations.MOD_ID, value = Dist.CLIENT)
public final class ClientDynamicAudienceState implements DynamicAudiencePacketSink {

    public static final ClientDynamicAudienceState INSTANCE = new ClientDynamicAudienceState();

    /** Bounded monotonic wait for an early page arriving just before its session offer. */
    public static final long DEFERRED_TTL_NANOS = 2_000_000_000L;

    public record CivicProfile(String roleTitle, String scope, String culture, String homeland) {
        public boolean hasAny() {
            return !roleTitle.isBlank() || !scope.isBlank() || !culture.isBlank() || !homeland.isBlank();
        }
    }

    public record HandoffKey(UUID sessionId, long pageRevision, String target, String taskId) {
    }

    private record DeferredPage(
            @Nullable Object connection,
            DynamicAudiencePageS2C packet,
            long expiresAtNanos) {
    }

    private static final long HISTORY_REV_OFFSET = 1_000_000L;
    private static final int MAX_SEEN_HANDOFFS = 32;

    @Nullable private static volatile Object activeConnection;
    @Nullable private static volatile DynamicAudiencePageS2C currentPage;
    @Nullable private static volatile DeferredPage deferredPage;
    private static volatile String inputBuffer = "";
    private static volatile boolean specialistHandoffPendingRefresh;
    @Nullable private static volatile UUID specialistHandoffVillager;
    @Nullable private static volatile Screen suspendReleaseParent;
    @Nullable private static volatile Screen specialistChildScreen;
    private static volatile long pendingHistoryRevision = -1L;
    private static volatile Boolean warRoomAvailableCache;
    private static final Set<HandoffKey> DISPATCHED_HANDOFFS = Collections.synchronizedSet(new LinkedHashSet<>());

    private ClientDynamicAudienceState() {
    }

    public static String canonicalAudienceCategoryId(String uiCategoryId) {
        if (uiCategoryId == null) return "";
        if ("work".equals(uiCategoryId)) return "mcaconversations:work";
        return uiCategoryId;
    }

    @Override
    public void onPage(DynamicAudiencePageS2C packet) {
        if (packet == null || packet.ref() == null || !packet.ref().identified()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) {
            // Headless unit test invocation without a Minecraft instance: enforce monotonic
            // revision and closed-session guards directly without requiring a live window.
            if (ClientChoiceMessages.isSessionClosed(packet.ref().sessionId())) {
                return;
            }
            applyValidatedPage(packet, false, null);
            return;
        }
        Object connection = mc.getConnection();
        ConversationRef live = safeLiveRef();
        UUID villagerId = packet.ref().villagerId();
        UUID sessionId = packet.ref().sessionId();
        boolean hostOpen = villagerId != null && ClientChoiceMessages.hasAuthorizedHostFor(villagerId);
        boolean closed = sessionId != null && ClientChoiceMessages.isSessionClosed(sessionId);
        processIncomingPage(
                connection,
                live,
                hostOpen,
                closed,
                System.nanoTime(),
                packet,
                key -> openKingdomsSpecialist(key.target(), key.taskId(),
                        packet.handoffPrefill(), packet.ref().villagerId()));
    }

    /**
     * Called by {@link ClientChoiceMessages} when a live session handle is established; promotes a
     * matching non-expired deferred governance page if one arrived just ahead of the offer.
     */
    public static void onSessionOpened(@Nullable ConversationRef handle) {
        if (handle == null || !handle.identified()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        Object connection = mc != null ? mc.getConnection() : null;
        boolean hostOpen = ClientChoiceMessages.hasAuthorizedHostFor(handle.villagerId());
        promoteDeferredIfMatching(connection, handle, hostOpen, System.nanoTime(),
                key -> {
                    DynamicAudiencePageS2C p = currentPage;
                    if (p != null && p.ref() != null && p.ref().villagerId() != null) {
                        openKingdomsSpecialist(key.target(), key.taskId(), p.handoffPrefill(), p.ref().villagerId());
                    }
                });
    }

    private static boolean processIncomingPage(
            @Nullable Object connection,
            @Nullable ConversationRef live,
            boolean hostOpen,
            boolean sessionClosed,
            long nowNanos,
            @Nullable DynamicAudiencePageS2C packet,
            @Nullable Consumer<HandoffKey> specialistLauncher) {
        syncConnectionIdentity(connection);
        if (packet == null || packet.ref() == null || !packet.ref().identified()) {
            return false;
        }
        UUID sessionId = packet.ref().sessionId();
        UUID villagerId = packet.ref().villagerId();
        if (sessionClosed) {
            // Drop pages belonging to an already-retired/closed session.
            DeferredPage def = deferredPage;
            if (def != null && Objects.equals(def.packet().ref().sessionId(), sessionId)) {
                deferredPage = null;
            }
            return false;
        }
        if (live != null && live.identified()) {
            if (!live.sessionId().equals(sessionId)) {
                return false;
            }
            if (live.villagerId() != null && villagerId != null && !live.villagerId().equals(villagerId)) {
                return false;
            }
            return applyValidatedPage(packet, hostOpen, specialistLauncher);
        }
        // No live session established yet: defer ONLY while an authorized host screen for this
        // villager is currently open, and never launch specialist screens until session confirms.
        if (!hostOpen) {
            return false;
        }
        DeferredPage prevDef = deferredPage;
        if (prevDef != null && Objects.equals(prevDef.packet().ref().sessionId(), sessionId)
                && packet.pageRevision() <= prevDef.packet().pageRevision()) {
            return false;
        }
        deferredPage = new DeferredPage(connection, packet, nowNanos + DEFERRED_TTL_NANOS);
        return false;
    }

    private static boolean promoteDeferredIfMatching(
            @Nullable Object connection,
            @Nullable ConversationRef handle,
            boolean hostOpen,
            long nowNanos,
            @Nullable Consumer<HandoffKey> specialistLauncher) {
        syncConnectionIdentity(connection);
        DeferredPage def = deferredPage;
        if (def == null) {
            return false;
        }
        if (nowNanos > def.expiresAtNanos() || !Objects.equals(def.connection(), connection)) {
            deferredPage = null;
            return false;
        }
        if (handle == null || !handle.identified() || def.packet().ref() == null) {
            return false;
        }
        if (!Objects.equals(handle.sessionId(), def.packet().ref().sessionId())) {
            return false;
        }
        if (handle.villagerId() != null && def.packet().ref().villagerId() != null
                && !handle.villagerId().equals(def.packet().ref().villagerId())) {
            deferredPage = null;
            return false;
        }
        deferredPage = null;
        return applyValidatedPage(def.packet(), hostOpen, specialistLauncher);
    }

    private static boolean applyValidatedPage(
            DynamicAudiencePageS2C packet,
            boolean hostOpen,
            @Nullable Consumer<HandoffKey> specialistLauncher) {
        DynamicAudiencePageS2C prev = currentPage;
        if (prev != null && prev.ref() != null && packet.ref() != null
                && Objects.equals(prev.ref().sessionId(), packet.ref().sessionId())) {
            if (packet.pageRevision() < prev.pageRevision()) {
                return false;
            }
            if (packet.pageRevision() == prev.pageRevision()) {
                // Allow a read-only CHECK status refresh to update statusLine without wiping the
                // player's typed inputBuffer or re-opening specialist screens; ignore pure duplicates.
                if ("INFO".equalsIgnoreCase(packet.outcomeKind())
                        && !Objects.equals(prev.statusLine(), packet.statusLine())) {
                    currentPage = packet;
                    return true;
                }
                return false;
            }
        }
        currentPage = packet;
        inputBuffer = "";

        long pendingRev = pendingHistoryRevision;
        if (pendingRev >= 0L) {
            pendingHistoryRevision = -1L;
            ClientDialogueHistory.resolved(
                    pendingRev,
                    "REFUSED".equalsIgnoreCase(packet.outcomeKind())
                            ? ChoiceClearS2C.Reason.REQUIREMENTS_CHANGED
                            : ChoiceClearS2C.Reason.CONSUMED);
        }

        boolean newLine = !packet.speakerLine().isBlank()
                && (prev == null
                || prev.pageRevision() != packet.pageRevision()
                || !Objects.equals(prev.speakerLine(), packet.speakerLine()));
        if (newLine && packet.ref() != null) {
            Component speaker = resolveSpeakerName(packet.ref().villagerId());
            String identity = ClientDialogueHistory.spokenIdentity(
                    "kingdoms:" + packet.ref().sessionId(), packet.pageRevision());
            String resolvedLine = dev.otectus.mcaconversations.client.dialogue.cinematic.CinematicLabelResolver
                    .resolveAudienceText(packet.speakerLine());
            ClientDialogueHistory.spoken(identity, speaker, Component.literal(resolvedLine));
            if (prev != null && Minecraft.getInstance() != null) {
                DialogueUiSounds.page();
            }
        }

        // Launch specialist handoff ONLY while an authorized host screen is open and deduplicated
        // per (sessionId, pageRevision, target, taskId).
        if (hostOpen && specialistLauncher != null
                && packet.handoffTarget() != null && !packet.handoffTarget().isBlank()
                && packet.ref() != null && packet.ref().identified()) {
            HandoffKey key = new HandoffKey(
                    packet.ref().sessionId(),
                    packet.pageRevision(),
                    packet.handoffTarget(),
                    packet.handoffTaskId() == null ? "" : packet.handoffTaskId());
            if (recordHandoffOnce(key)) {
                specialistLauncher.accept(key);
            }
        }
        return true;
    }

    private static boolean recordHandoffOnce(HandoffKey key) {
        synchronized (DISPATCHED_HANDOFFS) {
            if (DISPATCHED_HANDOFFS.contains(key)) {
                return false;
            }
            if (DISPATCHED_HANDOFFS.size() >= MAX_SEEN_HANDOFFS) {
                Iterator<HandoffKey> it = DISPATCHED_HANDOFFS.iterator();
                if (it.hasNext()) {
                    it.next();
                    it.remove();
                }
            }
            return DISPATCHED_HANDOFFS.add(key);
        }
    }

    @Override
    public void onClear(DynamicAudienceClearS2C packet) {
        Minecraft mc = Minecraft.getInstance();
        Object connection = mc != null ? mc.getConnection() : null;
        processClear(connection, packet);
    }

    private static void processClear(@Nullable Object connection, @Nullable DynamicAudienceClearS2C packet) {
        syncConnectionIdentity(connection);
        if (packet == null) {
            clearSessionState();
            return;
        }
        if (packet.ref() == null || !packet.ref().identified()) {
            clearSessionState();
            return;
        }
        UUID clearSessionId = packet.ref().sessionId();
        DeferredPage def = deferredPage;
        if (def != null && def.packet().ref() != null
                && Objects.equals(clearSessionId, def.packet().ref().sessionId())) {
            deferredPage = null;
        }
        DynamicAudiencePageS2C prev = currentPage;
        if (prev != null && prev.ref() != null
                && Objects.equals(clearSessionId, prev.ref().sessionId())) {
            clearSessionState();
        }
    }

    private static void syncConnectionIdentity(@Nullable Object connection) {
        if (!Objects.equals(activeConnection, connection)) {
            clear();
            activeConnection = connection;
        }
    }

    private static ConversationRef safeLiveRef() {
        return Minecraft.getInstance() == null ? ConversationRef.NONE : ClientChoiceMessages.currentRef();
    }

    private static Component resolveSpeakerName(UUID villagerId) {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.level != null && villagerId != null) {
            for (Entity entity : mc.level.entitiesForRendering()) {
                if (villagerId.equals(entity.getUUID())) {
                    return entity.getDisplayName();
                }
            }
        }
        return Component.translatable("entity.minecraft.villager");
    }

    private static void clearSessionState() {
        currentPage = null;
        deferredPage = null;
        inputBuffer = "";
        specialistHandoffPendingRefresh = false;
        specialistHandoffVillager = null;
        suspendReleaseParent = null;
        specialistChildScreen = null;
        pendingHistoryRevision = -1L;
    }

    public static boolean isSuspendingParentRelease(@Nullable Object screen) {
        return screen != null && screen == suspendReleaseParent;
    }

    @SubscribeEvent
    public static void onScreenOpening(ScreenEvent.Opening event) {
        Screen parent = suspendReleaseParent;
        if (parent == null) {
            return;
        }
        Screen opening = event.getNewScreen();
        if (opening == parent) {
            suspendReleaseParent = null;
            specialistChildScreen = null;
            return;
        }
        Screen child = specialistChildScreen;
        if (child != null && opening != null && opening != child) {
            // Unrelated screen replaced the specialist child: drop suspension and retire parent.
            suspendReleaseParent = null;
            specialistChildScreen = null;
            specialistHandoffPendingRefresh = false;
            specialistHandoffVillager = null;
            ClientChoiceMessages.unregisterChildScreen(child);
            if (event.getCurrentScreen() == child) {
                retireSuspendedParent(parent);
            }
        }
    }

    @SubscribeEvent
    public static void onScreenClosing(ScreenEvent.Closing event) {
        Screen closing = event.getScreen();
        Screen parent = suspendReleaseParent;
        Screen child = specialistChildScreen;
        if (closing == null || parent == null) {
            return;
        }
        if (child != null && closing == child) {
            ClientChoiceMessages.unregisterChildScreen(closing);
            Minecraft mc = Minecraft.getInstance();
            if (mc != null) {
                mc.tell(() -> {
                    if (mc.screen != parent && suspendReleaseParent == parent) {
                        suspendReleaseParent = null;
                        specialistChildScreen = null;
                        specialistHandoffPendingRefresh = false;
                        specialistHandoffVillager = null;
                        retireSuspendedParent(parent);
                    }
                });
            }
        }
    }

    private static void retireSuspendedParent(@Nullable Screen parent) {
        if (parent == null) {
            return;
        }
        try {
            parent.removed();
        } catch (Throwable ignored) {
            ClientChoiceMessages.screenClosed(parent);
        }
    }

    public static void clear() {
        clearSessionState();
        activeConnection = null;
        DISPATCHED_HANDOFFS.clear();
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        clear();
    }

    @SubscribeEvent
    public static void onClone(ClientPlayerNetworkEvent.Clone event) {
        clear();
    }

    public static Optional<DynamicAudiencePageS2C> pageFor(UUID villagerId) {
        DynamicAudiencePageS2C page = currentPage;
        if (page == null || villagerId == null || page.ref() == null) {
            return Optional.empty();
        }
        if (!villagerId.equals(page.ref().villagerId())) {
            return Optional.empty();
        }
        ConversationRef live = safeLiveRef();
        if (live != null && live.identified() && page.ref().identified()
                && !live.sessionId().equals(page.ref().sessionId())) {
            return Optional.empty();
        }
        return Optional.of(page);
    }

    public static boolean hasActivePageFor(UUID villagerId) {
        return pageFor(villagerId).map(p -> !p.categories().isEmpty()).orElse(false);
    }

    /** Called when InteractScreen regains focus after a specialist child screen closed; refreshes facts cleanly. */
    private static boolean hasClientConnection() {
        Minecraft mc = Minecraft.getInstance();
        return mc != null && mc.getConnection() != null;
    }

    public static void onHostScreenResumed(UUID villagerId) {
        suspendReleaseParent = null;
        specialistChildScreen = null;
        if (specialistHandoffPendingRefresh && villagerId != null && villagerId.equals(specialistHandoffVillager)) {
            specialistHandoffPendingRefresh = false;
            specialistHandoffVillager = null;
            ConversationRef ref = ClientChoiceMessages.refFor(villagerId);
            if (ref.identified() && hasClientConnection()) {
                ConversationsNetwork.sendDynamicAudienceAction(
                        new DynamicAudienceActionC2S(ref, DynamicAudienceActionC2S.Action.OPEN, ""));
            }
        }
    }

    public static String inputBuffer() {
        return inputBuffer;
    }

    public static void appendInputChar(char ch) {
        if (ch < 32 || ch == 127) return;
        String cur = inputBuffer;
        if (cur.length() < DynamicAudienceSelectC2S.MAX_INPUT) {
            inputBuffer = cur + ch;
        }
    }

    public static void pasteInput(@Nullable String raw) {
        if (raw == null || raw.isEmpty()) {
            return;
        }
        StringBuilder sb = new StringBuilder(inputBuffer);
        for (int i = 0; i < raw.length() && sb.length() < DynamicAudienceSelectC2S.MAX_INPUT; i++) {
            char ch = raw.charAt(i);
            if (ch >= 32 && ch != 127) {
                sb.append(ch);
            }
        }
        inputBuffer = sb.toString();
    }

    public static void backspaceInput() {
        String cur = inputBuffer;
        if (!cur.isEmpty()) {
            inputBuffer = cur.substring(0, cur.length() - 1);
        }
    }

    public static void clearInput() {
        inputBuffer = "";
    }

    /** True when the active dynamic page for {@code villagerId} owns {@code categoryId} (including {@code work}). */
    public static boolean ownsCategory(UUID villagerId, String categoryId) {
        if (villagerId == null || categoryId == null || categoryId.isBlank()) {
            return false;
        }
        String canon = canonicalAudienceCategoryId(categoryId);
        return pageFor(villagerId).map(page -> {
            if (canon.equals(page.activeCategoryId())) {
                return true;
            }
            for (var cat : page.categories()) {
                if (canon.equals(cat.id())) {
                    return true;
                }
            }
            return false;
        }).orElse(false);
    }

    /** Formats the active speaker prompt + structured review block + optional inline input preview for parchment speech boxes. */
    public static Optional<String> spokenPromptFor(UUID villagerId, String selectedCategoryId) {
        if (selectedCategoryId == null) {
            return Optional.empty();
        }
        String canon = canonicalAudienceCategoryId(selectedCategoryId);
        if (!canon.startsWith("mcakingdoms:") && !ownsCategory(villagerId, canon)) {
            return Optional.empty();
        }
        return pageFor(villagerId).flatMap(page -> {
            // For the shared Work tab, only override villager speech once the server page is actively focused on Work.
            if ("mcaconversations:work".equals(canon) && !canon.equals(page.activeCategoryId())) {
                return Optional.empty();
            }
            StringBuilder sb = new StringBuilder();
            if (!page.speakerLine().isBlank()) {
                sb.append(dev.otectus.mcaconversations.client.dialogue.cinematic.CinematicLabelResolver
                        .resolveAudienceText(page.speakerLine()));
            }
            String scope = page.handoffPrefill().getOrDefault("_scope", "").trim();
            String review = page.statusLine().trim();
            if (!review.isBlank() && !review.equals(scope)) {
                if (!sb.isEmpty()) sb.append("\n\n");
                sb.append(dev.otectus.mcaconversations.client.dialogue.cinematic.CinematicLabelResolver
                        .resolveAudienceText(review));
            }
            if (page.acceptsInput() && canon.equals(page.activeCategoryId())) {
                if (!sb.isEmpty()) sb.append("\n");
                String hint = page.inputHint().isBlank()
                        ? Component.translatableWithFallback(
                                "gui.mcaconversations.kingdoms.input_hint", "Type optional note").getString()
                        : dev.otectus.mcaconversations.client.dialogue.cinematic.CinematicLabelResolver
                                .resolveAudienceText(page.inputHint());
                sb.append("[").append(hint).append(": ").append(inputBuffer.isEmpty() ? "..." : inputBuffer).append("]");
            }
            String built = sb.toString();
            return built.isBlank() ? Optional.empty() : Optional.of(built);
        });
    }

    public static Optional<String> scopeTextFor(UUID villagerId) {
        return pageFor(villagerId)
                .map(p -> p.handoffPrefill().getOrDefault("_scope", "").trim())
                .filter(s -> !s.isBlank());
    }

    public static Optional<Component> breadcrumbFor(UUID villagerId, String selectedCategoryId) {
        if (selectedCategoryId == null) return Optional.empty();
        String canon = canonicalAudienceCategoryId(selectedCategoryId);
        return pageFor(villagerId).flatMap(page -> {
            if ("mcaconversations:work".equals(canon) && !canon.equals(page.activeCategoryId())) {
                return Optional.empty();
            }
            if (!canon.startsWith("mcakingdoms:") && !canon.equals(page.activeCategoryId())) {
                return Optional.empty();
            }
            String scope = page.handoffPrefill().getOrDefault("_scope", "").trim();
            boolean canBackHere = page.canBack() && page.backChoiceHandle() != null && canon.equals(page.activeCategoryId());
            if (scope.isBlank() && !canBackHere) {
                return Optional.empty();
            }
            String titleKey = KingdomsCinematicExtension.titleKeyForCategory(canon, canon);
            Component catComp = Component.translatable(titleKey);
            if (scope.isBlank()) {
                return Optional.of(catComp);
            }
            return Optional.of(Component.empty().append(catComp).append(" \u203A ").append(Component.literal(scope)));
        });
    }

    public static boolean canBackInCategory(UUID villagerId, String selectedCategoryId) {
        String canon = canonicalAudienceCategoryId(selectedCategoryId);
        return pageFor(villagerId)
                .map(p -> p.canBack() && p.backChoiceHandle() != null && canon.equals(p.activeCategoryId()))
                .orElse(false);
    }

    public static boolean goBack(UUID villagerId, String selectedCategoryId) {
        String canon = canonicalAudienceCategoryId(selectedCategoryId);
        Optional<DynamicAudiencePageS2C> opt = pageFor(villagerId);
        if (opt.isEmpty()) return false;
        DynamicAudiencePageS2C p = opt.get();
        if (!p.canBack() || p.backChoiceHandle() == null || !canon.equals(p.activeCategoryId())) {
            return false;
        }
        return selectChoice(villagerId, p.backChoiceHandle(),
                Component.translatable("gui.mcaconversations.utility.back").getString());
    }

    public static Optional<String> speakerRoleFor(UUID villagerId) {
        return pageFor(villagerId)
                .map(p -> p.handoffPrefill().getOrDefault("_role", "").trim())
                .filter(s -> !s.isBlank());
    }

    public static Optional<CivicProfile> civicProfileFor(UUID villagerId) {
        return pageFor(villagerId).map(p -> new CivicProfile(
                p.handoffPrefill().getOrDefault("_role", "").trim(),
                p.handoffPrefill().getOrDefault("_scope", "").trim(),
                p.handoffPrefill().getOrDefault("_culture", "").trim(),
                p.handoffPrefill().getOrDefault("_homeland", "").trim()))
                .filter(CivicProfile::hasAny);
    }

    /** Submits one server-minted dynamic choice handle cleanly over protocol 12. */
    public static boolean selectChoice(UUID villagerId, UUID choiceHandle) {
        return selectChoice(villagerId, choiceHandle, "");
    }

    public static boolean selectChoice(UUID villagerId, UUID choiceHandle, String choiceLabel) {
        Optional<DynamicAudiencePageS2C> opt = pageFor(villagerId);
        if (opt.isEmpty() || choiceHandle == null) return false;
        DynamicAudiencePageS2C page = opt.get();
        String note = page.acceptsInput() ? inputBuffer : "";
        String label = choiceLabel == null ? "" : choiceLabel.trim();
        if (label.isEmpty()) {
            for (var cat : page.categories()) {
                for (var o : cat.options()) {
                    if (choiceHandle.equals(o.choiceHandle())) {
                        label = o.label();
                        break;
                    }
                }
                if (!label.isEmpty()) break;
            }
        }
        if (!label.isEmpty()) {
            String displayLabel = dev.otectus.mcaconversations.client.dialogue.cinematic.CinematicLabelResolver
                    .resolveAudienceText(label);
            String recorded = !note.isBlank() ? displayLabel + " (" + note + ")" : displayLabel;
            long histRev = HISTORY_REV_OFFSET + page.pageRevision();
            pendingHistoryRevision = histRev;
            ClientDialogueHistory.submitted(histRev, 0, Component.literal(recorded));
        }
        if (hasClientConnection()) {
            ConversationsNetwork.sendDynamicAudienceSelect(
                    new DynamicAudienceSelectC2S(page.ref(), page.pageRevision(), choiceHandle, note));
        }
        inputBuffer = "";
        return true;
    }

    /** Requests a read-only check on the latest operation receipt without re-running any mutation. */
    public static boolean requestCheck(UUID villagerId, UUID operationId) {
        Optional<DynamicAudiencePageS2C> opt = pageFor(villagerId);
        if (opt.isEmpty() || operationId == null) return false;
        if (hasClientConnection()) {
            ConversationsNetwork.sendDynamicAudienceAction(
                    new DynamicAudienceActionC2S(opt.get().ref(), DynamicAudienceActionC2S.Action.CHECK, operationId.toString()));
        }
        return true;
    }

    /** Requests a server-side category switch so the speaker line updates to that category immediately. */
    public static boolean switchCategory(UUID villagerId, String categoryId) {
        Optional<DynamicAudiencePageS2C> opt = pageFor(villagerId);
        if (opt.isEmpty() || categoryId == null || categoryId.isBlank()) return false;
        String canon = canonicalAudienceCategoryId(categoryId);
        if (hasClientConnection()) {
            ConversationsNetwork.sendDynamicAudienceAction(
                    new DynamicAudienceActionC2S(opt.get().ref(), DynamicAudienceActionC2S.Action.CATEGORY, canon));
        }
        return true;
    }

    public static boolean isWarRoomAvailable() {
        if (Minecraft.getInstance() == null) return false;
        Boolean cached = warRoomAvailableCache;
        if (cached != null) return cached;
        boolean found;
        try {
            Class.forName("dev.otectus.mcakingdoms.client.warfare.WarRoomV2Screen", false,
                    ClientDynamicAudienceState.class.getClassLoader());
            found = true;
        } catch (Throwable absent) {
            found = false;
        }
        warRoomAvailableCache = found;
        return found;
    }

    /**
     * Reflection-only specialist handoff to MCA: Kingdoms' own InteractionClient / Task Hub / War Room screen,
     * keeping the conversation presence lease alive via {@link ClientChoiceMessages#registerChildScreen}.
     */
    public static boolean openKingdomsSpecialist(String target, String taskId, Map<String, String> prefill, UUID villagerId) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || !ClientChoiceMessages.hasAuthorizedHostFor(villagerId)) return false;
        Screen before = mc.screen;
        boolean transitioned = false;
        suspendReleaseParent = before;
        try {
            if ("war_room".equalsIgnoreCase(target)) {
                Class<?> wr = Class.forName("dev.otectus.mcakingdoms.client.warfare.WarRoomV2Screen");
                UUID settlementId = null;
                String settlementName = "";
                if (prefill != null) {
                    String rawSid = prefill.get("settlement");
                    if (rawSid != null && !rawSid.isBlank()) {
                        try { settlementId = UUID.fromString(rawSid); } catch (IllegalArgumentException ignored) {}
                    }
                    settlementName = prefill.getOrDefault("settlementName", "");
                }
                Screen warRoom = (Screen) wr.getConstructor(Screen.class, UUID.class, String.class)
                        .newInstance(before, settlementId, settlementName);
                mc.setScreen(warRoom);
            } else {
                Class<?> ic = Class.forName("dev.otectus.mcakingdoms.client.InteractionClient");
                String prefillJson = toJsonObject(prefill);
                Method openMethod = ic.getMethod("open", Screen.class, String.class, String.class, String.class);
                openMethod.invoke(null, before, taskId == null ? "" : taskId, "", prefillJson);
            }
            Screen after = mc.screen;
            if (after != null && after != before) {
                specialistChildScreen = after;
                ClientChoiceMessages.registerChildScreen(after, villagerId);
                specialistHandoffPendingRefresh = true;
                specialistHandoffVillager = villagerId;
                transitioned = true;
                return true;
            }
        } catch (Throwable failure) {
            McaConversations.LOGGER.debug("Kingdoms specialist handoff unavailable for {} ({}): {}",
                    target, taskId, failure.toString());
        } finally {
            if (!transitioned && suspendReleaseParent == before) {
                suspendReleaseParent = null;
                specialistChildScreen = null;
            }
        }
        return false;
    }

    private static String toJsonObject(Map<String, String> map) {
        if (map == null || map.isEmpty()) return "";
        com.google.gson.JsonObject obj = new com.google.gson.JsonObject();
        for (Map.Entry<String, String> e : map.entrySet()) {
            if (e.getKey() != null && !e.getKey().startsWith("_") && e.getValue() != null) {
                obj.addProperty(e.getKey(), e.getValue());
            }
        }
        return obj.toString();
    }

    // --- Test seams -------------------------------------------------------------------------------

    static boolean onPageForTest(
            @Nullable Object connection,
            @Nullable ConversationRef liveRef,
            boolean hostOpen,
            boolean sessionClosed,
            long nowNanos,
            @Nullable DynamicAudiencePageS2C packet,
            @Nullable Consumer<HandoffKey> specialistLauncher) {
        return processIncomingPage(connection, liveRef, hostOpen, sessionClosed, nowNanos, packet, specialistLauncher);
    }

    static boolean onSessionOpenedForTest(
            @Nullable Object connection,
            @Nullable ConversationRef handle,
            boolean hostOpen,
            long nowNanos,
            @Nullable Consumer<HandoffKey> specialistLauncher) {
        return promoteDeferredIfMatching(connection, handle, hostOpen, nowNanos, specialistLauncher);
    }

    static void onClearForTest(@Nullable Object connection, @Nullable DynamicAudienceClearS2C packet) {
        processClear(connection, packet);
    }

    static boolean hasDeferredPageForTest() {
        return deferredPage != null;
    }

    @Nullable
    static DynamicAudiencePageS2C currentPageForTest() {
        return currentPage;
    }

    static void resetForTest() {
        clear();
    }
}
