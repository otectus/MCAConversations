package dev.otectus.mcaconversations.client.dialogue.cinematic;

import dev.otectus.mcaconversations.api.v1.model.ActivityMicroChoice;
import dev.otectus.mcaconversations.api.v1.model.CinematicCategorySpec;
import dev.otectus.mcaconversations.api.v1.model.CinematicExtensionContext;
import dev.otectus.mcaconversations.api.v1.model.CinematicHeaderActionSpec;
import dev.otectus.mcaconversations.api.v1.model.CinematicNotificationSpec;
import dev.otectus.mcaconversations.api.v1.model.CinematicOptionSpec;
import dev.otectus.mcaconversations.api.v1.spi.CinematicGuiExtensionSpi;
import dev.otectus.mcaconversations.api.v1.spi.SocialExtensionRegistry;
import dev.otectus.mcaconversations.client.attention.ClientAttentionState;
import dev.otectus.mcaconversations.client.dialogue.ClientChoiceState;
import dev.otectus.mcaconversations.client.dialogue.cinematic.crime.CrimeCinematicBridge;
import dev.otectus.mcaconversations.client.dialogue.cinematic.quests.QuestCinematicBridge;
import dev.otectus.mcaconversations.client.dialogue.emotion.EmotionMarkupParser;
import dev.otectus.mcaconversations.network.AttentionEntry;
import dev.otectus.mcaconversations.network.SocialActivityHudS2CPacket;
import dev.otectus.mcaconversations.network.SocialJournalSyncS2CPacket;
import dev.otectus.mcaconversations.social.activity.SocialActivityOrchestrator;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Pure, testable presentation model assembling the CINEMATIC sidebar categories, option rows,
 * visual availability states, live Quests/Crime lists, and ecosystem extension contributions.
 */
public final class CinematicMenuModel {

    public static final String CAT_CONVERSATIONS = "conversations";
    public static final String CAT_ACTIONS = "actions";
    public static final String CAT_WORK = "work";
    public static final String CAT_RELATIONSHIPS = "relationships";
    public static final String CAT_ACTIVITIES = "activities";
    public static final String CAT_QUESTS = EcosystemWidgetHarvester.CAT_QUESTS;
    public static final String CAT_CRIME = EcosystemWidgetHarvester.CAT_CRIME;
    public static final String CAT_KINGDOMS = EcosystemWidgetHarvester.CAT_KINGDOMS;

    public enum OptionState {
        AVAILABLE,
        DISABLED,
        NEWLY_UNLOCKED,
        ACTIVE
    }

    public enum BadgeKind {
        NONE,
        NEW_CYAN,
        ACTIVE_GOLD,
        READY_GOLD,
        CRIME_CRIMSON,
        CONTEXT_AMBER,
        LAW_TEAL
    }

    /** Option id prefix of a running activity's choices; the rest is the displayed step and choice id. */
    public static final String ACTIVITY_CHOICE_PREFIX = "act:choice:";
    public static final String ACTIVITY_STOP_ID = "act:stop";

    public enum ActionKind {
        DIALOGUE_CHOICE,
        MCA_DIALOGUE_ANSWER,
        START_TALK,
        MCA_BUTTON,
        HARVESTED_WIDGET,
        RELABELED_TRADE,
        OPEN_FAMILY_TREE,
        OPEN_SOCIAL_JOURNAL,
        INVITATION_ACCEPT,
        INVITATION_DECLINE,
        ACTIVITY_BEGIN,
        ACTIVITY_CHOICE,
        ACTIVITY_CANCEL,
        SPI_OPTION,
        CUSTOM_CALLBACK,
        LAPSE_RETURN,
        LAPSE_CLOSE
    }

    public record CategoryEntry(
            String id,
            Component label,
            CinematicTextures.Icon fallbackIcon,
            ResourceLocation customIconTexture,
            int customU,
            int customV,
            int customW,
            int customH,
            int texW,
            int texH,
            boolean hasNewBadge,
            int sortOrder) {
    }

    public record OptionEntry(
            String id,
            String categoryId,
            Component label,
            Component disabledReason,
            CinematicTextures.Icon fallbackIcon,
            Optional<ItemStack> iconStack,
            ResourceLocation customIconTexture,
            int customU,
            int customV,
            int customW,
            int customH,
            int texW,
            int texH,
            OptionState state,
            boolean informational,
            String badgeText,
            BadgeKind badgeKind,
            List<Component> tooltipLines,
            ActionKind actionKind,
            int dialogueIndex,
            int shortcutNumber,
            String mcaLayout,
            String mcaButtonId,
            Object rawMcaButton,
            EcosystemWidgetHarvester.HarvestedWidget harvestedWidget,
            Runnable customAction,
            UUID invitationId,
            ResourceLocation spiExtensionId,
            ResourceLocation spiOptionId,
            int sortOrder) {

        public OptionEntry {
            iconStack = iconStack == null ? Optional.empty() : iconStack;
            customW = customW <= 0 ? 16 : customW;
            customH = customH <= 0 ? 16 : customH;
            badgeText = badgeText == null ? "" : badgeText;
            badgeKind = badgeKind == null ? BadgeKind.NONE : badgeKind;
            tooltipLines = tooltipLines == null ? List.of() : List.of(tooltipLines.toArray(Component[]::new));
        }

        public OptionEntry(
                String id, String categoryId, Component label, Component disabledReason,
                CinematicTextures.Icon fallbackIcon, Optional<ItemStack> iconStack,
                ResourceLocation customIconTexture, int customU, int customV, int texW, int texH,
                OptionState state, boolean informational, String badgeText, BadgeKind badgeKind,
                List<Component> tooltipLines, ActionKind actionKind, int dialogueIndex, int shortcutNumber,
                String mcaLayout, String mcaButtonId, Object rawMcaButton,
                EcosystemWidgetHarvester.HarvestedWidget harvestedWidget, Runnable customAction,
                UUID invitationId, ResourceLocation spiExtensionId, ResourceLocation spiOptionId,
                int sortOrder) {
            this(id, categoryId, label, disabledReason, fallbackIcon, iconStack,
                    customIconTexture, customU, customV, 16, 16, texW, texH,
                    state, informational, badgeText, badgeKind, tooltipLines,
                    actionKind, dialogueIndex, shortcutNumber, mcaLayout, mcaButtonId, rawMcaButton,
                    harvestedWidget, customAction, invitationId, spiExtensionId, spiOptionId, sortOrder);
        }

        public boolean enabled() {
            return state != OptionState.DISABLED && state != OptionState.ACTIVE;
        }
    }

    public record HeaderExtensionEntry(
            ResourceLocation extensionId,
            CinematicHeaderActionSpec spec) {
    }

    public record Snapshot(
            List<CategoryEntry> categories,
            Map<String, List<OptionEntry>> optionsByCategory,
            List<HeaderExtensionEntry> headerActions,
            List<CinematicNotificationSpec> notifications,
            Component breadcrumb,
            boolean hasBackInDialogue,
            int backDialogueIndex) {

        public List<OptionEntry> optionsFor(String categoryId) {
            List<OptionEntry> list = optionsByCategory.get(categoryId);
            return list == null ? List.of() : list;
        }
    }

