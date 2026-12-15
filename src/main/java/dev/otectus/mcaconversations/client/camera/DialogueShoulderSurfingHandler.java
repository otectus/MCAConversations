package dev.otectus.mcaconversations.client.camera;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.client.dialogue.ClientChoiceController;
import dev.otectus.mcaconversations.client.dialogue.ClientChoiceMessages;
import dev.otectus.mcaconversations.client.townstead.TownsteadDialogueGuiOverride;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * Coordinates Shoulder Surfing Reloaded temporary first-person transitions before Frame 1 of an
 * affected dialogue camera and restores the player's exact shoulder view on a tick boundary once
 * blend-out completes.
 */
@Mod.EventBusSubscriber(modid = McaConversations.MOD_ID, value = Dist.CLIENT)
public final class DialogueShoulderSurfingHandler {

    private static final String TOWNSTEAD_RPG_SCREEN =
            "com.aetherianartificer.townstead.client.gui.dialogue.RpgDialogueScreen";
    private static final String TOWNSTEAD_DIALOGUE_ACCESSIBILITY =
            "com.aetherianartificer.townstead.client.gui.dialogue.DialogueAccessibility";

    private static final DialoguePerspectiveCoordinator COORDINATOR = new DialoguePerspectiveCoordinator();

    private static volatile boolean townsteadHandlesResolved;
    @Nullable private static volatile Field townsteadCameraControllerField;
    @Nullable private static volatile Field townsteadInitializedField;
    @Nullable private static volatile Method townsteadCameraEnabledMethod;

    private DialogueShoulderSurfingHandler() {
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onRenderTick(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.START) {
            return;
        }
        evaluate(Minecraft.getInstance(), DialoguePerspectiveCoordinator.Phase.PRE_FRAME);
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onClientTickStart(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.START) {
            return;
        }
        evaluate(Minecraft.getInstance(), DialoguePerspectiveCoordinator.Phase.TICK_START);
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        teardown(Minecraft.getInstance());
    }

    @SubscribeEvent
    public static void onClone(ClientPlayerNetworkEvent.Clone event) {
        teardown(Minecraft.getInstance());
    }

    public static boolean shouldSuppressCinematicCamera(Minecraft mc) {
        if (ShoulderSurfingBridge.isDegraded()
                && mc != null
                && mc.options != null
                && mc.options.getCameraType() == CameraType.THIRD_PERSON_BACK) {
            return true;
        }
        return COORDINATOR.isYielded() && ShoulderSurfingBridge.isShoulderSurfing();
    }

    public static String statusSummary() {
        return "status=" + ShoulderSurfingBridge.status() + " state=" + COORDINATOR.state();
    }

    private static void evaluate(@Nullable Minecraft mc, DialoguePerspectiveCoordinator.Phase phase) {
        if (!ShoulderSurfingBridge.isAvailable() && !COORDINATOR.isHoldingOverride()) {
            return;
        }
        DialoguePerspectiveCoordinator.Snapshot snapshot = captureSnapshot(mc);
        DialoguePerspectiveCoordinator.Action action = COORDINATOR.update(snapshot, phase);
        dispatch(mc, action);
    }

    private static void teardown(@Nullable Minecraft mc) {
        if (!COORDINATOR.isHoldingOverride()) {
            COORDINATOR.reset();
            return;
        }
        boolean bridgeAvailable = ShoulderSurfingBridge.isAvailable();
        boolean inFirstPerson = mc != null
                && mc.options != null
                && mc.options.getCameraType() == CameraType.FIRST_PERSON;
        boolean shoulderSurfing = bridgeAvailable && ShoulderSurfingBridge.isShoulderSurfing();
        DialoguePerspectiveCoordinator.Action action =
                COORDINATOR.onTeardown(bridgeAvailable, inFirstPerson, shoulderSurfing);
        dispatch(mc, action);
    }

    private static void dispatch(@Nullable Minecraft mc, DialoguePerspectiveCoordinator.Action action) {
        switch (action) {
            case SWITCH_TO_FIRST_PERSON -> ShoulderSurfingBridge.setFirstPerson();
            case RESTORE_SHOULDER_SURFING -> {
                float xRot = mc != null && mc.player != null ? mc.player.getXRot() : Float.NaN;
                float yRot = mc != null && mc.player != null ? mc.player.getYRot() : Float.NaN;
                ShoulderSurfingBridge.restoreShoulderSurfing(xRot, yRot);
            }
            case NONE -> {
            }
        }
    }

