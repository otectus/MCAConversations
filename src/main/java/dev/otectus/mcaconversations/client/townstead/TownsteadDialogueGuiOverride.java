package dev.otectus.mcaconversations.client.townstead;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.client.dialogue.ClientChoiceMessages;
import dev.otectus.mcaconversations.client.dialogue.DialogueUiSounds;
import dev.otectus.mcaconversations.client.dialogue.cinematic.McaClientScreenBridge;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Coordinates Townstead's RPG interaction GUI ({@code RpgDialogueScreen}) with MCA: Conversations.
 *
 * <p>Resolves the active dialogue menu exclusively through {@link DialogueMenuResolver}, yields to
 * Costume NPCs, Personas, and Conversations-launched special-action handoffs (Story offers, Career
 * Trees, Poses), never cancels an opening screen without a valid replacement, and restores the
 * parent Conversations screen after a child handoff finishes without rerolling offers.
 */
@Mod.EventBusSubscriber(modid = McaConversations.MOD_ID, value = Dist.CLIENT)
public final class TownsteadDialogueGuiOverride {

    static final String RPG_DIALOGUE_SCREEN =
            "com.aetherianartificer.townstead.client.gui.dialogue.RpgDialogueScreen";
    static final String CAREER_SCREEN =
            "com.aetherianartificer.townstead.client.gui.career.CareerScreen";
    static final String POSE_PICKER_SCREEN =
            "com.aetherianartificer.townstead.client.gui.pose.PosePickerScreen";
    private static final double RESTORE_MAX_DIST_SQR = 256.0D;

    private record Handoff(
            UUID villagerUuid,
            int entityId,
            Screen parentScreen,
            boolean story) {
    }

    @Nullable
    private static Handoff activeHandoff;
    @Nullable
    private static UUID pendingStoryHandoffVillager;
    @Nullable
    private static Screen suspendReleaseParent;

    private TownsteadDialogueGuiOverride() {
    }

    public static boolean isOverrideActive() {
        return McaConversationsConfig.overrideTownsteadDialogueGui();
    }

    public static boolean shouldOverrideConfigGate() {
        return isOverrideActive() && activeHandoff == null && pendingStoryHandoffVillager == null;
    }

    public static boolean isCostumeScreen(@Nullable Object screen) {
        return screen != null
                && RPG_DIALOGUE_SCREEN.equals(screen.getClass().getName())
                && readBooleanField(screen, "costume", false);
    }

    public static boolean shouldSuppressScreen(@Nullable Object screen) {
        if (!isOverrideActive() || screen == null || !RPG_DIALOGUE_SCREEN.equals(screen.getClass().getName())) {
            return false;
        }
        boolean isCostume = readBooleanField(screen, "costume", false);
        boolean isPersona = readBooleanField(screen, "persona", false);
        boolean storyActive = readBooleanField(screen, "storyActive", false);
        Object idObj = readField(screen, "villagerUUID");
        if (idObj instanceof UUID uuid) {
            isPersona |= TownsteadSpecialActionsClient.isPersona(uuid);
            if (isHandoffActive(uuid)) {
                return false;
            }
        }
        return shouldSuppress(true, true, isCostume, isPersona, storyActive, activeHandoff != null);
    }

    static boolean shouldSuppress(boolean overrideEnabled, boolean isRpgDialogueScreen, boolean isCostume) {
        return shouldSuppress(overrideEnabled, isRpgDialogueScreen, isCostume, false, false, false);
    }

    static boolean shouldSuppress(
            boolean overrideEnabled,
            boolean isRpgDialogueScreen,
            boolean isCostume,
            boolean isPersona,
            boolean storyActive,
            boolean handoffActive) {
        return overrideEnabled && isRpgDialogueScreen
                && !isCostume && !isPersona && !storyActive && !handoffActive;
    }

    static boolean canCancelWithoutReplacement(boolean isMcaInteractScreen, @Nullable Screen replacement) {
        return isMcaInteractScreen || replacement != null;
    }

    public static boolean isHandoffActive(@Nullable UUID villagerUuid) {
        return activeHandoff != null && villagerUuid != null && villagerUuid.equals(activeHandoff.villagerUuid());
    }

    public static boolean consumePendingStoryHandoff(@Nullable UUID villagerUuid) {
        if (villagerUuid == null || !villagerUuid.equals(pendingStoryHandoffVillager)) {
            return false;
        }
        pendingStoryHandoffVillager = null;
        return true;
    }

