package dev.otectus.mcaconversations.client.heartstead;

import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.api.v1.model.CinematicCategorySpec;
import dev.otectus.mcaconversations.api.v1.model.CinematicExtensionContext;
import dev.otectus.mcaconversations.api.v1.model.CinematicHeaderActionSpec;
import dev.otectus.mcaconversations.api.v1.model.CinematicNotificationSpec;
import dev.otectus.mcaconversations.api.v1.model.CinematicOptionSpec;
import dev.otectus.mcaconversations.api.v1.spi.CinematicGuiExtensionSpi;
import dev.otectus.mcaconversations.client.dialogue.cinematic.CinematicTextures;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Surfaces Heartstead social actions, favors/quests, RPG skill tree, village sheet panel, and
 * aerial village management natively inside Conversations' CINEMATIC dialogue UI while preserving
 * native server-side cooldowns, constraints, and ownership modes.
 */
public final class HeartsteadCinematicExtension implements CinematicGuiExtensionSpi {

    public static final HeartsteadCinematicExtension INSTANCE = new HeartsteadCinematicExtension();

    private static final String MOD_ID = "mcaconversations";
    public static final ResourceLocation ID = rl("heartstead");
    public static final ResourceLocation CAT_HEARTSTEAD = rl("heartstead_social");
    public static final ResourceLocation PANEL_SHEET = rl("heartstead_sheet");

    private static final ResourceLocation HDR_SHEET = rl("heartstead_header_sheet");
    private static final ResourceLocation HDR_QUEST = rl("heartstead_header_quest");
    private static final ResourceLocation HDR_RPG = rl("heartstead_header_rpg");
    private static final ResourceLocation HDR_AERIAL = rl("heartstead_header_aerial");

    private static final ResourceLocation NOTIF_QUEST = rl("heartstead_notif_quest");

    private record SocialActionDef(String key, CinematicTextures.Icon icon, int sortOrder) {
    }

    private static final List<SocialActionDef> SOCIAL_ACTIONS = List.of(
            new SocialActionDef("como_estas", CinematicTextures.Icon.CONVERSATIONS, 10),
            new SocialActionDef("gustos", CinematicTextures.Icon.MIND, 20),
            new SocialActionDef("halagar", CinematicTextures.Icon.HEART, 30),
            new SocialActionDef("chocar_cinco", CinematicTextures.Icon.ACTIVITIES, 40),
            new SocialActionDef("oficio", CinematicTextures.Icon.WORK, 50),
            new SocialActionDef("consejo", CinematicTextures.Icon.INFORMATION, 60),
            new SocialActionDef("pedir_chiste", CinematicTextures.Icon.JOKE, 70),
            new SocialActionDef("contar_chiste", CinematicTextures.Icon.JOKE_CREATIVE, 80),
            new SocialActionDef("bailar", CinematicTextures.Icon.CAMPFIRE_NIGHT, 90),
            new SocialActionDef("broma", CinematicTextures.Icon.JOKE_ANIMAL, 100),
            new SocialActionDef("chisme", CinematicTextures.Icon.RUMORS, 110),
            new SocialActionDef("consolar", CinematicTextures.Icon.STANDING, 120),
            new SocialActionDef("favor", CinematicTextures.Icon.QUESTS, 130)
    );

    private static final ResourceLocation OPT_QUEST = rl("action_quest");
    private static final ResourceLocation OPT_RPG = rl("action_rpg");
    private static final ResourceLocation OPT_AERIAL = rl("action_aerial");

    private HeartsteadCinematicExtension() {
    }

    private static ResourceLocation rl(String path) {
        return ResourceLocation.tryBuild(MOD_ID, path);
    }

    private static boolean enabledForMenus() {
        if (!McaConversationsConfig.heartsteadEnabled() || !HeartsteadClientBridge.isLoaded()) {
            return false;
        }
        McaConversationsConfig.HeartsteadInteractionOwnership mode =
                McaConversationsConfig.heartsteadInteractionOwnership();
        return mode == McaConversationsConfig.HeartsteadInteractionOwnership.UNIFIED_CONVERSATIONS
                || mode == McaConversationsConfig.HeartsteadInteractionOwnership.SEPARATE_MENUS;
    }

