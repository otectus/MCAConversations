package dev.otectus.mcaconversations.client.townstead;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.client.dialogue.ClientChoiceMessages;
import dev.otectus.mcaconversations.client.dialogue.DialogueUiSounds;
import dev.otectus.mcaconversations.client.dialogue.cinematic.McaClientScreenBridge;
import dev.otectus.mcaconversations.client.dialogue.dev.DialogueTraceLog;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.lang.reflect.Field;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Coordinates Townstead's RPG interaction GUI ({@code RpgDialogueScreen}) and child handoff screens
 * ({@code CareerScreen}, {@code PosePickerScreen}) with MCA: Conversations (C01, C05).
 *
 * <p>Resolves the active dialogue menu exclusively through {@link DialogueMenuResolver} and
 * {@link TalkOwnershipCoordinator}. Child restoration observes {@link ScreenEvent.Closing} (since
 * NeoForge/Forge post {@code Opening} only for non-null destinations) and defers restoration until
 * {@code setScreen} completes, rechecking connection, dimension, entity UUID <b>and</b> runtime id,
 * range, alive state, route authority, session, and absence of any replacement screen.
 */
@Mod.EventBusSubscriber(modid = McaConversations.MOD_ID, value = Dist.CLIENT)
public final class TownsteadDialogueGuiOverride {

    static final String RPG_DIALOGUE_SCREEN =
            "com.aetherianartificer.townstead.client.gui.dialogue.RpgDialogueScreen";
    static final String CAREER_SCREEN =
            "com.aetherianartificer.townstead.client.gui.career.CareerScreen";
    static final String POSE_PICKER_SCREEN =
            "com.aetherianartificer.townstead.client.gui.pose.PosePickerScreen";
    private static final double RESTORE_MAX_DIST_SQR = 256.0D;

    private static final long HANDOFF_OPEN_TIMEOUT_NANOS = 4_000_000_000L;

    record Handoff(
            UUID villagerUuid,
            int entityId,
            @Nullable Object connection,
            @Nullable ResourceLocation dimension,
            long parentOpenToken,
            @Nullable UUID sessionId,
            Screen parentScreen,
            @Nullable Screen observedChildScreen,
            boolean story,
            long startedAtNanos) {

        boolean childObserved() {
            return observedChildScreen != null;
        }
    }

    @Nullable private static Handoff activeHandoff;
    @Nullable private static Screen suspendReleaseParent;
    private static boolean restoringParent;

    private TownsteadDialogueGuiOverride() {
    }

    public static boolean isOverrideActive() {
        return McaConversationsConfig.overrideTownsteadDialogueGui();
    }

    /**
     * Scoped modern Townstead (0.8.0+) config gate override: delegates to
     * {@link TalkOwnershipCoordinator#shouldOverrideModernTownsteadGate()} so the override applies
     * ONLY to an approved generic Talk action on the active MCA host screen.
     */
    public static boolean shouldOverrideConfigGate() {
        expireStalePendingHandoff(System.nanoTime());
        if (!isOverrideActive() || activeHandoff != null) {
            return false;
        }
        return TalkOwnershipCoordinator.shouldOverrideModernTownsteadGate();
    }

    public static boolean isCostumeScreen(@Nullable Object screen) {
        return screen != null
                && RPG_DIALOGUE_SCREEN.equals(screen.getClass().getName())
                && readBooleanField(screen, "costume", false);
    }

    /** True when Townstead's {@code RpgDialogueScreen} is running native authored/costume content. */
    public static boolean isNativeRpgScreen(@Nullable Object screen) {
        if (screen == null || !RPG_DIALOGUE_SCREEN.equals(screen.getClass().getName())) {
            return false;
        }
        return readBooleanField(screen, "costume", false)
                || readBooleanField(screen, "persona", false)
                || readBooleanField(screen, "storyActive", false);
    }

    public static boolean shouldSuppressScreen(@Nullable Object screen) {
        if (!isOverrideActive() || screen == null || !RPG_DIALOGUE_SCREEN.equals(screen.getClass().getName())) {
            return false;
        }
        boolean isCostume = readBooleanField(screen, "costume", false);
        boolean isPersona = readBooleanField(screen, "persona", false);
        boolean storyActive = readBooleanField(screen, "storyActive", false);
        Object idObj = readField(screen, "villagerUUID");
        if (!(idObj instanceof UUID uuid) || isHandoffActive(uuid)) {
            return false;
        }
        if (!TownsteadSpecialActionsClient.genericGranted(uuid)) {
            return false;
        }
        return shouldSuppress(true, true, isCostume, isPersona, storyActive, activeHandoff != null);
    }