    public static boolean isSuspendingParentRelease(@Nullable Object screen) {
        return screen != null && screen == suspendReleaseParent;
    }

    public static boolean launchStoryFromCurrentScreen(@Nullable UUID villagerUuid, int entityId) {
        Minecraft mc = Minecraft.getInstance();
        Screen current = mc.screen;
        if (!McaClientScreenBridge.isMcaInteractScreen(current) || villagerUuid == null || mc.level == null) {
            return false;
        }
        int resolvedId = resolveEntityId(mc, villagerUuid, entityId);
        if (resolvedId >= 0 && !TownsteadClientV1.canTalk(resolvedId)) {
            return false;
        }
        Object villagerLike = readField(current, "villager");
        if (villagerLike == null && resolvedId >= 0) {
            villagerLike = mc.level.getEntity(resolvedId);
        }
        if (villagerLike == null) {
            return false;
        }
        activeHandoff = new Handoff(villagerUuid, resolvedId, current, true);
        pendingStoryHandoffVillager = villagerUuid;
        Screen rpg = TownsteadClientV1.createRpgDialogueScreen(villagerLike);
        if (rpg == null) {
            pendingStoryHandoffVillager = null;
            activeHandoff = null;
            return false;
        }
        TownsteadClientV1.markRpgInitialized(rpg);
        suspendReleaseParent = current;
        ClientChoiceMessages.registerChildScreen(rpg, villagerUuid);
        mc.setScreen(rpg);
        if (!TownsteadClientV1.startStoryTalk(rpg, resolvedId)) {
            ClientChoiceMessages.unregisterChildScreen(rpg);
            suspendReleaseParent = null;
            activeHandoff = null;
            mc.setScreen(current);
            return false;
        }
        return true;
    }

    public static boolean launchCareerTreeFromCurrentScreen(@Nullable UUID villagerUuid, int entityId) {
        Minecraft mc = Minecraft.getInstance();
        Screen current = mc.screen;
        if (!McaClientScreenBridge.isMcaInteractScreen(current) || villagerUuid == null) {
            return false;
        }
        int resolvedId = resolveEntityId(mc, villagerUuid, entityId);
        if (resolvedId < 0 || !TownsteadClientV1.canTalk(resolvedId)) {
            return false;
        }
        activeHandoff = new Handoff(villagerUuid, resolvedId, current, false);
        suspendReleaseParent = current;
        if (!TownsteadClientV1.sendCareerTreeRequest(resolvedId)) {
            suspendReleaseParent = null;
            activeHandoff = null;
            return false;
        }
        return true;
    }

    public static void beginChildScreenHandoff(@Nullable UUID villagerUuid, @Nullable Screen parentScreen) {
        if (villagerUuid == null || !McaClientScreenBridge.isMcaInteractScreen(parentScreen)) {
            return;
        }
        int resolvedId = resolveEntityId(Minecraft.getInstance(), villagerUuid, -1);
        activeHandoff = new Handoff(villagerUuid, resolvedId, parentScreen, false);
        suspendReleaseParent = parentScreen;
    }

    public static void onChildScreenClosed(@Nullable Object closedScreen, @Nullable UUID villagerUuid) {
        if (closedScreen != null) {
            ClientChoiceMessages.unregisterChildScreen(closedScreen);
        }
        if (activeHandoff == null || closedScreen == null) {
            return;
        }
        if (!isHandoffChildScreen(closedScreen)) {
            return;
        }
        if (villagerUuid != null && !villagerUuid.equals(activeHandoff.villagerUuid())) {
            return;
        }
        Handoff handoff = activeHandoff;
        activeHandoff = null;
        suspendReleaseParent = null;
        Minecraft mc = Minecraft.getInstance();
        if (canRestoreParent(mc, handoff)) {
            mc.tell(() -> {
                if (mc.screen == null && canRestoreParent(mc, handoff)) {
                    mc.setScreen(handoff.parentScreen());
                }
            });
        }
    }

    public static void clearSessionState() {
        activeHandoff = null;
        pendingStoryHandoffVillager = null;
        suspendReleaseParent = null;
    }