    public record Input(
            UUID villagerId,
            UUID canonicalVillagerId,
            Component villagerName,
            String activeLayout,
            String activeQuestionId,
            List<String> mcaDialogAnswers,
            ClientChoiceState.ClientChoiceOffer offer,
            ClientChoiceState.Lapse lapse,
            Set<String> constraints,
            String currentJob,
            String moveState,
            List<McaClientScreenBridge.McaButtonSpec> mainButtons,
            List<McaClientScreenBridge.McaButtonSpec> interactButtons,
            List<McaClientScreenBridge.McaButtonSpec> workButtons,
            List<McaClientScreenBridge.McaButtonSpec> locationButtons,
            List<McaClientScreenBridge.McaButtonSpec> professionButtons,
            List<McaClientScreenBridge.McaButtonSpec> activeLayoutButtons,
            Runnable returnToMainLayout,
            EcosystemWidgetHarvester harvester,
            SocialJournalSyncS2CPacket socialSync,
            SocialActivityHudS2CPacket activeActivity,
            boolean groupActive,
            boolean socialJournalEnabled,
            QuestCinematicBridge.Snapshot questSnapshot,
            boolean questsModLoaded,
            boolean hasReadyQuestBadge,
            CrimeCinematicBridge.Snapshot crimeSnapshot,
            boolean crimeModLoaded,
            java.util.function.Function<String, Component> previewAnswerResolver,
            dev.otectus.mcaconversations.client.townstead.TalkOwnershipCoordinator.TalkUiState talkUiState) {

        public Input {
            talkUiState = talkUiState == null
                    ? dev.otectus.mcaconversations.client.townstead.TalkOwnershipCoordinator.TalkUiState.IDLE
                    : talkUiState;
        }

        public boolean matchesSpeaker(UUID actorId) {
            return actorId != null && (actorId.equals(villagerId) || actorId.equals(canonicalVillagerId));
        }

        /** Backward-compatible 29-arg constructor preserved for callers without explicit canonicalVillagerId. */
        public Input(
                UUID villagerId,
                Component villagerName,
                String activeLayout,
                String activeQuestionId,
                List<String> mcaDialogAnswers,
                ClientChoiceState.ClientChoiceOffer offer,
                ClientChoiceState.Lapse lapse,
                Set<String> constraints,
                String currentJob,
                String moveState,
                List<McaClientScreenBridge.McaButtonSpec> mainButtons,
                List<McaClientScreenBridge.McaButtonSpec> interactButtons,
                List<McaClientScreenBridge.McaButtonSpec> workButtons,
                List<McaClientScreenBridge.McaButtonSpec> locationButtons,
                List<McaClientScreenBridge.McaButtonSpec> professionButtons,
                List<McaClientScreenBridge.McaButtonSpec> activeLayoutButtons,
                Runnable returnToMainLayout,
                EcosystemWidgetHarvester harvester,
                SocialJournalSyncS2CPacket socialSync,
                SocialActivityHudS2CPacket activeActivity,
                boolean groupActive,
                boolean socialJournalEnabled,
                QuestCinematicBridge.Snapshot questSnapshot,
                boolean questsModLoaded,
                boolean hasReadyQuestBadge,
                CrimeCinematicBridge.Snapshot crimeSnapshot,
                boolean crimeModLoaded,
                java.util.function.Function<String, Component> previewAnswerResolver,
                dev.otectus.mcaconversations.client.townstead.TalkOwnershipCoordinator.TalkUiState talkUiState) {
            this(villagerId, null, villagerName, activeLayout, activeQuestionId, mcaDialogAnswers,
                    offer, lapse, constraints, currentJob, moveState,
                    mainButtons, interactButtons, workButtons, locationButtons, professionButtons,
                    activeLayoutButtons, returnToMainLayout,
                    harvester, socialSync, activeActivity, groupActive, socialJournalEnabled,
                    questSnapshot, questsModLoaded, hasReadyQuestBadge, crimeSnapshot, crimeModLoaded,
                    previewAnswerResolver, talkUiState);
        }

        /** Backward-compatible 28-arg constructor preserved for callers and tests without explicit talkUiState. */
        public Input(
                UUID villagerId,
                Component villagerName,
                String activeLayout,
                String activeQuestionId,
                List<String> mcaDialogAnswers,
                ClientChoiceState.ClientChoiceOffer offer,
                ClientChoiceState.Lapse lapse,
                Set<String> constraints,
                String currentJob,
                String moveState,
                List<McaClientScreenBridge.McaButtonSpec> mainButtons,
                List<McaClientScreenBridge.McaButtonSpec> interactButtons,
                List<McaClientScreenBridge.McaButtonSpec> workButtons,
                List<McaClientScreenBridge.McaButtonSpec> locationButtons,
                List<McaClientScreenBridge.McaButtonSpec> professionButtons,
                List<McaClientScreenBridge.McaButtonSpec> activeLayoutButtons,
                Runnable returnToMainLayout,
                EcosystemWidgetHarvester harvester,
                SocialJournalSyncS2CPacket socialSync,
                SocialActivityHudS2CPacket activeActivity,
                boolean groupActive,
                boolean socialJournalEnabled,
                QuestCinematicBridge.Snapshot questSnapshot,
                boolean questsModLoaded,
                boolean hasReadyQuestBadge,
                CrimeCinematicBridge.Snapshot crimeSnapshot,
                boolean crimeModLoaded,
                java.util.function.Function<String, Component> previewAnswerResolver) {
            this(villagerId, villagerName, activeLayout, activeQuestionId, mcaDialogAnswers,
                    offer, lapse, constraints, currentJob, moveState,
                    mainButtons, interactButtons, workButtons, locationButtons, professionButtons,
                    activeLayoutButtons, returnToMainLayout,
                    harvester, socialSync, activeActivity, groupActive, socialJournalEnabled,
                    questSnapshot, questsModLoaded, hasReadyQuestBadge, crimeSnapshot, crimeModLoaded,
                    previewAnswerResolver,
                    dev.otectus.mcaconversations.client.townstead.TalkOwnershipCoordinator.TalkUiState.IDLE);
        }

        /** Backward-compatible 27-arg constructor preserved for callers and tests without activeLayoutButtons. */
        public Input(
                UUID villagerId,
                Component villagerName,
                String activeLayout,
                String activeQuestionId,
                List<String> mcaDialogAnswers,
                ClientChoiceState.ClientChoiceOffer offer,
                ClientChoiceState.Lapse lapse,
                Set<String> constraints,
                String currentJob,
                String moveState,
                List<McaClientScreenBridge.McaButtonSpec> mainButtons,
                List<McaClientScreenBridge.McaButtonSpec> interactButtons,
                List<McaClientScreenBridge.McaButtonSpec> workButtons,
                List<McaClientScreenBridge.McaButtonSpec> locationButtons,
                List<McaClientScreenBridge.McaButtonSpec> professionButtons,
                Runnable returnToMainLayout,
                EcosystemWidgetHarvester harvester,
                SocialJournalSyncS2CPacket socialSync,
                SocialActivityHudS2CPacket activeActivity,
                boolean groupActive,
                boolean socialJournalEnabled,
                QuestCinematicBridge.Snapshot questSnapshot,
                boolean questsModLoaded,
                boolean hasReadyQuestBadge,
                CrimeCinematicBridge.Snapshot crimeSnapshot,
                boolean crimeModLoaded,
                java.util.function.Function<String, Component> previewAnswerResolver) {
            this(villagerId, villagerName, activeLayout, activeQuestionId, mcaDialogAnswers,
                    offer, lapse, constraints, currentJob, moveState,
                    mainButtons, interactButtons, workButtons, locationButtons, professionButtons,
                    List.of(), returnToMainLayout,
                    harvester, socialSync, activeActivity, groupActive, socialJournalEnabled,
                    questSnapshot, questsModLoaded, hasReadyQuestBadge, crimeSnapshot, crimeModLoaded,
                    previewAnswerResolver);
        }

        /** Backward-compatible 20-arg constructor preserved for existing callers and tests. */
        public Input(
                UUID villagerId,
                Component villagerName,
                String activeLayout,
                String activeQuestionId,
                List<String> mcaDialogAnswers,
                ClientChoiceState.ClientChoiceOffer offer,
                ClientChoiceState.Lapse lapse,
                Set<String> constraints,
                String currentJob,
                String moveState,
                List<McaClientScreenBridge.McaButtonSpec> mainButtons,
                List<McaClientScreenBridge.McaButtonSpec> interactButtons,
                List<McaClientScreenBridge.McaButtonSpec> workButtons,
                List<McaClientScreenBridge.McaButtonSpec> locationButtons,
                EcosystemWidgetHarvester harvester,
                SocialJournalSyncS2CPacket socialSync,
                SocialActivityHudS2CPacket activeActivity,
                boolean groupActive,
                boolean socialJournalEnabled,
                java.util.function.Function<String, Component> previewAnswerResolver) {
            this(villagerId, villagerName, activeLayout, activeQuestionId, mcaDialogAnswers,
                    offer, lapse, constraints, currentJob, moveState,
                    mainButtons, interactButtons, workButtons, locationButtons,
                    List.of(), List.of(), null,
                    harvester, socialSync, activeActivity, groupActive, socialJournalEnabled,
                    null, false, false, null, false, previewAnswerResolver);
        }
    }

