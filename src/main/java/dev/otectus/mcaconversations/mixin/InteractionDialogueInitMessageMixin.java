package dev.otectus.mcaconversations.mixin;

import dev.otectus.mcaconversations.conversation.NativeGuiIntegration;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.UUID;

/**
 * Keeps the dialogue GUI open if MCA's {@code root} dialogue immediately resolves to a terminal
 * line ({@code busy}, {@code goaway}, {@code greet.negative}), routing that line into the GUI
 * speech bubble instead of flashing the menu shut.
 */
@Pseudo
@Mixin(targets = {
        "forge.net.mca.network.c2s.InteractionDialogueInitMessage",
        "forge.net.conczin.mca.network.c2s.InteractionDialogueInitMessage",
}, remap = false)
public abstract class InteractionDialogueInitMessageMixin {

    @Shadow(remap = false)
    @Final
    private UUID villagerUUID;

    @Inject(method = "receive", at = @At("HEAD"), cancellable = true, require = 0)
    private void mcaconversations$keepGuiOpenOnInit(ServerPlayer player, CallbackInfo ci) {
        if (NativeGuiIntegration.tryHandleDialogueInit(player, villagerUUID)) {
            ci.cancel();
        }
    }
}
