package dev.otectus.mcaconversations.client.heartstead;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.compat.heartstead.HeartsteadTextDecoder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.fml.ModList;

import javax.annotation.Nullable;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.ref.WeakReference;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Pure-reflection client coordination facade into Heartstead ({@code com.delirium.pueblovivo.client.*})
 * with zero static bytecode references to Heartstead or MCA types.
 */
public final class HeartsteadClientBridge {

    private static final String MOD_ID = "pueblovivo";
    private static final String PKG_CLIENT = "com.delirium.pueblovivo.client.";
    private static final String PKG_UI = "com.delirium.pueblovivo.client.ui.";
    private static final String PKG_AERIAL = "com.delirium.pueblovivo.client.aerial.";
    private static final String PKG_MISIONES = "com.delirium.pueblovivo.client.misiones.";
    private static final String PKG_RPG = "com.delirium.pueblovivo.client.rpg.";
    private static final String PKG_NET = "com.delirium.pueblovivo.net.";
    private static final String NET_FORGE =
            "com.delirium.pueblovivo.fg.fabric.fabric.api.client.networking.v1.ClientPlayNetworking";
    private static final String NET_NEO =
            "com.delirium.pueblovivo.neo.fabric.fabric.api.client.networking.v1.ClientPlayNetworking";

    private static final int MAX_CACHED_REPLIES = 16;

    public record SheetData(int[] xp, List<String> lines) {
        public static final SheetData EMPTY = new SheetData(new int[0], List.of());
    }

    public record ClientStateData(
            String emotion,
            String face,
            String gesture,
            boolean gestureActive,
            boolean holdActive,
            String bubble,
            String thoughtItem) {
        public static final ClientStateData EMPTY =
                new ClientStateData("", "", "", false, false, "", "");
    }

    public record RpgMarkData(int level, boolean soldier, String order, String role) {
    }

    private static final class Handles {
        boolean resolved;
        boolean modPresent;

        @Nullable MethodHandle lStr;
        @Nullable MethodHandle lEs;

        @Nullable Field dialogueOpenField;
        @Nullable Field dialogueVillagerIdField;
        @Nullable Field dialogueCoversInfoField;
        @Nullable Field dialogueNoneField;
        @Nullable Method dialogueResetMethod;
        @Nullable Object cachedNoneClick;

        @Nullable Field aerialCamActiveField;
        @Nullable Field cinematicBlendField;
        @Nullable Method bubblesShowingMethod;

        @Nullable Field clientStateMapField;
        @Nullable Method clientStateGetMethod;
        @Nullable Method clientStatePeekMethod;
        @Nullable Field stateEmotionField;
        @Nullable Field stateGestureField;
        @Nullable Field stateGestureStartField;
        @Nullable Field stateGestureLenField;
        @Nullable Field stateHoldField;
        @Nullable Field stateBubbleField;
        @Nullable Field stateBubbleUntilField;
        @Nullable Field stateFaceField;
        @Nullable Field stateFaceUntilField;
        @Nullable Field stateThoughtField;
        @Nullable Field stateThoughtUntilField;
        @Nullable Method faceValueOfMethod;

        @Nullable Field sheetCacheField;
        @Nullable Method sheetRequestMethod;
        @Nullable Method sheetInfoXpMethod;
        @Nullable Method sheetInfoLinesMethod;
        @Nullable Field pieMenuOpenedSheetField;

        @Nullable Field misionesMarcasField;
        @Nullable Method misionScreenRequestMethod;
        @Nullable Method rpgCombatienteMethod;
        @Nullable Method rpgMarkMethod;
        @Nullable Method rpgMarkLevelMethod;
        @Nullable Method rpgMarkSoldierMethod;
        @Nullable Method rpgMarkOrderMethod;
        @Nullable Method rpgMarkRoleMethod;
        @Nullable Method skillTreeRequestMethod;

