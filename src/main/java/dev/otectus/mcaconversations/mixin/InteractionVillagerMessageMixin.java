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
 * Runs in-GUI MCA interaction commands ({@code follow}, {@code stay}, {@code armor}, chores, etc.)
 * without letting {@code InteractionVillagerMessage.handleServer} immediately call
 * {@code stopInteracting()} afterwards, while leaving container-opening commands ({@code trade},
 * {@code inventory}) untouched.
 */
@Pseudo
@Mixin(targets = "net.conczin.mca.network.c2s.InteractionVillagerMessage", remap = false)
public abstract class InteractionVillagerMessageMixin {

    @Shadow(remap = false)
    @Final
    private String command;

    @Shadow(remap = false)
    @Final
    private UUID villagerUUID;

    @Inject(method = "handleServer(Lnet/minecraft/server/level/ServerPlayer;)V", at = @At("HEAD"), cancellable = true, require = 0)
    private void mcaconversations$keepGuiOpenForCommand(ServerPlayer player, CallbackInfo ci) {
        if (NativeGuiIntegration.tryHandleVillagerCommand(player, villagerUUID, command)) {
            mcaconversations$creditCommandContact(player);
            ci.cancel();
        }
    }

    @Inject(method = "handleServer(Lnet/minecraft/server/level/ServerPlayer;)V", at = @At("RETURN"), require = 0)
    private void mcaconversations$afterNativeVillagerCommand(ServerPlayer player, CallbackInfo ci) {
        mcaconversations$creditCommandContact(player);
    }

    @org.spongepowered.asm.mixin.Unique
    private void mcaconversations$creditCommandContact(ServerPlayer player) {
        if (player == null || villagerUUID == null || command == null || command.isBlank()) {
            return;
        }
        try {
            net.minecraft.world.entity.Entity entity = player.serverLevel().getEntity(villagerUUID);
            if (entity != null && dev.otectus.mcaconversations.compat.McaCompat.isMcaVillager(entity)) {
                dev.otectus.mcaconversations.conversation.Relationships
                        .creditVillagerCommandContact(entity, player, command);
            }
        } catch (Throwable ignored) {
        }
    }
}
