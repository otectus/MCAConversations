package dev.otectus.mcaconversations.mixin.client;

import dev.otectus.mcaconversations.client.heartstead.HeartsteadClientBridge;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.FormattedCharSequence;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/**
 * Priority-900 guard on MCA's {@code InteractScreen} capturing {@code dialogQuestionText}, gift
 * mode, and partner entity before Heartstead's priority-1000 mixin clears {@code dialogQuestionText}.
 */
@Pseudo
@Mixin(value = {}, targets = {
        "forge.net.mca.client.gui.InteractScreen",
        "forge.net.conczin.mca.client.gui.InteractScreen",
}, priority = 900, remap = false)
public abstract class HeartsteadInteractGuardMixin {

    @Shadow(remap = false) private List<FormattedCharSequence> dialogQuestionText;
    @Shadow(remap = false) private boolean inGiftMode;
    @Unique private Object mcaconversations$heartsteadVillager;

    @Inject(method = "<init>", at = @At("RETURN"), require = 0, remap = false)
    private void mcaconversations$captureHeartsteadPartner(@Coerce Object villager, CallbackInfo ci) {
        mcaconversations$heartsteadVillager = villager;
    }

    @Inject(method = {"render(Lnet/minecraft/client/gui/GuiGraphics;IIF)V", "m_88315_(Lnet/minecraft/client/gui/GuiGraphics;IIF)V"}, at = @At("HEAD"), require = 0, remap = false)
    private void mcaconversations$stashQuestionBeforeHeartstead(
            GuiGraphics graphics, int mouseX, int mouseY, float partialTick, CallbackInfo ci) {
        HeartsteadClientBridge.beginInteractRender(
                this, mcaconversations$heartsteadVillager, inGiftMode, dialogQuestionText);
    }
}
