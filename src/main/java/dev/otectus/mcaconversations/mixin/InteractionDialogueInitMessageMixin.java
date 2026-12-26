package dev.otectus.mcaconversations.mixin;

import dev.otectus.mcaconversations.conversation.TalkOpening;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.UUID;

/**
 * Keeps the dialogue GUI open if MCA's {@code root} dialogue immediately resolves to a terminal
 * line ({@code busy}, {@code goaway}, {@code greet.negative}), routing that line into the GUI
 * speech bubble instead of flashing the menu shut. A request that ends without a word from MCA is
 * explained in the same window (see {@link TalkOpening}), so the player is never left waiting.
 */
@Pseudo
@Mixin(targets = {
        "forge.net.mca.network.c2s.InteractionDialogueInitMessage",
        "forge.net.conczin.mca.network.c2s.InteractionDialogueInitMessage",
}, priority = 950, remap = false)
public abstract class InteractionDialogueInitMessageMixin {

    @Shadow(remap = false)
    @Final
    private UUID villagerUUID;

    /** Dialogue packets already sent when this request arrived. */
    @Unique
    private int mcaconversations$sentBefore;

    @Inject(method = "receive(Lnet/minecraft/server/level/ServerPlayer;)V", at = @At("HEAD"), cancellable = true, require = 0)
    private void mcaconversations$keepGuiOpenOnInit(ServerPlayer player, CallbackInfo ci) {
        mcaconversations$sentBefore = TalkOpening.mark();
        if (TalkOpening.handle(player, villagerUUID)) {
            ci.cancel();
        }
    }

    @Inject(method = "receive(Lnet/minecraft/server/level/ServerPlayer;)V", at = @At("RETURN"), require = 0)
    private void mcaconversations$explainSilence(ServerPlayer player, CallbackInfo ci) {
        TalkOpening.afterMca(player, villagerUUID, mcaconversations$sentBefore);
    }
}