    @Override
    public ResourceLocation id() {
        return ID;
    }

    @Override
    public List<CinematicCategorySpec> categories(CinematicExtensionContext context) {
        if (!enabledForMenus()) {
            return List.of();
        }
        CinematicTextures.Icon icon = CinematicTextures.Icon.HEART;
        return List.of(new CinematicCategorySpec(
                CAT_HEARTSTEAD,
                "gui.mcaconversations.heartstead.category",
                CinematicTextures.ICONS,
                icon.u(), icon.v(),
                32, 32,
                CinematicTextures.ICON_ATLAS_SIZE, CinematicTextures.ICON_ATLAS_SIZE,
                48,
                true));
    }

    @Override
    public List<CinematicOptionSpec> options(CinematicExtensionContext context) {
        if (!enabledForMenus()) {
            return List.of();
        }
        int entityId = HeartsteadClientBridge.activeConversationsVillagerId();
        boolean isChild = context.constraints().contains("baby") || context.constraints().contains("child");
        List<CinematicOptionSpec> out = new ArrayList<>();

        McaConversationsConfig.HeartsteadInteractionOwnership mode =
                McaConversationsConfig.heartsteadInteractionOwnership();
        if (mode == McaConversationsConfig.HeartsteadInteractionOwnership.UNIFIED_CONVERSATIONS && !isChild) {
            for (SocialActionDef def : SOCIAL_ACTIONS) {
                if ("favor".equals(def.key()) && !McaConversationsConfig.heartsteadQuestsEnabled()) {
                    continue;
                }
                out.add(option(
                        rl("social_" + def.key()),
                        Component.translatable("gui.mcaconversations.heartstead.action." + def.key()),
                        Component.translatable("gui.mcaconversations.heartstead.action." + def.key() + ".desc"),
                        def.icon(),
                        entityId >= 0,
                        false,
                        false,
                        def.sortOrder(),
                        ""));
            }
        }

        if (!isChild && entityId >= 0 && McaConversationsConfig.heartsteadQuestsEnabled()) {
            Integer mark = HeartsteadClientBridge.questMark(entityId);
            if (mark != null) {
                String key = mark == 1 ? "gui.mcaconversations.heartstead.quest.offer"
                        : (mark == 2 ? "gui.mcaconversations.heartstead.quest.turnin"
                        : "gui.mcaconversations.heartstead.quest.active");
                out.add(option(
                        OPT_QUEST,
                        Component.translatable(key),
                        Component.translatable("gui.mcaconversations.heartstead.quest.desc"),
                        CinematicTextures.Icon.QUESTS,
                        true,
                        mark == 1,
                        mark == 2,
                        5,
                        mark == 1 ? "!" : (mark == 2 ? "?" : "")));
            }
        }

        if (!isChild && entityId >= 0 && McaConversationsConfig.heartsteadRpgEnabled()
                && net.minecraft.client.Minecraft.getInstance().level != null) {
            var entity = net.minecraft.client.Minecraft.getInstance().level.getEntity(entityId);
            if (HeartsteadClientBridge.isCombatant(entity)) {
                HeartsteadClientBridge.RpgMarkData mark = HeartsteadClientBridge.rpgMark(entity);
                Component label = mark != null && mark.level() > 0
                        ? Component.translatable("gui.mcaconversations.heartstead.rpg.skills_level", mark.level())
                        : Component.translatable("gui.mcaconversations.heartstead.rpg.skills");
                out.add(option(
                        OPT_RPG,
                        label,
                        Component.translatable("gui.mcaconversations.heartstead.rpg.skills.desc"),
                        CinematicTextures.Icon.ARMOR,
                        true,
                        false,
                        false,
                        150,
                        ""));
            }
        }

        if (HeartsteadClientBridge.canOpenAerialView()) {
            out.add(option(
                    OPT_AERIAL,
                    Component.translatable("gui.mcaconversations.heartstead.aerial"),
                    Component.translatable("gui.mcaconversations.heartstead.aerial.desc"),
                    CinematicTextures.Icon.LOCATION,
                    true,
                    false,
                    false,
                    160,
                    ""));
        }

        return out;
    }

