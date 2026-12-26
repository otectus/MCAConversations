package dev.otectus.mcaconversations.mixin.client;

import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.client.heartstead.HeartsteadClientBridge;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;
import java.util.UUID;

/**
 * Coordinates Heartstead's {@code DialogueUi} overlay, camera zoom/rotation, HUD suppression, and
 * click/key interception with Conversations' dialogue styles and MCA gift mode.
 */
@Pseudo
@Mixin(targets = "com.delirium.pueblovivo.client.DialogueUi", remap = false)
public abstract class HeartsteadDialogueUiMixin {

    @Inject(method = "frame()V", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private static void mcaconversations$onFrame(CallbackInfo ci) {
        if (HeartsteadClientBridge.conversationsOwnsInteractUi()) {
            ci.cancel();
        }
    }

    @Inject(method = "before", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private static void mcaconversations$onBefore(
            @Coerce Object screen, GuiGraphics graphics, @Coerce Object villager, CallbackInfo ci) {
        if (HeartsteadClientBridge.conversationsOwnsInteractUi()) {
            ci.cancel();
        }
    }

    @Inject(method = "after", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private static void mcaconversations$onAfter(
            @Coerce Object screen, GuiGraphics graphics, @Coerce Object villager,
            List<?> question, List<String> answers, String questionId,
            int mouseX, int mouseY, float partialTick,
            CallbackInfoReturnable<String> cir) {
        if (HeartsteadClientBridge.conversationsOwnsInteractUi()) {
            cir.setReturnValue(null);
        }
    }

    @Inject(method = "click", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private static void mcaconversations$onClick(
            @Coerce Object screen, double mouseX, double mouseY, int button,
            CallbackInfoReturnable<Object> cir) {
        if (HeartsteadClientBridge.conversationsOwnsInteractUi()) {
            Object none = HeartsteadClientBridge.dialogueUiClickNone();
            if (none != null) {
                cir.setReturnValue(none);
            }
        }
    }

    @Inject(method = "key(I)Ljava/lang/String;", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private static void mcaconversations$onKey(int keyCode, CallbackInfoReturnable<String> cir) {
        if (HeartsteadClientBridge.conversationsOwnsInteractUi()) {
            cir.setReturnValue(null);
        }
    }

    @Inject(method = "hideHud()Z", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private static void mcaconversations$onHideHud(CallbackInfoReturnable<Boolean> cir) {
        if (HeartsteadClientBridge.conversationsOwnsInteractUi()
                || HeartsteadClientBridge.isInteractScreenInGiftMode()) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "zoom()D", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private static void mcaconversations$onZoom(CallbackInfoReturnable<Double> cir) {
        if (HeartsteadClientBridge.conversationsOwnsInteractUi()) {
            cir.setReturnValue(1.0D);
        }
    }

    @Inject(method = "villagerId()I", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private static void mcaconversations$onVillagerId(CallbackInfoReturnable<Integer> cir) {
        if (HeartsteadClientBridge.conversationsOwnsInteractUi()) {
            int activeId = HeartsteadClientBridge.activeConversationsVillagerId();
            if (activeId >= 0) {
                cir.setReturnValue(activeId);
            }
        }
    }

    @Inject(method = "replies(Ljava/util/List;)V", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private static void mcaconversations$onReplies(List<String> options, CallbackInfo ci) {
        HeartsteadClientBridge.receiveReplies(options);
        if (HeartsteadClientBridge.conversationsOwnsInteractUi()) {
            ci.cancel();
        }
    }

    @Inject(method = "villagerMessage(Ljava/util/UUID;Lnet/minecraft/network/chat/Component;)V", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private static void mcaconversations$onVillagerMessage(UUID villagerUuid, Component line, CallbackInfo ci) {
        if (HeartsteadClientBridge.conversationsOwnsInteractUi()
                && !McaConversationsConfig.heartsteadSyncFacialExpressions()) {
            ci.cancel();
        }
    }
}
