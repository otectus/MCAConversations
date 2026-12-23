package dev.otectus.mcaconversations.mixin.client;

import dev.otectus.mcaconversations.client.dialogue.cinematic.McaClientScreenBridge;
import dev.otectus.mcaconversations.client.townstead.TalkOwnershipCoordinator;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.UUID;

/**
 * Narrow priority-900 Talk guard for legacy Townstead 0.7.x installations (no
 * {@code TownsteadConfig.isRpgDialogueEnabled()}).
 *
 * <p>On Townstead 0.7.6, Townstead's priority-1000 {@code InteractScreenMixin.townstead$interceptTalkButton}
 * intercepts {@code gui.button.talk} unconditionally after MCA's {@code timeSinceLastClick > 2}
 * debounce, setting {@code townstead$transitioning = true} and opening {@code RpgDialogueScreen}.
 * Gated by {@code MixinTargetPlugin} so it is ONLY applied when Townstead is loaded without
 * {@code isRpgDialogueEnabled()}. When the user prefers MCA: Conversations and the server route is
 * confirmed generic, this handler mirrors MCA's own {@code buttonPressed("gui.button.talk")}
 * ({@code clearWidgets()} + one {@code InteractionDialogueInitMessage}) and cancels before
 * Townstead's mixin runs — leaving the real button intact if the user prefers Townstead RPG or if
 * the direct init handle cannot be resolved.
 */
@Pseudo
@Mixin(targets = "net.conczin.mca.client.gui.InteractScreen", priority = 900, remap = false)
public abstract class InteractScreenLegacyTalkMixin extends Screen {

    @Shadow(remap = false) private int timeSinceLastClick;

    protected InteractScreenLegacyTalkMixin(Component title) {
        super(title);
    }

    @Inject(method = "buttonPressed", at = @At("HEAD"), cancellable = true, require = 0, remap = false)
    private void mcaconversations$interceptLegacyTownsteadTalk(@Coerce Object button, CallbackInfo ci) {
        if (timeSinceLastClick <= 2 || button == null) {
            return;
        }
        String id = McaClientScreenBridge.buttonIdentifier(button);
        if (!"gui.button.talk".equals(id)) {
            return;
        }
        UUID villagerId = resolveVillagerUuid(McaClientScreenBridge.villagerHandle(this));
        if (villagerId == null || !TalkOwnershipCoordinator.shouldInterceptLegacyTalk(this, villagerId)) {
            return;
        }
        if (McaClientScreenBridge.sendMcaDialogueInit(this, villagerId)) {
            this.clearWidgets();
            TalkOwnershipCoordinator.noteLegacyInitSent(this);
            ci.cancel();
        }
    }

    private static UUID resolveVillagerUuid(Object villagerLike) {
        if (villagerLike instanceof Entity entity) {
            return entity.getUUID();
        }
        if (villagerLike != null) {
            try {
                Object asEnt = villagerLike.getClass().getMethod("asEntity").invoke(villagerLike);
                if (asEnt instanceof Entity entity) {
                    return entity.getUUID();
                }
            } catch (Throwable ignored) {
            }
        }
        return null;
    }
}