    private static DialoguePerspectiveCoordinator.Snapshot captureSnapshot(@Nullable Minecraft mc) {
        boolean contextValid = mc != null
                && mc.level != null
                && mc.player != null
                && mc.player.isAlive()
                && !mc.player.isSleeping();
        boolean cameraEntityIsPlayer = contextValid && mc.getCameraEntity() == mc.player;
        Object worldToken = mc == null ? null : mc.level;
        boolean conversationsSession = contextValid
                && ConversationCameraController.isDialogueScreenEligibleForFraming(mc);
        boolean conversationsCamera = conversationsSession && mc.player.hurtTime <= 0;
        boolean townsteadCamera = contextValid
                && cameraEntityIsPlayer
                && isTownsteadDialogueCameraActive(mc.screen);
        boolean dialogueCameraNeeded = conversationsCamera || townsteadCamera;
        boolean parkedChildSession = contextValid
                && cameraEntityIsPlayer
                && mc.screen != null
                && !(mc.screen instanceof ChatScreen)
                && ClientChoiceMessages.isChildDialogueScreen(mc.screen)
                && ClientChoiceController.cinematicDialogueEnabled()
                && McaConversationsConfig.cinematicCameraEnabled()
                && ClientChoiceController.motionMode() != McaConversationsConfig.MotionMode.OFF
                && !ConversationCameraController.isAutoFallbackActive();
        boolean dialogueSessionActive = conversationsSession || townsteadCamera || parkedChildSession;
        boolean cameraStillBlending = ConversationCameraController.isActive();
        boolean bridgeAvailable = ShoulderSurfingBridge.isAvailable();
        boolean shoulderSurfing = bridgeAvailable && ShoulderSurfingBridge.isShoulderSurfing();
        boolean tempFp = bridgeAvailable && ShoulderSurfingBridge.isTemporaryFirstPerson();
        boolean inFirstPerson = mc != null
                && mc.options != null
                && mc.options.getCameraType() == CameraType.FIRST_PERSON;
        return new DialoguePerspectiveCoordinator.Snapshot(
                contextValid,
                cameraEntityIsPlayer,
                worldToken,
                dialogueSessionActive,
                dialogueCameraNeeded,
                cameraStillBlending,
                bridgeAvailable,
                shoulderSurfing,
                tempFp,
                inFirstPerson);
    }

    private static boolean isTownsteadDialogueCameraActive(@Nullable Screen screen) {
        if (screen == null
                || !TOWNSTEAD_RPG_SCREEN.equals(screen.getClass().getName())
                || TownsteadDialogueGuiOverride.shouldSuppressScreen(screen)) {
            return false;
        }
        ensureTownsteadHandles(screen.getClass());
        try {
            if (townsteadInitializedField != null && townsteadInitializedField.getBoolean(screen)) {
                return townsteadCameraControllerField != null && townsteadCameraControllerField.get(screen) != null;
            }
            if (townsteadCameraEnabledMethod != null) {
                return Boolean.TRUE.equals(townsteadCameraEnabledMethod.invoke(null));
            }
        } catch (Throwable ignored) {
            return false;
        }
        return false;
    }

    private static void ensureTownsteadHandles(Class<?> screenCls) {
        if (townsteadHandlesResolved) {
            return;
        }
        synchronized (DialogueShoulderSurfingHandler.class) {
            if (townsteadHandlesResolved) {
                return;
            }
            townsteadHandlesResolved = true;
            try {
                Field camField = screenCls.getDeclaredField("cameraController");
                camField.setAccessible(true);
                townsteadCameraControllerField = camField;
            } catch (Throwable ignored) {
            }
            try {
                Field initField = screenCls.getDeclaredField("initialized");
                initField.setAccessible(true);
                townsteadInitializedField = initField;
            } catch (Throwable ignored) {
            }
            try {
                Class<?> accCls = Class.forName(TOWNSTEAD_DIALOGUE_ACCESSIBILITY, false, screenCls.getClassLoader());
                Method camEnabled = accCls.getMethod("cameraEnabled");
                camEnabled.setAccessible(true);
                townsteadCameraEnabledMethod = camEnabled;
            } catch (Throwable ignored) {
            }
        }
    }
}
