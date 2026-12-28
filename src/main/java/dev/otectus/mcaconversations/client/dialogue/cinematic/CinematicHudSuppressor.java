package dev.otectus.mcaconversations.client.dialogue.cinematic;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.client.ClientSocialSink;
import dev.otectus.mcaconversations.client.dialogue.ClientChoiceController;
import dev.otectus.mcaconversations.client.dialogue.ClientChoiceMessages;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.event.RenderNameTagEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.Collection;
import java.util.Set;
import java.util.UUID;

/**
 * Temporarily suppresses distracting HUD layers (crosshair, status bars, chat echo behind the lower
 * menu, hotbar outside Gift Mode, and the active speaker's floating 3D nametag) while the
 * CINEMATIC dialogue interface is actively open, restoring them cleanly the moment the screen
 * closes or switches modes.
 */
@Mod.EventBusSubscriber(modid = McaConversations.MOD_ID, value = Dist.CLIENT)
public final class CinematicHudSuppressor {

    private static final Set<String> SUPPRESSED_OVERLAYS = Set.of(
            "crosshair",
            "hotbar",
            "player_health",
            "armor_level",
            "food_level",
            "air_level",
            "mount_health",
            "vehicle_health",
            "jump_bar",
            "jump_meter",
            "experience_bar",
            "experience_level",
            "potion_icons",
            "effects",
            "boss_event_progress",
            "boss_overlay",
            "scoreboard",
            "scoreboard_sidebar",
            "chat_panel",
            "chat",
            "item_name",
            "selected_item_name",
            "vignette"
    );

    private static final Set<String> GIFT_MODE_KEPT = Set.of(
            "hotbar",
            "item_name",
            "selected_item_name"
    );

    private static volatile boolean cinematicActive;
    private static volatile boolean giftMode;

    private CinematicHudSuppressor() {
    }

    public static void update(boolean active, boolean inGiftMode) {
        cinematicActive = active;
        giftMode = inGiftMode;
    }

    public static void clear() {
        cinematicActive = false;
        giftMode = false;
    }

    public static boolean isCurrentlySuppressing() {
        return cinematicActive && dev.otectus.mcaconversations.McaConversationsConfig.cinematicHideHud();
    }

    /** Pure decision function, safe for unit tests without Minecraft client state. */
    public static boolean shouldSuppressOverlay(
            String overlayPath, boolean active, boolean hideHudConfig, boolean inGiftMode) {
        if (!active || !hideHudConfig || overlayPath == null || overlayPath.isEmpty()) {
            return false;
        }
        if (inGiftMode && GIFT_MODE_KEPT.contains(overlayPath)) {
            return false;
        }
        return SUPPRESSED_OVERLAYS.contains(overlayPath);
    }

    /** Pure decision function for hiding the active conversation partner's 3D world nameplate. */
    public static boolean shouldSuppressNameTag(
            @Nullable UUID entityId,
            @Nullable UUID speakerId,
            @Nullable Collection<UUID> groupIds,
            boolean active,
            boolean hideHudConfig,
            boolean inGiftMode) {
        if (!active || !hideHudConfig || inGiftMode || entityId == null) {
            return false;
        }
        if (entityId.equals(speakerId)) {
            return true;
        }
        return groupIds != null && groupIds.contains(entityId);
    }

    @SubscribeEvent
    public static void onRenderGuiOverlayPre(RenderGuiOverlayEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        var hostCtx = dev.otectus.mcaconversations.client.townstead.TalkOwnershipCoordinator
                .contextFor(mc.screen);
        boolean active = cinematicActive
                && ClientChoiceController.cinematicDialogueEnabled()
                && mc.screen != null
                && (hostCtx == null || hostCtx.allowsConversationsPresentation())
                && ClientChoiceMessages.isOwnedDialogueScreen(mc.screen);
        if (!active) {
            if (cinematicActive && (mc.screen == null
                    || (hostCtx != null && !hostCtx.allowsConversationsPresentation()))) {
                clear();
            }
            return;
        }
        String path = event.getOverlay().id().getPath();
        if (shouldSuppressOverlay(path, true, ClientChoiceController.cinematicHideHud(), giftMode)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onRenderNameTag(RenderNameTagEvent event) {
        Minecraft mc = Minecraft.getInstance();
        var hostCtx = dev.otectus.mcaconversations.client.townstead.TalkOwnershipCoordinator
                .contextFor(mc.screen);
        boolean active = cinematicActive
                && ClientChoiceController.cinematicDialogueEnabled()
                && mc.screen != null
                && (hostCtx == null || hostCtx.allowsConversationsPresentation())
                && ClientChoiceMessages.isOwnedDialogueScreen(mc.screen);
        if (!active) {
            return;
        }
        Entity entity = event.getEntity();
        if (entity == null) {
            return;
        }
        Collection<UUID> groupIds = ClientSocialSink.activeGroup()
                .map(g -> g.participantVillagerIds())
                .orElse(null);
        if (shouldSuppressNameTag(entity.getUUID(), ClientChoiceMessages.screenVillagerId(),
                groupIds, true, ClientChoiceController.cinematicHideHud(), giftMode)) {
            event.setResult(Event.Result.DENY);
        }
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        clear();
    }

    @SubscribeEvent
    public static void onClone(ClientPlayerNetworkEvent.Clone event) {
        clear();
    }
}