        @Nullable Constructor<?> aerialScreenCtor;
        @Nullable Field aerialScreenClassicField;
        @Nullable Method aerialDataOkMethod;

        @Nullable Method clientNetSendMethod;
        @Nullable Constructor<?> actionPayloadCtor;
        @Nullable Method pieMenuResetMethod;
    }

    private static final Handles HANDLES = new Handles();
    private static volatile WeakReference<Object> activeScreenRef = new WeakReference<>(null);
    private static volatile WeakReference<Entity> activeVillagerRef = new WeakReference<>(null);
    private static volatile int activeVillagerEntityId = -1;
    private static volatile boolean activeGiftMode;
    private static volatile List<FormattedCharSequence> stashedQuestion;
    private static final Deque<String> RECENT_REPLIES = new ArrayDeque<>();

    private static Class<?> cachedWearModelClass;
    private static Field wearRightArmField;
    private static Field wearLeftArmField;

    private HeartsteadClientBridge() {
    }

    public static boolean isLoaded() {
        ensureHandles();
        return HANDLES.modPresent;
    }

    private static void ensureHandles() {
        if (HANDLES.resolved) {
            return;
        }
        synchronized (HANDLES) {
            if (HANDLES.resolved) {
                return;
            }
            HANDLES.resolved = true;
            ModList mods = ModList.get();
            if (mods == null || !mods.isLoaded(MOD_ID)) {
                HANDLES.modPresent = false;
                return;
            }
            ClassLoader loader = HeartsteadClientBridge.class.getClassLoader();
            MethodHandles.Lookup lookup = MethodHandles.lookup();
            try {
                Class<?> lCls = Class.forName("com.delirium.pueblovivo.L", false, loader);
                HANDLES.modPresent = true;
                try {
                    HANDLES.lStr = lookup.unreflect(lCls.getDeclaredMethod("str", String.class));
                    HANDLES.lEs = lookup.unreflect(lCls.getDeclaredMethod("es", String.class));
                } catch (Throwable ignored) {
                }
            } catch (Throwable absent) {
                HANDLES.modPresent = false;
                return;
            }

            try {
                Class<?> ui = Class.forName(PKG_CLIENT + "DialogueUi", false, loader);
                HANDLES.dialogueOpenField = field(ui, "open");
                HANDLES.dialogueVillagerIdField = field(ui, "villagerId");
                HANDLES.dialogueCoversInfoField = field(ui, "coversInfo");
                HANDLES.dialogueNoneField = field(ui, "NONE");
                if (HANDLES.dialogueNoneField != null) {
                    HANDLES.cachedNoneClick = HANDLES.dialogueNoneField.get(null);
                }
                HANDLES.dialogueResetMethod = method(ui, "reset", 0);
            } catch (Throwable t) {
                McaConversations.LOGGER.debug("Heartstead DialogueUi reflection incomplete", t);
            }

            try {
                Class<?> aerialCam = Class.forName(PKG_AERIAL + "AerialCam", false, loader);
                HANDLES.aerialCamActiveField = field(aerialCam, "active");
            } catch (Throwable ignored) {
            }

            try {
                Class<?> cinematic = Class.forName(PKG_CLIENT + "Cinematic", false, loader);
                HANDLES.cinematicBlendField = field(cinematic, "blend");
            } catch (Throwable ignored) {
            }

            try {
                Class<?> bubbles = Class.forName(PKG_CLIENT + "Bubbles", false, loader);
                HANDLES.bubblesShowingMethod = method(bubbles, "showing", 1);
            } catch (Throwable ignored) {
            }

            try {
                Class<?> stateCls = Class.forName(PKG_CLIENT + "ClientState", false, loader);
                Class<?> entryCls = Class.forName(PKG_CLIENT + "ClientState$E", false, loader);
                HANDLES.clientStateMapField = field(stateCls, "MAP");
                HANDLES.clientStateGetMethod = method(stateCls, "get", 1);
                HANDLES.clientStatePeekMethod = method(stateCls, "peek", 1);
                HANDLES.stateEmotionField = field(entryCls, "emotion");
                HANDLES.stateGestureField = field(entryCls, "gesture");
                HANDLES.stateGestureStartField = field(entryCls, "gestureStart");
                HANDLES.stateGestureLenField = field(entryCls, "gestureLen");
                HANDLES.stateHoldField = field(entryCls, "hold");
                HANDLES.stateBubbleField = field(entryCls, "bubble");
                HANDLES.stateBubbleUntilField = field(entryCls, "bubbleUntil");
                HANDLES.stateFaceField = field(entryCls, "face");
                HANDLES.stateFaceUntilField = field(entryCls, "faceUntil");
                HANDLES.stateThoughtField = field(entryCls, "thought");
                HANDLES.stateThoughtUntilField = field(entryCls, "thoughtUntil");
            } catch (Throwable ignored) {
            }

            try {
                Class<?> faceCls = Class.forName(PKG_CLIENT + "Face", false, loader);
                HANDLES.faceValueOfMethod = faceCls.getMethod("valueOf", String.class);
            } catch (Throwable ignored) {
            }

            try {
                Class<?> sheetCls = Class.forName(PKG_UI + "Sheet", false, loader);
                Class<?> infoCls = Class.forName(PKG_UI + "Sheet$Info", false, loader);
                HANDLES.sheetCacheField = field(sheetCls, "CACHE");
                HANDLES.sheetRequestMethod = method(sheetCls, "request", 1);
                HANDLES.sheetInfoXpMethod = method(infoCls, "xp", 0);
                HANDLES.sheetInfoLinesMethod = method(infoCls, "lines", 0);
                HANDLES.pieMenuOpenedSheetField = field(sheetCls, "opened");
            } catch (Throwable ignored) {
            }

            try {
                Class<?> pieMenuCls = Class.forName(PKG_UI + "PieMenu", false, loader);
                HANDLES.pieMenuResetMethod = method(pieMenuCls, "reset", 0);
            } catch (Throwable ignored) {
            }

            try {
                Class<?> misClient = Class.forName(PKG_MISIONES + "MisionesClient", false, loader);
                HANDLES.misionesMarcasField = field(misClient, "MARCAS");
                Class<?> misScreen = Class.forName(PKG_MISIONES + "MisionScreen", false, loader);
                HANDLES.misionScreenRequestMethod = method(misScreen, "request", 1);
            } catch (Throwable ignored) {
            }

            try {
                Class<?> rpgClient = Class.forName(PKG_RPG + "RpgClient", false, loader);
                Class<?> markCls = Class.forName(PKG_RPG + "RpgClient$Mark", false, loader);
                HANDLES.rpgCombatienteMethod = method(rpgClient, "combatiente", 1);
                HANDLES.rpgMarkMethod = method(rpgClient, "mark", 1);
                HANDLES.rpgMarkLevelMethod = method(markCls, "level", 0);
                HANDLES.rpgMarkSoldierMethod = method(markCls, "soldier", 0);
                HANDLES.rpgMarkOrderMethod = method(markCls, "order", 0);
                HANDLES.rpgMarkRoleMethod = method(markCls, "role", 0);
                Class<?> skillScreen = Class.forName(PKG_RPG + "SkillTreeScreen", false, loader);
                HANDLES.skillTreeRequestMethod = method(skillScreen, "request", 1);
            } catch (Throwable ignored) {
            }

            try {
                Class<?> aerialCls = Class.forName(PKG_AERIAL + "AerialScreen", false, loader);
                HANDLES.aerialScreenCtor = aerialCls.getConstructor();
                HANDLES.aerialScreenClassicField = field(aerialCls, "classic");
                Class<?> aerialData = Class.forName(PKG_AERIAL + "AerialScreen$Data", false, loader);
                HANDLES.aerialDataOkMethod = method(aerialData, "ok", 0);
            } catch (Throwable ignored) {
            }

            try {
                Class<?> netCls = tryLoad(loader, NET_FORGE, NET_NEO);
                if (netCls != null) {
                    HANDLES.clientNetSendMethod = method(netCls, "send", 1);
                }
                Class<?> actionPayload = Class.forName(PKG_NET + "PvNet$ActionPayload", false, loader);
                HANDLES.actionPayloadCtor = actionPayload.getConstructor(int.class, String.class);
            } catch (Throwable ignored) {
            }
        }
    }