    @Override
    public boolean invokeOption(ResourceLocation optionId, CinematicExtensionContext context) {
        if (!enabledForMenus() || optionId == null) {
            return false;
        }
        int entityId = HeartsteadClientBridge.activeConversationsVillagerId();
        if (OPT_AERIAL.equals(optionId)) {
            return HeartsteadClientBridge.openAerialView();
        }
        if (entityId < 0) {
            return false;
        }
        if (OPT_QUEST.equals(optionId)) {
            return HeartsteadClientBridge.openQuestScreen(entityId);
        }
        if (OPT_RPG.equals(optionId)) {
            return HeartsteadClientBridge.openSkillTreeScreen(entityId);
        }
        String path = optionId.getPath();
        if (path.startsWith("social_")) {
            return HeartsteadClientBridge.sendSocialAction(entityId, path.substring("social_".length()));
        }
        return false;
    }

    @Override
    public List<CinematicHeaderActionSpec> headerActions(CinematicExtensionContext context) {
        if (!enabledForMenus()) {
            return List.of();
        }
        int entityId = HeartsteadClientBridge.activeConversationsVillagerId();
        List<CinematicHeaderActionSpec> out = new ArrayList<>();
        if (entityId >= 0 && McaConversationsConfig.heartsteadQuestsEnabled()) {
            Integer mark = HeartsteadClientBridge.questMark(entityId);
            if (mark != null) {
                out.add(headerAction(
                        HDR_QUEST,
                        Component.translatable("gui.mcaconversations.heartstead.quest.desc"),
                        CinematicTextures.Icon.QUESTS,
                        mark == 1 || mark == 2,
                        20));
            }
        }
        if (entityId >= 0 && McaConversationsConfig.heartsteadRpgEnabled()
                && net.minecraft.client.Minecraft.getInstance().level != null) {
            var entity = net.minecraft.client.Minecraft.getInstance().level.getEntity(entityId);
            if (HeartsteadClientBridge.isCombatant(entity)) {
                out.add(headerAction(
                        HDR_RPG,
                        Component.translatable("gui.mcaconversations.heartstead.rpg.skills"),
                        CinematicTextures.Icon.ARMOR,
                        false,
                        30));
            }
        }
        if (HeartsteadClientBridge.canOpenAerialView()) {
            out.add(headerAction(
                    HDR_AERIAL,
                    Component.translatable("gui.mcaconversations.heartstead.aerial"),
                    CinematicTextures.Icon.LOCATION,
                    false,
                    40));
        }
        if (entityId >= 0) {
            out.add(headerAction(
                    HDR_SHEET,
                    Component.translatable("gui.mcaconversations.heartstead.sheet.title"),
                    CinematicTextures.Icon.INFORMATION,
                    false,
                    50));
        }
        return out;
    }

    @Override
    public boolean invokeHeaderAction(ResourceLocation actionId, CinematicExtensionContext context) {
        if (!enabledForMenus() || actionId == null) {
            return false;
        }
        int entityId = HeartsteadClientBridge.activeConversationsVillagerId();
        if (HDR_AERIAL.equals(actionId)) {
            return HeartsteadClientBridge.openAerialView();
        }
        if (entityId < 0) {
            return false;
        }
        if (HDR_QUEST.equals(actionId)) {
            return HeartsteadClientBridge.openQuestScreen(entityId);
        }
        if (HDR_RPG.equals(actionId)) {
            return HeartsteadClientBridge.openSkillTreeScreen(entityId);
        }
        if (HDR_SHEET.equals(actionId)) {
            HeartsteadClientBridge.requestInfoSheet(entityId);
            return true;
        }
        return false;
    }

