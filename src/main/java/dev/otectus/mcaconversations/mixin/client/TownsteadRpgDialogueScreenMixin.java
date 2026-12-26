package dev.otectus.mcaconversations.mixin.client;

import dev.otectus.mcaconversations.client.dialogue.ClientChoiceController;
import dev.otectus.mcaconversations.client.dialogue.ClientChoiceMessages;
import dev.otectus.mcaconversations.client.dialogue.DialogueChoiceInput;
import dev.otectus.mcaconversations.client.dialogue.DialogueHostScreen;
import dev.otectus.mcaconversations.client.dialogue.dev.DialogueTraceLog;
import dev.otectus.mcaconversations.client.townstead.RpgDialogueHudCoordinator;
import dev.otectus.mcaconversations.client.townstead.TownsteadChoiceAccess;
import dev.otectus.mcaconversations.client.townstead.TownsteadClientV1;
import dev.otectus.mcaconversations.client.townstead.TownsteadDialogueGuiOverride;
import dev.otectus.mcaconversations.client.townstead.TownsteadSpecialActionsClient;
import dev.otectus.mcaconversations.conversation.ConversationSession;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.UUID;

/**
 * Dialogue lifecycle and input shim on Townstead's {@code RpgDialogueScreen} (C01, C03).
 *
 * <p>Lifecycle:
 * <ul>
 *   <li>Binds an approved generic RPG host once installed ({@code init} / {@code tick}), including
 *       the pending-to-generic transition if the server route reply arrives right after opening.</li>
 *   <li>Never claims retrospectively once Townstead has taken native ownership (Persona, story,
 *       costume, or non-generic route).</li>
 *   <li>Preserves an already-valid offer/utterance ledger for the same villager during screen
 *       transfer rather than resetting it twice.</li>
 *   <li>Preserves server-initiated close state through Townstead's delayed camera restoration.</li>
 * </ul>
 *
 * <p>Input:
 * <ul>
 *   <li>Yields immediately whenever Townstead's {@code DialogueLog} overlay is open or an
 *       {@link EditBox} has focus, preventing hidden choices behind modal overlays.</li>
 *   <li>Resolves the visible row index once and checks the boolean result of
 *       {@link TownsteadClientV1#select}, never swallowing usable controls or double-submitting.</li>
 * </ul>
 */
@Pseudo
@Mixin(targets = "com.aetherianartificer.townstead.client.gui.dialogue.RpgDialogueScreen", remap = false)
public abstract class TownsteadRpgDialogueScreenMixin implements DialogueHostScreen {

    @Shadow(remap = false) @Final private UUID villagerUUID;
    @Shadow(remap = false) private boolean userInitiatedClose;
    @Shadow(remap = false)
    private void closeByUser() {
        throw new AssertionError();
    }

    @Unique private boolean mcaconversations$released;
    @Unique private boolean mcaconversations$closedByServer;
    @Unique private boolean mcaconversations$nativeOwned;
    @Unique private boolean mcaconversations$claimedGeneric;
    @Unique private static volatile boolean mcaconversations$logHandleResolved;
    @Unique private static volatile Field mcaconversations$logField;
    @Unique private static volatile Method mcaconversations$logIsOpenMethod;

    @Inject(method = "<init>", at = @At("RETURN"), require = 0, remap = false)
    private void mcaconversations$initState(@Coerce Object villager, CallbackInfo ci) {
        mcaconversations$closedByServer = false;
        mcaconversations$released = false;
        mcaconversations$claimedGeneric = false;
        Minecraft mc = Minecraft.getInstance();
        boolean currentHideGui = mc != null && mc.options != null && mc.options.hideGui;
        RpgDialogueHudCoordinator.onOpened(this, currentHideGui);
        mcaconversations$nativeOwned = TownsteadDialogueGuiOverride.isNativeRpgScreen(this);
        if (mcaconversations$nativeOwned) {
            mcaconversations$released = true;
            return;
        }
        // Only claim at construction if a live generic grant already exists and we are not being
        // suppressed; otherwise bind once installed in init()/tick() (supports pending -> generic).
        if (!TownsteadDialogueGuiOverride.shouldSuppressScreen(this)
                && TownsteadSpecialActionsClient.genericGranted(villagerUUID)) {
            mcaconversations$bindGeneric();
        }
    }