    public static boolean conversationsOwnsInteractUi() {
        if (!isLoaded() || !McaConversationsConfig.heartsteadEnabled()) {
            return false;
        }
        return McaConversationsConfig.heartsteadInteractionOwnership()
                != McaConversationsConfig.HeartsteadInteractionOwnership.HEARTSTEAD_NATIVE;
    }

    public static boolean shouldYieldInteractUiToHeartstead() {
        return isLoaded()
                && McaConversationsConfig.heartsteadEnabled()
                && McaConversationsConfig.heartsteadInteractionOwnership()
                == McaConversationsConfig.HeartsteadInteractionOwnership.HEARTSTEAD_NATIVE;
    }

    public static void beginInteractRender(
            Object screen,
            Object villagerLike,
            boolean inGiftMode,
            @Nullable List<FormattedCharSequence> question) {
        activeScreenRef = new WeakReference<>(screen);
        activeGiftMode = inGiftMode;
        stashedQuestion = question;
        Entity entity = extractEntity(villagerLike);
        activeVillagerRef = new WeakReference<>(entity);
        activeVillagerEntityId = entity != null ? entity.getId() : -1;
        if (conversationsOwnsInteractUi()) {
            resetDialogueUiIfNeeded();
        }
    }

    @Nullable
    public static List<FormattedCharSequence> consumeStashedQuestion(Object screen) {
        if (activeScreenRef.get() != screen) {
            return null;
        }
        List<FormattedCharSequence> out = stashedQuestion;
        stashedQuestion = null;
        return out;
    }