    @SubscribeEvent
    public static void onScreenOpening(ScreenEvent.Opening event) {
        Minecraft mc = Minecraft.getInstance();
        Screen current = event.getCurrentScreen();
        Screen opening = event.getNewScreen();

        if (activeHandoff != null) {
            if (opening != null && isHandoffChildScreen(opening)) {
                ClientChoiceMessages.registerChildScreen(opening, activeHandoff.villagerUuid());
                return;
            }
            if (opening == null && isHandoffChildScreen(current)) {
                Handoff handoff = activeHandoff;
                activeHandoff = null;
                suspendReleaseParent = null;
                if (current != null) {
                    ClientChoiceMessages.unregisterChildScreen(current);
                }
                if (canRestoreParent(mc, handoff)) {
                    event.setNewScreen(handoff.parentScreen());
                }
                return;
            }
            if (opening != null && opening == activeHandoff.parentScreen()) {
                activeHandoff = null;
                suspendReleaseParent = null;
                return;
            }
        }

        if (activeHandoff == null && opening != null && McaClientScreenBridge.isMcaInteractScreen(current)
                && (CAREER_SCREEN.equals(opening.getClass().getName())
                        || POSE_PICKER_SCREEN.equals(opening.getClass().getName()))) {
            UUID villagerUuid = resolveVillagerUuid(current);
            Object vObj = readField(current, "villager");
            int entityId = vObj instanceof Entity e ? e.getId() : -1;
            if (villagerUuid != null) {
                activeHandoff = new Handoff(villagerUuid, entityId, current, false);
                suspendReleaseParent = current;
                ClientChoiceMessages.registerChildScreen(opening, villagerUuid);
                return;
            }
        }

        if (McaClientScreenBridge.isMcaInteractScreen(opening)) {
            DialogueMenuResolver.consumeOneShotFallbackNotice().ifPresent(notice -> {
                if (mc.player != null) {
                    mc.player.displayClientMessage(notice, false);
                }
            });
            return;
        }

        if (!shouldSuppressScreen(opening)) {
            return;
        }
        Object villager = readField(opening, "villager");
        Object villagerIdObj = readField(opening, "villagerUUID");
        if (McaClientScreenBridge.isMcaInteractScreen(current)) {
            event.setCanceled(true);
            setBooleanField(current, "townstead$transitioning", false);
            if (villagerIdObj instanceof UUID villagerId) {
                McaClientScreenBridge.sendMcaDialogueInit(current, villagerId);
            }
            return;
        }
        if (villager != null) {
            Screen interact = McaClientScreenBridge.createInteractScreen(villager);
            if (canCancelWithoutReplacement(false, interact)) {
                event.setNewScreen(interact);
            }
        }
    }

    private static boolean canRestoreParent(Minecraft mc, Handoff handoff) {
        if (handoff == null || mc == null || mc.level == null || mc.player == null || !mc.player.isAlive()) {
            return false;
        }
        if (ClientChoiceMessages.retiredByServer()) {
            return false;
        }
        Entity target = handoff.entityId() >= 0
                ? mc.level.getEntity(handoff.entityId())
                : null;
        if (target == null && handoff.parentScreen() != null) {
            Object v = readField(handoff.parentScreen(), "villager");
            if (v instanceof Entity e) {
                target = e;
            }
        }
        if (target == null || !target.isAlive() || target.isRemoved()) {
            return false;
        }
        if (target.level() != mc.player.level() || mc.player.distanceToSqr(target) > RESTORE_MAX_DIST_SQR) {
            return false;
        }
        return TownsteadClientV1.canTalk(target.getId());
    }

    private static boolean isHandoffChildScreen(@Nullable Object screen) {
        if (screen == null) {
            return false;
        }
        String name = screen.getClass().getName();
        return RPG_DIALOGUE_SCREEN.equals(name)
                || CAREER_SCREEN.equals(name)
                || POSE_PICKER_SCREEN.equals(name);
    }

    private static int resolveEntityId(Minecraft mc, UUID villagerUuid, int candidate) {
        if (candidate >= 0) {
            return candidate;
        }
        TownsteadSpecialActionsClient.Entry cached = TownsteadSpecialActionsClient.forVillager(villagerUuid);
        if (cached.entityId() >= 0) {
            return cached.entityId();
        }
        if (mc.level != null) {
            for (Entity entity : mc.level.entitiesForRendering()) {
                if (entity != null && villagerUuid.equals(entity.getUUID())) {
                    return entity.getId();
                }
            }
        }
        return -1;
    }