    @Inject(method = "init()V", at = @At("TAIL"), require = 0, remap = false)
    private void mcaconversations$onInit(CallbackInfo ci) {
        mcaconversations$reconcileOwnership();
    }

    @Inject(method = "tick()V", at = @At("TAIL"), require = 0, remap = false)
    private void mcaconversations$onTick(CallbackInfo ci) {
        mcaconversations$reconcileOwnership();
    }

    @Unique
    private void mcaconversations$reconcileOwnership() {
        if (mcaconversations$released || mcaconversations$closedByServer) {
            return;
        }
        // If Townstead has taken native ownership (Persona, story, costume), yield permanently and
        // never claim retrospectively.
        if (TownsteadDialogueGuiOverride.isNativeRpgScreen(this)) {
            if (mcaconversations$claimedGeneric) {
                ClientChoiceMessages.screenClosed(this);
                mcaconversations$claimedGeneric = false;
            }
            mcaconversations$nativeOwned = true;
            mcaconversations$released = true;
            return;
        }
        if (mcaconversations$nativeOwned) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.screen != (Object) this) {
            return;
        }
        boolean genericGranted = TownsteadSpecialActionsClient.genericGranted(villagerUUID);
        if (!mcaconversations$claimedGeneric && genericGranted
                && !TownsteadDialogueGuiOverride.shouldSuppressScreen(this)) {
            mcaconversations$bindGeneric();
        } else if (mcaconversations$claimedGeneric && !genericGranted
                && !TownsteadSpecialActionsClient.isQueryPending(villagerUUID)) {
            // Route was revoked to non-generic while open: drop generic ownership cleanly.
            ClientChoiceMessages.screenClosed(this);
            mcaconversations$claimedGeneric = false;
            mcaconversations$nativeOwned = true;
        }
    }

    @Unique
    private void mcaconversations$bindGeneric() {
        mcaconversations$claimedGeneric = true;
        mcaconversations$released = false;
        // Preserve an already-valid offer/utterance ledger for the same villager during transfer (C03).
        ClientChoiceMessages.screenOpened(this, villagerUUID, true);
        DialogueTraceLog.record(TownsteadSpecialActionsClient.currentClientTick(), "rpg.bind",
                "villager=" + DialogueTraceLog.shortUuid(villagerUUID));
    }

    @Inject(method = "onClose()V", at = @At("TAIL"), require = 0, remap = false)
    private void mcaconversations$onClose(CallbackInfo ci) {
        if (!userInitiatedClose && !mcaconversations$closedByServer) {
            return;
        }
        mcaconversations$restoreHideGui();
        mcaconversations$releaseScreen();
    }

    @Inject(method = "removed()V", at = @At("TAIL"), require = 0, remap = false)
    private void mcaconversations$onRemoved(CallbackInfo ci) {
        if (!userInitiatedClose && !mcaconversations$closedByServer) {
            return;
        }
        mcaconversations$restoreHideGui();
        mcaconversations$releaseScreen();
    }

    @Unique
    private void mcaconversations$restoreHideGui() {
        Minecraft mc = Minecraft.getInstance();
        boolean anotherRpgOpen = mc != null && mc.screen != null && mc.screen != (Object) this
                && TownsteadClientV1.isRpgDialogueScreen(mc.screen);
        RpgDialogueHudCoordinator.onClosed(this, anotherRpgOpen).ifPresent(baseline -> {
            if (mc != null && mc.options != null) {
                mc.options.hideGui = baseline;
            }
        });
    }

    @Override
    public void mcaconversations$closeFromServer() {
        mcaconversations$closedByServer = true;
        closeByUser();
    }

    @Unique
    private void mcaconversations$releaseScreen() {
        TownsteadDialogueGuiOverride.onChildScreenClosed(this, villagerUUID);
        if (mcaconversations$released) {
            return;
        }
        mcaconversations$released = true;
        if (!mcaconversations$claimedGeneric || mcaconversations$nativeOwned) {
            return;
        }
        mcaconversations$claimedGeneric = false;
        ClientChoiceMessages.state().clearLocal(ConversationSession.Frontend.GUI);
        if (!mcaconversations$closedByServer && !ClientChoiceMessages.retiredByServer()) {
            ClientChoiceController.closeConversation();
        }
        ClientChoiceMessages.screenClosed(this);
        DialogueTraceLog.record(TownsteadSpecialActionsClient.currentClientTick(), "rpg.release",
                "villager=" + DialogueTraceLog.shortUuid(villagerUUID)
                        + " serverClosed=" + mcaconversations$closedByServer);
    }

    @Inject(method = "keyPressed(III)Z", at = @At("HEAD"),
            cancellable = true, require = 0, remap = false)
    private void mcaconversations$numberedChoice(int keyCode, int scanCode, int modifiers,
                                                CallbackInfoReturnable<Boolean> cir) {
        if (mcaconversations$nativeOwned || mcaconversations$released || !mcaconversations$claimedGeneric
                || TownsteadDialogueGuiOverride.isNativeRpgScreen(this)
                || !TownsteadSpecialActionsClient.numericOverlayGranted(villagerUUID)) {
            return;
        }
        Screen screen = (Screen) (Object) this;
        // Never select hidden choices through Townstead's DialogueLog overlay or focused text boxes (C03).
        if (mcaconversations$isDialogueLogOpen() || screen.getFocused() instanceof EditBox) {
            return;
        }
        if (TownsteadClientV1.available()) {
            if (!TownsteadClientV1.isDialogueScreen(screen)) {
                return;
            }
            boolean topRow = keyCode >= GLFW.GLFW_KEY_1 && keyCode <= GLFW.GLFW_KEY_9;
            boolean keypad = keyCode >= GLFW.GLFW_KEY_KP_1 && keyCode <= GLFW.GLFW_KEY_KP_9;
            if (!topRow && !keypad) {
                return;
            }
            java.util.OptionalInt digit = ClientChoiceController.numericShortcutsEnabled()
                    ? DialogueChoiceInput.digit(keyCode, modifiers) : java.util.OptionalInt.empty();
            if (digit.isPresent()) {
                int row = TownsteadClientV1.rowForDigit(TownsteadClientV1.visibleRowIndices(screen), digit.getAsInt());
                if (row >= 0 && TownsteadClientV1.select(screen, row)) {
                    cir.setReturnValue(true);
                } else if (topRow) {
                    // Block Townstead's un-gated native top-row fallback without falsely claiming consumption.
                    cir.setReturnValue(false);
                }
            } else if (topRow) {
                // Shortcuts disabled or modifiers held: block native top-row digit trigger without consuming.
                cir.setReturnValue(false);
            }
            return;
        }
        if (!ClientChoiceController.numericShortcutsEnabled()) {
            return;
        }
        java.util.OptionalInt digit = DialogueChoiceInput.digit(keyCode, modifiers);
        if (digit.isPresent() && TownsteadChoiceAccess.selectVisibleDigit(this, digit.getAsInt())) {
            cir.setReturnValue(true);
        }
    }

    @Unique
    private boolean mcaconversations$isDialogueLogOpen() {
        if (!mcaconversations$logHandleResolved) {
            synchronized (TownsteadRpgDialogueScreenMixin.class) {
                if (!mcaconversations$logHandleResolved) {
                    try {
                        Field f = this.getClass().getDeclaredField("log");
                        f.setAccessible(true);
                        mcaconversations$logField = f;
                        Method m = f.getType().getMethod("isOpen");
                        m.setAccessible(true);
                        mcaconversations$logIsOpenMethod = m;
                    } catch (Throwable ignored) {
                        mcaconversations$logField = null;
                        mcaconversations$logIsOpenMethod = null;
                    }
                    mcaconversations$logHandleResolved = true;
                }
            }
        }
        Field f = mcaconversations$logField;
        Method m = mcaconversations$logIsOpenMethod;
        if (f == null || m == null) {
            return false;
        }
        try {
            Object log = f.get(this);
            return log != null && Boolean.TRUE.equals(m.invoke(log));
        } catch (Throwable ignored) {
            return false;
        }
    }
}