    private CinematicMenuModel() {
    }

    public static Snapshot build(Input in) {
        Map<String, List<OptionEntry>> byCategory = new LinkedHashMap<>();
        byCategory.put(CAT_CONVERSATIONS, new ArrayList<>());
        byCategory.put(CAT_ACTIONS, new ArrayList<>());
        byCategory.put(CAT_WORK, new ArrayList<>());
        byCategory.put(CAT_RELATIONSHIPS, new ArrayList<>());
        byCategory.put(CAT_ACTIVITIES, new ArrayList<>());
        byCategory.put(CAT_QUESTS, new ArrayList<>());
        byCategory.put(CAT_CRIME, new ArrayList<>());
        byCategory.put(CAT_KINGDOMS, new ArrayList<>());

        AttentionEntry attention = in.villagerId() == null ? null
                : ClientAttentionState.entry(in.villagerId()).orElse(null);

        // 1. Conversations category
        Component breadcrumb = null;
        boolean hasBackInDialogue = false;
        int backDialogueIndex = -1;

        List<OptionEntry> convOptions = byCategory.get(CAT_CONVERSATIONS);
        if (in.lapse() != null) {
            convOptions.add(simpleAction(
                    "lapse",
                    CAT_CONVERSATIONS,
                    in.lapse().backToTopics()
                            ? Component.translatable("gui.mcaconversations.responses.back_to_topics")
                            : Component.translatable("gui.mcaconversations.responses.close"),
                    in.lapse().backToTopics() ? CinematicTextures.Icon.BACK : CinematicTextures.Icon.CONVERSATIONS,
                    OptionState.AVAILABLE,
                    "",
                    BadgeKind.NONE,
                    in.lapse().backToTopics() ? ActionKind.LAPSE_RETURN : ActionKind.LAPSE_CLOSE,
                    -1, null, 0));
        } else if (in.offer() != null && !in.offer().answerIds().isEmpty()) {
            List<String> answerIds = in.offer().answerIds();
            String qid = in.offer().questionId();
            breadcrumb = resolveBreadcrumb(qid);
            for (int i = 0; i < answerIds.size(); i++) {
                String ansId = answerIds.get(i);
                if ("back".equals(ansId)) {
                    hasBackInDialogue = true;
                    backDialogueIndex = i;
                }
                Component label;
                if (in.previewAnswerResolver() != null) {
                    label = in.previewAnswerResolver().apply(ansId);
                } else if ("conversations".equals(qid) && "attention".equals(ansId) && attention != null) {
                    label = Component.translatable(attention.labelKey());
                } else {
                    label = cleanChoiceLabel(Component.translatable("dialogue." + qid + "." + ansId));
                }
                CinematicTextures.Icon icon = "conversations".equals(qid) && "attention".equals(ansId) && attention != null
                        ? iconForSignalCategory(attention.category())
                        : CinematicTextures.resolveForDialogueAnswer(qid, ansId);
                boolean isFreshAttention = "conversations".equals(qid) && "attention".equals(ansId)
                        && attention != null && attention.fresh();
                OptionState state = isFreshAttention ? OptionState.NEWLY_UNLOCKED : OptionState.AVAILABLE;
                String badge = isFreshAttention
                        ? Component.translatable("gui.mcaconversations.cinematic.badge.new").getString()
                        : "";
                BadgeKind badgeKind = isFreshAttention ? BadgeKind.NEW_CYAN : BadgeKind.NONE;
                convOptions.add(new OptionEntry(
                        "dlg:" + qid + ":" + ansId + ":" + i,
                        CAT_CONVERSATIONS,
                        label,
                        null,
                        icon, Optional.empty(),
                        null, 0, 0, 16, 16,
                        state, false,
                        badge, badgeKind, List.of(),
                        ActionKind.DIALOGUE_CHOICE,
                        i, 0, "", ansId, null, null, null, null, null, null,
                        i));
            }
        } else if (in.mcaDialogAnswers() != null && !in.mcaDialogAnswers().isEmpty()
                && in.activeQuestionId() != null && !in.activeQuestionId().isBlank()) {
            String qid = in.activeQuestionId();
            breadcrumb = resolveBreadcrumb(qid);
            for (int i = 0; i < in.mcaDialogAnswers().size(); i++) {
                String ansId = in.mcaDialogAnswers().get(i);
                if ("back".equals(ansId)) {
                    hasBackInDialogue = true;
                    backDialogueIndex = i;
                }
                Component label = in.previewAnswerResolver() != null
                        ? cleanChoiceLabel(in.previewAnswerResolver().apply(ansId))
                        : cleanChoiceLabel(Component.translatable("dialogue." + qid + "." + ansId));
                CinematicTextures.Icon icon = CinematicTextures.resolveForDialogueAnswer(qid, ansId);
                convOptions.add(new OptionEntry(
                        "mca_dlg:" + qid + ":" + ansId + ":" + i,
                        CAT_CONVERSATIONS,
                        label,
                        null,
                        icon, Optional.empty(),
                        null, 0, 0, 16, 16,
                        OptionState.AVAILABLE, false,
                        "", BadgeKind.NONE, List.of(),
                        ActionKind.MCA_DIALOGUE_ANSWER,
                        i, 0, "", ansId, null, null, null, null, null, null,
                        i));
            }
        } else {
            addTalkRows(convOptions, in.talkUiState());
        }

        // 2. Actions category (Sub-layouts like Professions/Townstead More OR deduplicated MCA main + interact + locations)
        List<OptionEntry> actionOptions = byCategory.get(CAT_ACTIONS);
        int actionOrder = 0;
        String activeLayout = in.activeLayout() == null ? "main" : in.activeLayout();
        boolean isCoreLayout = activeLayout.isBlank()
                || "main".equals(activeLayout)
                || "interact".equals(activeLayout)
                || "locations".equals(activeLayout)
                || "work".equals(activeLayout)
                || "dialogue".equals(activeLayout)
                || "dialogue_tree".equals(activeLayout);
        List<McaClientScreenBridge.McaButtonSpec> subLayoutButtons = "professions".equals(activeLayout)
                ? in.professionButtons()
                : (!isCoreLayout ? in.activeLayoutButtons() : List.of());
        if (!isCoreLayout && subLayoutButtons != null && !subLayoutButtons.isEmpty()) {
            actionOptions.add(simpleAction(
                    activeLayout + ":back",
                    CAT_ACTIONS,
                    Component.translatable("gui.mcaconversations.utility.back"),
                    CinematicTextures.Icon.BACK,
                    OptionState.AVAILABLE,
                    "",
                    BadgeKind.NONE,
                    ActionKind.CUSTOM_CALLBACK,
                    -1,
                    in.returnToMainLayout(),
                    actionOrder++));
            for (McaClientScreenBridge.McaButtonSpec btn : deduplicateButtons(subLayoutButtons)) {
                if ("gui.button.backarrow".equals(btn.identifier())) {
                    continue;
                }
                actionOptions.add(fromMcaButton(activeLayout, btn, CAT_ACTIONS, OptionState.AVAILABLE, "", actionOrder++));
            }
        } else {
            if (in.mainButtons() != null) {
                for (McaClientScreenBridge.McaButtonSpec btn : deduplicateButtons(in.mainButtons())) {
                    String id = btn.identifier();
                    if ("gui.button.talk".equals(id) || "gui.button.interact".equals(id)
                            || "gui.button.work".equals(id) || "gui.button.familyTree".equals(id)
                            || "gui.button.backarrow".equals(id)) {
                        continue;
                    }
                    if ("gui.button.trade".equals(id) && in.harvester() != null
                            && in.harvester().relabeledTradeLabel() != null) {
                        actionOptions.add(new OptionEntry(
                                "mca:main:" + id + ":" + actionOrder,
                                CAT_ACTIONS,
                                in.harvester().relabeledTradeLabel(),
                                null,
                                CinematicTextures.Icon.TRADE, Optional.empty(),
                                null, 0, 0, 16, 16,
                                btn.validForConstraints() ? OptionState.AVAILABLE : OptionState.DISABLED,
                                false,
                                "", BadgeKind.NONE, List.of(),
                                ActionKind.RELABELED_TRADE,
                                -1, 0, "main", id, btn.rawButton(), null, null, null, null, null,
                                actionOrder++));
                        continue;
                    }
                    actionOptions.add(fromMcaButton("main", btn, CAT_ACTIONS, OptionState.AVAILABLE, "", actionOrder++));
                }
            }
            if (in.interactButtons() != null) {
                for (McaClientScreenBridge.McaButtonSpec btn : deduplicateButtons(in.interactButtons())) {
                    String id = btn.identifier();
                    if ("gui.button.backarrow".equals(id) || "gui.button.locations".equals(id)) {
                        continue;
                    }
                    actionOptions.add(fromMcaButton("interact", btn, CAT_ACTIONS, OptionState.AVAILABLE, "", actionOrder++));
                }
            }
            if (in.locationButtons() != null) {
                for (McaClientScreenBridge.McaButtonSpec btn : deduplicateButtons(in.locationButtons())) {
                    if ("gui.button.backarrow".equals(btn.identifier())) {
                        continue;
                    }
                    actionOptions.add(fromMcaButton("locations", btn, CAT_ACTIONS, OptionState.AVAILABLE, "", actionOrder++));
                }
            }
            // Townstead stories stay on Townstead's own screen: a villager with one is never on a
            // generic route. The one link offered here is an ordinary on-duty Scribe's Career Tree,
            // and only while the server's route grant for this villager says so.
            if (dev.otectus.mcaconversations.client.townstead.TownsteadSpecialActionsClient
                    .careerLinkGranted(in.villagerId())) {
                int careerEntityId = dev.otectus.mcaconversations.client.townstead.TownsteadSpecialActionsClient
                        .confirmedEntityId(in.villagerId());
                actionOptions.add(simpleAction(
                        "townstead:career_tree",
                        CAT_ACTIONS,
                        Component.translatable("gui.mcaconversations.townstead.career_tree"),
                        CinematicTextures.Icon.TOWNSTEAD_LANTERN,
                        OptionState.AVAILABLE,
                        "",
                        BadgeKind.NONE,
                        ActionKind.CUSTOM_CALLBACK,
                        -1,
                        () -> dev.otectus.mcaconversations.client.townstead.TownsteadDialogueGuiOverride
                                .launchCareerTreeFromCurrentScreen(in.villagerId(), careerEntityId),
                        actionOrder++));
            }
        }

        // 3. Work category (visible only when villager can be assigned work)
        boolean workAllowed = false;
        if (in.mainButtons() != null) {
            for (McaClientScreenBridge.McaButtonSpec btn : in.mainButtons()) {
                if ("gui.button.work".equals(btn.identifier()) && btn.validForConstraints()) {
                    workAllowed = true;
                    break;
                }
            }
        }
        if (workAllowed && in.workButtons() != null) {
            List<OptionEntry> workOptions = byCategory.get(CAT_WORK);
            String job = in.currentJob() == null ? "" : in.currentJob().toLowerCase(Locale.ROOT);
            int workOrder = 0;
            for (McaClientScreenBridge.McaButtonSpec btn : deduplicateButtons(in.workButtons())) {
                if ("gui.button.backarrow".equals(btn.identifier())) {
                    continue;
                }
                boolean isActiveChore = isChoreButtonFor(btn.identifier(), job);
                OptionState state = isActiveChore ? OptionState.ACTIVE
                        : (btn.validForConstraints() ? OptionState.AVAILABLE : OptionState.DISABLED);
                String badge = isActiveChore
                        ? Component.translatable("gui.mcaconversations.cinematic.badge.active").getString()
                        : "";
                workOptions.add(fromMcaButton("work", btn, CAT_WORK, state, badge, workOrder++));
            }
        }

        // 4. Relationships category
        List<OptionEntry> relOptions = byCategory.get(CAT_RELATIONSHIPS);
        int relOrder = 0;
        if (in.mainButtons() != null) {
            for (McaClientScreenBridge.McaButtonSpec btn : deduplicateButtons(in.mainButtons())) {
                if ("gui.button.familyTree".equals(btn.identifier())) {
                    relOptions.add(new OptionEntry(
                            "rel:family_tree",
                            CAT_RELATIONSHIPS,
                            Component.translatable("gui.button.familyTree"),
                            null,
                            CinematicTextures.Icon.FAMILY_TREE, Optional.empty(),
                            null, 0, 0, 16, 16,
                            OptionState.AVAILABLE, false,
                            "", BadgeKind.NONE, List.of(),
                            ActionKind.OPEN_FAMILY_TREE,
                            -1, 0, "main", btn.identifier(), btn.rawButton(),
                            null, null, null, null, null, relOrder++));
                    break;
                }
            }
        }
        if (in.socialJournalEnabled()) {
            relOptions.add(new OptionEntry(
                    "rel:social_journal",
                    CAT_RELATIONSHIPS,
                    Component.translatable("mcaconversations.journal.title"),
                    null,
                    CinematicTextures.Icon.SOCIAL_JOURNAL, Optional.empty(),
                    null, 0, 0, 16, 16,
                    OptionState.AVAILABLE, false,
                    "", BadgeKind.NONE, List.of(),
                    ActionKind.OPEN_SOCIAL_JOURNAL,
                    -1, 0, "", "", null, null, null, null, null, null, relOrder++));
        }

        // 5. Activities category
        List<OptionEntry> activityOptions = byCategory.get(CAT_ACTIVITIES);
        int actOrder = 0;
        boolean hasActiveActivity = in.activeActivity() != null && in.activeActivity().activityId() != null
                && !in.activeActivity().activityId().isBlank();
        boolean activeWithSpeaker = hasActiveActivity
                && in.activeActivity().hostVillagerId().map(in::matchesSpeaker).orElse(true);
        if (activeWithSpeaker) {
            SocialActivityHudS2CPacket act = in.activeActivity();
            String activeBadge = Component.translatable("gui.mcaconversations.cinematic.badge.active").getString();
            if (act.targetSteps() > 0) {
                int currentStep = Math.min(Math.max(1, act.progressSteps() + 1), act.targetSteps());
                activeBadge = activeBadge + " " + currentStep + "/" + act.targetSteps();
            }
            activityOptions.add(new OptionEntry(
                    "act:current",
                    CAT_ACTIVITIES,
                    formatActivityLabel(act.activityId()),
                    null,
                    CinematicTextures.Icon.ACTIVITIES, Optional.empty(),
                    null, 0, 0, 16, 16,
                    OptionState.ACTIVE, false,
                    activeBadge,
                    BadgeKind.ACTIVE_GOLD, List.of(),
                    ActionKind.OPEN_SOCIAL_JOURNAL,
                    -1, 0, "", "", null, null, null, null, null, null, actOrder++));
            for (ActivityMicroChoice choice : SocialActivityOrchestrator.availableMicroChoices(
                    ResourceLocation.tryParse(act.activityId()))) {
                activityOptions.add(new OptionEntry(
                        ACTIVITY_CHOICE_PREFIX + act.progressSteps() + ":" + choice.choiceId(),
                        CAT_ACTIVITIES,
                        Component.translatable(choice.labelKey()),
                        null,
                        CinematicTextures.Icon.ACTIVITIES, Optional.empty(),
                        null, 0, 0, 16, 16,
                        OptionState.AVAILABLE, false,
                        "", BadgeKind.NONE, List.of(),
                        ActionKind.ACTIVITY_CHOICE,
                        -1, 0, "", "", null, null, null, act.sessionId(), null, null, actOrder++));
            }
            activityOptions.add(new OptionEntry(
                    ACTIVITY_STOP_ID + ":" + act.progressSteps(),
                    CAT_ACTIVITIES,
                    Component.translatable("mcaconversations.activity.button.stop"),
                    null,
                    CinematicTextures.Icon.VERB_DECLINE, Optional.empty(),
                    null, 0, 0, 16, 16,
                    OptionState.AVAILABLE, false,
                    "", BadgeKind.NONE, List.of(),
                    ActionKind.ACTIVITY_CANCEL,
                    -1, 0, "", "", null, null, null, act.sessionId(), null, null, actOrder++));
        }
        if (in.socialSync() != null && (in.villagerId() != null || in.canonicalVillagerId() != null)) {
            for (SocialJournalSyncS2CPacket.InviteEntry inv : in.socialSync().invitations()) {
                if (!in.matchesSpeaker(inv.issuerVillagerId())) {
                    continue;
                }
                if ("pending".equals(inv.stateKey()) || "postponed".equals(inv.stateKey())) {
                    Component invName = Component.translatable("mcaconversations.invitation." + inv.kindKey());
                    activityOptions.add(new OptionEntry(
                            "act:invite:accept:" + inv.invitationId(),
                            CAT_ACTIVITIES,
                            Component.translatable("mcaconversations.journal.action.accept")
                                    .append(": ").append(invName),
                            null,
                            CinematicTextures.Icon.VERB_ACCEPT, Optional.empty(),
                            null, 0, 0, 16, 16,
                            OptionState.NEWLY_UNLOCKED, false,
                            Component.translatable("gui.mcaconversations.cinematic.badge.new").getString(),
                            BadgeKind.NEW_CYAN, List.of(),
                            ActionKind.INVITATION_ACCEPT,
                            -1, 0, "", "", null, null, null, inv.invitationId(), null, null, actOrder++));
                    activityOptions.add(new OptionEntry(
                            "act:invite:decline:" + inv.invitationId(),
                            CAT_ACTIVITIES,
                            Component.translatable("mcaconversations.journal.action.decline")
                                    .append(": ").append(invName),
                            null,
                            CinematicTextures.Icon.VERB_DECLINE, Optional.empty(),
                            null, 0, 0, 16, 16,
                            OptionState.AVAILABLE, false,
                            "", BadgeKind.NONE, List.of(),
                            ActionKind.INVITATION_DECLINE,
                            -1, 0, "", "", null, null, null, inv.invitationId(), null, null, actOrder++));
                } else if ("accepted".equals(inv.stateKey()) && !hasActiveActivity) {
                    activityOptions.add(new OptionEntry(
                            "act:invite:begin:" + inv.invitationId(),
                            CAT_ACTIVITIES,
                            Component.translatable("mcaconversations.journal.action.begin")
                                    .append(": ").append(Component.translatable("mcaconversations.invitation." + inv.kindKey())),
                            null,
                            CinematicTextures.Icon.VERB_ACCEPT, Optional.empty(),
                            null, 0, 0, 16, 16,
                            OptionState.AVAILABLE, false,
                            "", BadgeKind.NONE, List.of(),
                            ActionKind.ACTIVITY_BEGIN,
                            -1, 0, "", "", null, null, null, inv.invitationId(), null, null, actOrder++));
                }
            }
        }

        // 6. Live MCA: Quests list
        boolean questsHandledByBridge = populateQuests(in, byCategory.get(CAT_QUESTS));

        // 7. Live MCA: Crime actions list
        boolean crimeHandledByBridge = populateCrime(in, byCategory.get(CAT_CRIME));

        // 8. Harvested sibling-mod widgets (skipping raw opener buttons replaced by live Quests/Crime lists)
        if (in.harvester() != null) {
            for (String cat : List.of(CAT_QUESTS, CAT_RELATIONSHIPS, CAT_CRIME, CAT_KINGDOMS, CAT_ACTIVITIES, CAT_ACTIONS)) {
                List<EcosystemWidgetHarvester.HarvestedWidget> widgets = in.harvester().widgetsForCategory(cat);
                List<OptionEntry> target = byCategory.get(cat);
                for (EcosystemWidgetHarvester.HarvestedWidget hw : widgets) {
                    if (CAT_QUESTS.equals(cat) && questsHandledByBridge && isNativeQuestLauncher(hw.key())) {
                        continue;
                    }
                    if (CAT_CRIME.equals(cat) && crimeHandledByBridge && isNativeCrimeLauncher(hw.key())) {
                        continue;
                    }
                    if (CAT_KINGDOMS.equals(cat)
                            && dev.otectus.mcaconversations.client.kingdoms.ClientDynamicAudienceState
                                    .hasActivePageFor(in.villagerId())
                            && isNativeKingdomsLauncher(hw.key())) {
                        continue;
                    }
                    target.add(new OptionEntry(
                            "hw:" + hw.key(),
                            cat,
                            hw.label(),
                            null,
                            hw.icon(), Optional.empty(),
                            null, 0, 0, 16, 16,
                            hw.enabled() ? OptionState.AVAILABLE : OptionState.DISABLED,
                            false,
                            "", BadgeKind.NONE, List.of(),
                            ActionKind.HARVESTED_WIDGET,
                            -1, 0, "", hw.key(), null, hw, null, null, null, null, target.size() + 100));
                }
            }
        }

        // 9. Public CinematicGuiExtensionSpi contributions
        CinematicExtensionContext extCtx = new CinematicExtensionContext(
                in.villagerId(),
                in.villagerName(),
                in.activeLayout(),
                in.activeQuestionId(),
                in.constraints(),
                in.offer() != null || (in.mcaDialogAnswers() != null && !in.mcaDialogAnswers().isEmpty()),
                in.groupActive());
        Map<String, CategoryEntry> customCategories = new LinkedHashMap<>();
        Map<String, Boolean> customHideWhenEmpty = new LinkedHashMap<>();
        List<HeaderExtensionEntry> headerActions = new ArrayList<>();
        List<CinematicNotificationSpec> notifications = new ArrayList<>();

        for (CinematicGuiExtensionSpi ext : SocialExtensionRegistry.instance().cinematicGuiExtensions()) {
            try {
                List<CinematicCategorySpec> cats = ext.categories(extCtx);
                if (cats != null) {
                    for (CinematicCategorySpec spec : cats) {
                        if (spec == null) {
                            continue;
                        }
                        String catId = resolveExtensionCategoryId(spec.id());
                        byCategory.computeIfAbsent(catId, k -> new ArrayList<>());
                        customCategories.putIfAbsent(catId, new CategoryEntry(
                                catId,
                                Component.translatable(spec.titleTranslationKey()),
                                CinematicTextures.Icon.ACTIVITIES,
                                spec.iconTexture(),
                                spec.iconU(), spec.iconV(), spec.iconWidth(), spec.iconHeight(),
                                spec.textureWidth(), spec.textureHeight(),
                                spec.hasBadge(),
                                spec.sortOrder()));
                        customHideWhenEmpty.putIfAbsent(catId, spec.hideWhenEmpty());
                    }
                }
                List<CinematicOptionSpec> opts = ext.options(extCtx);
                if (opts != null) {
                    for (CinematicOptionSpec spec : opts) {
                        if (spec == null) {
                            continue;
                        }
                        String catId = resolveExtensionCategoryId(spec.categoryId());
                        List<OptionEntry> target = byCategory.computeIfAbsent(catId, k -> new ArrayList<>());
                        OptionState st = !spec.enabled() ? OptionState.DISABLED
                                : (spec.newlyUnlocked() ? OptionState.NEWLY_UNLOCKED : OptionState.AVAILABLE);
                        BadgeKind bk = st == OptionState.NEWLY_UNLOCKED ? BadgeKind.NEW_CYAN
                                : (spec.highlighted() ? BadgeKind.READY_GOLD
                                : (!spec.badgeText().isBlank() ? BadgeKind.CONTEXT_AMBER : BadgeKind.NONE));
                        List<Component> tips = new ArrayList<>();
                        if (spec.subtitle() != null && !spec.subtitle().getString().isBlank()) {
                            tips.add(spec.subtitle().copy().withStyle(ChatFormatting.GRAY));
                        }
                        if (!spec.enabled() && spec.disabledReason() != null && !spec.disabledReason().getString().isBlank()) {
                            tips.add(spec.disabledReason().copy().withStyle(ChatFormatting.RED));
                        }
                        target.add(new OptionEntry(
                                "spi:" + ext.id() + ":" + spec.id(),
                                catId,
                                spec.label(),
                                spec.disabledReason(),
                                CinematicTextures.Icon.ACTIVITIES, Optional.empty(),
                                spec.iconTexture(),
                                spec.iconU(), spec.iconV(),
                                spec.iconWidth(), spec.iconHeight(),
                                spec.textureWidth(), spec.textureHeight(),
                                st, false,
                                spec.badgeText(), bk, tips,
                                ActionKind.SPI_OPTION,
                                -1, 0, "", "", null, null, null, null,
                                ext.id(), spec.id(),
                                spec.sortOrder()));
                    }
                }
                List<CinematicHeaderActionSpec> hdrs = ext.headerActions(extCtx);
                if (hdrs != null) {
                    for (CinematicHeaderActionSpec hdr : hdrs) {
                        if (hdr != null) {
                            headerActions.add(new HeaderExtensionEntry(ext.id(), hdr));
                        }
                    }
                }
                List<CinematicNotificationSpec> notifs = ext.notifications(extCtx);
                if (notifs != null) {
                    for (CinematicNotificationSpec n : notifs) {
                        if (n != null) {
                            notifications.add(n);
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
        }

        // 10. Sort options & assign 1-9 shortcuts to actionable entries across every category
        Map<String, List<OptionEntry>> immutableMap = new LinkedHashMap<>();
        for (Map.Entry<String, List<OptionEntry>> entry : byCategory.entrySet()) {
            List<OptionEntry> opts = entry.getValue();
            if (!CAT_CONVERSATIONS.equals(entry.getKey())) {
                opts.sort(Comparator.comparingInt(OptionEntry::sortOrder));
            }
            immutableMap.put(entry.getKey(), assignShortcuts(opts));
        }

        // 11. Build ordered category sidebar
        List<CategoryEntry> categories = new ArrayList<>();
        boolean convHasNew = immutableMap.get(CAT_CONVERSATIONS).stream()
                .anyMatch(o -> o.state() == OptionState.NEWLY_UNLOCKED);
        addBuiltInCategory(categories, CAT_CONVERSATIONS, "gui.mcaconversations.cinematic.cat.conversations",
                CinematicTextures.Icon.CONVERSATIONS, convHasNew, 10, false, immutableMap);
        addBuiltInCategory(categories, CAT_ACTIONS, "gui.mcaconversations.cinematic.cat.actions",
                CinematicTextures.Icon.ACTIONS, false, 20, true, immutableMap);
        addBuiltInCategory(categories, CAT_WORK, "gui.mcaconversations.cinematic.cat.work",
                CinematicTextures.Icon.WORK, false, 30, true, immutableMap);
        addBuiltInCategory(categories, CAT_RELATIONSHIPS, "gui.mcaconversations.cinematic.cat.relationships",
                CinematicTextures.Icon.RELATIONSHIPS, false, 40, false, immutableMap);
        boolean actHasNew = immutableMap.get(CAT_ACTIVITIES).stream()
                .anyMatch(o -> o.state() == OptionState.NEWLY_UNLOCKED);
        addBuiltInCategory(categories, CAT_ACTIVITIES, "gui.mcaconversations.cinematic.cat.activities",
                CinematicTextures.Icon.ACTIVITIES, actHasNew, 50, true, immutableMap);
        boolean questHasNew = in.hasReadyQuestBadge() || immutableMap.get(CAT_QUESTS).stream()
                .anyMatch(o -> o.state() == OptionState.NEWLY_UNLOCKED);
        boolean showQuestsCategory = in.questsModLoaded() || questsHandledByBridge
                || !immutableMap.get(CAT_QUESTS).isEmpty();
        addBuiltInCategory(categories, CAT_QUESTS, "gui.mcaconversations.cinematic.cat.quests",
                CinematicTextures.Icon.QUESTS, questHasNew, 60, !showQuestsCategory, immutableMap);
        boolean showCrimeCategory = in.crimeModLoaded() || crimeHandledByBridge
                || !immutableMap.get(CAT_CRIME).isEmpty();
        addBuiltInCategory(categories, CAT_CRIME, "gui.mcaconversations.cinematic.cat.crime",
                CinematicTextures.Icon.CRIME, false, 70, !showCrimeCategory, immutableMap);
        addBuiltInCategory(categories, CAT_KINGDOMS, "gui.mcaconversations.cinematic.cat.kingdoms",
                CinematicTextures.Icon.STANDING, false, 80, true, immutableMap);

        for (CategoryEntry custom : customCategories.values()) {
            List<OptionEntry> list = immutableMap.get(custom.id());
            boolean hideWhenEmpty = Boolean.TRUE.equals(customHideWhenEmpty.getOrDefault(custom.id(), Boolean.TRUE));
            if (list != null && (!list.isEmpty() || !hideWhenEmpty)) {
                boolean customHasNew = custom.hasNewBadge() || list.stream()
                        .anyMatch(o -> o.state() == OptionState.NEWLY_UNLOCKED);
                categories.add(new CategoryEntry(
                        custom.id(), custom.label(), custom.fallbackIcon(), custom.customIconTexture(),
                        custom.customU(), custom.customV(), custom.customW(), custom.customH(),
                        custom.texW(), custom.texH(), customHasNew, custom.sortOrder()));
            }
        }
        categories.sort(Comparator.comparingInt(CategoryEntry::sortOrder));
        headerActions.sort(Comparator.comparingInt(h -> h.spec().sortOrder()));

        return new Snapshot(
                List.copyOf(categories),
                Map.copyOf(immutableMap),
                List.copyOf(headerActions),
                List.copyOf(notifications),
                breadcrumb,
                hasBackInDialogue,
                backDialogueIndex);
    }

    private static boolean populateQuests(Input in, List<OptionEntry> out) {
        QuestCinematicBridge.Snapshot qSnap = in.questSnapshot();
        if (qSnap == null) {
            if (in.questsModLoaded()) {
                out.add(informationalRow("quests:loading", CAT_QUESTS,
                        Component.translatable("gui.mcaconversations.cinematic.quests.loading"),
                        CinematicTextures.Icon.QUESTS, 0));
                return true;
            }
            return false;
        }
        return switch (qSnap.state()) {
            case READY -> {
                int idx = 0;
                for (QuestCinematicBridge.Row row : qSnap.rows()) {
                    OptionState st = row.ready() ? OptionState.NEWLY_UNLOCKED
                            : (row.enabled() ? OptionState.AVAILABLE : OptionState.DISABLED);
                    String badge = "";
                    BadgeKind bk = BadgeKind.NONE;
                    if (row.ready()) {
                        badge = Component.translatable("gui.mcaconversations.cinematic.badge.ready").getString();
                        bk = BadgeKind.READY_GOLD;
                    } else if (row.inProgress()) {
                        badge = Component.translatable("gui.mcaconversations.cinematic.badge.active").getString();
                        bk = BadgeKind.ACTIVE_GOLD;
                    } else if (!row.difficulty().isBlank()) {
                        badge = capitalizeWord(row.difficulty());
                        bk = BadgeKind.CONTEXT_AMBER;
                    }
                    List<Component> tooltip = new ArrayList<>();
                    tooltip.add(row.label().copy().withStyle(ChatFormatting.GOLD));
                    row.chainLabel().ifPresent(ch -> tooltip.add(ch.copy().withStyle(ChatFormatting.AQUA)));
                    row.subtitle().ifPresent(sub -> tooltip.add(sub.copy().withStyle(ChatFormatting.GRAY)));
                    for (Component obj : row.objectiveLines()) {
                        tooltip.add(Component.literal("  • ").append(obj).withStyle(ChatFormatting.WHITE));
                    }
                    CinematicTextures.Icon icon = CinematicOptionArt.resolveQuestIcon(
                            row.status(), row.id() + " " + row.label().getString());
                    out.add(new OptionEntry(
                            "quest:" + row.id(),
                            CAT_QUESTS,
                            row.label(),
                            row.enabled() ? null : row.subtitle().orElse(null),
                            icon, row.icon(),
                            null, 0, 0, 16, 16,
                            st, !row.enabled(),
                            badge, bk, tooltip,
                            ActionKind.CUSTOM_CALLBACK,
                            -1, 0, "", row.id(), null, null, row.click(),
                            null, null, null, idx++));
                }
                yield true;
            }
            case EMPTY -> {
                out.add(informationalRow("quests:empty", CAT_QUESTS,
                        Component.translatable("gui.mcaconversations.cinematic.quests.empty"),
                        CinematicTextures.Icon.QUESTS, 0));
                yield true;
            }
            case LOADING, IDLE -> {
                if (!in.questsModLoaded() && qSnap.state() == QuestCinematicBridge.State.IDLE) {
                    yield false;
                }
                out.add(informationalRow("quests:loading", CAT_QUESTS,
                        Component.translatable("gui.mcaconversations.cinematic.quests.loading"),
                        CinematicTextures.Icon.QUESTS, 0));
                yield true;
            }
            case ERROR, UNAVAILABLE -> false;
        };
    }

    private static boolean populateCrime(Input in, List<OptionEntry> out) {
        CrimeCinematicBridge.Snapshot cSnap = in.crimeSnapshot();
        if (cSnap == null) {
            if (in.crimeModLoaded()) {
                out.add(informationalRow("crime:loading", CAT_CRIME,
                        Component.translatable("gui.mcaconversations.cinematic.crime.loading"),
                        CinematicTextures.Icon.CRIME, 0));
                return true;
            }
            return false;
        }
        return switch (cSnap.state()) {
            case READY -> {
                int idx = 0;
                for (CrimeCinematicBridge.Row row : cSnap.rows()) {
                    OptionState st = row.enabled() ? OptionState.AVAILABLE : OptionState.DISABLED;
                    BadgeKind bk = switch (row.legalityName().toUpperCase(Locale.ROOT)) {
                        case "CRIMINAL" -> BadgeKind.CRIME_CRIMSON;
                        case "LAWFUL" -> BadgeKind.LAW_TEAL;
                        default -> BadgeKind.CONTEXT_AMBER;
                    };
                    String badge = "";
                    if (row.enabled()) {
                        badge = row.legalityLabelKey().isBlank()
                                ? fallbackLegalityComponent(row.legalityName()).getString()
                                : Component.translatable(row.legalityLabelKey()).getString();
                    }
                    List<Component> tooltip = new ArrayList<>();
                    tooltip.add(row.label().copy().withStyle(ChatFormatting.GOLD));
                    row.description().ifPresent(desc ->
                            tooltip.add(desc.copy().withStyle(ChatFormatting.GRAY)));
                    Component legalityComp = row.legalityLabelKey().isBlank()
                            ? fallbackLegalityComponent(row.legalityName())
                            : Component.translatable(row.legalityLabelKey());
                    int rgb = row.legalityRgb() & 0x00FFFFFF;
                    tooltip.add(legalityComp.copy().withStyle(s -> s.withColor(rgb)));
                    for (String req : row.requirementKeys()) {
                        tooltip.add(Component.literal("- ").append(Component.translatable(req))
                                .withStyle(ChatFormatting.AQUA));
                    }
                    row.disabledReason().ifPresent(reason ->
                            tooltip.add(reason.copy().withStyle(ChatFormatting.RED)));

                    String actionPath = row.id() != null ? row.id().getPath() : row.label().getString();
                    CinematicTextures.Icon icon = CinematicOptionArt.resolveCrimeIcon(actionPath, row.categoryName());
                    out.add(new OptionEntry(
                            "crime:" + row.id(),
                            CAT_CRIME,
                            row.label(),
                            row.disabledReason().orElse(null),
                            icon, Optional.empty(),
                            null, 0, 0, 16, 16,
                            st, false,
                            badge, bk, tooltip,
                            ActionKind.CUSTOM_CALLBACK,
                            -1, 0, "", actionPath, null, null, row.click(),
                            null, null, null, idx++));
                }
                yield true;
            }
            case EMPTY -> {
                out.add(informationalRow("crime:empty", CAT_CRIME,
                        Component.translatable("gui.mcaconversations.cinematic.crime.empty"),
                        CinematicTextures.Icon.CRIME, 0));
                yield true;
            }
            case LOADING, IDLE -> {
                if (!in.crimeModLoaded() && cSnap.state() == CrimeCinematicBridge.State.IDLE) {
                    yield false;
                }
                out.add(informationalRow("crime:loading", CAT_CRIME,
                        Component.translatable("gui.mcaconversations.cinematic.crime.loading"),
                        CinematicTextures.Icon.CRIME, 0));
                yield true;
            }
            case ERROR, UNAVAILABLE -> false;
        };
    }

    private static Component fallbackLegalityComponent(String legalityName) {
        return switch (legalityName.toUpperCase(Locale.ROOT)) {
            case "CRIMINAL" -> Component.translatable("gui.mcaconversations.cinematic.crime.legality.criminal");
            case "LAWFUL" -> Component.translatable("gui.mcaconversations.cinematic.crime.legality.lawful");
            default -> Component.translatable("gui.mcaconversations.cinematic.crime.legality.contextual");
        };
    }

    private static List<OptionEntry> assignShortcuts(List<OptionEntry> opts) {
        List<OptionEntry> out = new ArrayList<>(opts.size());
        int nextNum = 1;
        for (OptionEntry o : opts) {
            if (o.enabled() && nextNum <= 9) {
                out.add(new OptionEntry(
                        o.id(), o.categoryId(), o.label(), o.disabledReason(),
                        o.fallbackIcon(), o.iconStack(),
                        o.customIconTexture(), o.customU(), o.customV(), o.customW(), o.customH(), o.texW(), o.texH(),
                        o.state(), o.informational(), o.badgeText(), o.badgeKind(), o.tooltipLines(),
                        o.actionKind(), o.dialogueIndex(), nextNum++,
                        o.mcaLayout(), o.mcaButtonId(), o.rawMcaButton(), o.harvestedWidget(),
                        o.customAction(), o.invitationId(), o.spiExtensionId(), o.spiOptionId(),
                        o.sortOrder()));
            } else {
                out.add(o);
            }
        }
        return List.copyOf(out);
    }

    private static List<McaClientScreenBridge.McaButtonSpec> deduplicateButtons(
            List<McaClientScreenBridge.McaButtonSpec> buttons) {
        Map<String, McaClientScreenBridge.McaButtonSpec> byId = new LinkedHashMap<>();
        for (McaClientScreenBridge.McaButtonSpec btn : buttons) {
            if (btn == null || btn.identifier() == null) {
                continue;
            }
            McaClientScreenBridge.McaButtonSpec existing = byId.get(btn.identifier());
            if (existing == null || (!existing.validForConstraints() && btn.validForConstraints())) {
                byId.put(btn.identifier(), btn);
            }
        }
        return List.copyOf(byId.values());
    }

    private static boolean isNativeQuestLauncher(String key) {
        String s = key == null ? "" : key.toLowerCase(Locale.ROOT);
        return s.contains("mcaquests.quests") || s.equals("quests");
    }

    private static boolean isNativeCrimeLauncher(String key) {
        String s = key == null ? "" : key.toLowerCase(Locale.ROOT);
        return s.contains("mcacrime.crime") || s.equals("crime") || s.equals("law & crime");
    }

    /** Matches ONLY proven MCA: Kingdoms opener widgets; never hides unrelated widgets containing "court". */
    private static boolean isNativeKingdomsLauncher(String key) {
        String s = key == null ? "" : key.toLowerCase(Locale.ROOT);
        return s.startsWith("mcakingdoms.") || s.startsWith("gui.mcakingdoms.")
                || s.startsWith("key.mcakingdoms.") || s.equals("kingdom hub");
    }

    private static void addBuiltInCategory(
            List<CategoryEntry> out,
            String id,
            String translationKey,
            CinematicTextures.Icon icon,
            boolean hasNew,
            int sortOrder,
            boolean hideWhenEmpty,
            Map<String, List<OptionEntry>> byCategory) {
        List<OptionEntry> opts = byCategory.get(id);
        if (hideWhenEmpty && (opts == null || opts.isEmpty())) {
            return;
        }
        out.add(new CategoryEntry(id, Component.translatable(translationKey), icon,
                null, 0, 0, 16, 16, 16, 16, hasNew, sortOrder));
    }

    /**
     * What stands in for the choices while there is no question to answer. Each state says what
     * happened before it offers the next step, so the same click is never offered twice for two
     * different reasons.
     */
    private static void addTalkRows(
            List<OptionEntry> rows,
            dev.otectus.mcaconversations.client.townstead.TalkOwnershipCoordinator.TalkUiState state) {
        String notice = null;
        String action = null;
        switch (state) {
            case LOADING -> notice = "talk_loading";
            case RETRY -> {
                notice = "talk_no_answer";
                action = "talk_retry";
            }
            case NOT_SENT -> {
                notice = "talk_not_sent";
                action = "talk_retry";
            }
            case NO_TALK_BUTTON -> {
                notice = "talk_no_button";
                action = "talk_retry";
            }
            case SPOKEN -> action = "talk_again";
            case IDLE -> action = "talk_start";
        }
        if (notice != null) {
            rows.add(informationalRow(notice, CAT_CONVERSATIONS,
                    Component.translatable("gui.mcaconversations.cinematic." + notice),
                    CinematicTextures.Icon.CHAT_BUBBLES, 1));
        }
        if (action != null) {
            rows.add(simpleAction("start_talk", CAT_CONVERSATIONS,
                    Component.translatable("gui.mcaconversations.cinematic." + action),
                    CinematicTextures.Icon.CHAT_BUBBLES, OptionState.AVAILABLE, "", BadgeKind.NONE,
                    ActionKind.START_TALK, -1, null, 2));
        }
        if (state == dev.otectus.mcaconversations.client.townstead.TalkOwnershipCoordinator.TalkUiState.SPOKEN) {
            rows.add(simpleAction("talk_leave", CAT_CONVERSATIONS,
                    Component.translatable("gui.mcaconversations.responses.close"),
                    CinematicTextures.Icon.CONVERSATIONS, OptionState.AVAILABLE, "", BadgeKind.NONE,
                    ActionKind.LAPSE_CLOSE, -1, null, 3));
        }
    }

    private static OptionEntry informationalRow(
            String id, String categoryId, Component label, CinematicTextures.Icon icon, int sortOrder) {
        return new OptionEntry(id, categoryId, label, null, icon, Optional.empty(),
                null, 0, 0, 16, 16, OptionState.DISABLED, true,
                "", BadgeKind.NONE, List.of(), ActionKind.CUSTOM_CALLBACK,
                -1, 0, "", "", null, null, null, null, null, null, sortOrder);
    }

    private static OptionEntry simpleAction(
            String id,
            String categoryId,
            Component label,
            CinematicTextures.Icon icon,
            OptionState state,
            String badge,
            BadgeKind badgeKind,
            ActionKind actionKind,
            int dialogueIndex,
            Runnable customAction,
            int sortOrder) {
        return new OptionEntry(id, categoryId, label, null, icon, Optional.empty(),
                null, 0, 0, 16, 16,
                state, false, badge, badgeKind, List.of(), actionKind,
                dialogueIndex, 0, "", "", null, null, customAction, null, null, null, sortOrder);
    }

    private static OptionEntry fromMcaButton(
            String layout,
            McaClientScreenBridge.McaButtonSpec btn,
            String categoryId,
            OptionState overrideState,
            String badge,
            int sortOrder) {
        OptionState st = overrideState;
        Component disabledReason = null;
        if (st == OptionState.AVAILABLE && !btn.validForConstraints()) {
            st = OptionState.DISABLED;
            disabledReason = Component.translatable("gui.mcaconversations.cinematic.badge.locked");
        }
        BadgeKind bk = st == OptionState.ACTIVE ? BadgeKind.ACTIVE_GOLD : BadgeKind.NONE;
        return new OptionEntry(
                "mca:" + layout + ":" + btn.identifier() + ":" + sortOrder,
                categoryId,
                Component.translatable(btn.identifier()),
                disabledReason,
                CinematicTextures.resolveForButtonId(btn.identifier()), Optional.empty(),
                null, 0, 0, 16, 16,
                st, false,
                badge, bk, List.of(),
                ActionKind.MCA_BUTTON,
                -1, 0, layout, btn.identifier(), btn.rawButton(), null, null, null, null, null, sortOrder);
    }

    private static String resolveExtensionCategoryId(ResourceLocation id) {
        if (id == null) {
            return CAT_ACTIONS;
        }
        if ("mcaconversations".equals(id.getNamespace())) {
            return switch (id.getPath()) {
                case CAT_CONVERSATIONS, CAT_ACTIONS, CAT_WORK, CAT_RELATIONSHIPS,
                        CAT_ACTIVITIES, CAT_QUESTS, CAT_CRIME, CAT_KINGDOMS -> id.getPath();
                default -> id.toString();
            };
        }
        return id.toString();
    }

    private static Component resolveBreadcrumb(String questionId) {
        if (questionId == null || questionId.isBlank() || "conversations".equals(questionId)
                || "main".equals(questionId)) {
            return null;
        }
        if (questionId.startsWith("conversations.cat.")) {
            String catKey = questionId.substring("conversations.cat.".length());
            return Component.translatable("gui.mcaconversations.cinematic.cat.conversations")
                    .append(" \u203A ")
                    .append(Component.translatable("dialogue.conversations." + catKey));
        }
        if (questionId.startsWith("conversations.scene.") || questionId.startsWith("conversations.arc.")) {
            return Component.translatable("gui.mcaconversations.cinematic.cat.conversations")
                    .append(" \u203A ")
                    .append(Component.translatable("gui.mcaconversations.cinematic.breadcrumb_back"));
        }
        return Component.translatable("gui.mcaconversations.cinematic.cat.conversations")
                .append(" \u203A ")
                .append(CinematicLabelResolver.resolveBreadcrumbTopic(questionId));
    }

    private static CinematicTextures.Icon iconForSignalCategory(String category) {
        if (category == null) {
            return CinematicTextures.Icon.NEW_STAR;
        }
        return switch (category.toLowerCase(Locale.ROOT)) {
            case "romance" -> CinematicTextures.Icon.HEART;
            case "quest" -> CinematicTextures.Icon.QUESTS;
            case "work" -> CinematicTextures.Icon.WORK;
            case "news", "warning" -> CinematicTextures.Icon.RUMORS;
            case "family", "friendship" -> CinematicTextures.Icon.RELATIONSHIPS;
            case "gratitude" -> CinematicTextures.Icon.GIFT;
            default -> CinematicTextures.Icon.NEW_STAR;
        };
    }

    private static Component formatActivityLabel(String activityId) {
        if (activityId.startsWith("mcaconversations.activity.")) {
            return Component.translatable(activityId);
        }
        ResourceLocation parsed = ResourceLocation.tryParse(activityId);
        if (parsed != null) {
            SocialExtensionRegistry reg = SocialExtensionRegistry.instance();
            Optional<Component> adapterTitle = reg.activityAdapter(parsed).map(a -> a.spec().title())
                    .or(() -> reg.gameAdapter(parsed).map(g -> g.spec().title()));
            if (adapterTitle.isPresent()) {
                return adapterTitle.get();
            }
        }
        int colon = activityId.indexOf(':');
        String key = colon >= 0 ? activityId.substring(colon + 1) : activityId;
        return Component.translatable("mcaconversations.activity." + key);
    }

    private static String capitalizeWord(String s) {
        if (s == null || s.isEmpty()) {
            return "";
        }
        return Character.toUpperCase(s.charAt(0)) + s.substring(1).toLowerCase(Locale.ROOT);
    }

    private static Component cleanChoiceLabel(Component raw) {
        if (raw == null) {
            return Component.empty();
        }
        return EmotionMarkupParser.containsPotentialMarkup(raw.getString())
                ? EmotionMarkupParser.stripToPlainComponent(raw)
                : raw;
    }

    /**
     * Whether a work-menu button assigns the chore the villager is doing. MCA names the chore with a
     * stem ({@code HARVEST}, {@code CHOP}, {@code HUNT}, {@code FISH}) and the button with its
     * gerund ({@code gui.button.harvesting}, {@code gui.button.chopping}), so the two never match
     * outright. {@code NONE} is not a chore.
     */
    static boolean isChoreButtonFor(String buttonId, String job) {
        if (buttonId == null || job == null || job.isBlank() || "none".equalsIgnoreCase(job)) {
            return false;
        }
        String command = buttonId.toLowerCase(Locale.ROOT);
        command = command.substring(command.lastIndexOf('.') + 1);
        return command.startsWith(job.toLowerCase(Locale.ROOT));
    }
}