    @Override
    public Optional<List<Component>> supplementalPanelLines(ResourceLocation panelId, CinematicExtensionContext context) {
        if (!enabledForMenus() || !PANEL_SHEET.equals(panelId)) {
            return Optional.empty();
        }
        int entityId = HeartsteadClientBridge.activeConversationsVillagerId();
        if (entityId < 0 || net.minecraft.client.Minecraft.getInstance().level == null) {
            return Optional.empty();
        }
        var entity = net.minecraft.client.Minecraft.getInstance().level.getEntity(entityId);
        HeartsteadClientInfoBridge.HeartsteadCharacterSnapshot snap =
                HeartsteadClientInfoBridge.snapshot(entity, true);
        if (!snap.anyShown()) {
            return Optional.empty();
        }
        List<Component> lines = new ArrayList<>();
        if (!snap.emotion().isEmpty()) {
            lines.add(Component.translatable("gui.mcaconversations.heartstead.sheet.emotion", snap.emotion()));
        }
        if (!snap.activeActivity().isEmpty()) {
            lines.add(Component.translatable("gui.mcaconversations.heartstead.sheet.activity", snap.activeActivity()));
        }
        if (!snap.likes().isEmpty()) {
            lines.add(Component.translatable("gui.mcaconversations.heartstead.sheet.likes",
                    String.join(", ", snap.likes())));
        }
        if (!snap.dislikes().isEmpty()) {
            lines.add(Component.translatable("gui.mcaconversations.heartstead.sheet.dislikes",
                    String.join(", ", snap.dislikes())));
        }
        if (!snap.lastMemory().isEmpty()) {
            lines.add(Component.translatable("gui.mcaconversations.heartstead.sheet.memory", snap.lastMemory())
                    .withStyle(ChatFormatting.ITALIC));
        }
        return Optional.of(lines);
    }

    @Override
    public List<CinematicNotificationSpec> notifications(CinematicExtensionContext context) {
        if (!enabledForMenus() || !McaConversationsConfig.heartsteadQuestsEnabled()) {
            return List.of();
        }
        int entityId = HeartsteadClientBridge.activeConversationsVillagerId();
        Integer mark = HeartsteadClientBridge.questMark(entityId);
        if (mark == null || (mark != 1 && mark != 2)) {
            return List.of();
        }
        String key = mark == 1
                ? "gui.mcaconversations.heartstead.notif.quest_available"
                : "gui.mcaconversations.heartstead.notif.quest_turnin";
        return List.of(new CinematicNotificationSpec(
                NOTIF_QUEST,
                Component.translatable(key),
                CinematicTextures.ICONS,
                0xFFDCA840,
                100));
    }

    private static CinematicOptionSpec option(
            ResourceLocation id,
            Component label,
            Component subtitle,
            CinematicTextures.Icon icon,
            boolean enabled,
            boolean newlyUnlocked,
            boolean highlighted,
            int sortOrder,
            String badge) {
        return new CinematicOptionSpec(
                id, CAT_HEARTSTEAD, label, subtitle, Component.empty(),
                CinematicTextures.ICONS,
                icon.u(), icon.v(), 32, 32,
                CinematicTextures.ICON_ATLAS_SIZE, CinematicTextures.ICON_ATLAS_SIZE,
                enabled, newlyUnlocked, highlighted, sortOrder, badge);
    }

    private static CinematicHeaderActionSpec headerAction(
            ResourceLocation id,
            Component tooltip,
            CinematicTextures.Icon icon,
            boolean hasBadge,
            int sortOrder) {
        return new CinematicHeaderActionSpec(
                id, tooltip, CinematicTextures.ICONS,
                icon.u(), icon.v(), 32, 32,
                CinematicTextures.ICON_ATLAS_SIZE, CinematicTextures.ICON_ATLAS_SIZE,
                hasBadge, sortOrder);
    }
}