    @Nullable
    private static UUID resolveVillagerUuid(@Nullable Screen screen) {
        if (screen != null) {
            Object vObj = readField(screen, "villager");
            if (vObj instanceof Entity e) {
                return e.getUUID();
            }
        }
        return ClientChoiceMessages.screenVillagerId();
    }

    private record NonCinematicPill(int x, int y, int w, int h, Component label, Runnable action) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private static List<NonCinematicPill> nonCinematicPills(Screen screen, Font font, @Nullable UUID villagerId) {
        if (screen == null || font == null || villagerId == null || readBooleanField(screen, "inGiftMode", false)) {
            return List.of();
        }
        TownsteadSpecialActionsClient.Entry special = TownsteadSpecialActionsClient.forVillager(villagerId);
        if (!special.hasStory() && !special.canOpenCareerTree()) {
            return List.of();
        }
        List<NonCinematicPill> pills = new ArrayList<>(2);
        int x = 8;
        int y = Math.max(8, screen.height - 26);
        if (special.hasStory()) {
            String raw = special.storyLabel();
            Component label = raw.isBlank()
                    ? Component.translatable("gui.mcaconversations.townstead.story_fallback")
                    : (raw.contains(".") && !raw.contains(" ")
                            ? Component.translatable(raw)
                            : Component.literal(raw));
            int w = Math.min(180, font.width(label) + 14);
            pills.add(new NonCinematicPill(x, y, w, 18, label,
                    () -> launchStoryFromCurrentScreen(villagerId, special.entityId())));
            x += w + 6;
        }
        if (special.canOpenCareerTree()) {
            Component label = Component.translatable("gui.mcaconversations.townstead.career_tree");
            int w = Math.min(180, font.width(label) + 14);
            if (x + w > screen.width - 8) {
                x = 8;
                y = Math.max(8, y - 22);
            }
            pills.add(new NonCinematicPill(x, y, w, 18, label,
                    () -> launchCareerTreeFromCurrentScreen(villagerId, special.entityId())));
        }
        return pills;
    }

    public static void renderNonCinematicActionPills(
            Screen screen, GuiGraphics graphics, int mouseX, int mouseY, @Nullable UUID villagerId) {
        Font font = Minecraft.getInstance().font;
        for (NonCinematicPill pill : nonCinematicPills(screen, font, villagerId)) {
            boolean hovered = pill.contains(mouseX, mouseY);
            int bg = hovered ? 0xE6382E24 : 0xD91E1915;
            int border = hovered ? 0xFFE3C07B : 0xFF7D6B52;
            graphics.fill(pill.x(), pill.y(), pill.x() + pill.w(), pill.y() + pill.h(), bg);
            graphics.fill(pill.x(), pill.y(), pill.x() + pill.w(), pill.y() + 1, border);
            graphics.fill(pill.x(), pill.y() + pill.h() - 1, pill.x() + pill.w(), pill.y() + pill.h(), border);
            graphics.fill(pill.x(), pill.y(), pill.x() + 1, pill.y() + pill.h(), border);
            graphics.fill(pill.x() + pill.w() - 1, pill.y(), pill.x() + pill.w(), pill.y() + pill.h(), border);
            graphics.drawString(font, pill.label(), pill.x() + 7, pill.y() + 5,
                    hovered ? 0xFFF7E2AE : 0xFFE8E2D4, false);
        }
    }

    public static boolean clickNonCinematicActionPill(
            Screen screen, double mouseX, double mouseY, @Nullable UUID villagerId) {
        Font font = Minecraft.getInstance().font;
        for (NonCinematicPill pill : nonCinematicPills(screen, font, villagerId)) {
            if (pill.contains(mouseX, mouseY)) {
                DialogueUiSounds.focus();
                pill.action().run();
                return true;
            }
        }
        return false;
    }

    @Nullable
    private static Object readField(Object target, String name) {
        try {
            Field f = findField(target.getClass(), name);
            return f == null ? null : f.get(target);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static boolean readBooleanField(Object target, String name, boolean fallback) {
        try {
            Field f = findField(target.getClass(), name);
            return f == null ? fallback : f.getBoolean(target);
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    private static void setBooleanField(Object target, String name, boolean value) {
        try {
            Field f = findField(target.getClass(), name);
            if (f != null) {
                f.setBoolean(target, value);
            }
        } catch (Throwable ignored) {
        }
    }

    @Nullable
    private static Field findField(Class<?> cls, String name) {
        for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f;
            } catch (NoSuchFieldException ignored) {
            }
        }
        return null;
    }
}