    public static boolean isInteractScreenInGiftMode() {
        Minecraft mc = Minecraft.getInstance();
        return mc.screen != null && mc.screen == activeScreenRef.get() && activeGiftMode;
    }

    public static int activeConversationsVillagerId() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen == null || activeScreenRef.get() != mc.screen) {
            return -1;
        }
        Entity entity = activeVillagerRef.get();
        if (entity != null && !entity.isRemoved()) {
            return entity.getId();
        }
        return activeVillagerEntityId;
    }

    public static void clearInteractState() {
        activeScreenRef.clear();
        activeVillagerRef.clear();
        activeVillagerEntityId = -1;
        activeGiftMode = false;
        stashedQuestion = null;
        resetDialogueUiIfNeeded();
    }

    public static void resetDialogueUiIfNeeded() {
        ensureHandles();
        if (!HANDLES.modPresent) {
            return;
        }
        try {
            boolean dirty = false;
            if (HANDLES.dialogueVillagerIdField != null
                    && HANDLES.dialogueVillagerIdField.getInt(null) >= 0) {
                dirty = true;
            }
            if (HANDLES.dialogueOpenField != null && HANDLES.dialogueOpenField.getFloat(null) > 0.0F) {
                HANDLES.dialogueOpenField.setFloat(null, 0.0F);
                dirty = true;
            }
            if (HANDLES.dialogueCoversInfoField != null && HANDLES.dialogueCoversInfoField.getBoolean(null)) {
                HANDLES.dialogueCoversInfoField.setBoolean(null, false);
            }
            if (dirty && HANDLES.dialogueResetMethod != null) {
                HANDLES.dialogueResetMethod.invoke(null);
            } else if (HANDLES.pieMenuResetMethod != null) {
                HANDLES.pieMenuResetMethod.invoke(null);
            }
        } catch (Throwable ignored) {
        }
    }

    @Nullable
    public static Object dialogueUiClickNone() {
        ensureHandles();
        return HANDLES.cachedNoneClick;
    }

    public static boolean isAerialCameraActive() {
        ensureHandles();
        if (!HANDLES.modPresent || HANDLES.aerialCamActiveField == null) {
            return false;
        }
        try {
            return HANDLES.aerialCamActiveField.getBoolean(null);
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean isCinematicGestureActive() {
        ensureHandles();
        if (!HANDLES.modPresent || HANDLES.cinematicBlendField == null) {
            return false;
        }
        try {
            return HANDLES.cinematicBlendField.getFloat(null) > 0.001F;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean isBubbleShowing(int entityId) {
        if (entityId < 0) {
            return false;
        }
        ensureHandles();
        if (!HANDLES.modPresent || HANDLES.bubblesShowingMethod == null) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(HANDLES.bubblesShowingMethod.invoke(null, entityId));
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static void receiveReplies(@Nullable List<String> rawReplies) {
        if (rawReplies == null || rawReplies.isEmpty()) {
            return;
        }
        synchronized (RECENT_REPLIES) {
            for (String raw : rawReplies) {
                String decoded = decode(raw);
                if (!decoded.isEmpty()) {
                    if (RECENT_REPLIES.size() >= MAX_CACHED_REPLIES) {
                        RECENT_REPLIES.removeFirst();
                    }
                    RECENT_REPLIES.addLast(decoded);
                }
            }
        }
    }

    public static List<String> recentReplies() {
        synchronized (RECENT_REPLIES) {
            return List.copyOf(RECENT_REPLIES);
        }
    }

    public static boolean sendSocialAction(int entityId, String actionKey) {
        if (entityId < 0 || actionKey == null || actionKey.isBlank()) {
            return false;
        }
        ensureHandles();
        if (!HANDLES.modPresent || HANDLES.clientNetSendMethod == null || HANDLES.actionPayloadCtor == null) {
            return false;
        }
        try {
            Object payload = HANDLES.actionPayloadCtor.newInstance(entityId, actionKey);
            HANDLES.clientNetSendMethod.invoke(null, payload);
            return true;
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("Heartstead sendSocialAction failed for {}", actionKey, t);
            return false;
        }
    }

    public static void requestInfoSheet(int entityId) {
        if (entityId < 0) {
            return;
        }
        ensureHandles();
        if (!HANDLES.modPresent || HANDLES.sheetRequestMethod == null) {
            return;
        }
        try {
            HANDLES.sheetRequestMethod.invoke(null, entityId);
        } catch (Throwable ignored) {
        }
    }

    public static boolean openQuestScreen(int entityId) {
        if (entityId < 0) {
            return false;
        }
        ensureHandles();
        if (!HANDLES.modPresent || HANDLES.misionScreenRequestMethod == null) {
            return false;
        }
        try {
            HANDLES.misionScreenRequestMethod.invoke(null, entityId);
            return true;
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("Heartstead openQuestScreen failed", t);
            return false;
        }
    }

    public static boolean openSkillTreeScreen(int entityId) {
        if (entityId < 0) {
            return false;
        }
        ensureHandles();
        if (!HANDLES.modPresent || HANDLES.skillTreeRequestMethod == null) {
            return false;
        }
        try {
            HANDLES.skillTreeRequestMethod.invoke(null, entityId);
            return true;
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("Heartstead openSkillTreeScreen failed", t);
            return false;
        }
    }

    public static boolean canOpenAerialView() {
        ensureHandles();
        if (!HANDLES.modPresent || HANDLES.aerialDataOkMethod == null || HANDLES.aerialScreenCtor == null) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(HANDLES.aerialDataOkMethod.invoke(null));
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static boolean openAerialView() {
        if (!canOpenAerialView()) {
            return false;
        }
        try {
            if (HANDLES.aerialScreenClassicField != null) {
                HANDLES.aerialScreenClassicField.setBoolean(null, false);
            }
            Object screen = HANDLES.aerialScreenCtor.newInstance();
            if (screen instanceof net.minecraft.client.gui.screens.Screen gui) {
                Minecraft.getInstance().setScreen(gui);
                return true;
            }
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("Heartstead openAerialView failed", t);
        }
        return false;
    }

    @Nullable
    public static Integer questMark(int entityId) {
        if (entityId < 0) {
            return null;
        }
        ensureHandles();
        if (!HANDLES.modPresent || HANDLES.misionesMarcasField == null) {
            return null;
        }
        try {
            Object raw = HANDLES.misionesMarcasField.get(null);
            if (raw instanceof Map<?, ?> map && map.get(entityId) instanceof Number n) {
                return n.intValue();
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    public static boolean isCombatant(@Nullable Entity entity) {
        if (entity == null) {
            return false;
        }
        ensureHandles();
        if (!HANDLES.modPresent || HANDLES.rpgCombatienteMethod == null) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(HANDLES.rpgCombatienteMethod.invoke(null, entity));
        } catch (Throwable ignored) {
            return false;
        }
    }

    @Nullable
    public static RpgMarkData rpgMark(@Nullable Entity entity) {
        if (entity == null) {
            return null;
        }
        ensureHandles();
        if (!HANDLES.modPresent || HANDLES.rpgMarkMethod == null) {
            return null;
        }
        try {
            Object mark = HANDLES.rpgMarkMethod.invoke(null, entity);
            if (mark == null) {
                return null;
            }
            int level = HANDLES.rpgMarkLevelMethod != null && HANDLES.rpgMarkLevelMethod.invoke(mark) instanceof Number n
                    ? n.intValue() : 0;
            boolean soldier = HANDLES.rpgMarkSoldierMethod != null
                    && Boolean.TRUE.equals(HANDLES.rpgMarkSoldierMethod.invoke(mark));
            String order = HANDLES.rpgMarkOrderMethod != null && HANDLES.rpgMarkOrderMethod.invoke(mark) instanceof String s
                    ? decode(s) : "";
            String role = HANDLES.rpgMarkRoleMethod != null && HANDLES.rpgMarkRoleMethod.invoke(mark) instanceof String s
                    ? decode(s) : "";
            return new RpgMarkData(level, soldier, order, role);
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static boolean hasActiveHeartsteadGesture(int entityId, long gameTime) {
        if (entityId < 0) {
            return false;
        }
        ensureHandles();
        if (!HANDLES.modPresent || HANDLES.clientStatePeekMethod == null) {
            return false;
        }
        try {
            Object state = HANDLES.clientStatePeekMethod.invoke(null, entityId);
            if (state == null) {
                return false;
            }
            Object gesture = HANDLES.stateGestureField != null ? HANDLES.stateGestureField.get(state) : null;
            if (gesture != null && !"NONE".equals(gesture.toString())) {
                long start = HANDLES.stateGestureStartField != null ? HANDLES.stateGestureStartField.getLong(state) : 0L;
                int len = HANDLES.stateGestureLenField != null ? HANDLES.stateGestureLenField.getInt(state) : 0;
                if (gameTime < start + len) {
                    return true;
                }
            }
            Object hold = HANDLES.stateHoldField != null ? HANDLES.stateHoldField.get(state) : null;
            return hold != null && !"NONE".equals(hold.toString());
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static void applyClientFace(int entityId, String faceName, int durationTicks, long gameTime) {
        if (entityId < 0 || faceName == null || faceName.isBlank()) {
            return;
        }
        ensureHandles();
        if (!HANDLES.modPresent || HANDLES.clientStateGetMethod == null || HANDLES.faceValueOfMethod == null
                || HANDLES.stateFaceField == null || HANDLES.stateFaceUntilField == null) {
            return;
        }
        try {
            Object face = HANDLES.faceValueOfMethod.invoke(null, faceName.toUpperCase(Locale.ROOT));
            Object state = HANDLES.clientStateGetMethod.invoke(null, entityId);
            if (state != null && face != null) {
                HANDLES.stateFaceField.set(state, face);
                HANDLES.stateFaceUntilField.setLong(state, gameTime + Math.max(10, durationTicks));
            }
        } catch (Throwable ignored) {
        }
    }

    public static SheetData sheetInfo(int entityId) {
        if (entityId < 0) {
            return SheetData.EMPTY;
        }
        ensureHandles();
        if (!HANDLES.modPresent || HANDLES.sheetCacheField == null) {
            return SheetData.EMPTY;
        }
        try {
            Object rawMap = HANDLES.sheetCacheField.get(null);
            if (!(rawMap instanceof Map<?, ?> cache)) {
                return SheetData.EMPTY;
            }
            Object info = cache.get(entityId);
            if (info == null) {
                requestInfoSheet(entityId);
                return SheetData.EMPTY;
            }
            int[] xp = HANDLES.sheetInfoXpMethod != null && HANDLES.sheetInfoXpMethod.invoke(info) instanceof int[] arr
                    ? arr : new int[0];
            List<?> rawLines = HANDLES.sheetInfoLinesMethod != null
                    && HANDLES.sheetInfoLinesMethod.invoke(info) instanceof List<?> l
                    ? l : List.of();
            List<String> decoded = new java.util.ArrayList<>(rawLines.size());
            for (Object entry : rawLines) {
                if (entry instanceof String s) {
                    decoded.add(decode(s));
                }
            }
            return new SheetData(xp, List.copyOf(decoded));
        } catch (Throwable ignored) {
            return SheetData.EMPTY;
        }
    }

    public static ClientStateData clientState(int entityId, long gameTime) {
        if (entityId < 0) {
            return ClientStateData.EMPTY;
        }
        ensureHandles();
        if (!HANDLES.modPresent || HANDLES.clientStatePeekMethod == null) {
            return ClientStateData.EMPTY;
        }
        try {
            Object state = HANDLES.clientStatePeekMethod.invoke(null, entityId);
            if (state == null) {
                return ClientStateData.EMPTY;
            }
            String emotion = enumLabelOrName(HANDLES.stateEmotionField != null ? HANDLES.stateEmotionField.get(state) : null);
            String face = "";
            if (HANDLES.stateFaceField != null && HANDLES.stateFaceUntilField != null
                    && gameTime < HANDLES.stateFaceUntilField.getLong(state)) {
                face = enumLabelOrName(HANDLES.stateFaceField.get(state));
            }
            String gesture = "";
            boolean gestureActive = false;
            if (HANDLES.stateGestureField != null && HANDLES.stateGestureStartField != null && HANDLES.stateGestureLenField != null) {
                Object g = HANDLES.stateGestureField.get(state);
                if (g != null && !"NONE".equals(g.toString())) {
                    long end = HANDLES.stateGestureStartField.getLong(state) + HANDLES.stateGestureLenField.getInt(state);
                    if (gameTime < end) {
                        gesture = g.toString();
                        gestureActive = true;
                    }
                }
            }
            boolean holdActive = false;
            if (HANDLES.stateHoldField != null) {
                Object h = HANDLES.stateHoldField.get(state);
                if (h != null && !"NONE".equals(h.toString())) {
                    holdActive = true;
                    if (gesture.isEmpty()) {
                        gesture = h.toString();
                    }
                }
            }
            String bubble = "";
            if (HANDLES.stateBubbleField != null && HANDLES.stateBubbleUntilField != null
                    && gameTime < HANDLES.stateBubbleUntilField.getLong(state)) {
                if (HANDLES.stateBubbleField.get(state) instanceof String b) {
                    bubble = decode(b);
                }
            }
            String thought = "";
            if (HANDLES.stateThoughtField != null && HANDLES.stateThoughtUntilField != null
                    && gameTime < HANDLES.stateThoughtUntilField.getLong(state)) {
                Object stackObj = HANDLES.stateThoughtField.get(state);
                if (stackObj instanceof net.minecraft.world.item.ItemStack stack && !stack.isEmpty()) {
                    thought = stack.getHoverName().getString();
                }
            }
            return new ClientStateData(emotion, face, gesture, gestureActive, holdActive, bubble, thought);
        } catch (Throwable ignored) {
            return ClientStateData.EMPTY;
        }
    }

    public static void syncVillagerMCAWearParts(HumanoidModel<?> model) {
        if (model == null) {
            return;
        }
        if (model instanceof PlayerModel<?> playerModel) {
            // MCA 7.8.x VillagerPlayerModel extends PlayerModel (rightSleeve/leftSleeve); direct access
            // avoids obfuscation drift on Forge and matches NeoForge Mojmap cleanly.
            playerModel.rightSleeve.copyFrom(model.rightArm);
            playerModel.leftSleeve.copyFrom(model.leftArm);
        } else {
            Class<?> cls = model.getClass();
            if (cls != cachedWearModelClass) {
                cachedWearModelClass = cls;
                wearRightArmField = firstField(cls, "rightSleeve", "rightArmwear");
                wearLeftArmField = firstField(cls, "leftSleeve", "leftArmwear");
            }
            try {
                if (wearRightArmField != null && wearRightArmField.get(model) instanceof ModelPart part) {
                    part.copyFrom(model.rightArm);
                }
                if (wearLeftArmField != null && wearLeftArmField.get(model) instanceof ModelPart part) {
                    part.copyFrom(model.leftArm);
                }
            } catch (Throwable ignored) {
            }
        }
        model.hat.copyFrom(model.head);
    }

    public static String decode(@Nullable String raw) {
        ensureHandles();
        return HeartsteadTextDecoder.decode(raw, HANDLES.lStr, HANDLES.lEs);
    }

    public static void forget() {
        activeScreenRef.clear();
        activeVillagerRef.clear();
        activeVillagerEntityId = -1;
        activeGiftMode = false;
        stashedQuestion = null;
        synchronized (RECENT_REPLIES) {
            RECENT_REPLIES.clear();
        }
        resetDialogueUiIfNeeded();
    }

    @Nullable
    private static Entity extractEntity(@Nullable Object villagerLike) {
        if (villagerLike instanceof Entity e) {
            return e;
        }
        if (villagerLike == null) {
            return null;
        }
        try {
            Method m = villagerLike.getClass().getMethod("asEntity");
            if (m.invoke(villagerLike) instanceof Entity e) {
                return e;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static String enumLabelOrName(@Nullable Object enumObj) {
        if (enumObj == null) {
            return "";
        }
        try {
            Field label = enumObj.getClass().getField("label");
            if (label.get(enumObj) instanceof String s && !s.isBlank()) {
                return decode(s);
            }
        } catch (Throwable ignored) {
        }
        return enumObj.toString();
    }

    @Nullable
    private static Class<?> tryLoad(ClassLoader loader, String first, String second) {
        try {
            return Class.forName(first, false, loader);
        } catch (Throwable ignored) {
        }
        try {
            return Class.forName(second, false, loader);
        } catch (Throwable ignored) {
        }
        return null;
    }

    @Nullable
    private static Field firstField(Class<?> cls, String primary, String fallback) {
        Field found = field(cls, primary);
        return found != null ? found : field(cls, fallback);
    }

    @Nullable
    private static Field field(Class<?> cls, String name) {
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

    @Nullable
    private static Method method(Class<?> cls, String name, int arity) {
        for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Method m : c.getDeclaredMethods()) {
                if (!m.isBridge() && m.getName().equals(name) && m.getParameterCount() == arity) {
                    m.setAccessible(true);
                    return m;
                }
            }
        }
        return null;
    }
}