    static boolean shouldSuppress(boolean overrideEnabled, boolean isRpgDialogueScreen, boolean isCostume) {
        return shouldSuppress(overrideEnabled, isRpgDialogueScreen, isCostume, false, false, false);
    }

    static boolean shouldSuppress(
            boolean overrideEnabled,
            boolean isRpgDialogueScreen,
            boolean isCostume,
            boolean isPersona,
            boolean storyActive,
            boolean handoffActive) {
        return overrideEnabled && isRpgDialogueScreen
                && !isCostume && !isPersona && !storyActive && !handoffActive;
    }

    static boolean canCancelWithoutReplacement(boolean isMcaInteractScreen, @Nullable Screen replacement) {
        return isMcaInteractScreen || replacement != null;
    }

    public static boolean isHandoffActive(@Nullable UUID villagerUuid) {
        return activeHandoff != null && villagerUuid != null && villagerUuid.equals(activeHandoff.villagerUuid());
    }

    public static boolean isSuspendingParentRelease(@Nullable Object screen) {
        expireStalePendingHandoff(System.nanoTime());
        return screen != null && screen == suspendReleaseParent;
    }

    private static void expireStalePendingHandoff(long nowNanos) {
        Handoff h = activeHandoff;
        if (h == null || h.childObserved()) {
            return;
        }
        if (nowNanos - h.startedAtNanos() > HANDOFF_OPEN_TIMEOUT_NANOS) {
            DialogueTraceLog.record(TownsteadSpecialActionsClient.currentClientTick(), "handoff.timeout",
                    "villager=" + DialogueTraceLog.shortUuid(h.villagerUuid()));
            activeHandoff = null;
            suspendReleaseParent = null;
        }
    }

    public static boolean launchCareerTreeFromCurrentScreen(@Nullable UUID villagerUuid, int entityId) {
        Minecraft mc = Minecraft.getInstance();
        Screen current = mc.screen;
        if (!McaClientScreenBridge.isMcaInteractScreen(current) || villagerUuid == null || mc.level == null) {
            return false;
        }
        if (!TownsteadSpecialActionsClient.careerLinkGranted(villagerUuid)) {
            return false;
        }
        int resolvedId = resolveEntityId(mc, villagerUuid, entityId);
        if (resolvedId < 0 || !TownsteadClientV1.canTalk(resolvedId)) {
            return false;
        }
        activeHandoff = new Handoff(
                villagerUuid,
                resolvedId,
                mc.getConnection(),
                mc.level.dimension().location(),
                TalkOwnershipCoordinator.currentOpenToken(),
                ClientChoiceMessages.currentRef().sessionId(),
                current,
                null,
                false,
                System.nanoTime());
        suspendReleaseParent = current;
        if (!TownsteadClientV1.sendCareerTreeRequest(resolvedId)) {
            suspendReleaseParent = null;
            activeHandoff = null;
            return false;
        }
        return true;
    }

    public static void beginChildScreenHandoff(@Nullable UUID villagerUuid, @Nullable Screen parentScreen) {
        Minecraft mc = Minecraft.getInstance();
        if (villagerUuid == null || !McaClientScreenBridge.isMcaInteractScreen(parentScreen)
                || mc == null || mc.level == null) {
            return;
        }
        int resolvedId = resolveEntityId(mc, villagerUuid, -1);
        if (resolvedId < 0) {
            return;
        }
        activeHandoff = new Handoff(
                villagerUuid,
                resolvedId,
                mc.getConnection(),
                mc.level.dimension().location(),
                TalkOwnershipCoordinator.currentOpenToken(),
                ClientChoiceMessages.currentRef().sessionId(),
                parentScreen,
                null,
                false,
                System.nanoTime());
        suspendReleaseParent = parentScreen;
    }

    /** Rolls back a staged pending handoff if button dispatch failed before any child opened. */
    public static void cancelPendingHandoff(@Nullable Screen parentScreen) {
        Handoff h = activeHandoff;
        if (h != null && !h.childObserved() && (parentScreen == null || h.parentScreen() == parentScreen)) {
            activeHandoff = null;
            suspendReleaseParent = null;
        }
    }

    public static void onChildScreenClosed(@Nullable Object closedScreen, @Nullable UUID villagerUuid) {
        if (closedScreen != null) {
            ClientChoiceMessages.unregisterChildScreen(closedScreen);
        }
        Handoff h = activeHandoff;
        if (h == null || closedScreen == null) {
            return;
        }
        if (h.observedChildScreen() != null && h.observedChildScreen() != closedScreen) {
            return;
        }
        if (!isHandoffChildScreen(closedScreen)) {
            return;
        }
        if (villagerUuid != null && !villagerUuid.equals(h.villagerUuid())) {
            return;
        }
        scheduleDeferredRestore(h);
    }

