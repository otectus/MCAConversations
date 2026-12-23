package dev.otectus.mcaconversations.mixin;

import dev.otectus.mcaconversations.compat.HeartsteadChatCoordination;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Records Heartstead ({@code com.delirium.pueblovivo.life.Gifts#onGift}) gift handling so
 * Conversations deduplicates provenance and avoids duplicate gift reactions.
 */
@Pseudo
@Mixin(targets = "com.delirium.pueblovivo.life.Gifts", remap = false)
public abstract class HeartsteadGiftsMixin {

    @Inject(method = "onGift", at = @At("HEAD"), require = 0, remap = false)
    private static void mcaconversations$onHeartsteadGift(@Coerce Object villager, ServerPlayer player,
                                                          CallbackInfo ci) {
        if (villager instanceof Entity entity && player != null) {
            String itemId = player.getMainHandItem().isEmpty()
                    ? "" : String.valueOf(player.getMainHandItem().getItem());
            HeartsteadChatCoordination.recordGiftFromHeartstead(entity, player, itemId);
            dev.otectus.mcaconversations.conversation.Relationships.creditGiftContact(entity, player);
        }
    }
}