    public static void clearSessionState() {
        activeHandoff = null;
        suspendReleaseParent = null;
        restoringParent = false;
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        expireStalePendingHandoff(System.nanoTime());
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        clearSessionState();
    }

    @SubscribeEvent
    public static void onClone(ClientPlayerNetworkEvent.Clone event) {
        clearSessionState();
    }

    @SubscribeEvent
    public static void onScreenOpening(ScreenEvent.Opening event) {
        Minecraft mc = Minecraft.getInstance();
        Screen current = event.getCurrentScreen();
        Screen opening = event.getNewScreen();
        expireStalePendingHandoff(System.nanoTime());

        if (activeHandoff != null) {
            if (opening != null && isHandoffChildScreen(opening)) {
                activeHandoff = new Handoff(
                        activeHandoff.villagerUuid(),
                        activeHandoff.entityId(),
                        activeHandoff.connection(),
                        activeHandoff.dimension(),
                        activeHandoff.parentOpenToken(),
                        activeHandoff.sessionId(),
                        activeHandoff.parentScreen(),
                        opening,
                        activeHandoff.story(),
                        activeHandoff.startedAtNanos());
                ClientChoiceMessages.registerChildScreen(opening, activeHandoff.villagerUuid());
                DialogueTraceLog.record(TownsteadSpecialActionsClient.currentClientTick(), "handoff.child_open",
                        "child=" + opening.getClass().getSimpleName());
                return;
            }
            if (opening != null && opening == activeHandoff.parentScreen()) {
                activeHandoff = null;
                suspendReleaseParent = null;
                return;
            }
            // Any unrelated non-null screen replacing either the parent or the child cancels the
            // handoff so we NEVER overwrite a replacement screen (C05).
            if (opening != null) {
                Handoff dropped = activeHandoff;
                activeHandoff = null;
                suspendReleaseParent = null;
                if (dropped.observedChildScreen() != null) {
                    ClientChoiceMessages.unregisterChildScreen(dropped.observedChildScreen());
                }
                if (dropped.childObserved() && current == dropped.observedChildScreen()) {
                    retireSuspendedParent(dropped.parentScreen());
                }
                return;
            }
        }

        if (activeHandoff == null && opening != null && McaClientScreenBridge.isMcaInteractScreen(current)
                && (CAREER_SCREEN.equals(opening.getClass().getName())
                        || POSE_PICKER_SCREEN.equals(opening.getClass().getName()))) {
            UUID villagerUuid = resolveVillagerUuid(current);
            Object vObj = readField(current, "villager");
            int entityId = vObj instanceof Entity e ? e.getId() : -1;
            if (villagerUuid != null && entityId >= 0 && mc != null && mc.level != null) {
                activeHandoff = new Handoff(
                        villagerUuid,
                        entityId,
                        mc.getConnection(),
                        mc.level.dimension().location(),
                        TalkOwnershipCoordinator.currentOpenToken(),
                        ClientChoiceMessages.currentRef().sessionId(),
                        current,
                        opening,
                        false,
                        System.nanoTime());
                suspendReleaseParent = current;
                ClientChoiceMessages.registerChildScreen(opening, villagerUuid);
                return;
            }
        }

        if (McaClientScreenBridge.isMcaInteractScreen(opening)) {
            if (!restoringParent) {
                DialogueMenuResolver.consumeOneShotFallbackNotice().ifPresent(notice -> {
                    if (mc != null && mc.player != null) {
                        mc.player.displayClientMessage(notice, false);
                    }
                });
            }
            return;
        }

        if (!shouldSuppressScreen(opening)) {
            return;
        }
        Object villager = readField(opening, "villager");
        if (McaClientScreenBridge.isMcaInteractScreen(current)) {
            // Never switch screens mid-render or send a second dialogue init.
            return;
        }
        if (villager != null) {
            Screen interact = McaClientScreenBridge.createInteractScreen(villager);
            if (canCancelWithoutReplacement(false, interact)) {
                event.setNewScreen(interact);
            }
        }
    }

    /**
     * Observes normal screen closes (Esc, Done, pose confirmation -> {@code setScreen(null)}).
     * Forge 1.20.1 only posts {@code ScreenEvent.Opening} for non-null screens, so
     * {@code ScreenEvent.Closing} is the authoritative normal-close hook (C05).
     */
    @SubscribeEvent
    public static void onScreenClosing(ScreenEvent.Closing event) {
        Screen closing = event.getScreen();
        Handoff h = activeHandoff;
        if (h == null || closing == null) {
            return;
        }
        if (h.childObserved() && closing == h.observedChildScreen()) {
            ClientChoiceMessages.unregisterChildScreen(closing);
            scheduleDeferredRestore(h);
            return;
        }
        if (!h.childObserved() && closing == h.parentScreen()) {
            // Parent dismissed before the requested child ever arrived: drop handoff so teardown runs.
            activeHandoff = null;
            suspendReleaseParent = null;
        }
    }

    private static void scheduleDeferredRestore(Handoff handoff) {
        activeHandoff = null;
        suspendReleaseParent = null;
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) {
            return;
        }
        mc.tell(() -> {
            if (mc.screen != null) {
                // An unrelated screen opened in the meantime: never overwrite it; retire suspended parent.
                retireSuspendedParent(handoff.parentScreen());
                return;
            }
            if (canRestoreParent(mc, handoff)) {
                DialogueTraceLog.record(TownsteadSpecialActionsClient.currentClientTick(), "handoff.restore",
                        "villager=" + DialogueTraceLog.shortUuid(handoff.villagerUuid()));
                restoringParent = true;
                try {
                    mc.setScreen(handoff.parentScreen());
                } finally {
                    restoringParent = false;
                }
            } else {
                DialogueTraceLog.record(TownsteadSpecialActionsClient.currentClientTick(), "handoff.retire",
                        "villager=" + DialogueTraceLog.shortUuid(handoff.villagerUuid()));
                retireSuspendedParent(handoff.parentScreen());
            }
        });
    }

    private static void retireSuspendedParent(@Nullable Screen parent) {
        if (parent == null) {
            return;
        }
        try {
            parent.removed();
        } catch (Throwable ignored) {
            ClientChoiceMessages.screenClosed(parent);
            TalkOwnershipCoordinator.releaseHost(parent);
        }
    }

    static boolean canRestoreParent(Minecraft mc, Handoff handoff) {
        if (handoff == null || mc == null || mc.level == null || mc.player == null
                || !mc.player.isAlive() || mc.player.isRemoved()) {
            return false;
        }
        if (!Objects.equals(mc.getConnection(), handoff.connection())) {
            return false;
        }
        if (handoff.dimension() != null && !handoff.dimension().equals(mc.level.dimension().location())) {
            return false;
        }
        if (ClientChoiceMessages.retiredByServer()) {
            return false;
        }
        if (handoff.sessionId() != null && ClientChoiceMessages.isSessionClosed(handoff.sessionId())) {
            return false;
        }
        // Require BOTH runtime id AND UUID agreement so entity runtime id reuse can never restore
        // the wrong villager's parent screen (C05).
        Entity target = handoff.entityId() >= 0 ? mc.level.getEntity(handoff.entityId()) : null;
        if (!matchesExpectedEntity(target, handoff.entityId(), handoff.villagerUuid())) {
            return false;
        }
        if (!target.isAlive() || target.isRemoved()) {
            return false;
        }
        if (target.level() != mc.player.level() || mc.player.distanceToSqr(target) > RESTORE_MAX_DIST_SQR) {
            return false;
        }
        if (!TownsteadClientV1.canTalk(target.getId())) {
            return false;
        }
        TalkOwnershipCoordinator.HostContext hostCtx = TalkOwnershipCoordinator.contextFor(handoff.parentScreen());
        if (hostCtx != null && (hostCtx.released()
                || hostCtx.routeStatus() == TalkOwnershipCoordinator.RouteStatus.NATIVE
                || hostCtx.routeStatus() == TalkOwnershipCoordinator.RouteStatus.SILENT)) {
            return false;
        }
        return true;
    }

    /** Pure entity identity check preventing entity runtime-id reuse false positives. */
    static boolean matchesExpectedEntity(@Nullable Entity entity, int expectedRuntimeId, @Nullable UUID expectedUuid) {
        return entity != null
                && expectedUuid != null
                && expectedRuntimeId >= 0
                && entity.getId() == expectedRuntimeId
                && expectedUuid.equals(entity.getUUID());
    }

    /** Pure policy check for unit tests covering connection/dimension/entity/route/retirement gates. */
    static boolean canRestoreParentPure(
            boolean contextAlive,
            boolean sameConnection,
            boolean sameDimension,
            boolean retiredByServer,
            boolean sessionClosed,
            boolean runtimeIdMatches,
            boolean uuidMatches,
            boolean withinRange,
            boolean canTalk,
            boolean routeRevoked,
            boolean replacementScreenPresent) {
        return contextAlive
                && sameConnection
                && sameDimension
                && !retiredByServer
                && !sessionClosed
                && runtimeIdMatches
                && uuidMatches
                && withinRange
                && canTalk
                && !routeRevoked
                && !replacementScreenPresent;
    }

    private static boolean isHandoffChildScreen(@Nullable Object screen) {
        if (screen == null) {
            return false;
        }
        String name = screen.getClass().getName();
        return RPG_DIALOGUE_SCREEN.equals(name)
                || CAREER_SCREEN.equals(name)
                || POSE_PICKER_SCREEN.equals(name);
    }

    private static int resolveEntityId(Minecraft mc, UUID villagerUuid, int candidate) {
        if (candidate >= 0) {
            return candidate;
        }
        int confirmed = TownsteadSpecialActionsClient.confirmedEntityId(villagerUuid);
        if (confirmed >= 0) {
            return confirmed;
        }
        if (mc.level != null) {
            for (Entity entity : mc.level.entitiesForRendering()) {
                if (entity != null && villagerUuid.equals(entity.getUUID())) {
                    return entity.getId();
                }
            }
        }
        return -1;
    }

    @Nullable
    private static UUID resolveVillagerUuid(@Nullable Screen screen) {
        if (screen != null) {
            Object vObj = readField(screen, "villager");
            if (vObj instanceof Entity e) {
                return e.getUUID();
            }
        }
        return ClientChoiceMessages.screenVillagerId();
    }

    private record NonCinematicPill(int x, int y, int w, int h, Component label, Runnable action) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private static List<NonCinematicPill> nonCinematicPills(Screen screen, Font font, @Nullable UUID villagerId) {
        if (screen == null || font == null || villagerId == null || readBooleanField(screen, "inGiftMode", false)) {
            return List.of();
        }
        if (!TownsteadSpecialActionsClient.careerLinkGranted(villagerId)) {
            return List.of();
        }
        int entityId = TownsteadSpecialActionsClient.confirmedEntityId(villagerId);
        Component label = Component.translatable("gui.mcaconversations.townstead.career_tree");
        int w = Math.min(180, font.width(label) + 14);
        int y = Math.max(8, screen.height - 26);
        return List.of(new NonCinematicPill(8, y, w, 18, label,
                () -> launchCareerTreeFromCurrentScreen(villagerId, entityId)));
    }

    public static void renderNonCinematicActionPills(
            Screen screen, GuiGraphics graphics, int mouseX, int mouseY, @Nullable UUID villagerId) {
        Font font = Minecraft.getInstance().font;
        for (NonCinematicPill pill : nonCinematicPills(screen, font, villagerId)) {
            boolean hovered = pill.contains(mouseX, mouseY);
            int bg = hovered ? 0xE6382E24 : 0xD91E1915;
            int border = hovered ? 0xFFE3C07B : 0xFF7D6B52;
            graphics.fill(pill.x(), pill.y(), pill.x() + pill.w(), pill.y() + pill.h(), bg);
            graphics.fill(pill.x(), pill.y(), pill.x() + pill.w(), pill.y() + 1, border);
            graphics.fill(pill.x(), pill.y() + pill.h() - 1, pill.x() + pill.w(), pill.y() + pill.h(), border);
            graphics.fill(pill.x(), pill.y(), pill.x() + 1, pill.y() + pill.h(), border);
            graphics.fill(pill.x() + pill.w() - 1, pill.y(), pill.x() + pill.w(), pill.y() + pill.h(), border);
            graphics.drawString(font, pill.label(), pill.x() + 7, pill.y() + 5,
                    hovered ? 0xFFF7E2AE : 0xFFE8E2D4, false);
        }
    }

    public static boolean clickNonCinematicActionPill(
            Screen screen, double mouseX, double mouseY, @Nullable UUID villagerId) {
        Font font = Minecraft.getInstance().font;
        for (NonCinematicPill pill : nonCinematicPills(screen, font, villagerId)) {
            if (pill.contains(mouseX, mouseY)) {
                DialogueUiSounds.focus();
                pill.action().run();
                return true;
            }
        }
        return false;
    }

    @Nullable
    private static Object readField(Object target, String name) {
        try {
            Field f = findField(target.getClass(), name);
            return f == null ? null : f.get(target);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static boolean readBooleanField(Object target, String name, boolean fallback) {
        try {
            Field f = findField(target.getClass(), name);
            return f == null ? fallback : f.getBoolean(target);
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    @Nullable
    private static Field findField(Class<?> cls, String name) {
        for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f;
            } catch (NoSuchFieldException ignored) {
            }
        }
        return null;
    }
}
