package dev.otectus.mcaconversations.client.dialogue.cinematic;

import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.UiSymbols;
import dev.otectus.mcaconversations.api.v1.model.CinematicExtensionContext;
import dev.otectus.mcaconversations.api.v1.model.CinematicNotificationSpec;
import dev.otectus.mcaconversations.api.v1.spi.CinematicGuiExtensionSpi;
import dev.otectus.mcaconversations.api.v1.spi.SocialExtensionRegistry;
import dev.otectus.mcaconversations.client.ClientSocialSink;
import dev.otectus.mcaconversations.client.ClientUiResourceGeneration;
import dev.otectus.mcaconversations.client.dialogue.ClientChoiceController;
import dev.otectus.mcaconversations.client.dialogue.ClientChoiceMessages;
import dev.otectus.mcaconversations.client.dialogue.ClientChoiceState;
import dev.otectus.mcaconversations.client.dialogue.ClientDialogueHistory;
import dev.otectus.mcaconversations.client.dialogue.ConfigPresentationStore;
import dev.otectus.mcaconversations.client.dialogue.ConfirmationArming;
import dev.otectus.mcaconversations.client.dialogue.ConversationMotionSpec;
import dev.otectus.mcaconversations.client.dialogue.DeliveredLine;
import dev.otectus.mcaconversations.client.dialogue.DialogueCardSkin;
import dev.otectus.mcaconversations.client.dialogue.DialogueChoiceInput;
import dev.otectus.mcaconversations.client.dialogue.DialogueChoiceLayout;
import dev.otectus.mcaconversations.client.dialogue.DialogueChoiceLayout.Rect;
import dev.otectus.mcaconversations.client.dialogue.DialogueChoiceNarrator;
import dev.otectus.mcaconversations.client.dialogue.DialogueUiSounds;
import dev.otectus.mcaconversations.client.dialogue.DialogueUtilityState;
import dev.otectus.mcaconversations.client.dialogue.PresentationSettings;
import dev.otectus.mcaconversations.client.dialogue.SpeakerTextStyler;
import dev.otectus.mcaconversations.client.dialogue.emotion.EmotionClientSettings;
import dev.otectus.mcaconversations.client.dialogue.emotion.EmotionLineLayout;
import dev.otectus.mcaconversations.client.dialogue.emotion.EmotionMarkupParser;
import dev.otectus.mcaconversations.client.dialogue.emotion.EmotionProfile;
import dev.otectus.mcaconversations.client.dialogue.emotion.EmotionSourceResolver;
import dev.otectus.mcaconversations.client.dialogue.emotion.EmotionTextRenderer;
import dev.otectus.mcaconversations.client.dialogue.UtteranceAgreement;
import dev.otectus.mcaconversations.client.dialogue.cinematic.crime.CrimeCinematicBridge;
import dev.otectus.mcaconversations.client.dialogue.cinematic.quests.QuestCinematicBridge;
import dev.otectus.mcaconversations.client.journal.JournalSurfaceBridge;
import dev.otectus.mcaconversations.client.townstead.TownsteadClientInfoBridge;
import dev.otectus.mcaconversations.conversation.ConversationSession;
import dev.otectus.mcaconversations.network.ConversationsNetwork;
import dev.otectus.mcaconversations.network.SocialJournalActionC2SPacket;
import dev.otectus.mcaconversations.network.SocialJournalSyncS2CPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Complete medieval-fantasy RPG CINEMATIC GUI renderer and interaction controller.
 *
 * <p>Combines an open world villager framing viewport, upper-right parchment dialogue box with
 * overlapping portrait &amp; nameplate, left category sidebar, scrollable options pane, in-place
 * contextual drawers (Character Info, Social/Community, History, Settings), and dynamic bottom
 * keybind hints.
 */
public final class CinematicDialogueGui {

    public enum UtilityDrawer {
        NONE,
        INFO,
        COMMUNITY,
        HISTORY,
        SETTINGS,
        EXTENSION
    }

    /** Optional synthetic data provider used by {@code DialogueCardPreviewScreen}. */
    public interface PreviewProvider {
        Function<String, Component> answerResolver();

        McaClientScreenBridge.VillagerProfile profileOverride();
    }

    public record RenderInput(
            Screen hostScreen,
            UUID villagerId,
            Component speakerName,
            LivingEntity speaker,
            FormattedText exactQuestion,
            long questionRevision,
            boolean silent,
            List<FormattedCharSequence> legacyQuestion,
            String activeQuestionId,
            List<String> mcaDialogAnswers,
            boolean inGiftMode,
            String father,
            String mother,
            String marriageStateKey,
            Component spouse,
            PreviewProvider previewProvider,
            Runnable exitGiftMode,
            Consumer<Integer> submitConversationsChoice,
            BiConsumer<String, String> submitMcaDialogueAnswer,
            Runnable cancelAnswerHover) {
    }

    private record PlacedRow(Rect rect, int index, CinematicMenuModel.OptionEntry entry) {
    }

    private record PlacedCategory(Rect rect, int index, CinematicMenuModel.CategoryEntry entry) {
    }

    private enum InfoTab {
        OVERVIEW,
        NEEDS,
        TRAITS_GENES
    }

    private record PlacedInfoTab(Rect rect, InfoTab tab) {
    }

    private record PlacedNeedChip(Rect rect, List<Component> tooltip) {
    }

    private record DrawerEntry(Component label, Component value, boolean actionable, Runnable onClick,
                               int colorArgb, boolean header, float barRatio, int barColorArgb,
                               @Nullable CinematicTextures.StatIcon statIcon) {
        static DrawerEntry header(Component label) {
            return new DrawerEntry(label, null, false, null, CinematicPalette.GOLD_ACCENT, true, -1.0F, 0, null);
        }

        static DrawerEntry info(Component label, Component value, int colorArgb) {
            return new DrawerEntry(label, value, false, null, colorArgb, false, -1.0F, 0, null);
        }

        static DrawerEntry info(Component label, Component value, int colorArgb,
                                @Nullable CinematicTextures.StatIcon statIcon) {
            return new DrawerEntry(label, value, false, null, colorArgb, false, -1.0F, 0, statIcon);
        }

        static DrawerEntry infoBar(Component label, Component value, int colorArgb, float barRatio, int barColorArgb) {
            return infoBar(label, value, colorArgb, barRatio, barColorArgb, null);
        }

        static DrawerEntry infoBar(Component label, Component value, int colorArgb, float barRatio, int barColorArgb,
                                   @Nullable CinematicTextures.StatIcon statIcon) {
            return new DrawerEntry(label, value, false, null, colorArgb, false,
                    Math.max(0.0F, Math.min(1.0F, barRatio)), barColorArgb, statIcon);
        }

        static DrawerEntry action(Component label, Component value, Runnable onClick) {
            return new DrawerEntry(label, value, true, onClick, CinematicPalette.TEXT_PRIMARY, false, -1.0F, 0, null);
        }
    }

    private record PlacedDrawerRow(Rect rect, int index, DrawerEntry entry) {
    }

    private static final int BUILTIN_UTILITIES = 4;

    private final EcosystemWidgetHarvester harvester = new EcosystemWidgetHarvester();
    private final CinematicMotionState motion = new CinematicMotionState();
    private final ConfirmationArming arming = new ConfirmationArming();
    private final DialogueChoiceNarrator narrator = new DialogueChoiceNarrator();
    private final PresentationSettings settings = new PresentationSettings(ConfigPresentationStore.INSTANCE);
    private final DialogueUtilityState settingsResetState = new DialogueUtilityState();

    private String selectedCategoryId = CinematicMenuModel.CAT_CONVERSATIONS;
    private int focusedOptionIndex;
    private String focusedOptionId = "";
    private int categoryScroll;
    private int optionsScroll;
    private int dialogueScroll;
    private UtilityDrawer activeDrawer = UtilityDrawer.NONE;
    private InfoTab activeInfoTab = InfoTab.OVERVIEW;
    private int drawerSelectedIndex;
    private int drawerScroll;
    private String lastSyncedLayout = "main";
    private ResourceLocation activeExtensionDrawerExtId;
    private ResourceLocation activeExtensionDrawerPanelId;

    private boolean syncRequested;
    private int ticksAlive;

    private long cachedQuestionKey = -1L;
    private long cachedWrapKey = -1L;
    private int cachedQuestionWidth = -1;
    private int cachedFontId = -1;
    private int cachedResGen = -1;
    private int cachedEmotionStamp = -1;
    private EmotionLineLayout questionLayout = EmotionLineLayout.empty(EmotionProfile.SurfaceTone.LIGHT);
    private List<FormattedCharSequence> wrappedQuestion = List.of();

    private CinematicLayout.Layout lastLayout;
    private CinematicMenuModel.Snapshot lastSnapshot;
    private McaClientScreenBridge.VillagerProfile lastProfile;
    private RenderInput lastInput;

    private final List<PlacedCategory> placedCategories = new ArrayList<>();
    private final List<PlacedRow> placedRows = new ArrayList<>();
    private final List<Rect> rawOptionDocRects = new ArrayList<>();
    private final List<PlacedDrawerRow> placedDrawerRows = new ArrayList<>();
    private final List<Rect> rawDrawerDocRects = new ArrayList<>();
    private final List<PlacedInfoTab> placedInfoTabs = new ArrayList<>();
    private final List<PlacedNeedChip> placedNeedChips = new ArrayList<>();
    private int optionsDocHeight;
    private int drawerDocHeight;
    private int lastDrawerBodyHeight;
    private int categoriesDocHeight;
    private int lastMouseX = Integer.MIN_VALUE;
    private int lastMouseY = Integer.MIN_VALUE;
    private Rect drawerBackRect;
    private Rect giftCancelRect;
    private Rect breadcrumbBackRect;
    private Rect optionsScrollUpRect;
    private Rect optionsScrollDownRect;
    private Rect optionsScrollThumbRect;
    private boolean draggingOptionsScrollbar;
    private int dragAnchorOffset;
    private int pendingInteractRefreshTicks;
    private boolean wasInGiftMode;
    private long giftEntryQuestionRevision = -1L;
    private long cachedGiftQuestionKey = -1L;
    private int cachedGiftWidth;
    private EmotionLineLayout giftQuestionLayout = EmotionLineLayout.empty(EmotionProfile.SurfaceTone.LIGHT);
    private int giftReactionStartTicks;

    private Component pendingTooltip;
    private List<Component> pendingTooltipLines;
    private int activeOpenOffsetY;

    public void reset() {
        harvester.reset();
        motion.reset();
        arming.reset();
        narrator.reset();
        settingsResetState.reset();
        selectedCategoryId = CinematicMenuModel.CAT_CONVERSATIONS;
        focusedOptionIndex = 0;
        focusedOptionId = "";
        categoryScroll = 0;
        optionsScroll = 0;
        dialogueScroll = 0;
        activeDrawer = UtilityDrawer.NONE;
        activeInfoTab = InfoTab.OVERVIEW;
        drawerSelectedIndex = 0;
        drawerScroll = 0;
        lastSyncedLayout = "main";
        placedInfoTabs.clear();
        placedNeedChips.clear();
        activeExtensionDrawerExtId = null;
        activeExtensionDrawerPanelId = null;
        syncRequested = false;
        ticksAlive = 0;
        cachedQuestionKey = -1L;
        cachedWrapKey = -1L;
        cachedEmotionStamp = -1;
        questionLayout = EmotionLineLayout.empty(EmotionProfile.SurfaceTone.LIGHT);
        wrappedQuestion = List.of();
        lastLayout = null;
        lastSnapshot = null;
        lastProfile = null;
        lastInput = null;
        placedCategories.clear();
        placedRows.clear();
        rawOptionDocRects.clear();
        placedDrawerRows.clear();
        rawDrawerDocRects.clear();
        lastDrawerBodyHeight = 0;
        lastMouseX = Integer.MIN_VALUE;
        lastMouseY = Integer.MIN_VALUE;
        draggingOptionsScrollbar = false;
        pendingInteractRefreshTicks = 0;
        wasInGiftMode = false;
        giftEntryQuestionRevision = -1L;
        cachedGiftQuestionKey = -1L;
        cachedGiftWidth = 0;
        giftQuestionLayout = EmotionLineLayout.empty(EmotionProfile.SurfaceTone.LIGHT);
        giftReactionStartTicks = 0;
        activeOpenOffsetY = 0;
        QuestCinematicBridge.onCategoryDeactivated();
        CrimeCinematicBridge.onCategoryDeactivated();
    }

    public void tick() {
        ticksAlive++;
        syncConfirmationArming();
        motion.tick();
        if (pendingInteractRefreshTicks > 0 && --pendingInteractRefreshTicks == 0 && lastInput != null
                && lastInput.previewProvider() == null && lastInput.hostScreen() != null
                && lastInput.speaker() != null) {
            McaClientScreenBridge.requestInteractDataRefresh(lastInput.hostScreen(), lastInput.speaker());
        }
    }

    public void syncConfirmationInput() {
        syncConfirmationArming();
    }

    /** Captures opening inputs (right-click, Shift, Enter, Space, left-click) held at screen open. */
    public void captureOpeningHeldInputs() {
        try {
            long window = Minecraft.getInstance().getWindow().getWindow();
            arming.captureOpeningHeld(control -> isControlDown(window, control),
                    ConfirmationArming.POINTER,
                    ConfirmationArming.POINTER_RIGHT,
                    GLFW.GLFW_KEY_LEFT_SHIFT,
                    GLFW.GLFW_KEY_RIGHT_SHIFT,
                    GLFW.GLFW_KEY_ENTER,
                    GLFW.GLFW_KEY_KP_ENTER,
                    GLFW.GLFW_KEY_SPACE);
        } catch (Throwable ignored) {
        }
    }

    public boolean confirmPress(int control) {
        return arming.press(control);
    }

    public void confirmRelease(int control) {
        arming.release(control);
    }

    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick, RenderInput in) {
        this.lastInput = in;
        boolean mouseMoved = mouseX != lastMouseX || mouseY != lastMouseY;
        pendingTooltip = null;
        pendingTooltipLines = null;
        placedNeedChips.clear();
        placedInfoTabs.clear();
        syncConfirmationArming();

        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;
        int screenW = graphics.guiWidth();
        int screenH = graphics.guiHeight();

        if (!syncRequested && in.previewProvider() == null && mc.getConnection() != null
                && ClientSocialSink.latestSync().isEmpty()) {
            syncRequested = true;
            try {
                JournalSurfaceBridge.requestPagesSync(mc, 0, 0, 0);
            } catch (Throwable ignored) {
            }
        }

        // Harvest sibling/third-party buttons while MCA's main layout is live. Auto-Talk itself runs
        // exclusively on the client tick inside TalkOwnershipCoordinator, never mid-render.
        if (in.hostScreen() != null) {
            harvester.harvest(in.hostScreen());
            String activeMcaLayout = McaClientScreenBridge.activeScreen(in.hostScreen());
            if ("main".equals(activeMcaLayout) && !McaClientScreenBridge.rawConstraints(in.hostScreen()).isEmpty()) {
                dev.otectus.mcaconversations.client.townstead.TalkOwnershipCoordinator
                        .noteMainHarvestFrame(in.hostScreen());
            }
        }

        ClientChoiceState choiceState = ClientChoiceMessages.state();
        ClientChoiceState.ClientChoiceOffer offer = choiceState.offer()
                .filter(o -> o.frontend() == ConversationSession.Frontend.GUI)
                .orElse(null);
        ClientChoiceState.Lapse lapse = choiceState.lapseFor(ConversationSession.Frontend.GUI, in.villagerId())
                ? choiceState.lapse().orElse(null)
                : (in.villagerId() == null && choiceState.lapseFor(ConversationSession.Frontend.GUI)
                        ? choiceState.lapse().orElse(null) : null);

        McaClientScreenBridge.VillagerProfile profile = in.previewProvider() != null
                && in.previewProvider().profileOverride() != null
                ? in.previewProvider().profileOverride()
                : McaClientScreenBridge.readVillagerProfile(in.hostScreen(), in.speaker(), in.speakerName(),
                        in.father(), in.mother(), in.marriageStateKey(), in.spouse());
        lastProfile = profile;

        List<McaClientScreenBridge.McaButtonSpec> mainBtns = in.hostScreen() != null
                ? McaClientScreenBridge.buttonsForLayout(in.hostScreen(), "main") : List.of();
        List<McaClientScreenBridge.McaButtonSpec> interactBtns = in.hostScreen() != null
                ? McaClientScreenBridge.buttonsForLayout(in.hostScreen(), "interact") : List.of();
        List<McaClientScreenBridge.McaButtonSpec> workBtns = in.hostScreen() != null
                ? McaClientScreenBridge.buttonsForLayout(in.hostScreen(), "work") : List.of();
        List<McaClientScreenBridge.McaButtonSpec> locationBtns = in.hostScreen() != null
                ? McaClientScreenBridge.buttonsForLayout(in.hostScreen(), "locations") : List.of();
        List<McaClientScreenBridge.McaButtonSpec> professionBtns = in.hostScreen() != null
                ? McaClientScreenBridge.buttonsForLayout(in.hostScreen(), "professions") : List.of();
        String currentMcaLayout = in.hostScreen() != null ? McaClientScreenBridge.activeScreen(in.hostScreen()) : "main";
        boolean isCoreMcaLayout = currentMcaLayout.isBlank()
                || "main".equals(currentMcaLayout)
                || "interact".equals(currentMcaLayout)
                || "locations".equals(currentMcaLayout)
                || "work".equals(currentMcaLayout)
                || "dialogue".equals(currentMcaLayout)
                || "dialogue_tree".equals(currentMcaLayout)
                || "professions".equals(currentMcaLayout);
        List<McaClientScreenBridge.McaButtonSpec> activeLayoutBtns = (in.hostScreen() != null && !isCoreMcaLayout)
                ? McaClientScreenBridge.buttonsForLayout(in.hostScreen(), currentMcaLayout)
                : List.of();
        if (!currentMcaLayout.equals(lastSyncedLayout)) {
            if (!isCoreMcaLayout || "professions".equals(currentMcaLayout)) {
                selectedCategoryId = CinematicMenuModel.CAT_ACTIONS;
                resetFocusedOption();
                optionsScroll = 0;
                activeDrawer = UtilityDrawer.NONE;
            }
            lastSyncedLayout = currentMcaLayout;
        }

        boolean questsModLoaded = in.hostScreen() != null && in.villagerId() != null
                && QuestCinematicBridge.isQuestsLoaded();
        if (questsModLoaded && CinematicMenuModel.CAT_QUESTS.equals(selectedCategoryId)) {
            QuestCinematicBridge.Snapshot qCur = QuestCinematicBridge.snapshot(in.villagerId());
            if (qCur.state() == QuestCinematicBridge.State.IDLE) {
                QuestCinematicBridge.request(in.villagerId(), in.hostScreen());
            }
        }
        QuestCinematicBridge.Snapshot questSnapshot = questsModLoaded
                ? QuestCinematicBridge.snapshot(in.villagerId()) : null;
        boolean hasReadyQuestBadge = questsModLoaded
                && QuestCinematicBridge.hasReadyOrActiveQuestFor(in.villagerId());

        boolean crimeModLoaded = in.hostScreen() != null && in.villagerId() != null
                && CrimeCinematicBridge.isCrimeLoaded();
        if (crimeModLoaded && CinematicMenuModel.CAT_CRIME.equals(selectedCategoryId)) {
            CrimeCinematicBridge.Snapshot cCur = CrimeCinematicBridge.snapshot(in.villagerId());
            if (cCur.state() == CrimeCinematicBridge.State.IDLE) {
                CrimeCinematicBridge.request(in.villagerId(), in.hostScreen());
            }
        }
        CrimeCinematicBridge.Snapshot crimeSnapshot = crimeModLoaded
                ? CrimeCinematicBridge.snapshot(in.villagerId()) : null;

        boolean hasOfferOrAnswers = offer != null
                || (in.mcaDialogAnswers() != null && !in.mcaDialogAnswers().isEmpty()
                && in.activeQuestionId() != null && !in.activeQuestionId().isBlank());
        dev.otectus.mcaconversations.client.townstead.TalkOwnershipCoordinator.TalkUiState talkUiState =
                dev.otectus.mcaconversations.client.townstead.TalkOwnershipCoordinator.TalkUiState.IDLE;
        if (in.previewProvider() == null && in.hostScreen() != null) {
            var hostCtx = dev.otectus.mcaconversations.client.townstead.TalkOwnershipCoordinator
                    .contextFor(in.hostScreen());
            if (hostCtx != null) {
                talkUiState = hostCtx.talkUiState(
                        ClientChoiceController.cinematicAutoOpenDialogue(), hasOfferOrAnswers);
            }
        }

        UUID canonicalSpeakerId = null;
        if (in.speaker() != null) {
            net.minecraft.world.entity.Entity visibleBody =
                    dev.otectus.mcaconversations.client.speech.MobCompatClientBridge.visibleBodyOf(in.speaker());
            if (visibleBody != null) {
                canonicalSpeakerId = visibleBody.getUUID();
            }
        }

        CinematicMenuModel.Snapshot snapshot = CinematicMenuModel.build(new CinematicMenuModel.Input(
                in.villagerId(),
                canonicalSpeakerId,
                profile.name() != null && !profile.name().getString().isBlank() ? profile.name() : in.speakerName(),
                currentMcaLayout,
                in.activeQuestionId(),
                in.mcaDialogAnswers(),
                offer,
                lapse,
                in.hostScreen() != null ? McaClientScreenBridge.constraintNames(in.hostScreen()) : Set.of(),
                profile.currentJob(),
                profile.moveState(),
                mainBtns,
                interactBtns,
                workBtns,
                locationBtns,
                professionBtns,
                activeLayoutBtns,
                in.hostScreen() != null ? () -> McaClientScreenBridge.setLayout(in.hostScreen(), "main") : null,
                harvester,
                ClientSocialSink.latestSync().orElse(null),
                ClientSocialSink.activeActivity().orElse(null),
                ClientSocialSink.activeGroup().isPresent(),
                McaConversationsConfig.socialJournalEnabled(),
                questSnapshot,
                questsModLoaded,
                hasReadyQuestBadge,
                crimeSnapshot,
                crimeModLoaded,
                in.previewProvider() != null ? in.previewProvider().answerResolver() : null,
                talkUiState));
        lastSnapshot = snapshot;
        dev.otectus.mcaconversations.client.kingdoms.ClientDynamicAudienceState.onHostScreenResumed(in.villagerId());

        // Keep selectedCategoryId valid if optional category vanished
        if (snapshot.categories().stream().noneMatch(c -> c.id().equals(selectedCategoryId))) {
            selectedCategoryId = snapshot.categories().isEmpty()
                    ? CinematicMenuModel.CAT_CONVERSATIONS
                    : snapshot.categories().get(0).id();
            focusedOptionIndex = 0;
            focusedOptionId = "";
            optionsScroll = 0;
        }

        List<CinematicMenuModel.OptionEntry> activeOptions = snapshot.optionsFor(selectedCategoryId);
        // Preserve keyboard/mouse focus across dynamic page refreshes by stable option ID (§9.3).
        if (!focusedOptionId.isEmpty()) {
            int matched = -1;
            for (int i = 0; i < activeOptions.size(); i++) {
                if (focusedOptionId.equals(activeOptions.get(i).id())) {
                    matched = i;
                    break;
                }
            }
            focusedOptionIndex = matched >= 0 ? matched : 0;
        }
        if (focusedOptionIndex >= activeOptions.size()) {
            focusedOptionIndex = Math.max(0, activeOptions.size() - 1);
        }
        focusedOptionId = (focusedOptionIndex >= 0 && focusedOptionIndex < activeOptions.size())
                ? activeOptions.get(focusedOptionIndex).id() : "";

        // Handle Gift Mode: keep world & hotbar clear with compact top instruction banner
        if (in.inGiftMode()) {
            if (!wasInGiftMode) {
                wasInGiftMode = true;
                giftEntryQuestionRevision = in.questionRevision();
                cachedGiftQuestionKey = -1L;
                giftQuestionLayout = EmotionLineLayout.empty(EmotionProfile.SurfaceTone.LIGHT);
            }
            CinematicLayout.Layout giftLayout = CinematicLayout.compute(
                    screenW, screenH, font.lineHeight, ClientChoiceController.dialogueScale(),
                    false, false, false, 80, 1, 4);
            lastLayout = giftLayout;
            drawGiftBanner(graphics, font, giftLayout.giftBanner(), mouseX, mouseY);
            if (in.questionRevision() != giftEntryQuestionRevision) {
                FormattedText giftLine = resolveRawQuestionText(in);
                if (giftLine != null && !giftLine.getString().isBlank()) {
                    drawGiftReactionBubble(graphics, font, giftLayout.giftBanner(), screenW, screenH,
                            in, giftLine, partialTick);
                }
            }
            return;
        }
        wasInGiftMode = false;
        giftEntryQuestionRevision = -1L;

        Component displayName = profile.name() != null && !profile.name().getString().isBlank()
                ? profile.name()
                : (in.speakerName() != null ? in.speakerName() : Component.literal("Villager"));

        boolean showPortrait = ClientChoiceController.cinematicShowPortrait()
                && ClientChoiceController.showSpeakerPortrait() && in.speaker() != null;
        Component kingdomsBreadcrumb = (activeDrawer == UtilityDrawer.NONE
                && isDynamicAudienceCategory(in.villagerId(), selectedCategoryId))
                ? dev.otectus.mcaconversations.client.kingdoms.ClientDynamicAudienceState
                        .breadcrumbFor(in.villagerId(), selectedCategoryId).orElse(null)
                : null;
        boolean hasBreadcrumb = activeDrawer == UtilityDrawer.NONE
                && ((CinematicMenuModel.CAT_CONVERSATIONS.equals(selectedCategoryId) && snapshot.breadcrumb() != null)
                || kingdomsBreadcrumb != null);
        int extraUtilCount = Math.min(2, snapshot.headerActions().size());

        double scale = ClientChoiceController.dialogueScale();
        int utilityCount = BUILTIN_UTILITIES + extraUtilCount;
        long questionKey = computeQuestionKey(in, offer, lapse);
        long wrapKey = computeWrapKey(in, questionKey);
        ensureWrappedQuestion(font, CinematicLayout.textWidth(screenW, scale, showPortrait, utilityCount),
                questionKey, wrapKey, in, lapse);

        CinematicLayout.Layout layout = CinematicLayout.compute(
                screenW, screenH, font.lineHeight,
                scale,
                ClientChoiceController.showHints(),
                showPortrait,
                hasBreadcrumb,
                font.width(displayName),
                wrappedQuestion.size(),
                utilityCount);
        lastLayout = layout;

        String focusedId = activeOptions.isEmpty() || focusedOptionIndex < 0
                || focusedOptionIndex >= activeOptions.size()
                ? "" : activeOptions.get(focusedOptionIndex).id();
        String firstNotifId = snapshot.notifications().isEmpty()
                ? "" : snapshot.notifications().get(0).id().toString();
        motion.observe(selectedCategoryId, displayName.getString(), questionKey, focusedId, firstNotifId, partialTick);

        ConversationMotionSpec motionSpec = ConversationMotionSpec.current(McaConversationsConfig.DialogueMenuStyle.CINEMATIC);
        float openAlpha = motion.openAlpha(partialTick, motionSpec);
        int openOffsetY = motion.openOffsetY(partialTick, motionSpec);

        activeOpenOffsetY = openOffsetY;
        graphics.pose().pushPose();
        try {
            graphics.pose().translate(0.0F, openOffsetY, 0.0F);

            drawParchmentDialogue(graphics, font, layout, displayName, in.speaker(),
                    motionSpec, openAlpha, partialTick, mouseX, mouseY, snapshot);
            drawNotifications(graphics, font, layout, snapshot, openAlpha, partialTick);
            drawLowerPanel(graphics, font, layout, snapshot, activeOptions,
                    motionSpec, openAlpha, partialTick, mouseX, mouseY, mouseMoved);
            drawHintsBar(graphics, font, layout.hintsBar(), activeOptions, openAlpha);
        } finally {
            activeOpenOffsetY = 0;
            graphics.pose().popPose();
        }

        lastMouseX = mouseX;
        lastMouseY = mouseY;

        // Render hover tooltips last, outside pose translation
        if (pendingTooltipLines != null && !pendingTooltipLines.isEmpty()) {
            graphics.renderComponentTooltip(font, pendingTooltipLines, mouseX, mouseY);
        } else if (pendingTooltip != null) {
            graphics.renderTooltip(font, pendingTooltip, mouseX, mouseY);
        }
    }

    private void drawGiftBanner(GuiGraphics g, Font font, Rect banner, int mouseX, int mouseY) {
        CinematicNineSlice.blitNineSlice(g, CinematicTextures.PANEL_CHARCOAL, 48, 48, 12,
                banner.x(), banner.y(), banner.width(), banner.height(), 1.0F);
        Component msg = Component.translatable("gui.mcaconversations.cinematic.gift.banner");
        g.drawCenteredString(font, msg, banner.x() + banner.width() / 2, banner.y() + 6,
                CinematicPalette.GOLD_ACCENT);

        Component cancel = Component.translatable("gui.mcaconversations.cinematic.gift.cancel");
        int btnW = Math.max(56, font.width(cancel) + 16);
        int btnH = font.lineHeight + 6;
        giftCancelRect = new Rect(banner.x() + (banner.width() - btnW) / 2,
                banner.y() + banner.height() - btnH - 4, btnW, btnH);
        boolean hovered = giftCancelRect.contains(mouseX, mouseY);
        CinematicNineSlice.blitNineSlice(g,
                hovered ? CinematicTextures.SELECTION_CYAN : CinematicTextures.ROW_IDLE,
                hovered ? 36 : 32, hovered ? 24 : 20, hovered ? 8 : 6,
                giftCancelRect.x(), giftCancelRect.y(), giftCancelRect.width(), giftCancelRect.height(), 1.0F);
        g.drawCenteredString(font, cancel,
                giftCancelRect.x() + giftCancelRect.width() / 2,
                DialogueChoiceLayout.centeredTextY(giftCancelRect, font.lineHeight),
                CinematicPalette.TEXT_PRIMARY);
    }

    private void drawGiftReactionBubble(
            GuiGraphics g, Font font, Rect banner, int screenW, int screenH,
            RenderInput in, FormattedText rawLine, float partialTick) {
        int resGen = ClientUiResourceGeneration.current();
        int emotionStamp = EmotionClientSettings.cacheStamp();
        int maxBubbleW = Math.max(120, Math.min(screenW - 24, banner.width()));
        int padX = 12;
        int padY = 8;
        int textW = Math.max(60, maxBubbleW - padX * 2);
        long giftKey = in.questionRevision() * 31L + System.identityHashCode(font)
                + 131L * resGen + 199L * emotionStamp;
        if (giftKey != cachedGiftQuestionKey || textW != cachedGiftWidth) {
            cachedGiftQuestionKey = giftKey;
            cachedGiftWidth = textW;
            giftReactionStartTicks = ticksAlive;
            EmotionMarkupParser.ParsedDialogue parsed = EmotionSourceResolver
                    .resolve(rawLine, in.speakerName(), in.silent())
                    .stripLeadingSpeakerPrefix(in.speakerName(), in.silent());
            giftQuestionLayout = EmotionLineLayout.build(
                    parsed,
                    font,
                    textW,
                    EmotionProfile.SurfaceTone.LIGHT,
                    EmotionClientSettings.formattingEnabled(),
                    ClientChoiceController.questionRevealMode(),
                    ClientChoiceController.textSpeedMultiplier(),
                    EmotionClientSettings.typewriterPacingEnabled(),
                    in.questionRevision());
        }
        int lineCount = Math.max(1, giftQuestionLayout.staticSequences().size());
        int step = DialogueChoiceLayout.lineStep(font.lineHeight);
        int maxLines = Math.max(1, Math.min(lineCount,
                Math.max(2, (screenH - banner.y() - banner.height() - 40) / step)));
        int bubbleH = padY * 2 + maxLines * step;
        int bubbleX = banner.x() + (banner.width() - maxBubbleW) / 2;
        int bubbleY = banner.y() + banner.height() + 6;
        CinematicNineSlice.blitNineSlice(g, CinematicTextures.PANEL_PARCHMENT, 48, 48, 12,
                bubbleX, bubbleY, maxBubbleW, bubbleH, 1.0F);

        ConversationMotionSpec motionSpec = ConversationMotionSpec
                .current(McaConversationsConfig.DialogueMenuStyle.CINEMATIC);
        float elapsedTicks = Math.max(0.0F, (ticksAlive - giftReactionStartTicks) + partialTick);
        boolean revealComplete = motionSpec.mode() == McaConversationsConfig.MotionMode.OFF
                || ClientChoiceController.questionRevealMode() == McaConversationsConfig.QuestionReveal.OFF
                || giftQuestionLayout.typewriter().isComplete(elapsedTicks);
        float timeSeconds = motion.now(partialTick) / 20.0F;
        g.enableScissor(bubbleX + padX, bubbleY + padY, bubbleX + maxBubbleW - padX, bubbleY + bubbleH - padY);
        try {
            EmotionTextRenderer.drawLines(
                    g, font, giftQuestionLayout,
                    bubbleX + padX, bubbleY + padY, step,
                    0, maxLines,
                    CinematicPalette.PARCHMENT_INK, 1.0F,
                    false, false, 0,
                    elapsedTicks, timeSeconds, revealComplete, motionSpec.mode());
        } finally {
            g.disableScissor();
        }
    }

    private void drawParchmentDialogue(
            GuiGraphics g, Font font, CinematicLayout.Layout layout,
            Component speakerName, LivingEntity speaker,
            ConversationMotionSpec motionSpec, float openAlpha, float partialTick,
            int mouseX, int mouseY, CinematicMenuModel.Snapshot snapshot) {
        Rect box = layout.dialogueBox();
        CinematicNineSlice.blitNineSlice(g, CinematicTextures.PANEL_PARCHMENT, 48, 48, 12,
                box.x(), box.y(), box.width(), box.height(), openAlpha);

        Rect tail = layout.speechTail();
        CinematicNineSlice.blitSprite(g, CinematicTextures.PARCHMENT_TAIL,
                tail.x(), tail.y(), tail.width(), tail.height(),
                0, 0, 24, 18, 24, 18, openAlpha);

        float spkAlpha = openAlpha * motion.speakerAlpha(partialTick, motionSpec);

        // Portrait frame + close-up bust
        if (layout.portraitFrame() != null) {
            Rect pf = layout.portraitFrame();
            CinematicNineSlice.blitNineSlice(g, CinematicTextures.PORTRAIT_FRAME, 32, 32, 6,
                    pf.x(), pf.y(), pf.width(), pf.height(), spkAlpha);
            if (speaker != null) {
                drawEntityPortrait(g, pf, speaker);
            }
        }

        // Speaker nameplate
        Rect np = layout.nameplate();
        CinematicNineSlice.blitNineSlice(g, CinematicTextures.NAMEPLATE_FRAME, 36, 24, 8,
                np.x(), np.y(), np.width(), np.height(), spkAlpha);
        String rawName = speakerName.getString();
        int maxNameTextW = Math.max(12, np.width() - 12);
        String shownName = font.width(rawName) > maxNameTextW
                ? font.plainSubstrByWidth(rawName, Math.max(8, maxNameTextW - font.width("..."))) + "..."
                : rawName;
        g.drawCenteredString(font, shownName, np.x() + np.width() / 2,
                DialogueChoiceLayout.centeredTextY(np, font.lineHeight),
                CinematicPalette.withAlpha(CinematicPalette.SPEAKER_GOLD, spkAlpha));
        if (np.contains(mouseX, mouseY) && font.width(rawName) > maxNameTextW) {
            pendingTooltip = speakerName;
        }

        // Group conversation participant badge + subtle profession/role context chip
        int[] metaCursorX = {np.x() + np.width() + 4};
        int utilLeft = layout.utilityButtons().isEmpty() ? box.x() + box.width() - 8 : layout.utilityButtons().get(0).x();
        ClientSocialSink.activeGroup().ifPresent(group -> {
            if (group.participantVillagerIds().size() > 1) {
                int gx = metaCursorX[0];
                int gy = np.y() + (np.height() - 16) / 2;
                if (gx + 32 < utilLeft) {
                    CinematicNineSlice.blitSprite(g, CinematicTextures.ICONS, gx, gy, 16, 16,
                            CinematicTextures.Icon.GROUP.u(), CinematicTextures.Icon.GROUP.v(),
                            CinematicTextures.ICON_SIZE, CinematicTextures.ICON_SIZE,
                            CinematicTextures.ICON_ATLAS_SIZE, CinematicTextures.ICON_ATLAS_SIZE, openAlpha);
                    g.drawString(font, String.valueOf(group.participantVillagerIds().size()),
                            gx + 17, DialogueChoiceLayout.centeredTextY(np, font.lineHeight),
                            CinematicPalette.withAlpha(CinematicPalette.CYAN_TEXT, openAlpha), true);
                    metaCursorX[0] = gx + 32;
                }
            }
        });
        String rawRoleStr = (lastProfile != null && !lastProfile.professionOrAge().getString().isBlank())
                ? CinematicLabelResolver.resolveComponentOrHumanize(lastProfile.professionOrAge()).getString()
                : "";
        String civicRoleStr = lastInput != null
                ? dev.otectus.mcaconversations.client.kingdoms.ClientDynamicAudienceState
                        .speakerRoleFor(lastInput.villagerId()).orElse("")
                : "";
        String roleStr = combineRoleLabel(civicRoleStr, rawRoleStr);
        if (!roleStr.isBlank()) {
            int availRoleW = utilLeft - 6 - metaCursorX[0];
            if (availRoleW >= 26) {
                int roleTextW = Math.min(availRoleW - 10, font.width(roleStr));
                String shownRole = font.width(roleStr) > roleTextW
                        ? font.plainSubstrByWidth(roleStr, Math.max(8, roleTextW - font.width(".."))) + ".."
                        : roleStr;
                int pillW = font.width(shownRole) + 10;
                int pillH = Math.max(14, font.lineHeight + 5);
                int pillY = np.y() + (np.height() - pillH) / 2;
                CinematicNineSlice.blitNineSliceRegion(g, CinematicTextures.STAT_WIDGETS,
                        0, 0, 24, 16, 4,
                        CinematicTextures.STAT_WIDGETS_W, CinematicTextures.STAT_WIDGETS_H,
                        metaCursorX[0], pillY, pillW, pillH, spkAlpha);
                g.drawString(font, shownRole, metaCursorX[0] + 5,
                        DialogueChoiceLayout.centeredTextY(new Rect(metaCursorX[0], pillY, pillW, pillH), font.lineHeight),
                        CinematicPalette.withAlpha(
                                !civicRoleStr.isBlank() ? CinematicPalette.GOLD_ACCENT : CinematicPalette.GOLD_MUTED,
                                spkAlpha),
                        true);
            }
        }

        // Utility buttons (4 built-in + up to 2 extension header actions)
        drawUtilityHeaderButtons(g, layout, openAlpha, mouseX, mouseY, snapshot);

        // Wrapped dark-ink parchment text + typewriter reveal + vertical scroll
        Rect body = layout.dialogueBody();
        int step = DialogueChoiceLayout.lineStep(font.lineHeight);
        int visibleLines = Math.max(1, body.height() / step);
        int maxScroll = Math.max(0, wrappedQuestion.size() - visibleLines);
        dialogueScroll = Math.max(0, Math.min(maxScroll, dialogueScroll));

        boolean revealCompleteNow = motion.isRevealComplete()
                || motionSpec.mode() == McaConversationsConfig.MotionMode.OFF
                || ClientChoiceController.questionRevealMode() == McaConversationsConfig.QuestionReveal.OFF;
        float elapsedTicks = motion.questionElapsedTicks(partialTick);
        if (revealCompleteNow || questionLayout.typewriter().isComplete(elapsedTicks)) {
            motion.completeReveal();
            revealCompleteNow = true;
        }
        float timeSeconds = motion.now(partialTick) / 20.0F;

        g.enableScissor(body.x(), body.y() + activeOpenOffsetY, body.x() + body.width(), body.y() + body.height() + activeOpenOffsetY);
        try {
            EmotionTextRenderer.drawLines(
                    g, font, questionLayout,
                    body.x(), body.y(), step,
                    dialogueScroll, visibleLines,
                    CinematicPalette.PARCHMENT_INK, openAlpha,
                    false, false, 0,
                    elapsedTicks, timeSeconds, revealCompleteNow, motionSpec.mode());
        } finally {
            g.disableScissor();
        }

        if (maxScroll > 0) {
            Rect sb = layout.dialogueScrollbar();
            g.fill(sb.x() + 1, sb.y(), sb.x() + sb.width() - 1, sb.y() + sb.height(),
                    CinematicPalette.withAlpha(CinematicPalette.PARCHMENT_SCROLL_TRACK, openAlpha));
            int thumbH = Math.max(10, sb.height() * visibleLines / wrappedQuestion.size());
            int travel = Math.max(0, sb.height() - thumbH);
            int thumbY = sb.y() + Math.round(travel * (dialogueScroll / (float) maxScroll));
            g.fill(sb.x() + 1, thumbY, sb.x() + sb.width() - 1, thumbY + thumbH,
                    CinematicPalette.withAlpha(CinematicPalette.PARCHMENT_SCROLL_THUMB, openAlpha));
        }

        drawAmbientNeedsStrip(g, font, layout, box, openAlpha, mouseX, mouseY);
    }

    private void drawAmbientNeedsStrip(
            GuiGraphics g, Font font, CinematicLayout.Layout layout,
            Rect box, float openAlpha, int mouseX, int mouseY) {
        if (lastProfile == null) {
            return;
        }
        TownsteadClientInfoBridge.TownsteadCharacterSnapshot ts =
                lastProfile.townstead() != null ? lastProfile.townstead() : TownsteadClientInfoBridge.TownsteadCharacterSnapshot.EMPTY;
        dev.otectus.mcaconversations.client.heartstead.HeartsteadClientInfoBridge.HeartsteadCharacterSnapshot hs =
                lastProfile.heartstead() != null
                        ? lastProfile.heartstead()
                        : dev.otectus.mcaconversations.client.heartstead.HeartsteadClientInfoBridge.HeartsteadCharacterSnapshot.EMPTY;
        boolean hsStrip = dev.otectus.mcaconversations.McaConversationsConfig.heartsteadShowInNeedsStrip()
                && hs.anyShown();
        boolean showHealth = lastProfile.maxHealth() > 0.0F;
        if (!showHealth && !ts.anyNeedShown() && !hsStrip) {
            return;
        }
        int stripLeft = box.x() + 38;
        int stripRight = box.x() + box.width() - 8;
        int availW = stripRight - stripLeft;
        if (availW < 36) {
            return;
        }
        List<NeedChipSpec> chips = new ArrayList<>(5);
        if (showHealth) {
            int curHp = Math.round(lastProfile.health());
            int maxHp = Math.round(lastProfile.maxHealth());
            float hpPct = Math.max(0.0F, Math.min(1.0F, lastProfile.health() / lastProfile.maxHealth()));
            List<Component> tip = List.of(
                    Component.translatable("gui.mcaconversations.cinematic.info.need_chip.health", curHp, maxHp),
                    Component.translatable("gui.mcaconversations.cinematic.info.need_chip.hint"));
            chips.add(new NeedChipSpec(CinematicTextures.StatIcon.HEALTH, curHp + "/" + maxHp,
                    healthColor(hpPct), tip));
        }
        if (ts.hungerShown()) {
            List<Component> tip = new ArrayList<>();
            tip.add(Component.translatable("gui.mcaconversations.cinematic.info.need_chip.hunger",
                    ts.hungerState(), ts.hunger()));
            if (!ts.workBlockedReasonKey().isEmpty()) {
                tip.add(CinematicLabelResolver.resolveKeyOrHumanize(ts.workBlockedReasonKey()));
            }
            tip.add(Component.translatable("gui.mcaconversations.cinematic.info.need_chip.hint"));
            chips.add(new NeedChipSpec(CinematicTextures.StatIcon.HUNGER,
                    Integer.toString(ts.hunger()), ts.hungerColorArgb(), tip));
        }
        if (ts.thirstShown()) {
            List<Component> tip = List.of(
                    Component.translatable("gui.mcaconversations.cinematic.info.need_chip.thirst",
                            ts.thirstState(), ts.thirst()),
                    Component.translatable("gui.mcaconversations.cinematic.info.need_chip.hint"));
            chips.add(new NeedChipSpec(CinematicTextures.StatIcon.THIRST,
                    Integer.toString(ts.thirst()), ts.thirstColorArgb(), tip));
        }
        if (ts.fatigueShown()) {
            List<Component> tip = new ArrayList<>();
            tip.add(Component.translatable("gui.mcaconversations.cinematic.info.need_chip.energy",
                    ts.fatigueState(), ts.energy()));
            if (ts.collapsed()) {
                tip.add(Component.translatable("gui.mcaconversations.cinematic.info.status.collapsed"));
            }
            tip.add(Component.translatable("gui.mcaconversations.cinematic.info.need_chip.hint"));
            chips.add(new NeedChipSpec(CinematicTextures.StatIcon.ENERGY,
                    Integer.toString(ts.energy()), ts.fatigueColorArgb(), tip));
        }
        if (ts.temperatureShown()) {
            String tempStr = formatTenths(ts.bodyTempTenths(), ts.fahrenheit());
            List<Component> tip = new ArrayList<>();
            if (!ts.tempTooltip().getString().isBlank()) {
                tip.add(ts.tempTooltip());
            } else {
                tip.add(Component.translatable("gui.mcaconversations.cinematic.info.temperature")
                        .append(": ").append(ts.tempTier()));
            }
            tip.add(Component.translatable("gui.mcaconversations.cinematic.info.need_chip.hint"));
            chips.add(new NeedChipSpec(CinematicTextures.StatIcon.TEMPERATURE,
                    tempStr, ts.tempColorArgb(), tip));
        }
        if (hsStrip && ts.scheduleActivity().getString().isBlank() && !hs.activeActivity().isEmpty()) {
            List<Component> tip = List.of(
                    Component.translatable("gui.mcaconversations.heartstead.sheet.activity", hs.activeActivity()),
                    Component.translatable("gui.mcaconversations.cinematic.info.need_chip.hint"));
            String compact = hs.activeActivity().length() > 14
                    ? hs.activeActivity().substring(0, 13) + "…" : hs.activeActivity();
            chips.add(new NeedChipSpec(CinematicTextures.StatIcon.SCHEDULE, compact, 0xFF7AD7D0, tip));
        }
        if (hsStrip && !hs.emotion().isEmpty()) {
            List<Component> tip = new ArrayList<>();
            tip.add(Component.translatable("gui.mcaconversations.heartstead.sheet.emotion", hs.emotion()));
            if (!hs.thoughtItem().isEmpty()) {
                tip.add(Component.translatable("gui.mcaconversations.heartstead.sheet.thought", hs.thoughtItem()));
            }
            tip.add(Component.translatable("gui.mcaconversations.cinematic.info.need_chip.hint"));
            String compact = hs.emotion().length() > 12 ? hs.emotion().substring(0, 11) + "…" : hs.emotion();
            chips.add(new NeedChipSpec(CinematicTextures.StatIcon.ENERGY, compact, 0xFFE6C875, tip));
        }
        if (chips.isEmpty()) {
            return;
        }
        int gap = 3;
        int chipH = Math.max(16, font.lineHeight + 7);
        int maxAllowedBottom = layout.lowerPanel().y() - 3;
        int chipY = Math.min(box.y() + box.height() - chipH / 2, maxAllowedBottom - chipH);

        List<NeedChipSpec> fitted = new ArrayList<>(chips.size());
        List<Integer> fittedWidths = new ArrayList<>(chips.size());
        int usedW = 0;
        for (NeedChipSpec chip : chips) {
            int w = 4 + CinematicTextures.STAT_ICON_DRAW_SIZE + 2 + font.width(chip.text()) + 4;
            int nextW = fitted.isEmpty() ? w : usedW + gap + w;
            if (nextW > availW) {
                break;
            }
            fitted.add(chip);
            fittedWidths.add(w);
            usedW = nextW;
        }
        if (fitted.isEmpty()) {
            return;
        }

        int cursorRight = stripRight;
        for (int i = fitted.size() - 1; i >= 0; i--) {
            NeedChipSpec chip = fitted.get(i);
            int w = fittedWidths.get(i);
            int x = cursorRight - w;
            Rect r = new Rect(x, chipY, w, chipH);
            placedNeedChips.add(new PlacedNeedChip(r, chip.tooltip()));
            boolean hovered = r.contains(mouseX, mouseY);
            CinematicNineSlice.blitNineSliceRegion(g, CinematicTextures.STAT_WIDGETS,
                    hovered ? 24 : 0, 0, 24, 16, 4,
                    CinematicTextures.STAT_WIDGETS_W, CinematicTextures.STAT_WIDGETS_H,
                    r.x(), r.y(), r.width(), r.height(), openAlpha);
            CinematicNineSlice.blitSprite(g, CinematicTextures.STAT_ICONS,
                    r.x() + 4, r.y() + (r.height() - CinematicTextures.STAT_ICON_DRAW_SIZE) / 2,
                    CinematicTextures.STAT_ICON_DRAW_SIZE, CinematicTextures.STAT_ICON_DRAW_SIZE,
                    chip.icon().tightU(), chip.icon().tightV(),
                    CinematicTextures.STAT_ICON_DRAW_SIZE, CinematicTextures.STAT_ICON_DRAW_SIZE,
                    CinematicTextures.STAT_ICON_ATLAS_W, CinematicTextures.STAT_ICON_ATLAS_H, openAlpha);
            g.drawString(font, chip.text(), r.x() + 18,
                    DialogueChoiceLayout.centeredTextY(r, font.lineHeight),
                    CinematicPalette.withAlpha(chip.colorArgb(), openAlpha), true);
            if (hovered) {
                pendingTooltipLines = chip.tooltip();
            }
            cursorRight = x - gap;
        }
    }

    private static int healthColor(float hpPct) {
        if (hpPct >= 0.6F) {
            return 0xFF7CB86B;
        }
        if (hpPct >= 0.3F) {
            return 0xFFDCA840;
        }
        return 0xFFD45B56;
    }

    private record NeedChipSpec(CinematicTextures.StatIcon icon, String text, int colorArgb, List<Component> tooltip) {
    }

    private void drawEntityPortrait(GuiGraphics graphics, Rect frame, LivingEntity speaker) {
        dev.otectus.mcaconversations.client.dialogue.SpeakerPortraitRenderer.render(graphics, frame, 4, speaker);
    }

    private void drawUtilityHeaderButtons(
            GuiGraphics g, CinematicLayout.Layout layout, float alpha,
            int mouseX, int mouseY, CinematicMenuModel.Snapshot snapshot) {
        List<Rect> rects = layout.utilityButtons();
        UtilityDrawer[] drawers = {UtilityDrawer.INFO, UtilityDrawer.COMMUNITY,
                UtilityDrawer.HISTORY, UtilityDrawer.SETTINGS};
        CinematicTextures.Icon[] icons = {
                CinematicTextures.Icon.UTIL_HEART,
                CinematicTextures.Icon.UTIL_PEOPLE,
                CinematicTextures.Icon.UTIL_HISTORY,
                CinematicTextures.Icon.UTIL_SETTINGS
        };
        String[] tipKeys = {
                "gui.mcaconversations.cinematic.util.info",
                "gui.mcaconversations.cinematic.util.community",
                "gui.mcaconversations.cinematic.util.history",
                "gui.mcaconversations.cinematic.util.settings"
        };

        for (int i = 0; i < rects.size(); i++) {
            Rect r = rects.get(i);
            boolean hovered = r.contains(mouseX, mouseY);
            if (i < BUILTIN_UTILITIES) {
                boolean active = activeDrawer == drawers[i];
                int uOffset = active ? 40 : (hovered ? 20 : 0);
                CinematicNineSlice.blitSprite(g, CinematicTextures.UTILITY_BUTTON,
                        r.x(), r.y(), r.width(), r.height(),
                        uOffset, 0, 20, 20, 60, 20, alpha);
                CinematicNineSlice.blitSprite(g, CinematicTextures.ICONS,
                        r.x() + (r.width() - 16) / 2, r.y() + (r.height() - 16) / 2, 16, 16,
                        icons[i].u(), icons[i].v(), CinematicTextures.ICON_SIZE, CinematicTextures.ICON_SIZE,
                        CinematicTextures.ICON_ATLAS_SIZE, CinematicTextures.ICON_ATLAS_SIZE, alpha);
                if (hovered) {
                    pendingTooltip = Component.translatable(tipKeys[i]);
                }
            } else {
                int extIdx = i - BUILTIN_UTILITIES;
                if (extIdx < snapshot.headerActions().size()) {
                    CinematicMenuModel.HeaderExtensionEntry ext = snapshot.headerActions().get(extIdx);
                    boolean active = activeDrawer == UtilityDrawer.EXTENSION
                            && ext.extensionId().equals(activeExtensionDrawerExtId)
                            && ext.spec().id().equals(activeExtensionDrawerPanelId);
                    int uOffset = active ? 40 : (hovered ? 20 : 0);
                    CinematicNineSlice.blitSprite(g, CinematicTextures.UTILITY_BUTTON,
                            r.x(), r.y(), r.width(), r.height(),
                            uOffset, 0, 20, 20, 60, 20, alpha);
                    if (ext.spec().iconTexture() != null) {
                        CinematicNineSlice.blitSprite(g, ext.spec().iconTexture(),
                                r.x() + (r.width() - 16) / 2, r.y() + (r.height() - 16) / 2, 16, 16,
                                ext.spec().iconU(), ext.spec().iconV(),
                                ext.spec().iconWidth(), ext.spec().iconHeight(),
                                ext.spec().textureWidth(), ext.spec().textureHeight(), alpha);
                    }
                    if (ext.spec().hasBadge()) {
                        CinematicNineSlice.blitSprite(g, CinematicTextures.ORNAMENTS,
                                r.x() + r.width() - 6, r.y() - 1, 7, 7,
                                24, 0, 7, 7, 64, 32, alpha);
                    }
                    if (hovered && !ext.spec().tooltip().getString().isEmpty()) {
                        pendingTooltip = ext.spec().tooltip();
                    }
                }
            }
        }
    }

    private void drawNotifications(
            GuiGraphics g, Font font, CinematicLayout.Layout layout,
            CinematicMenuModel.Snapshot snapshot, float openAlpha, float partialTick) {
        if (snapshot.notifications().isEmpty()) {
            return;
        }
        CinematicNotificationSpec n = snapshot.notifications().get(0);
        if (motion.notificationElapsed(partialTick) > n.durationTicks()) {
            return;
        }
        Rect b = layout.notificationBanner();
        CinematicNineSlice.blitNineSlice(g, CinematicTextures.NAMEPLATE_FRAME, 36, 24, 8,
                b.x(), b.y(), b.width(), b.height(), openAlpha);
        int textX = b.x() + 10;
        if (n.iconTexture() != null) {
            int iconX = b.x() + 8;
            int iconY = b.y() + (b.height() - 16) / 2;
            // Heartstead's quest notice supplies our atlas. The notification SPI has no UV fields.
            if (CinematicTextures.ICONS.equals(n.iconTexture())) {
                CinematicOptionArt.Sprite.icon(CinematicTextures.Icon.QUESTS).draw(g, iconX, iconY, openAlpha);
            } else {
                CinematicNineSlice.blitSprite(g, n.iconTexture(), iconX, iconY,
                        16, 16, 0, 0, 16, 16, 16, 16, openAlpha);
            }
            textX += 20;
        }
        int color = n.accentColor() != 0 ? n.accentColor() : CinematicPalette.CYAN_TEXT;
        g.drawString(font, font.plainSubstrByWidth(n.text().getString(), Math.max(40, b.width() - (textX - b.x()) - 8)),
                textX, DialogueChoiceLayout.centeredTextY(b, font.lineHeight),
                CinematicPalette.withAlpha(color, openAlpha), true);
    }

    private void drawLowerPanel(
            GuiGraphics g, Font font, CinematicLayout.Layout layout,
            CinematicMenuModel.Snapshot snapshot, List<CinematicMenuModel.OptionEntry> activeOptions,
            ConversationMotionSpec motionSpec, float openAlpha, float partialTick,
            int mouseX, int mouseY, boolean mouseMoved) {
        Rect panel = layout.lowerPanel();
        CinematicNineSlice.blitNineSlice(g, CinematicTextures.PANEL_CHARCOAL, 48, 48, 12,
                panel.x(), panel.y(), panel.width(), panel.height(), openAlpha);

        // Left category sidebar
        drawCategorySidebar(g, font, layout, snapshot.categories(), openAlpha, mouseX, mouseY);

        // Recessed column divider
        int divX = layout.dividerX();
        int divTop = panel.y() + 10;
        int divBot = panel.y() + panel.height() - 10;
        g.fill(divX, divTop, divX + 1, divBot,
                CinematicPalette.withAlpha(CinematicPalette.GOLD_DIVIDER, openAlpha));

        float catAlpha = openAlpha * motion.categoryAlpha(partialTick, motionSpec);

        // Right pane: either active utility drawer or active category options
        if (activeDrawer != UtilityDrawer.NONE) {
            placedRows.clear();
            rawOptionDocRects.clear();
            breadcrumbBackRect = null;
            drawUtilityDrawer(g, font, layout, catAlpha, mouseX, mouseY, mouseMoved);
        } else {
            placedDrawerRows.clear();
            rawDrawerDocRects.clear();
            drawerBackRect = null;
            drawOptionsPane(g, font, layout, snapshot, activeOptions, catAlpha, mouseX, mouseY, mouseMoved);
        }
    }

    private void drawCategorySidebar(
            GuiGraphics g, Font font, CinematicLayout.Layout layout,
            List<CinematicMenuModel.CategoryEntry> categories,
            float alpha, int mouseX, int mouseY) {
        placedCategories.clear();
        Rect pane = layout.categoryPane();
        int rowH = Math.max(20, font.lineHeight + 11);
        int gap = 2;
        categoriesDocHeight = categories.isEmpty() ? 0 : categories.size() * rowH + (categories.size() - 1) * gap;
        int maxCatScroll = Math.max(0, categoriesDocHeight - pane.height());
        categoryScroll = Math.max(0, Math.min(maxCatScroll, categoryScroll));

        g.enableScissor(pane.x(), pane.y() + activeOpenOffsetY, pane.x() + pane.width(), pane.y() + pane.height() + activeOpenOffsetY);
        try {
            int y = pane.y() - categoryScroll;
            for (int i = 0; i < categories.size(); i++) {
                CinematicMenuModel.CategoryEntry cat = categories.get(i);
                Rect r = new Rect(pane.x(), y, pane.width(), rowH);
                boolean active = activeDrawer == UtilityDrawer.NONE && cat.id().equals(selectedCategoryId);
                boolean hovered = r.contains(mouseX, mouseY);
                if (hovered) {
                    CinematicNineSlice.blitNineSlice(g, CinematicTextures.ROW_HOVER, 32, 20, 6,
                            r.x(), r.y(), r.width(), r.height(), alpha * 0.75F);
                }
                if (active) {
                    int notch = CinematicPalette.withAlpha(CinematicPalette.CATEGORY_NOTCH, alpha);
                    DialogueCardSkin.selectionArrow(g, r, notch);
                }

                int iconX = layout.compactCategories() ? r.x() + (r.width() - 16) / 2 : r.x() + 7;
                int iconY = r.y() + (r.height() - 16) / 2;
                if (cat.customIconTexture() != null) {
                    CinematicNineSlice.blitSprite(g, cat.customIconTexture(), iconX, iconY, 16, 16,
                            cat.customU(), cat.customV(), cat.customW(), cat.customH(),
                            cat.texW(), cat.texH(), alpha);
                } else {
                    CinematicNineSlice.blitSprite(g, CinematicTextures.ICONS, iconX, iconY, 16, 16,
                            cat.fallbackIcon().u(), cat.fallbackIcon().v(),
                            CinematicTextures.ICON_SIZE, CinematicTextures.ICON_SIZE,
                            CinematicTextures.ICON_ATLAS_SIZE, CinematicTextures.ICON_ATLAS_SIZE, alpha);
                }

                if (!layout.compactCategories()) {
                    int textX = iconX + 19;
                    int reserve = cat.hasNewBadge() ? 12 : 4;
                    int maxLabelW = Math.max(16, r.x() + r.width() - reserve - textX);
                    String str = CinematicLabelResolver.resolveComponentOrHumanize(cat.label()).getString();
                    String shown = font.width(str) > maxLabelW
                            ? font.plainSubstrByWidth(str, Math.max(8, maxLabelW - font.width(".."))) + ".."
                            : str;
                    if (hovered && !shown.equals(str)) {
                        pendingTooltip = cat.label();
                    }
                    g.drawString(font, shown, textX,
                            DialogueChoiceLayout.centeredTextY(r, font.lineHeight),
                            CinematicPalette.withAlpha(active
                                    ? CinematicPalette.TEXT_FOCUSED : CinematicPalette.TEXT_PRIMARY, alpha),
                            true);
                } else if (hovered) {
                    pendingTooltip = cat.label();
                }

                if (cat.hasNewBadge()) {
                    CinematicNineSlice.blitSprite(g, CinematicTextures.ORNAMENTS,
                            r.x() + r.width() - 10, r.y() + (r.height() - 7) / 2, 7, 7,
                            24, 0, 7, 7, 64, 32, alpha);
                }

                // Store clipped hit rect inside sidebar viewport
                int clipTop = Math.max(r.y(), pane.y());
                int clipBot = Math.min(r.y() + r.height(), pane.y() + pane.height());
                if (clipBot > clipTop) {
                    placedCategories.add(new PlacedCategory(
                            new Rect(r.x(), clipTop, r.width(), clipBot - clipTop), i, cat));
                }
                y += rowH + gap;
            }
        } finally {
            g.disableScissor();
        }
    }

    private void drawOptionsPane(
            GuiGraphics g, Font font, CinematicLayout.Layout layout,
            CinematicMenuModel.Snapshot snapshot, List<CinematicMenuModel.OptionEntry> options,
            float alpha, int mouseX, int mouseY, boolean mouseMoved) {
        placedRows.clear();
        rawOptionDocRects.clear();
        breadcrumbBackRect = null;

        Component kingdomsCrumb = (lastInput != null && isDynamicAudienceCategory(lastInput.villagerId(), selectedCategoryId))
                ? dev.otectus.mcaconversations.client.kingdoms.ClientDynamicAudienceState
                        .breadcrumbFor(lastInput.villagerId(), selectedCategoryId).orElse(null)
                : null;
        Component activeBreadcrumb = kingdomsCrumb != null
                ? kingdomsCrumb
                : (CinematicMenuModel.CAT_CONVERSATIONS.equals(selectedCategoryId) ? snapshot.breadcrumb() : null);
        boolean showBreadcrumbBack = kingdomsCrumb != null
                ? (lastInput != null && dev.otectus.mcaconversations.client.kingdoms.ClientDynamicAudienceState
                        .canBackInCategory(lastInput.villagerId(), selectedCategoryId))
                : snapshot.hasBackInDialogue();

        if (layout.optionsHeader() != null && activeBreadcrumb != null) {
            Rect hdr = layout.optionsHeader();
            if (showBreadcrumbBack) {
                Component back = Component.translatable("gui.mcaconversations.utility.back");
                int bw = Math.max(36, font.width(back) + 18);
                breadcrumbBackRect = new Rect(hdr.x(), hdr.y(), bw, hdr.height());
                boolean hovered = breadcrumbBackRect.contains(mouseX, mouseY);
                CinematicNineSlice.blitNineSlice(g,
                        hovered ? CinematicTextures.ROW_HOVER : CinematicTextures.ROW_IDLE,
                        32, 20, 6, breadcrumbBackRect.x(), breadcrumbBackRect.y(),
                        breadcrumbBackRect.width(), breadcrumbBackRect.height(), alpha);
                CinematicNineSlice.blitSprite(g, CinematicTextures.ICONS,
                        breadcrumbBackRect.x() + 4, breadcrumbBackRect.y() + (breadcrumbBackRect.height() - 8) / 2,
                        8, 8, CinematicTextures.Icon.BACK.u(), CinematicTextures.Icon.BACK.v(),
                        CinematicTextures.ICON_SIZE, CinematicTextures.ICON_SIZE,
                        CinematicTextures.ICON_ATLAS_SIZE, CinematicTextures.ICON_ATLAS_SIZE, alpha);
                g.drawString(font, back, breadcrumbBackRect.x() + 14,
                        DialogueChoiceLayout.centeredTextY(breadcrumbBackRect, font.lineHeight),
                        CinematicPalette.withAlpha(CinematicPalette.TEXT_PRIMARY, alpha), true);
            }
            int crumbX = breadcrumbBackRect != null ? breadcrumbBackRect.x() + breadcrumbBackRect.width() + 8 : hdr.x();
            int crumbW = Math.max(20, hdr.x() + hdr.width() - crumbX);
            String crumb = font.plainSubstrByWidth(
                    CinematicLabelResolver.resolveComponentOrHumanize(activeBreadcrumb).getString(), crumbW);
            int separator = crumb.indexOf('›');
            Component trail = separator < 0 ? Component.literal(crumb)
                    : Component.empty().append(crumb.substring(0, separator))
                            .append(UiSymbols.glyph("›")).append(crumb.substring(separator + 1));
            g.drawString(font, trail, crumbX, DialogueChoiceLayout.centeredTextY(hdr, font.lineHeight),
                    CinematicPalette.withAlpha(CinematicPalette.GOLD_ACCENT, alpha), true);
        }

        Rect vp = layout.optionsViewport();
        int step = DialogueChoiceLayout.lineStep(font.lineHeight);
        boolean showNums = ClientChoiceController.numericShortcutsEnabled();
        int rowGap = 2;
        int minRowH = Math.max(20, font.lineHeight + 10);

        List<List<FormattedCharSequence>> wrappedLabels = new ArrayList<>(options.size());
        List<Integer> rowHeights = new ArrayList<>(options.size());
        int docH = 0;

        for (int i = 0; i < options.size(); i++) {
            CinematicMenuModel.OptionEntry opt = options.get(i);
            int keycapW = (showNums && opt.shortcutNumber() > 0) ? 16 : 0;
            int badgeW = !opt.badgeText().isEmpty() ? font.width(opt.badgeText()) + 12 : 0;
            int lockW = (opt.state() == CinematicMenuModel.OptionState.DISABLED && !opt.informational()) ? 20 : 0;
            int textW = Math.max(40, vp.width() - 30 - keycapW - badgeW - lockW - 8);
            Component resolvedOptLabel = CinematicLabelResolver.resolveComponentOrHumanize(opt.label());
            List<FormattedCharSequence> lines = font.split(resolvedOptLabel, textW);
            if (lines.isEmpty()) {
                lines = List.of(FormattedCharSequence.EMPTY);
            }
            wrappedLabels.add(lines);
            int rh = Math.max(minRowH, lines.size() * step + 8);
            rowHeights.add(rh);
            docH += (i == 0 ? 0 : rowGap) + rh;
        }
        optionsDocHeight = docH;

        int maxScroll = Math.max(0, docH - vp.height());
        optionsScroll = Math.max(0, Math.min(maxScroll, optionsScroll));

        // Update pointer hover focus cleanly (only when pointer actually moved so keyboard focus sticks)
        int docY = 0;
        for (int i = 0; i < options.size(); i++) {
            int rh = rowHeights.get(i);
            rawOptionDocRects.add(new Rect(vp.x(), docY, vp.width(), rh));
            Rect rawRect = new Rect(vp.x(), vp.y() + docY - optionsScroll, vp.width(), rh);
            int clipTop = Math.max(rawRect.y(), vp.y());
            int clipBot = Math.min(rawRect.y() + rawRect.height(), vp.y() + vp.height());
            if (clipBot > clipTop) {
                Rect hitRect = new Rect(rawRect.x(), clipTop, rawRect.width(), clipBot - clipTop);
                placedRows.add(new PlacedRow(hitRect, i, options.get(i)));
                if (mouseMoved && hitRect.contains(mouseX, mouseY)) {
                    setFocusedOption(i, options);
                }
            }
            docY += rh + rowGap;
        }

        // Render rows scissored inside optionsViewport
        g.enableScissor(vp.x(), vp.y() + activeOpenOffsetY, vp.x() + vp.width(), vp.y() + vp.height() + activeOpenOffsetY);
        try {
            CinematicOptionArt.UniqueResolver resolver = new CinematicOptionArt.UniqueResolver();
            int y = vp.y() - optionsScroll;
            for (int i = 0; i < options.size(); i++) {
                CinematicMenuModel.OptionEntry opt = options.get(i);
                int rh = rowHeights.get(i);
                Rect r = new Rect(vp.x(), y, vp.width(), rh);
                CinematicOptionArt.Sprite art = opt.iconStack().isPresent()
                        ? null : CinematicOptionArt.forOption(opt, resolver);
                if (y + rh <= vp.y() || y >= vp.y() + vp.height()) {
                    y += rh + rowGap;
                    continue;
                }
                boolean focused = i == focusedOptionIndex;
                boolean hovered = r.contains(mouseX, mouseY) && vp.contains(mouseX, mouseY);
                boolean disabled = opt.state() == CinematicMenuModel.OptionState.DISABLED;

                if (focused && !disabled) {
                    CinematicNineSlice.blitNineSlice(g, CinematicTextures.SELECTION_CYAN, 36, 24, 8,
                            r.x(), r.y(), r.width(), r.height(), alpha);
                } else if (disabled && !opt.informational()) {
                    CinematicNineSlice.blitNineSlice(g, CinematicTextures.ROW_DISABLED, 32, 20, 6,
                            r.x(), r.y(), r.width(), r.height(), alpha);
                } else if (hovered && !opt.informational()) {
                    CinematicNineSlice.blitNineSlice(g, CinematicTextures.ROW_HOVER, 32, 20, 6,
                            r.x(), r.y(), r.width(), r.height(), alpha);
                } else {
                    CinematicNineSlice.blitNineSlice(g, CinematicTextures.ROW_IDLE, 32, 20, 6,
                            r.x(), r.y(), r.width(), r.height(), alpha);
                }

                float iconAlpha = (disabled && !opt.informational()) ? alpha * 0.45F : alpha;
                int iconX = r.x() + 8;
                int iconY = r.y() + (r.height() - 16) / 2;
                if (opt.iconStack().isPresent()) {
                    ItemStack stack = opt.iconStack().get();
                    g.renderItem(stack, iconX, iconY);
                } else if (art != null) {
                    art.draw(g, iconX, iconY, iconAlpha);
                }

                int textX = iconX + 22;
                if (showNums && opt.shortcutNumber() > 0) {
                    int reserve = opt.badgeText().isEmpty()
                            ? ((disabled && !opt.informational()) ? 20 : 0)
                            : font.width(opt.badgeText()) + 12;
                    int keyX = r.x() + r.width() - reserve - 20;
                    drawHintKeycap(g, font, Integer.toString(opt.shortcutNumber()), keyX,
                            r.y() + (rh - 13) / 2, 13, 13, iconAlpha * 0.86F);
                }

                List<FormattedCharSequence> lines = wrappedLabels.get(i);
                int totalTextH = lines.size() * step - 1;
                int lineY = r.y() + Math.max(4, (r.height() - totalTextH) / 2);
                int textCol = opt.informational() ? CinematicPalette.TEXT_MUTED
                        : (disabled ? CinematicPalette.TEXT_DISABLED
                        : (focused ? CinematicPalette.TEXT_FOCUSED : CinematicPalette.TEXT_PRIMARY));
                for (FormattedCharSequence line : lines) {
                    g.drawString(font, line, textX, lineY,
                            CinematicPalette.withAlpha(textCol, alpha), true);
                    lineY += step;
                }

                // Right badge / padlock
                if (!opt.badgeText().isEmpty()) {
                    int[] badgeColors = badgeColorsFor(opt.badgeKind());
                    int bw = font.width(opt.badgeText()) + 8;
                    int bh = font.lineHeight + 3;
                    int bx = r.x() + r.width() - bw - 7;
                    int by = r.y() + (r.height() - bh) / 2;
                    g.fill(bx, by, bx + bw, by + bh, CinematicPalette.withAlpha(badgeColors[0], alpha));
                    g.renderOutline(bx, by, bw, bh, CinematicPalette.withAlpha(badgeColors[1], alpha));
                    boolean symbol = CinematicTextures.ICONS.equals(opt.customIconTexture())
                            && ("!".equals(opt.badgeText()) || "?".equals(opt.badgeText()));
                    int tint = CinematicPalette.withAlpha(badgeColors[2], alpha);
                    if (symbol) {
                        Component badge = UiSymbols.glyph(opt.badgeText());
                        g.drawString(font, badge, bx + (bw - font.width(badge)) / 2, by + 2, tint, false);
                    } else {
                        g.drawString(font, opt.badgeText(), bx + 4, by + 2, tint, false);
                    }
                } else if (disabled && !opt.informational()) {
                    CinematicNineSlice.blitSprite(g, CinematicTextures.ICONS,
                            r.x() + r.width() - 21, r.y() + (r.height() - 16) / 2, 16, 16,
                            CinematicTextures.Icon.LOCKED.u(), CinematicTextures.Icon.LOCKED.v(),
                            CinematicTextures.ICON_SIZE, CinematicTextures.ICON_SIZE,
                            CinematicTextures.ICON_ATLAS_SIZE, CinematicTextures.ICON_ATLAS_SIZE, alpha * 0.85F);
                }

                if (hovered) {
                    if (!opt.tooltipLines().isEmpty()) {
                        pendingTooltipLines = opt.tooltipLines();
                    } else if (opt.disabledReason() != null && !opt.disabledReason().getString().isBlank()) {
                        pendingTooltip = opt.disabledReason();
                    }
                }

                y += rh + rowGap;
            }
        } finally {
            g.disableScissor();
        }

        drawOptionsScrollbar(g, layout.optionsScrollbar(), vp.height(), optionsDocHeight, optionsScroll, alpha, mouseX, mouseY);
    }

    private void drawUtilityDrawer(
            GuiGraphics g, Font font, CinematicLayout.Layout layout,
            float alpha, int mouseX, int mouseY, boolean mouseMoved) {
        placedDrawerRows.clear();
        rawDrawerDocRects.clear();
        Rect vp = layout.optionsViewport();
        int step = DialogueChoiceLayout.lineStep(font.lineHeight);
        int headerH = Math.max(20, font.lineHeight + 8);

        Component backLabel = Component.translatable("gui.mcaconversations.utility.back");
        int backW = Math.max(46, font.width(backLabel) + 25);
        drawerBackRect = new Rect(vp.x() + vp.width() - backW, vp.y(), backW, headerH);
        boolean backHovered = drawerBackRect.contains(mouseX, mouseY);

        Component title = switch (activeDrawer) {
            case INFO -> Component.translatable("gui.mcaconversations.cinematic.info.title");
            case COMMUNITY -> Component.translatable("gui.mcaconversations.cinematic.community.title");
            case HISTORY -> Component.translatable("gui.mcaconversations.history.title");
            case SETTINGS -> Component.translatable("gui.mcaconversations.settings.title");
            case EXTENSION -> resolveExtensionDrawerTitle();
            default -> Component.empty();
        };

        g.drawString(font, title, vp.x() + 4, DialogueChoiceLayout.centeredTextY(drawerBackRect, font.lineHeight),
                CinematicPalette.withAlpha(CinematicPalette.GOLD_ACCENT, alpha), true);
        CinematicNineSlice.blitNineSlice(g,
                backHovered ? CinematicTextures.SELECTION_CYAN : CinematicTextures.ROW_IDLE,
                backHovered ? 36 : 32, backHovered ? 24 : 20, backHovered ? 8 : 6,
                drawerBackRect.x(), drawerBackRect.y(), drawerBackRect.width(), drawerBackRect.height(), alpha);
        CinematicNineSlice.blitSprite(g, CinematicTextures.ICONS,
                drawerBackRect.x() + 3, drawerBackRect.y() + (drawerBackRect.height() - 16) / 2,
                16, 16, CinematicTextures.Icon.BACK.u(), CinematicTextures.Icon.BACK.v(),
                CinematicTextures.ICON_SIZE, CinematicTextures.ICON_SIZE,
                CinematicTextures.ICON_ATLAS_SIZE, CinematicTextures.ICON_ATLAS_SIZE, alpha);
        g.drawString(font, backLabel, drawerBackRect.x() + 21,
                DialogueChoiceLayout.centeredTextY(drawerBackRect, font.lineHeight),
                CinematicPalette.withAlpha(CinematicPalette.TEXT_PRIMARY, alpha), true);

        int bodyTopOffset = headerH + 4;
        if (activeDrawer == UtilityDrawer.INFO) {
            int tabY = vp.y() + headerH + 3;
            int tabH = Math.max(15, font.lineHeight + 6);
            int tabGap = 4;
            InfoTab[] tabs = InfoTab.values();
            Component[] tabLabels = {
                    Component.translatable("gui.mcaconversations.cinematic.info.tab.overview"),
                    Component.translatable("gui.mcaconversations.cinematic.info.tab.needs"),
                    Component.translatable("gui.mcaconversations.cinematic.info.tab.genetics")
            };
            int tabW = Math.max(40, (vp.width() - tabGap * (tabs.length - 1)) / tabs.length);
            int tx = vp.x();
            for (int i = 0; i < tabs.length; i++) {
                int w = (i == tabs.length - 1) ? (vp.x() + vp.width() - tx) : tabW;
                Rect tr = new Rect(tx, tabY, w, tabH);
                placedInfoTabs.add(new PlacedInfoTab(tr, tabs[i]));
                boolean active = tabs[i] == activeInfoTab;
                boolean hovered = tr.contains(mouseX, mouseY);
                CinematicNineSlice.blitNineSlice(g,
                        active ? CinematicTextures.SELECTION_CYAN
                                : (hovered ? CinematicTextures.ROW_HOVER : CinematicTextures.ROW_IDLE),
                        active ? 36 : 32, active ? 24 : 20, active ? 8 : 6,
                        tr.x(), tr.y(), tr.width(), tr.height(), alpha);
                String raw = tabLabels[i].getString();
                String shown = font.width(raw) > tr.width() - 8
                        ? font.plainSubstrByWidth(raw, Math.max(8, tr.width() - 8 - font.width(".."))) + ".."
                        : raw;
                g.drawCenteredString(font, shown, tr.x() + tr.width() / 2,
                        DialogueChoiceLayout.centeredTextY(tr, font.lineHeight),
                        CinematicPalette.withAlpha(active ? CinematicPalette.TEXT_FOCUSED : CinematicPalette.TEXT_PRIMARY, alpha));
                if (hovered && !shown.equals(raw)) {
                    pendingTooltip = tabLabels[i];
                }
                tx += w + tabGap;
            }
            bodyTopOffset = headerH + tabH + 6;
        }

        List<DrawerEntry> entries = buildDrawerEntries();
        Rect body = new Rect(vp.x(), vp.y() + bodyTopOffset, vp.width(), Math.max(step, vp.height() - bodyTopOffset));
        lastDrawerBodyHeight = body.height();
        int valCol = 0;
        for (DrawerEntry e : entries) {
            if (e.value() != null) {
                valCol = Math.max(valCol, font.width(e.value()) + 10);
            }
        }
        int labelW = Math.max(20, body.width() - valCol - 12);
        List<List<FormattedCharSequence>> wrapped = new ArrayList<>(entries.size());
        int docH = 0;
        for (DrawerEntry e : entries) {
            int leftIndent = e.actionable() ? 21 : (e.statIcon() != null ? 15 : 0);
            List<FormattedCharSequence> lines = font.split(e.label(), Math.max(16, labelW - leftIndent));
            if (lines.isEmpty()) {
                lines = List.of(FormattedCharSequence.EMPTY);
            }
            wrapped.add(lines);
            int barExtra = e.barRatio() >= 0.0F ? 8 : 0;
            int minContentH = e.actionable() ? Math.max(20, lines.size() * step + 6)
                    : (e.statIcon() != null ? Math.max(14, lines.size() * step + 2) : lines.size() * step + 2);
            int rowH = minContentH + barExtra;
            rawDrawerDocRects.add(new Rect(body.x(), docH, body.width(), rowH));
            docH += rowH + 2;
        }
        drawerDocHeight = Math.max(0, docH - 2);
        int maxScroll = Math.max(0, drawerDocHeight - body.height());
        drawerScroll = Math.max(0, Math.min(maxScroll, drawerScroll));

        g.enableScissor(body.x(), body.y() + activeOpenOffsetY, body.x() + body.width(), body.y() + body.height() + activeOpenOffsetY);
        try {
            CinematicOptionArt.UniqueResolver drawerResolver = new CinematicOptionArt.UniqueResolver();
            for (int i = 0; i < entries.size(); i++) {
                DrawerEntry e = entries.get(i);
                List<FormattedCharSequence> lines = wrapped.get(i);
                Rect docRect = rawDrawerDocRects.get(i);
                int y = body.y() + docRect.y() - drawerScroll;
                int rowH = docRect.height();
                Rect r = new Rect(body.x(), y, body.width(), rowH);
                int barReserve = e.barRatio() >= 0.0F ? 8 : 0;
                if (e.actionable()) {
                    boolean hovered = r.contains(mouseX, mouseY) && body.contains(mouseX, mouseY);
                    if (mouseMoved && hovered) {
                        drawerSelectedIndex = i;
                    }
                    boolean selected = i == drawerSelectedIndex;
                    CinematicNineSlice.blitNineSlice(g,
                            selected ? CinematicTextures.SELECTION_CYAN : (hovered ? CinematicTextures.ROW_HOVER : CinematicTextures.ROW_IDLE),
                            selected ? 36 : 32, selected ? 24 : 20, selected ? 8 : 6,
                            r.x(), r.y(), r.width(), r.height(), alpha);
                    String key = EcosystemWidgetHarvester.extractKey(e.label());
                    CinematicOptionArt.Sprite art = CinematicOptionArt.forDrawerKey(key, drawerResolver);
                    int iy = y + (rowH - 16) / 2;
                    art.draw(g, r.x() + 6, iy, alpha);
                    int clipTop = Math.max(r.y(), body.y());
                    int clipBot = Math.min(r.y() + r.height(), body.y() + body.height());
                    if (clipBot > clipTop) {
                        placedDrawerRows.add(new PlacedDrawerRow(
                                new Rect(r.x(), clipTop, r.width(), clipBot - clipTop), i, e));
                    }
                } else if (e.statIcon() != null) {
                    int iy = y + (rowH - barReserve - CinematicTextures.STAT_ICON_DRAW_SIZE) / 2;
                    CinematicNineSlice.blitSprite(g, CinematicTextures.STAT_ICONS,
                            r.x() + 5, iy,
                            CinematicTextures.STAT_ICON_DRAW_SIZE, CinematicTextures.STAT_ICON_DRAW_SIZE,
                            e.statIcon().tightU(), e.statIcon().tightV(),
                            CinematicTextures.STAT_ICON_DRAW_SIZE, CinematicTextures.STAT_ICON_DRAW_SIZE,
                            CinematicTextures.STAT_ICON_ATLAS_W, CinematicTextures.STAT_ICON_ATLAS_H, alpha);
                }
                int textX = r.x() + (e.actionable() ? 27 : (e.statIcon() != null ? 21 : 6));
                int ly = y + (rowH - barReserve - wrapped.get(i).size() * step) / 2;
                for (FormattedCharSequence line : lines) {
                    g.drawString(font, line, textX, ly,
                            CinematicPalette.withAlpha(e.colorArgb(), alpha), true);
                    ly += step;
                }
                if (e.value() != null) {
                    int vw = font.width(e.value());
                    g.drawString(font, e.value(), r.x() + r.width() - 6 - vw, y + (rowH - barReserve - font.lineHeight) / 2,
                            CinematicPalette.withAlpha(CinematicPalette.GOLD_ACCENT, alpha), true);
                }
                if (e.barRatio() >= 0.0F) {
                    int bx = r.x() + 6;
                    int bw = Math.max(12, r.width() - 12);
                    int by = r.y() + rowH - 7;
                    CinematicNineSlice.blitThreeSliceHorizontal(
                            g, CinematicTextures.STAT_WIDGETS,
                            0, 18, 24, 6, 3,
                            CinematicTextures.STAT_WIDGETS_W, CinematicTextures.STAT_WIDGETS_H,
                            bx, by, bw, alpha);
                    int innerW = Math.max(0, bw - 2);
                    int fillW = Math.round(innerW * e.barRatio());
                    if (fillW > 0) {
                        CinematicNineSlice.blitThreeSliceHorizontalTinted(
                                g, CinematicTextures.STAT_WIDGETS,
                                28, 18, 24, 4, 2,
                                CinematicTextures.STAT_WIDGETS_W, CinematicTextures.STAT_WIDGETS_H,
                                bx + 1, by + 1, fillW, e.barColorArgb(), alpha);
                    }
                }
            }
        } finally {
            g.disableScissor();
        }

        drawOptionsScrollbar(g, layout.optionsScrollbar(), body.height(), drawerDocHeight, drawerScroll, alpha, mouseX, mouseY);
    }

    private List<DrawerEntry> buildDrawerEntries() {
        List<DrawerEntry> out = new ArrayList<>();
        switch (activeDrawer) {
            case INFO -> buildInfoEntries(out);
            case COMMUNITY -> buildCommunityEntries(out);
            case HISTORY -> buildHistoryEntries(out);
            case SETTINGS -> buildSettingsEntries(out);
            case EXTENSION -> buildExtensionEntries(out);
            default -> {
            }
        }
        return out;
    }

    private static int warmMoodColor(int argb) {
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        if (b > r + 10 && b > g + 6) {
            return CinematicPalette.GOLD_ACCENT;
        }
        return argb;
    }

    private void buildInfoEntries(List<DrawerEntry> out) {
        McaClientScreenBridge.VillagerProfile p = lastProfile;
        if (p == null) {
            out.add(DrawerEntry.info(Component.translatable("gui.mcaconversations.cinematic.info.none"),
                    null, CinematicPalette.TEXT_MUTED));
            return;
        }
        switch (activeInfoTab) {
            case OVERVIEW -> buildInfoOverviewEntries(out, p);
            case NEEDS -> buildInfoNeedsEntries(out, p);
            case TRAITS_GENES -> buildInfoGeneticsEntries(out, p);
        }
    }

    private void buildInfoOverviewEntries(List<DrawerEntry> out, McaClientScreenBridge.VillagerProfile p) {
        Component unknown = Component.translatable("gui.mcaconversations.cinematic.info.unknown");
        TownsteadClientInfoBridge.TownsteadCharacterSnapshot ts =
                p.townstead() != null ? p.townstead() : TownsteadClientInfoBridge.TownsteadCharacterSnapshot.EMPTY;

        out.add(DrawerEntry.info(Component.translatable("gui.mcaconversations.cinematic.info.profession"),
                p.professionOrAge().getString().isBlank() ? unknown : CinematicLabelResolver.resolveComponentOrHumanize(p.professionOrAge()),
                CinematicPalette.TEXT_PRIMARY));
        if (ts.careerTier() > 0) {
            out.add(DrawerEntry.info(Component.translatable("gui.mcaconversations.cinematic.info.career_tier"),
                    Component.translatable("gui.mcaconversations.cinematic.info.tier", ts.careerTier()),
                    CinematicPalette.GOLD_ACCENT));
        }

        // Age & Townstead Life Stage
        Component ageValue = buildAgeSummary(p, ts);
        if (!ageValue.getString().isBlank()) {
            out.add(DrawerEntry.info(Component.translatable("gui.mcaconversations.cinematic.info.age"),
                    ageValue, CinematicPalette.TEXT_PRIMARY));
        }
        if (ts.birthdayStamped() && !ts.birthMonth().getString().isBlank()) {
            MutableComponent bday = Component.literal(ts.birthDay() + " ").append(ts.birthMonth());
            if (ts.immortal()) {
                bday.append(" · ").append(Component.translatable("gui.mcaconversations.cinematic.info.immortal"));
            } else if (ts.ageless()) {
                bday.append(" · ").append(Component.translatable("gui.mcaconversations.cinematic.info.ageless"));
            }
            out.add(DrawerEntry.info(Component.translatable("gui.mcaconversations.cinematic.info.birthday"),
                    bday, CinematicPalette.TEXT_MUTED));
        }

        if (!p.genderName().getString().isBlank()) {
            out.add(DrawerEntry.info(Component.translatable("gui.mcaconversations.cinematic.info.gender"),
                    CinematicLabelResolver.resolveComponentOrHumanize(p.genderName()), CinematicPalette.TEXT_PRIMARY));
        }
        if (p.maxHealth() > 0.0F) {
            float hpPct = Math.max(0.0F, Math.min(1.0F, p.health() / p.maxHealth()));
            out.add(DrawerEntry.infoBar(
                    Component.translatable("gui.mcaconversations.cinematic.info.health"),
                    Component.literal(Math.round(p.health()) + "/" + Math.round(p.maxHealth())),
                    CinematicPalette.TEXT_PRIMARY, hpPct, healthColor(hpPct), CinematicTextures.StatIcon.HEALTH));
        }
        if (p.infected() || p.pregnant() || ts.collapsed() || !ts.workBlockedReasonKey().isEmpty()) {
            List<Component> statuses = new ArrayList<>();
            if (p.infected()) {
                statuses.add(Component.translatable("gui.mcaconversations.cinematic.info.status.infected"));
            }
            if (p.pregnant()) {
                statuses.add(Component.translatable("gui.mcaconversations.cinematic.info.status.pregnant"));
            }
            if (ts.collapsed()) {
                statuses.add(Component.translatable("gui.mcaconversations.cinematic.info.status.collapsed"));
            }
            if (!ts.workBlockedReasonKey().isEmpty()) {
                statuses.add(CinematicLabelResolver.resolveKeyOrHumanize(ts.workBlockedReasonKey()));
            }
            MutableComponent joinedStatus = Component.empty();
            for (int i = 0; i < statuses.size(); i++) {
                if (i > 0) {
                    joinedStatus.append(", ");
                }
                joinedStatus.append(statuses.get(i));
            }
            out.add(DrawerEntry.info(Component.translatable("gui.mcaconversations.cinematic.info.status"),
                    joinedStatus, CinematicPalette.CRIME_TEXT));
        }

        if (!p.moodText().getString().isBlank()) {
            out.add(DrawerEntry.info(Component.translatable("gui.mcaconversations.cinematic.info.mood"),
                    CinematicLabelResolver.resolveComponentOrHumanize(p.moodText()), warmMoodColor(p.moodColorArgb())));
        }
        if (!p.personalityName().getString().isBlank()) {
            out.add(DrawerEntry.info(Component.translatable("gui.mcaconversations.cinematic.info.personality"),
                    CinematicLabelResolver.resolveComponentOrHumanize(p.personalityName()), CinematicPalette.TEXT_PRIMARY));
        }
        if (!ts.scheduleActivity().getString().isBlank()) {
            out.add(DrawerEntry.info(Component.translatable("gui.mcaconversations.cinematic.info.schedule"),
                    CinematicLabelResolver.resolveComponentOrHumanize(ts.scheduleActivity()),
                    CinematicPalette.CYAN_TEXT, CinematicTextures.StatIcon.SCHEDULE));
        }
        if (!p.moveState().isBlank()) {
            out.add(DrawerEntry.info(Component.translatable("gui.mcaconversations.cinematic.info.move_state"),
                    CinematicLabelResolver.resolveMoveState(p.moveState()), CinematicPalette.TEXT_MUTED));
        }
        dev.otectus.mcaconversations.client.heartstead.HeartsteadClientInfoBridge.HeartsteadCharacterSnapshot hs =
                p.heartstead() != null
                        ? p.heartstead()
                        : dev.otectus.mcaconversations.client.heartstead.HeartsteadClientInfoBridge.HeartsteadCharacterSnapshot.EMPTY;
        if (hs.anyShown() && dev.otectus.mcaconversations.McaConversationsConfig.heartsteadShowInInfoDrawer()) {
            if (!hs.emotion().isEmpty()) {
                out.add(DrawerEntry.info(
                        Component.translatable("gui.mcaconversations.heartstead.drawer.emotion"),
                        Component.literal(hs.emotion()), CinematicPalette.GOLD_ACCENT));
            }
            if (ts.scheduleActivity().getString().isBlank() && !hs.activeActivity().isEmpty()) {
                out.add(DrawerEntry.info(
                        Component.translatable("gui.mcaconversations.cinematic.info.schedule"),
                        Component.literal(hs.activeActivity()), CinematicPalette.CYAN_TEXT,
                        CinematicTextures.StatIcon.SCHEDULE));
            }
            if (hs.combatant()) {
                String rpgText = (hs.rpgRole().isEmpty() ? "Combatant" : hs.rpgRole())
                        + (hs.rpgLevel() > 0 ? " (Lv " + hs.rpgLevel() + ")" : "");
                out.add(DrawerEntry.info(
                        Component.translatable("gui.mcaconversations.heartstead.drawer.rpg"),
                        Component.literal(rpgText), CinematicPalette.TEXT_PRIMARY));
                if (!hs.rpgOrder().isEmpty()) {
                    out.add(DrawerEntry.info(
                            Component.translatable("gui.mcaconversations.heartstead.drawer.order"),
                            Component.literal(hs.rpgOrder()), CinematicPalette.TEXT_MUTED));
                }
            }
            if (!hs.thoughtItem().isEmpty()) {
                out.add(DrawerEntry.info(
                        Component.translatable("gui.mcaconversations.heartstead.drawer.thought"),
                        Component.literal(hs.thoughtItem()), CinematicPalette.TEXT_MUTED));
            }
        }
        if (!p.currentJob().isBlank() && !"none".equalsIgnoreCase(p.currentJob())) {
            out.add(DrawerEntry.info(Component.translatable("gui.mcaconversations.cinematic.info.current_job"),
                    CinematicLabelResolver.resolveChore(p.currentJob()), CinematicPalette.TEXT_MUTED));
        }
        if (!p.traits().isEmpty()) {
            MutableComponent joined = Component.empty();
            for (int i = 0; i < p.traits().size(); i++) {
                if (i > 0) {
                    joined.append(", ");
                }
                joined.append(CinematicLabelResolver.resolveComponentOrHumanize(p.traits().get(i)));
            }
            out.add(DrawerEntry.info(Component.translatable("gui.mcaconversations.cinematic.info.traits"),
                    joined, CinematicPalette.TEXT_MUTED));
        }
        out.add(DrawerEntry.info(Component.translatable("gui.mcaconversations.cinematic.info.hearts"),
                Component.literal(Integer.toString(p.hearts())),
                p.hearts() >= 100 ? CinematicPalette.GOLD_ACCENT
                        : (p.hearts() < 0 ? CinematicPalette.CRIME_TEXT : CinematicPalette.TEXT_PRIMARY)));
        if (!p.spouse().getString().isBlank() || !p.marriageStateKey().isBlank()) {
            out.add(DrawerEntry.info(Component.translatable("gui.mcaconversations.cinematic.info.marriage"),
                    formatMarriageState(p.marriageStateKey(), p.spouse()),
                    CinematicPalette.TEXT_PRIMARY));
        }
        if ((p.father() != null && !p.father().isBlank()) || (p.mother() != null && !p.mother().isBlank())) {
            Component parentUnknown = Component.translatable("gui.interact.label.parentUnknown");
            String f = p.father() == null || p.father().isBlank() ? parentUnknown.getString() : p.father();
            String m = p.mother() == null || p.mother().isBlank() ? parentUnknown.getString() : p.mother();
            out.add(DrawerEntry.info(Component.translatable("gui.mcaconversations.cinematic.info.parents"),
                    Component.literal(f + " & " + m), CinematicPalette.TEXT_MUTED));
        }
        if (!p.analysisEntries().isEmpty() || !p.analysisSummands().isEmpty()) {
            Component totalVal = p.analysisTotal().isBlank() ? null : Component.literal(p.analysisTotal());
            out.add(totalVal != null
                    ? DrawerEntry.info(Component.translatable("gui.mcaconversations.cinematic.info.analysis"),
                            totalVal, CinematicPalette.GOLD_ACCENT)
                    : DrawerEntry.header(Component.translatable("gui.mcaconversations.cinematic.info.analysis")));
            if (!p.analysisEntries().isEmpty()) {
                for (McaClientScreenBridge.AnalysisEntry entry : p.analysisEntries()) {
                    int color = entry.value() > 0 ? 0xFF8BE28B
                            : (entry.value() < 0 ? CinematicPalette.CRIME_TEXT : CinematicPalette.TEXT_MUTED);
                    out.add(DrawerEntry.info(
                            CinematicLabelResolver.resolveComponentOrHumanize(entry.label()),
                            Component.literal(entry.formattedValue()), color));
                }
            } else {
                for (String s : p.analysisSummands()) {
                    out.add(DrawerEntry.info(Component.literal(s), null, CinematicPalette.TEXT_MUTED));
                }
            }
        }
        if (p.villagerId() != null) {
            dev.otectus.mcaconversations.client.kingdoms.ClientDynamicAudienceState
                    .civicProfileFor(p.villagerId())
                    .ifPresent(civic -> {
                        out.add(DrawerEntry.header(Component.translatable("gui.mcaconversations.cinematic.info.kingdoms")));
                        if (!civic.roleTitle().isBlank()) {
                            out.add(DrawerEntry.info(
                                    Component.translatable("gui.mcaconversations.cinematic.info.kingdoms.office"),
                                    Component.literal(civic.roleTitle()),
                                    CinematicPalette.GOLD_ACCENT));
                        }
                        if (!civic.scope().isBlank()) {
                            out.add(DrawerEntry.info(
                                    Component.translatable("gui.mcaconversations.cinematic.info.kingdoms.settlement"),
                                    Component.literal(civic.scope()),
                                    CinematicPalette.TEXT_PRIMARY));
                        }
                        if (!civic.culture().isBlank()) {
                            out.add(DrawerEntry.info(
                                    Component.translatable("gui.mcaconversations.cinematic.info.kingdoms.culture"),
                                    Component.literal(civic.culture()),
                                    CinematicPalette.TEXT_MUTED));
                        }
                        if (!civic.homeland().isBlank()) {
                            out.add(DrawerEntry.info(
                                    Component.translatable("gui.mcaconversations.cinematic.info.kingdoms.homeland"),
                                    Component.literal(civic.homeland()),
                                    CinematicPalette.TEXT_MUTED));
                        }
                    });
        }
        SocialJournalSyncS2CPacket.NoteEntry matchedNote = null;
        if (p.villagerId() != null) {
            matchedNote = ClientSocialSink.findCachedNote(p.villagerId()).orElse(null);
            if (matchedNote == null && lastInput != null && lastInput.speaker() != null) {
                net.minecraft.world.entity.Entity body =
                        dev.otectus.mcaconversations.client.speech.MobCompatClientBridge.visibleBodyOf(lastInput.speaker());
                if (body != null) {
                    matchedNote = ClientSocialSink.findCachedNote(body.getUUID()).orElse(null);
                }
            }
        }
        if (matchedNote != null) {
            SocialJournalSyncS2CPacket.NoteEntry note = matchedNote;
            out.add(DrawerEntry.header(Component.translatable("gui.mcaconversations.cinematic.info.relationship")));
            out.add(DrawerEntry.info(
                    CinematicLabelResolver.resolveKeyOrHumanize("mcaconversations.relationship.prose." + note.relationshipLabelKey()),
                    null, CinematicPalette.CYAN_TEXT));
            if (!note.settlementName().isBlank()) {
                out.add(DrawerEntry.info(Component.translatable("mcaconversations.journal.settlement", note.settlementName()),
                        null, CinematicPalette.TEXT_MUTED));
            }
            if (!note.disclosedAmbition().isBlank()) {
                out.add(DrawerEntry.info(Component.translatable("mcaconversations.journal.ambition",
                                CinematicLabelResolver.resolveKeyOrHumanize(note.disclosedAmbition())),
                        null, CinematicPalette.TEXT_MUTED));
            }
            if (!note.interests().isEmpty()) {
                List<String> formattedInterests = new ArrayList<>(note.interests().size());
                for (String interest : note.interests()) {
                    formattedInterests.add(CinematicLabelResolver.resolveKeyOrHumanize(interest).getString());
                }
                out.add(DrawerEntry.info(Component.translatable("mcaconversations.journal.interests",
                        String.join(", ", formattedInterests)), null, CinematicPalette.TEXT_MUTED));
            }
        }
    }

    private void buildInfoNeedsEntries(List<DrawerEntry> out, McaClientScreenBridge.VillagerProfile p) {
        TownsteadClientInfoBridge.TownsteadCharacterSnapshot ts =
                p.townstead() != null ? p.townstead() : TownsteadClientInfoBridge.TownsteadCharacterSnapshot.EMPTY;
        if (ts.hungerShown()) {
            out.add(DrawerEntry.infoBar(
                    Component.translatable("gui.mcaconversations.cinematic.info.hunger"),
                    ts.hungerState().copy().append(" (" + ts.hunger() + "/100)"),
                    CinematicPalette.TEXT_PRIMARY, ts.hunger() / 100.0F, ts.hungerColorArgb(),
                    CinematicTextures.StatIcon.HUNGER));
        }
        if (ts.thirstShown()) {
            out.add(DrawerEntry.infoBar(
                    Component.translatable("gui.mcaconversations.cinematic.info.thirst"),
                    ts.thirstState().copy().append(" (" + ts.thirst() + "/20)"),
                    CinematicPalette.TEXT_PRIMARY, ts.thirst() / 20.0F, ts.thirstColorArgb(),
                    CinematicTextures.StatIcon.THIRST));
        }
        if (ts.fatigueShown()) {
            MutableComponent val = ts.fatigueState().copy().append(" (" + ts.energy() + "/20)");
            if (ts.collapsed()) {
                val.append(" · ").append(Component.translatable("gui.mcaconversations.cinematic.info.status.collapsed"));
            }
            out.add(DrawerEntry.infoBar(
                    Component.translatable("gui.mcaconversations.cinematic.info.energy"),
                    val, CinematicPalette.TEXT_PRIMARY, ts.energy() / 20.0F, ts.fatigueColorArgb(),
                    CinematicTextures.StatIcon.ENERGY));
        }
        if (ts.temperatureShown()) {
            String bodyStr = formatTenths(ts.bodyTempTenths(), ts.fahrenheit());
            String ambStr = formatTenths(ts.ambientTempTenths(), ts.fahrenheit());
            MutableComponent tempVal = ts.tempTier().copy().append(" (" + bodyStr + " / " + ambStr + ")");
            out.add(DrawerEntry.info(
                    Component.translatable("gui.mcaconversations.cinematic.info.temperature"),
                    tempVal, ts.tempColorArgb(), CinematicTextures.StatIcon.TEMPERATURE));
            if (!ts.tempTooltip().getString().isBlank()) {
                out.add(DrawerEntry.info(ts.tempTooltip(), null, CinematicPalette.TEXT_MUTED));
            }
        }
        if (!ts.scheduleActivity().getString().isBlank()) {
            out.add(DrawerEntry.info(
                    Component.translatable("gui.mcaconversations.cinematic.info.schedule"),
                    CinematicLabelResolver.resolveComponentOrHumanize(ts.scheduleActivity()),
                    CinematicPalette.CYAN_TEXT, CinematicTextures.StatIcon.SCHEDULE));
        }
        if (!ts.workBlockedReasonKey().isEmpty()) {
            out.add(DrawerEntry.info(
                    Component.translatable("gui.mcaconversations.cinematic.info.status.work_blocked"),
                    CinematicLabelResolver.resolveKeyOrHumanize(ts.workBlockedReasonKey()), CinematicPalette.CRIME_TEXT));
        }
        if (ts.farmerTier() > 0 || ts.cookTier() > 0) {
            if (ts.farmerTier() > 0) {
                float pct = ts.farmerXpToNext() > 0 ? Math.min(1.0F, ts.farmerXp() / (float) ts.farmerXpToNext()) : 1.0F;
                Component val = ts.farmerXpToNext() > 0
                        ? Component.translatable("gui.mcaconversations.cinematic.info.tier_progress",
                                ts.farmerTier(), ts.farmerXp(), ts.farmerXpToNext())
                        : Component.translatable("gui.mcaconversations.cinematic.info.tier", ts.farmerTier());
                out.add(DrawerEntry.infoBar(
                        Component.translatable("gui.mcaconversations.cinematic.info.career.farmer"),
                        val, CinematicPalette.GOLD_ACCENT, pct, 0xFFC7B58E, CinematicTextures.StatIcon.FARMER));
            }
            if (ts.cookTier() > 0) {
                float pct = ts.cookXpToNext() > 0 ? Math.min(1.0F, ts.cookXp() / (float) ts.cookXpToNext()) : 1.0F;
                Component val = ts.cookXpToNext() > 0
                        ? Component.translatable("gui.mcaconversations.cinematic.info.tier_progress",
                                ts.cookTier(), ts.cookXp(), ts.cookXpToNext())
                        : Component.translatable("gui.mcaconversations.cinematic.info.tier", ts.cookTier());
                out.add(DrawerEntry.infoBar(
                        Component.translatable("gui.mcaconversations.cinematic.info.career.cook"),
                        val, CinematicPalette.GOLD_ACCENT, pct, 0xFFC7B58E, CinematicTextures.StatIcon.COOK));
            }
        }
        dev.otectus.mcaconversations.client.heartstead.HeartsteadClientInfoBridge.HeartsteadCharacterSnapshot hs =
                p.heartstead() != null
                        ? p.heartstead()
                        : dev.otectus.mcaconversations.client.heartstead.HeartsteadClientInfoBridge.HeartsteadCharacterSnapshot.EMPTY;
        boolean hsDrawer = hs.anyShown()
                && dev.otectus.mcaconversations.McaConversationsConfig.heartsteadShowInInfoDrawer();
        if (hsDrawer) {
            out.add(DrawerEntry.header(Component.translatable("gui.mcaconversations.heartstead.drawer.header")));
            if (!hs.emotion().isEmpty()) {
                out.add(DrawerEntry.info(
                        Component.translatable("gui.mcaconversations.heartstead.drawer.emotion"),
                        Component.literal(hs.emotion()), CinematicPalette.GOLD_ACCENT));
            }
            if (!hs.activeActivity().isEmpty()) {
                out.add(DrawerEntry.info(
                        Component.translatable("gui.mcaconversations.heartstead.drawer.activity"),
                        Component.literal(hs.activeActivity()), CinematicPalette.CYAN_TEXT,
                        CinematicTextures.StatIcon.SCHEDULE));
            }
            for (var skill : hs.topSkills()) {
                float pct = Math.max(0.05F, Math.min(1.0F, (skill.xp() % 100) / 100.0F));
                out.add(DrawerEntry.infoBar(
                        Component.literal(skill.label()),
                        Component.literal("Lv " + skill.level()),
                        CinematicPalette.TEXT_PRIMARY, pct, 0xFFC7B58E));
            }
            if (!hs.likes().isEmpty()) {
                out.add(DrawerEntry.info(
                        Component.translatable("gui.mcaconversations.heartstead.drawer.likes"),
                        Component.literal(String.join(", ", hs.likes())), CinematicPalette.TEXT_PRIMARY));
            }
            if (!hs.dislikes().isEmpty()) {
                out.add(DrawerEntry.info(
                        Component.translatable("gui.mcaconversations.heartstead.drawer.dislikes"),
                        Component.literal(String.join(", ", hs.dislikes())), CinematicPalette.TEXT_MUTED));
            }
            if (!hs.lastMemory().isEmpty()) {
                out.add(DrawerEntry.info(
                        Component.translatable("gui.mcaconversations.heartstead.drawer.memory"),
                        Component.literal(hs.lastMemory()), CinematicPalette.TEXT_MUTED));
            }
        }
        if (!ts.anyNeedShown() && !hsDrawer) {
            out.add(DrawerEntry.info(Component.translatable("gui.mcaconversations.cinematic.info.needs.none"),
                    null, CinematicPalette.TEXT_MUTED));
        }
        if (p.maxHealth() > 0.0F) {
            float hpPct = Math.max(0.0F, Math.min(1.0F, p.health() / p.maxHealth()));
            out.add(DrawerEntry.infoBar(
                    Component.translatable("gui.mcaconversations.cinematic.info.health"),
                    Component.literal(Math.round(p.health()) + "/" + Math.round(p.maxHealth())),
                    CinematicPalette.TEXT_PRIMARY, hpPct, healthColor(hpPct), CinematicTextures.StatIcon.HEALTH));
        }
    }

    private void buildInfoGeneticsEntries(List<DrawerEntry> out, McaClientScreenBridge.VillagerProfile p) {
        TownsteadClientInfoBridge.TownsteadCharacterSnapshot ts =
                p.townstead() != null ? p.townstead() : TownsteadClientInfoBridge.TownsteadCharacterSnapshot.EMPTY;
        if (ts.heritageAvailable() && p.villagerId() != null) {
            Screen parent = lastInput != null ? lastInput.hostScreen() : null;
            out.add(DrawerEntry.action(
                    Component.translatable("gui.mcaconversations.cinematic.info.open_heritage"),
                    null,
                    () -> TownsteadClientInfoBridge.openHeritage(p.villagerId(), parent)));
        }
        if (!p.personalityName().getString().isBlank()) {
            out.add(DrawerEntry.info(Component.translatable("gui.mcaconversations.cinematic.info.personality"),
                    CinematicLabelResolver.resolveComponentOrHumanize(p.personalityName()), CinematicPalette.GOLD_ACCENT));
            if (!p.personalityDescription().getString().isBlank()) {
                out.add(DrawerEntry.info(CinematicLabelResolver.resolveComponentOrHumanize(p.personalityDescription()),
                        null, CinematicPalette.TEXT_MUTED));
            }
        }
        if (!p.traitDetails().isEmpty()) {
            out.add(DrawerEntry.header(Component.translatable("gui.mcaconversations.cinematic.info.traits")));
            for (McaClientScreenBridge.TraitEntry tr : p.traitDetails()) {
                out.add(DrawerEntry.info(CinematicLabelResolver.resolveComponentOrHumanize(tr.name()),
                        null, CinematicPalette.TEXT_PRIMARY));
                if (!tr.description().getString().isBlank()) {
                    out.add(DrawerEntry.info(CinematicLabelResolver.resolveComponentOrHumanize(tr.description()),
                            null, CinematicPalette.TEXT_MUTED));
                }
            }
        } else if (!p.traits().isEmpty()) {
            out.add(DrawerEntry.header(Component.translatable("gui.mcaconversations.cinematic.info.traits")));
            for (Component tr : p.traits()) {
                out.add(DrawerEntry.info(CinematicLabelResolver.resolveComponentOrHumanize(tr),
                        null, CinematicPalette.TEXT_PRIMARY));
            }
        }
        if (!p.genes().isEmpty()) {
            out.add(DrawerEntry.header(Component.translatable("gui.mcaconversations.cinematic.info.genes")));
            for (McaClientScreenBridge.GeneEntry gene : p.genes()) {
                float pct = Math.max(0.0F, Math.min(1.0F, gene.value()));
                int percentInt = Math.round(pct * 100.0F);
                out.add(DrawerEntry.infoBar(
                        CinematicLabelResolver.resolveComponentOrHumanize(gene.label()),
                        Component.literal(percentInt + "%"),
                        CinematicPalette.TEXT_PRIMARY, pct, CinematicPalette.GOLD_ACCENT));
            }
        } else {
            out.add(DrawerEntry.info(Component.translatable("gui.mcaconversations.cinematic.info.genes.empty"),
                    null, CinematicPalette.TEXT_MUTED));
        }
    }

    private static Component buildAgeSummary(
            McaClientScreenBridge.VillagerProfile p,
            TownsteadClientInfoBridge.TownsteadCharacterSnapshot ts) {
        MutableComponent out = Component.empty();
        if (!ts.lifeStageLabel().getString().isBlank()) {
            out.append(ts.lifeStageLabel());
            if (ts.ageYears() > 0) {
                out.append(" (" + ts.ageYears() + "y)");
            }
            return out;
        }
        if (!p.ageStageName().getString().isBlank()) {
            return p.ageStageName();
        }
        return out;
    }

    private static Component formatMarriageState(String stateKey, Component spouse) {
        String k = stateKey == null ? "" : stateKey.toLowerCase(Locale.ROOT);
        boolean hasSpouse = spouse != null && !spouse.getString().isBlank();
        return switch (k) {
            case "married_to_villager", "married_to_player", "married" ->
                    hasSpouse ? Component.translatable("gui.interact.label.married", spouse)
                            : Component.translatable("gui.interact.label.notmarried");
            case "engaged" -> hasSpouse
                    ? Component.translatable("gui.interact.label.engaged", spouse)
                    : Component.translatable("gui.interact.label.notmarried");
            case "promised" -> hasSpouse
                    ? Component.translatable("gui.interact.label.promised", spouse)
                    : Component.translatable("gui.interact.label.notmarried");
            case "widow" -> Component.translatable("gui.interact.label.widow");
            case "single", "notmarried", "" -> hasSpouse
                    ? spouse : Component.translatable("gui.interact.label.notmarried");
            default -> k.contains(".") ? CinematicLabelResolver.resolveKeyOrHumanize(k)
                    : (hasSpouse ? spouse : CinematicLabelResolver.resolveKeyOrHumanize(stateKey));
        };
    }

    private static String formatTenths(int tenths, boolean fahrenheit) {
        if (fahrenheit) {
            double c = tenths / 10.0D;
            double f = c * 9.0D / 5.0D + 32.0D;
            return Math.round(f) + "°F";
        }
        return String.format(Locale.ROOT, "%.1f°C", tenths / 10.0D);
    }

    private void buildCommunityEntries(List<DrawerEntry> out) {
        if (lastInput != null && lastInput.hostScreen() != null) {
            out.add(DrawerEntry.action(Component.translatable("gui.button.familyTree"), null,
                    () -> McaClientScreenBridge.pressLayoutButtonById(
                            lastInput.hostScreen(), "main", "gui.button.familyTree")));
        }
        if (McaConversationsConfig.socialJournalEnabled()) {
            out.add(DrawerEntry.action(Component.translatable("mcaconversations.journal.title"), null,
                    () -> JournalSurfaceBridge.openSocialJournal(Minecraft.getInstance(), 0)));
            out.add(DrawerEntry.action(Component.translatable("mcaconversations.journal.tab.invitations"), null,
                    () -> JournalSurfaceBridge.openSocialJournal(Minecraft.getInstance(), 1)));
            out.add(DrawerEntry.action(Component.translatable("mcaconversations.journal.tab.letters"), null,
                    () -> JournalSurfaceBridge.openSocialJournal(Minecraft.getInstance(), 2)));
            var standingSync = ClientSocialSink.latestRunecraftSync().orElse(null);
            if (standingSync == null || !standingSync.standingEntries().isEmpty()
                    || !standingSync.mutedSettlements().isEmpty()) {
                out.add(DrawerEntry.action(Component.translatable("mcaconversations.journal.tab.standing"), null,
                        () -> JournalSurfaceBridge.openSocialJournal(Minecraft.getInstance(), 3)));
            }
            out.add(DrawerEntry.action(Component.translatable("mcaconversations.journal.tab.summary"), null,
                    () -> JournalSurfaceBridge.openSocialJournal(Minecraft.getInstance(), 4)));
        }
        for (EcosystemWidgetHarvester.HarvestedWidget hw : harvester.widgetsForCategory(CinematicMenuModel.CAT_RELATIONSHIPS)) {
            out.add(DrawerEntry.action(hw.label(), null, () -> EcosystemWidgetHarvester.invokeWidget(hw.widget())));
        }
        ClientSocialSink.activeGroup().ifPresent(group -> {
            if (!group.participantVillagerIds().isEmpty()) {
                out.add(DrawerEntry.header(Component.translatable("gui.mcaconversations.cinematic.community.group_speakers",
                        group.participantVillagerIds().size())));
            }
        });
        ClientSocialSink.latestRunecraftSync().ifPresent(rSync -> {
            if (!rSync.standingEntries().isEmpty()) {
                out.add(DrawerEntry.header(Component.translatable("gui.mcaconversations.cinematic.community.standing")));
                for (var st : rSync.standingEntries()) {
                    String bandKey = "mcaconversations.standing.band." + st.bandKey();
                    Component bandComp = net.minecraft.client.resources.language.I18n.exists(bandKey)
                            ? Component.translatable(bandKey)
                            : CinematicLabelResolver.resolveKeyOrHumanize(st.bandKey());
                    out.add(DrawerEntry.info(
                            CinematicLabelResolver.resolveKeyOrHumanize("mcaconversations.standing.audience." + st.audienceKey()),
                            bandComp, CinematicPalette.TEXT_MUTED));
                }
            }
        });
    }

    private void buildHistoryEntries(List<DrawerEntry> out) {
        List<DeliveredLine> lines = ClientDialogueHistory.get().entries();
        if (lines.isEmpty()) {
            out.add(DrawerEntry.info(Component.translatable("gui.mcaconversations.history.empty"),
                    null, CinematicPalette.TEXT_MUTED));
            return;
        }
        for (DeliveredLine line : lines) {
            Component cleanLineText = line.kind() == DeliveredLine.Kind.RESPONSE
                    ? EmotionMarkupParser.stripToPlainComponent(line.text())
                    : EmotionSourceResolver.formatStatic(
                            line.text(), EmotionProfile.SurfaceTone.DARK, EmotionClientSettings.formattingEnabled());
            Component text = line.kind() == DeliveredLine.Kind.RESPONSE
                    ? Component.translatable("gui.mcaconversations.history.you", cleanLineText)
                    : Component.translatable("gui.mcaconversations.history.said", line.speaker(), cleanLineText);
            out.add(DrawerEntry.info(text, line.statusLabel(), CinematicPalette.TEXT_PRIMARY));
        }
    }

    private void buildSettingsEntries(List<DrawerEntry> out) {
        List<PresentationSettings.Row> rows = settings.rows();
        for (int i = 0; i < rows.size(); i++) {
            final int idx = i;
            PresentationSettings.Row r = rows.get(i);
            out.add(DrawerEntry.action(r.label(), r.value(), () -> {
                if (settings.cycle(idx, 1)) {
                    DialogueUiSounds.focus();
                    settingsResetState.resetListingCleared();
                }
            }));
        }
        out.add(DrawerEntry.action(Component.translatable("gui.mcaconversations.settings.open_full"), null, () -> {
            Screen host = lastInput == null ? null : lastInput.hostScreen();
            closeUtilityDrawer();
            dev.otectus.mcaconversations.client.dialogue.ConversationsClientSettingsScreen
                    .openClosingActiveDialogue(Minecraft.getInstance(), host);
        }));
        out.add(DrawerEntry.action(Component.translatable("gui.mcaconversations.settings.reset"), null, () -> {
            List<Component> changes = settings.recommendedChanges();
            if (changes.isEmpty()) {
                narrator.region(Component.translatable("gui.mcaconversations.settings.reset_none"));
                return;
            }
            if (!settingsResetState.resetListed()) {
                settingsResetState.listReset();
                narrator.region(Component.translatable("gui.mcaconversations.settings.reset_listed", changes.size()));
            } else {
                settings.applyRecommended();
                settingsResetState.resetListingCleared();
                DialogueUiSounds.page();
                narrator.region(Component.translatable("gui.mcaconversations.settings.reset_applied"));
            }
        }));
        if (settingsResetState.resetListed()) {
            for (Component change : settings.recommendedChanges()) {
                out.add(DrawerEntry.info(change, null, CinematicPalette.GOLD_ACCENT));
            }
        }
        Component townstead = settings.townsteadNote();
        if (townstead != null) {
            out.add(DrawerEntry.info(townstead, null, CinematicPalette.TEXT_MUTED));
        }
        for (PresentationSettings.Row r : rows) {
            if (r.tooltip() != null) {
                out.add(DrawerEntry.info(r.tooltip(), null, CinematicPalette.TEXT_MUTED));
            }
        }
    }

    private void buildExtensionEntries(List<DrawerEntry> out) {
        if (activeExtensionDrawerExtId == null || activeExtensionDrawerPanelId == null || lastInput == null) {
            return;
        }
        CinematicExtensionContext ctx = new CinematicExtensionContext(
                lastInput.villagerId(),
                lastInput.speakerName(),
                lastInput.hostScreen() != null ? McaClientScreenBridge.activeScreen(lastInput.hostScreen()) : "main",
                lastInput.activeQuestionId(),
                lastInput.hostScreen() != null ? McaClientScreenBridge.constraintNames(lastInput.hostScreen()) : Set.of(),
                ClientChoiceMessages.state().offer().isPresent(),
                ClientSocialSink.activeGroup().isPresent());
        for (CinematicGuiExtensionSpi ext : SocialExtensionRegistry.instance().cinematicGuiExtensions()) {
            if (!activeExtensionDrawerExtId.equals(ext.id())) {
                continue;
            }
            try {
                ext.supplementalPanelLines(activeExtensionDrawerPanelId, ctx).ifPresent(lines -> {
                    for (Component line : lines) {
                        out.add(DrawerEntry.info(line, null, CinematicPalette.TEXT_PRIMARY));
                    }
                });
            } catch (Throwable ignored) {
            }
        }
    }

    private void drawOptionsScrollbar(
            GuiGraphics g, Rect sb, int viewHeight, int docHeight, int scroll,
            float alpha, int mouseX, int mouseY) {
        optionsScrollUpRect = null;
        optionsScrollDownRect = null;
        optionsScrollThumbRect = null;
        if (docHeight <= viewHeight || sb.height() < 26) {
            return;
        }
        optionsScrollUpRect = new Rect(sb.x(), sb.y(), 10, 10);
        optionsScrollDownRect = new Rect(sb.x(), sb.y() + sb.height() - 10, 10, 10);
        boolean upHover = optionsScrollUpRect.contains(mouseX, mouseY);
        boolean downHover = optionsScrollDownRect.contains(mouseX, mouseY);

        CinematicNineSlice.blitSprite(g, CinematicTextures.ORNAMENTS,
                optionsScrollUpRect.x(), optionsScrollUpRect.y(), 10, 10,
                upHover ? 28 : 18, 12, 10, 10, 64, 32, alpha);
        CinematicNineSlice.blitSprite(g, CinematicTextures.ORNAMENTS,
                optionsScrollDownRect.x(), optionsScrollDownRect.y(), 10, 10,
                downHover ? 48 : 38, 12, 10, 10, 64, 32, alpha);

        int trackX = sb.x() + 2;
        int trackTop = sb.y() + 11;
        int trackBot = sb.y() + sb.height() - 11;
        int trackH = trackBot - trackTop;
        if (trackH <= 8) {
            return;
        }
        g.fill(trackX, trackTop, trackX + 6, trackBot,
                CinematicPalette.withAlpha(CinematicPalette.SCROLL_TRACK_BG, alpha));
        g.renderOutline(trackX, trackTop, 6, trackH,
                CinematicPalette.withAlpha(CinematicPalette.SCROLL_TRACK_EDGE, alpha));

        int maxScroll = Math.max(1, docHeight - viewHeight);
        int thumbH = Math.max(12, Math.min(trackH, trackH * viewHeight / Math.max(1, docHeight)));
        int travel = Math.max(0, trackH - thumbH);
        int thumbY = trackTop + Math.round(travel * (Math.min(maxScroll, Math.max(0, scroll)) / (float) maxScroll));
        optionsScrollThumbRect = new Rect(trackX, thumbY, 6, thumbH);

        CinematicNineSlice.blitThreeSliceVertical(g, CinematicTextures.ORNAMENTS,
                58, 0, 6, 16, 3, 64, 32, trackX, thumbY, thumbH, alpha);
    }

    private static int[] badgeColorsFor(CinematicMenuModel.BadgeKind kind) {
        return switch (kind) {
            case READY_GOLD, ACTIVE_GOLD -> new int[]{
                    CinematicPalette.BADGE_ACTIVE_BG, CinematicPalette.BADGE_ACTIVE_BORDER, CinematicPalette.GOLD_ACCENT};
            case CRIME_CRIMSON -> new int[]{
                    CinematicPalette.BADGE_CRIME_BG, CinematicPalette.BADGE_CRIME_BORDER, CinematicPalette.CRIME_TEXT};
            case CONTEXT_AMBER -> new int[]{
                    CinematicPalette.BADGE_CONTEXT_BG, CinematicPalette.BADGE_CONTEXT_BORDER, CinematicPalette.GOLD_ACCENT};
            case LAW_TEAL -> new int[]{
                    CinematicPalette.BADGE_LAW_BG, CinematicPalette.BADGE_LAW_BORDER, CinematicPalette.LAW_TEXT};
            default -> new int[]{
                    CinematicPalette.BADGE_NEW_BG, CinematicPalette.BADGE_NEW_BORDER, CinematicPalette.CYAN_TEXT};
        };
    }

    private void drawHintsBar(
            GuiGraphics g, Font font, Rect bar,
            List<CinematicMenuModel.OptionEntry> options, float alpha) {
        if (bar == null) {
            return;
        }
        CinematicNineSlice.blitNineSlice(g, CinematicTextures.ROW_DISABLED, 32, 20, 6,
                bar.x(), bar.y(), bar.width(), bar.height(), alpha * 0.92F);

        String selectKey = CinematicDialogueKeybinds.selectLabel();
        String backKey = CinematicDialogueKeybinds.backLabel();
        String navUp = CinematicDialogueKeybinds.navUpLabel();
        String navDown = CinematicDialogueKeybinds.navDownLabel();
        boolean pairedNavCaps = navUp.length() == 1 && navDown.length() == 1;

        List<String[]> items = new ArrayList<>(5);
        items.add(new String[]{selectKey, "", Component.translatable("gui.mcaconversations.cinematic.hint.select").getString()});
        items.add(new String[]{backKey, "", Component.translatable("gui.mcaconversations.cinematic.hint.back_category").getString()});
        items.add(pairedNavCaps
                ? new String[]{navUp, navDown, Component.translatable("gui.mcaconversations.cinematic.hint.navigate").getString()}
                : new String[]{navUp + "/" + navDown, "", Component.translatable("gui.mcaconversations.cinematic.hint.navigate").getString()});
        items.add(new String[]{"Esc", "", Component.translatable("gui.mcaconversations.cinematic.hint.close").getString()});
        if (ClientChoiceController.numericShortcutsEnabled()) {
            long count = options.stream().filter(o -> o.shortcutNumber() > 0).count();
            if (count > 0) {
                items.add(new String[]{count == 1 ? "1" : "1-" + count, "",
                        Component.translatable("gui.mcaconversations.cinematic.hint.quick_select").getString()});
            }
        }

        // Pack as many hints as fit cleanly inside bar
        int pad = 10;
        int itemGap = 12;
        List<String[]> fitted = new ArrayList<>();
        int totalW = 0;
        for (String[] item : items) {
            int capsW = item[1].isEmpty()
                    ? Math.max(15, font.width(item[0]) + 8)
                    : Math.max(13, font.width(item[0]) + 6) + 2 + Math.max(13, font.width(item[1]) + 6);
            int lblW = font.width(item[2]);
            int w = capsW + 4 + lblW;
            int nextW = fitted.isEmpty() ? w : totalW + itemGap + w;
            if (nextW <= bar.width() - pad * 2) {
                fitted.add(item);
                totalW = nextW;
            }
        }

        int cursorX = bar.x() + Math.max(pad, (bar.width() - totalW) / 2);
        int textY = DialogueChoiceLayout.centeredTextY(bar, font.lineHeight);
        int capH = Math.max(12, font.lineHeight + 3);
        int capY = bar.y() + (bar.height() - capH) / 2;

        for (String[] item : fitted) {
            if (item[1].isEmpty()) {
                int capW = Math.max(15, font.width(item[0]) + 8);
                drawHintKeycap(g, font, item[0], cursorX, capY, capW, capH, alpha);
                cursorX += capW + 4;
            } else {
                int capW1 = Math.max(13, font.width(item[0]) + 6);
                int capW2 = Math.max(13, font.width(item[1]) + 6);
                drawHintKeycap(g, font, item[0], cursorX, capY, capW1, capH, alpha);
                drawHintKeycap(g, font, item[1], cursorX + capW1 + 2, capY, capW2, capH, alpha);
                cursorX += capW1 + 2 + capW2 + 4;
            }
            g.drawString(font, item[2], cursorX, textY,
                    CinematicPalette.withAlpha(CinematicPalette.TEXT_PRIMARY, alpha), true);
            cursorX += font.width(item[2]) + itemGap;
        }
    }

    private void drawHintKeycap(
            GuiGraphics g, Font font, String label, int x, int y, int w, int h, float alpha) {
        CinematicNineSlice.blitNineSliceRegion(g, CinematicTextures.ORNAMENTS,
                0, 12, 16, 14, 4, 64, 32, x, y, w, h, alpha);
        g.drawString(font, label, x + (w - font.width(label)) / 2,
                y + Math.max(0, (h - font.lineHeight) / 2),
                CinematicPalette.withAlpha(CinematicPalette.TEXT_PRIMARY, alpha), false);
    }

    // --- Input handling --------------------------------------------------------------------------

    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (lastInput == null) {
            return false;
        }
        if (lastInput.inGiftMode()) {
            if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && giftCancelRect != null
                    && giftCancelRect.contains(mouseX, mouseY)) {
                exitGiftModeAndRefresh();
                DialogueUiSounds.focus();
                return true;
            }
            // Right-click passes through in Gift Mode so MCA submits the held item gift!
            return button != GLFW.GLFW_MOUSE_BUTTON_RIGHT;
        }
        if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            return true;
        }

        // Check ambient need chips (jumps directly to Info -> Needs)
        for (PlacedNeedChip chip : placedNeedChips) {
            if (chip.rect().contains(mouseX, mouseY)) {
                activeInfoTab = InfoTab.NEEDS;
                if (activeDrawer != UtilityDrawer.INFO) {
                    toggleUtilityDrawer(UtilityDrawer.INFO);
                } else {
                    drawerScroll = 0;
                    DialogueUiSounds.focus();
                }
                return true;
            }
        }

        // Complete typewriter if user clicks inside parchment dialogue body
        if (lastLayout != null && lastLayout.dialogueBox().contains(mouseX, mouseY)) {
            if (!motion.isRevealComplete()) {
                motion.completeReveal();
                return true;
            }
        }

        // Check utility header buttons
        if (lastLayout != null && lastSnapshot != null) {
            List<Rect> utils = lastLayout.utilityButtons();
            UtilityDrawer[] drawers = {UtilityDrawer.INFO, UtilityDrawer.COMMUNITY,
                    UtilityDrawer.HISTORY, UtilityDrawer.SETTINGS};
            for (int i = 0; i < utils.size(); i++) {
                if (utils.get(i).contains(mouseX, mouseY)) {
                    if (i < BUILTIN_UTILITIES) {
                        toggleUtilityDrawer(drawers[i]);
                    } else {
                        int extIdx = i - BUILTIN_UTILITIES;
                        if (extIdx < lastSnapshot.headerActions().size()) {
                            invokeHeaderExtension(lastSnapshot.headerActions().get(extIdx));
                        }
                    }
                    return true;
                }
            }
        }

        // Check sidebar categories
        for (PlacedCategory pc : placedCategories) {
            if (pc.rect().contains(mouseX, mouseY)) {
                selectCategory(pc.entry().id());
                return true;
            }
        }

        // Check breadcrumb back
        if (breadcrumbBackRect != null && breadcrumbBackRect.contains(mouseX, mouseY) && lastSnapshot != null) {
            if (!motion.isRevealComplete()) {
                motion.completeReveal();
            }
            if (isDynamicAudienceCategory(lastInput.villagerId(), selectedCategoryId)
                    && dev.otectus.mcaconversations.client.kingdoms.ClientDynamicAudienceState
                            .canBackInCategory(lastInput.villagerId(), selectedCategoryId)) {
                if (confirmPress(ConfirmationArming.POINTER)
                        && dev.otectus.mcaconversations.client.kingdoms.ClientDynamicAudienceState
                                .goBack(lastInput.villagerId(), selectedCategoryId)) {
                    DialogueUiSounds.focus();
                }
                return true;
            }
            if (lastSnapshot.hasBackInDialogue() && confirmPress(ConfirmationArming.POINTER)) {
                triggerDialogueChoice(lastSnapshot.backDialogueIndex());
            }
            return true;
        }

        // Check scrollbar arrows and thumb
        if (optionsScrollUpRect != null && optionsScrollUpRect.contains(mouseX, mouseY)) {
            scrollActivePane(-24);
            return true;
        }
        if (optionsScrollDownRect != null && optionsScrollDownRect.contains(mouseX, mouseY)) {
            scrollActivePane(24);
            return true;
        }
        if (optionsScrollThumbRect != null && optionsScrollThumbRect.contains(mouseX, mouseY)) {
            draggingOptionsScrollbar = true;
            dragAnchorOffset = (int) mouseY - optionsScrollThumbRect.y();
            return true;
        }

        // Check utility drawer back, Info tabs & rows
        if (activeDrawer != UtilityDrawer.NONE) {
            if (drawerBackRect != null && drawerBackRect.contains(mouseX, mouseY)) {
                closeUtilityDrawer();
                return true;
            }
            for (PlacedInfoTab tab : placedInfoTabs) {
                if (tab.rect().contains(mouseX, mouseY)) {
                    if (activeInfoTab != tab.tab()) {
                        activeInfoTab = tab.tab();
                        drawerScroll = 0;
                        drawerSelectedIndex = 0;
                        DialogueUiSounds.focus();
                    }
                    return true;
                }
            }
            for (PlacedDrawerRow dr : placedDrawerRows) {
                if (dr.rect().contains(mouseX, mouseY)) {
                    drawerSelectedIndex = dr.index();
                    if (dr.entry().onClick() != null && confirmPress(ConfirmationArming.POINTER)) {
                        dr.entry().onClick().run();
                    }
                    return true;
                }
            }
            return true;
        }

        // Check options rows
        for (PlacedRow pr : placedRows) {
            if (pr.rect().contains(mouseX, mouseY)) {
                List<CinematicMenuModel.OptionEntry> opts = lastSnapshot != null
                        ? lastSnapshot.optionsFor(selectedCategoryId) : List.of();
                setFocusedOption(pr.index(), opts);
                if (!motion.isRevealComplete()) {
                    motion.completeReveal();
                }
                if (confirmPress(ConfirmationArming.POINTER)) {
                    activateOption(pr.entry());
                }
                return true;
            }
        }

        if (lastInput.cancelAnswerHover() != null) {
            lastInput.cancelAnswerHover().run();
        }
        return true;
    }

    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            draggingOptionsScrollbar = false;
            confirmRelease(ConfirmationArming.POINTER);
        }
        return false;
    }

    public boolean mouseDragged(double mouseX, double mouseY, int button) {
        if (!draggingOptionsScrollbar || button != GLFW.GLFW_MOUSE_BUTTON_LEFT || lastLayout == null) {
            return false;
        }
        Rect sb = lastLayout.optionsScrollbar();
        int trackTop = sb.y() + 11;
        int trackBot = sb.y() + sb.height() - 11;
        int trackH = trackBot - trackTop;
        int viewH = (activeDrawer != UtilityDrawer.NONE && lastDrawerBodyHeight > 0)
                ? lastDrawerBodyHeight : lastLayout.optionsViewport().height();
        int docH = activeDrawer != UtilityDrawer.NONE ? drawerDocHeight : optionsDocHeight;
        if (docH <= viewH || trackH <= 12) {
            return true;
        }
        int thumbH = Math.max(12, Math.min(trackH, trackH * viewH / Math.max(1, docH)));
        int travel = Math.max(1, trackH - thumbH);
        int desiredThumbY = Math.max(trackTop, Math.min(trackTop + travel, (int) mouseY - dragAnchorOffset));
        float ratio = (desiredThumbY - trackTop) / (float) travel;
        int newScroll = Math.round(ratio * (docH - viewH));
        if (activeDrawer != UtilityDrawer.NONE) {
            drawerScroll = newScroll;
        } else {
            optionsScroll = newScroll;
        }
        return true;
    }

    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (lastInput != null && lastInput.inGiftMode()) {
            return false; // Let MCA/Minecraft scroll hotbar slots in Gift Mode
        }
        int step = (delta < 0.0D ? 1 : -1) * 18;
        if (lastLayout != null) {
            if (lastLayout.dialogueBox().contains(mouseX, mouseY)) {
                dialogueScroll = Math.max(0, dialogueScroll + (delta < 0.0D ? 1 : -1));
                return true;
            }
            if (lastLayout.categoryPane().contains(mouseX, mouseY)) {
                int maxCat = Math.max(0, categoriesDocHeight - lastLayout.categoryPane().height());
                categoryScroll = Math.max(0, Math.min(maxCat, categoryScroll + step));
                return true;
            }
        }
        scrollActivePane(step);
        return true;
    }

    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (lastInput == null) {
            return false;
        }
        if (lastInput.inGiftMode()) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE || CinematicDialogueKeybinds.matchesBack(keyCode, scanCode)) {
                exitGiftModeAndRefresh();
                return true;
            }
            return false;
        }
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            if (activeDrawer != UtilityDrawer.NONE) {
                closeUtilityDrawer();
                return true;
            }
            dev.otectus.mcaconversations.client.kingdoms.ClientDynamicAudienceState.clearInput();
            return false; // Let InteractScreen.keyPressed -> onClose() run cleanly
        }

        // Inline text input when an active Kingdoms dynamic audience page accepts text/numbers/search:
        // keep typing isolated from dialogue hotkeys (E/Q/I/H/P/Space/1-9) so players can type freely.
        if (activeDrawer == UtilityDrawer.NONE && isDynamicAudienceCategory(lastInput.villagerId(), selectedCategoryId)) {
            var dynPage = dev.otectus.mcaconversations.client.kingdoms.ClientDynamicAudienceState
                    .pageFor(lastInput.villagerId()).orElse(null);
            if (dynPage != null && dynPage.acceptsInput()) {
                boolean ctrl = (modifiers & GLFW.GLFW_MOD_CONTROL) != 0;
                if (keyCode == GLFW.GLFW_KEY_V && ctrl) {
                    Minecraft mc = Minecraft.getInstance();
                    if (mc != null && mc.keyboardHandler != null) {
                        dev.otectus.mcaconversations.client.kingdoms.ClientDynamicAudienceState
                                .pasteInput(mc.keyboardHandler.getClipboard());
                    }
                    return true;
                }
                if (keyCode == GLFW.GLFW_KEY_BACKSPACE) {
                    if (!dev.otectus.mcaconversations.client.kingdoms.ClientDynamicAudienceState.inputBuffer().isEmpty()) {
                        if (ctrl) {
                            dev.otectus.mcaconversations.client.kingdoms.ClientDynamicAudienceState.clearInput();
                        } else {
                            dev.otectus.mcaconversations.client.kingdoms.ClientDynamicAudienceState.backspaceInput();
                        }
                    }
                    return true;
                }
                if (keyCode == GLFW.GLFW_KEY_UP) {
                    moveOptionFocus(-1);
                    return true;
                }
                if (keyCode == GLFW.GLFW_KEY_DOWN) {
                    moveOptionFocus(1);
                    return true;
                }
                if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                    if (!motion.isRevealComplete()) {
                        motion.completeReveal();
                    }
                    if (confirmPress(keyCode) && lastSnapshot != null) {
                        activateDynamicInputOption(lastSnapshot.optionsFor(selectedCategoryId), dynPage);
                    }
                    return true;
                }
                // Consume all non-navigation keys so printable characters never leak to MCA's
                // InteractScreen (GLFW dispatches charTyped independently of keyPressed).
                if (keyCode != GLFW.GLFW_KEY_TAB && keyCode != GLFW.GLFW_KEY_LEFT && keyCode != GLFW.GLFW_KEY_RIGHT
                        && keyCode != GLFW.GLFW_KEY_PAGE_UP && keyCode != GLFW.GLFW_KEY_PAGE_DOWN) {
                    return true;
                }
            }
        }

        // Complete typewriter on non-Esc key if mid-reveal
        if (!motion.isRevealComplete() && (keyCode == GLFW.GLFW_KEY_SPACE
                || keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER
                || CinematicDialogueKeybinds.matchesSelect(keyCode, scanCode))) {
            motion.completeReveal();
            return true;
        }

        // Rebindable navigation/action keybinds take precedence over hardcoded I/H/P utility keys
        // so players who rebind Select/Back/Nav to I/H/P are never hijacked by utility drawers.
        if (activeDrawer != UtilityDrawer.NONE) {
            if (handleDrawerKey(keyCode, scanCode)) {
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_I) {
                toggleUtilityDrawer(UtilityDrawer.INFO);
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_H) {
                toggleUtilityDrawer(UtilityDrawer.HISTORY);
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_P) {
                toggleUtilityDrawer(UtilityDrawer.SETTINGS);
                return true;
            }
            return false;
        }

        // Numeric shortcuts 1-9 for actionable options in any active category
        if (ClientChoiceController.numericShortcutsEnabled() && lastSnapshot != null) {
            OptionalInt digit = DialogueChoiceInput.digit(keyCode, modifiers);
            if (digit.isPresent()) {
                if (!motion.isRevealComplete()) {
                    motion.completeReveal();
                }
                if (confirmPress(keyCode)) {
                    int num = digit.getAsInt();
                    List<CinematicMenuModel.OptionEntry> opts = lastSnapshot.optionsFor(selectedCategoryId);
                    for (int i = 0; i < opts.size(); i++) {
                        if (opts.get(i).shortcutNumber() == num) {
                            setFocusedOption(i, opts);
                            activateOption(opts.get(i));
                            break;
                        }
                    }
                }
                return true;
            }
        }

        if (CinematicDialogueKeybinds.matchesNavUp(keyCode, scanCode) || keyCode == GLFW.GLFW_KEY_UP) {
            moveOptionFocus(-1);
            return true;
        }
        if (CinematicDialogueKeybinds.matchesNavDown(keyCode, scanCode) || keyCode == GLFW.GLFW_KEY_DOWN) {
            moveOptionFocus(1);
            return true;
        }
        if (CinematicDialogueKeybinds.matchesCatPrev(keyCode, scanCode) || keyCode == GLFW.GLFW_KEY_LEFT) {
            cycleCategory(-1);
            return true;
        }
        if (CinematicDialogueKeybinds.matchesCatNext(keyCode, scanCode) || keyCode == GLFW.GLFW_KEY_RIGHT) {
            cycleCategory(1);
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_HOME && lastSnapshot != null) {
            setFocusedOption(0, lastSnapshot.optionsFor(selectedCategoryId));
            ensureFocusedOptionVisible();
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_END && lastSnapshot != null) {
            List<CinematicMenuModel.OptionEntry> opts = lastSnapshot.optionsFor(selectedCategoryId);
            setFocusedOption(Math.max(0, opts.size() - 1), opts);
            ensureFocusedOptionVisible();
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_PAGE_UP) {
            scrollActivePane(-60);
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_PAGE_DOWN) {
            scrollActivePane(60);
            return true;
        }
        if (CinematicDialogueKeybinds.matchesBack(keyCode, scanCode) || keyCode == GLFW.GLFW_KEY_BACKSPACE) {
            handleBackOrCategoryKey();
            return true;
        }
        if (CinematicDialogueKeybinds.matchesSelect(keyCode, scanCode)
                || keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER
                || keyCode == GLFW.GLFW_KEY_SPACE) {
            if (confirmPress(keyCode) && lastSnapshot != null) {
                List<CinematicMenuModel.OptionEntry> opts = lastSnapshot.optionsFor(selectedCategoryId);
                if (focusedOptionIndex >= 0 && focusedOptionIndex < opts.size()) {
                    activateOption(opts.get(focusedOptionIndex));
                }
            }
            return true;
        }
        // Utility hotkeys (only if not claimed by a rebound dialogue key above)
        if (keyCode == GLFW.GLFW_KEY_I) {
            toggleUtilityDrawer(UtilityDrawer.INFO);
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_H) {
            toggleUtilityDrawer(UtilityDrawer.HISTORY);
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_P) {
            toggleUtilityDrawer(UtilityDrawer.SETTINGS);
            return true;
        }
        return false;
    }

    public boolean charTyped(char codePoint, int modifiers) {
        if (lastInput == null || lastInput.inGiftMode() || activeDrawer != UtilityDrawer.NONE) {
            return false;
        }
        if (isDynamicAudienceCategory(lastInput.villagerId(), selectedCategoryId)) {
            var dynPage = dev.otectus.mcaconversations.client.kingdoms.ClientDynamicAudienceState
                    .pageFor(lastInput.villagerId()).orElse(null);
            if (dynPage != null && dynPage.acceptsInput() && !Character.isISOControl(codePoint)) {
                if (!motion.isRevealComplete()) {
                    motion.completeReveal();
                }
                dev.otectus.mcaconversations.client.kingdoms.ClientDynamicAudienceState.appendInputChar(codePoint);
                return true;
            }
        }
        return false;
    }

    private static boolean isDynamicAudienceCategory(UUID villagerId, String categoryId) {
        if (villagerId == null || categoryId == null) {
            return false;
        }
        return categoryId.startsWith("mcakingdoms:")
                || dev.otectus.mcaconversations.client.kingdoms.ClientDynamicAudienceState
                        .ownsCategory(villagerId, categoryId);
    }

    private void activateDynamicInputOption(List<CinematicMenuModel.OptionEntry> opts,
                                            dev.otectus.mcaconversations.network.DynamicAudiencePageS2C dynPage) {
        if (opts == null || opts.isEmpty()) {
            return;
        }
        String typed = dev.otectus.mcaconversations.client.kingdoms.ClientDynamicAudienceState.inputBuffer();
        if (!typed.isEmpty()) {
            // Prefer the focused option if it accepts input, otherwise find the category's input-accepting option.
            if (focusedOptionIndex >= 0 && focusedOptionIndex < opts.size()) {
                CinematicMenuModel.OptionEntry focused = opts.get(focusedOptionIndex);
                var payload = dev.otectus.mcaconversations.client.kingdoms.KingdomsCinematicExtension
                        .resolveOptionEntry(focused.id(), dynPage);
                if (payload.isPresent() && payload.get().acceptsInput() && payload.get().enabled()) {
                    activateOption(focused);
                    return;
                }
            }
            for (int i = 0; i < opts.size(); i++) {
                CinematicMenuModel.OptionEntry candidate = opts.get(i);
                var payload = dev.otectus.mcaconversations.client.kingdoms.KingdomsCinematicExtension
                        .resolveOptionEntry(candidate.id(), dynPage);
                if (payload.isPresent() && payload.get().acceptsInput() && payload.get().enabled()) {
                    setFocusedOption(i, opts);
                    activateOption(candidate);
                    return;
                }
            }
        }
        if (focusedOptionIndex >= 0 && focusedOptionIndex < opts.size()) {
            activateOption(opts.get(focusedOptionIndex));
        }
    }

    private boolean handleDrawerKey(int keyCode, int scanCode) {
        if (CinematicDialogueKeybinds.matchesBack(keyCode, scanCode)
                || keyCode == GLFW.GLFW_KEY_BACKSPACE || keyCode == GLFW.GLFW_KEY_TAB) {
            closeUtilityDrawer();
            return true;
        }
        if (CinematicDialogueKeybinds.matchesNavUp(keyCode, scanCode) || keyCode == GLFW.GLFW_KEY_UP) {
            moveDrawerFocus(-1);
            return true;
        }
        if (CinematicDialogueKeybinds.matchesNavDown(keyCode, scanCode) || keyCode == GLFW.GLFW_KEY_DOWN) {
            moveDrawerFocus(1);
            return true;
        }
        if (activeDrawer == UtilityDrawer.INFO && (keyCode == GLFW.GLFW_KEY_LEFT || keyCode == GLFW.GLFW_KEY_RIGHT)) {
            InfoTab[] tabs = InfoTab.values();
            int next = Math.floorMod(activeInfoTab.ordinal() + (keyCode == GLFW.GLFW_KEY_RIGHT ? 1 : -1), tabs.length);
            activeInfoTab = tabs[next];
            drawerScroll = 0;
            drawerSelectedIndex = 0;
            DialogueUiSounds.focus();
            return true;
        }
        if (activeDrawer == UtilityDrawer.SETTINGS && (keyCode == GLFW.GLFW_KEY_LEFT || keyCode == GLFW.GLFW_KEY_RIGHT)) {
            int rowIdx = settingsRowIndexForDrawerSelection();
            if (rowIdx >= 0 && settings.cycle(rowIdx, keyCode == GLFW.GLFW_KEY_RIGHT ? 1 : -1)) {
                DialogueUiSounds.focus();
                settingsResetState.resetListingCleared();
            }
            return true;
        }
        if (CinematicDialogueKeybinds.matchesSelect(keyCode, scanCode)
                || keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER
                || keyCode == GLFW.GLFW_KEY_SPACE) {
            if (confirmPress(keyCode)) {
                List<DrawerEntry> entries = buildDrawerEntries();
                if (drawerSelectedIndex >= 0 && drawerSelectedIndex < entries.size()
                        && entries.get(drawerSelectedIndex).onClick() != null) {
                    entries.get(drawerSelectedIndex).onClick().run();
                } else {
                    for (PlacedDrawerRow dr : placedDrawerRows) {
                        if (dr.index() == drawerSelectedIndex && dr.entry().onClick() != null) {
                            dr.entry().onClick().run();
                            break;
                        }
                    }
                }
            }
            return true;
        }
        return false;
    }

    private int settingsRowIndexForDrawerSelection() {
        List<DrawerEntry> entries = buildDrawerEntries();
        int actionIdx = 0;
        for (int i = 0; i < entries.size(); i++) {
            if (i == drawerSelectedIndex) {
                return entries.get(i).actionable() && actionIdx < settings.rows().size() ? actionIdx : -1;
            }
            if (entries.get(i).actionable()) {
                actionIdx++;
            }
        }
        return -1;
    }

    private void moveDrawerFocus(int delta) {
        List<DrawerEntry> entries = buildDrawerEntries();
        List<Integer> actionable = new ArrayList<>();
        for (int i = 0; i < entries.size(); i++) {
            if (entries.get(i).actionable()) {
                actionable.add(i);
            }
        }
        if (actionable.isEmpty()) {
            scrollActivePane(delta * 20);
            return;
        }
        int cur = actionable.indexOf(drawerSelectedIndex);
        int next = cur < 0 ? 0 : Math.floorMod(cur + delta, actionable.size());
        drawerSelectedIndex = actionable.get(next);
        if (lastDrawerBodyHeight > 0 && drawerSelectedIndex >= 0 && drawerSelectedIndex < rawDrawerDocRects.size()) {
            Rect dr = rawDrawerDocRects.get(drawerSelectedIndex);
            int maxScroll = Math.max(0, drawerDocHeight - lastDrawerBodyHeight);
            if (dr.y() < drawerScroll) {
                drawerScroll = Math.max(0, Math.min(maxScroll, dr.y()));
            } else if (dr.y() + dr.height() > drawerScroll + lastDrawerBodyHeight) {
                drawerScroll = Math.max(0, Math.min(maxScroll, dr.y() + dr.height() - lastDrawerBodyHeight));
            }
        }
        DialogueUiSounds.focus();
    }

    private void handleBackOrCategoryKey() {
        if (lastSnapshot == null) {
            return;
        }
        if (!motion.isRevealComplete()) {
            motion.completeReveal();
            return;
        }
        if (lastInput != null && isDynamicAudienceCategory(lastInput.villagerId(), selectedCategoryId)) {
            var dynPage = dev.otectus.mcaconversations.client.kingdoms.ClientDynamicAudienceState
                    .pageFor(lastInput.villagerId()).orElse(null);
            if (dynPage != null && dynPage.canBack() && dynPage.backChoiceHandle() != null) {
                dev.otectus.mcaconversations.client.kingdoms.ClientDynamicAudienceState
                        .selectChoice(lastInput.villagerId(), dynPage.backChoiceHandle());
                return;
            }
        }
        if (CinematicMenuModel.CAT_CONVERSATIONS.equals(selectedCategoryId) && lastSnapshot.hasBackInDialogue()) {
            triggerDialogueChoice(lastSnapshot.backDialogueIndex());
            return;
        }
        if (CinematicMenuModel.CAT_ACTIONS.equals(selectedCategoryId)
                && lastInput != null && lastInput.hostScreen() != null
                && "professions".equals(McaClientScreenBridge.activeScreen(lastInput.hostScreen()))) {
            McaClientScreenBridge.setLayout(lastInput.hostScreen(), "main");
            DialogueUiSounds.focus();
            return;
        }
        cycleCategory(1);
    }

    private void selectCategory(String categoryId) {
        if (categoryId == null) {
            return;
        }
        activeDrawer = UtilityDrawer.NONE;
        if (!categoryId.equals(selectedCategoryId)) {
            if (CinematicMenuModel.CAT_QUESTS.equals(selectedCategoryId)) {
                QuestCinematicBridge.onCategoryDeactivated();
            } else if (CinematicMenuModel.CAT_CRIME.equals(selectedCategoryId)) {
                CrimeCinematicBridge.onCategoryDeactivated();
            }
            dev.otectus.mcaconversations.client.kingdoms.ClientDynamicAudienceState.clearInput();
            selectedCategoryId = categoryId;
            resetFocusedOption();
            optionsScroll = 0;
            DialogueUiSounds.focus();
            if (lastInput != null && lastInput.villagerId() != null) {
                if (lastInput.hostScreen() != null) {
                    if (CinematicMenuModel.CAT_QUESTS.equals(categoryId)) {
                        QuestCinematicBridge.request(lastInput.villagerId(), lastInput.hostScreen());
                    } else if (CinematicMenuModel.CAT_CRIME.equals(categoryId)) {
                        CrimeCinematicBridge.request(lastInput.villagerId(), lastInput.hostScreen());
                    }
                }
                if (isDynamicAudienceCategory(lastInput.villagerId(), categoryId)) {
                    String canon = dev.otectus.mcaconversations.client.kingdoms.ClientDynamicAudienceState
                            .canonicalAudienceCategoryId(categoryId);
                    dev.otectus.mcaconversations.client.kingdoms.ClientDynamicAudienceState
                            .pageFor(lastInput.villagerId())
                            .ifPresent(p -> {
                                if (!canon.equals(p.activeCategoryId())) {
                                    dev.otectus.mcaconversations.client.kingdoms.ClientDynamicAudienceState
                                            .switchCategory(lastInput.villagerId(), canon);
                                }
                            });
                }
            }
        }
    }

    private void cycleCategory(int delta) {
        if (lastSnapshot == null || lastSnapshot.categories().isEmpty()) {
            return;
        }
        List<CinematicMenuModel.CategoryEntry> cats = lastSnapshot.categories();
        int current = 0;
        for (int i = 0; i < cats.size(); i++) {
            if (cats.get(i).id().equals(selectedCategoryId)) {
                current = i;
                break;
            }
        }
        int next = Math.floorMod(current + delta, cats.size());
        selectCategory(cats.get(next).id());
    }

    private void resetFocusedOption() {
        focusedOptionIndex = 0;
        focusedOptionId = "";
    }

    private void setFocusedOption(int index, List<CinematicMenuModel.OptionEntry> opts) {
        if (opts == null || opts.isEmpty()) {
            resetFocusedOption();
            return;
        }
        int clamped = Math.max(0, Math.min(opts.size() - 1, index));
        focusedOptionIndex = clamped;
        String id = opts.get(clamped).id();
        focusedOptionId = id == null ? "" : id;
    }

    private static String combineRoleLabel(String civicRole, String rawProfession) {
        String civic = civicRole == null ? "" : civicRole.trim();
        String prof = rawProfession == null ? "" : rawProfession.trim();
        if (civic.isEmpty()) {
            return prof;
        }
        if (prof.isEmpty() || civic.equalsIgnoreCase(prof) || isUnemployedLabel(prof)) {
            return civic;
        }
        return civic + " \u00B7 " + prof;
    }

    private static boolean isUnemployedLabel(String label) {
        String low = label.toLowerCase(Locale.ROOT);
        if (low.equals("jobless") || low.equals("none") || low.equals("unemployed")
                || low.equals("desempregado") || low.equals("desempregada")) {
            return true;
        }
        String localizedNone = Component.translatable("entity.minecraft.villager.none").getString();
        return !localizedNone.isBlank() && localizedNone.equalsIgnoreCase(label);
    }

    private void moveOptionFocus(int delta) {
        if (lastSnapshot == null) {
            return;
        }
        List<CinematicMenuModel.OptionEntry> opts = lastSnapshot.optionsFor(selectedCategoryId);
        if (opts.isEmpty()) {
            return;
        }
        setFocusedOption(focusedOptionIndex + delta, opts);
        DialogueUiSounds.focus();
        ensureFocusedOptionVisible();
    }

    private void ensureFocusedOptionVisible() {
        if (lastLayout == null || focusedOptionIndex < 0 || focusedOptionIndex >= rawOptionDocRects.size()) {
            return;
        }
        Rect vp = lastLayout.optionsViewport();
        Rect docRect = rawOptionDocRects.get(focusedOptionIndex);
        int maxScroll = Math.max(0, optionsDocHeight - vp.height());
        if (docRect.y() < optionsScroll) {
            optionsScroll = Math.max(0, Math.min(maxScroll, docRect.y()));
        } else if (docRect.y() + docRect.height() > optionsScroll + vp.height()) {
            optionsScroll = Math.max(0, Math.min(maxScroll, docRect.y() + docRect.height() - vp.height()));
        }
    }

    private void scrollActivePane(int deltaPixels) {
        if (lastLayout == null) {
            return;
        }
        if (activeDrawer != UtilityDrawer.NONE) {
            int viewH = lastDrawerBodyHeight > 0 ? lastDrawerBodyHeight : lastLayout.optionsViewport().height();
            int max = Math.max(0, drawerDocHeight - viewH);
            drawerScroll = Math.max(0, Math.min(max, drawerScroll + deltaPixels));
        } else {
            int max = Math.max(0, optionsDocHeight - lastLayout.optionsViewport().height());
            optionsScroll = Math.max(0, Math.min(max, optionsScroll + deltaPixels));
        }
    }

    private Component resolveExtensionDrawerTitle() {
        if (lastSnapshot != null && activeExtensionDrawerExtId != null && activeExtensionDrawerPanelId != null) {
            for (CinematicMenuModel.HeaderExtensionEntry ext : lastSnapshot.headerActions()) {
                if (activeExtensionDrawerExtId.equals(ext.extensionId())
                        && activeExtensionDrawerPanelId.equals(ext.spec().id())
                        && ext.spec().tooltip() != null && !ext.spec().tooltip().getString().isBlank()) {
                    return ext.spec().tooltip();
                }
            }
        }
        return Component.translatable("gui.mcaconversations.cinematic.cat.activities");
    }

    public boolean toggleSettingsDrawer() {
        toggleUtilityDrawer(UtilityDrawer.SETTINGS);
        return true;
    }

    public boolean isDynamicInputFocused() {
        if (lastInput == null || lastInput.inGiftMode() || activeDrawer != UtilityDrawer.NONE) {
            return false;
        }
        if (!isDynamicAudienceCategory(lastInput.villagerId(), selectedCategoryId)) {
            return false;
        }
        var dynPage = dev.otectus.mcaconversations.client.kingdoms.ClientDynamicAudienceState
                .pageFor(lastInput.villagerId()).orElse(null);
        return dynPage != null && dynPage.acceptsInput();
    }

    private void toggleUtilityDrawer(UtilityDrawer drawer) {
        if (activeDrawer == drawer) {
            closeUtilityDrawer();
            return;
        }
        activeDrawer = drawer;
        activeExtensionDrawerExtId = null;
        activeExtensionDrawerPanelId = null;
        drawerSelectedIndex = 0;
        drawerScroll = 0;
        settingsResetState.resetListingCleared();
        DialogueUiSounds.focus();
    }

    private void closeUtilityDrawer() {
        activeDrawer = UtilityDrawer.NONE;
        activeExtensionDrawerExtId = null;
        activeExtensionDrawerPanelId = null;
        drawerScroll = 0;
        DialogueUiSounds.focus();
    }

    private void invokeHeaderExtension(CinematicMenuModel.HeaderExtensionEntry entry) {
        if (lastInput == null) {
            return;
        }
        CinematicExtensionContext ctx = new CinematicExtensionContext(
                lastInput.villagerId(),
                lastInput.speakerName(),
                lastInput.hostScreen() != null ? McaClientScreenBridge.activeScreen(lastInput.hostScreen()) : "main",
                lastInput.activeQuestionId(),
                lastInput.hostScreen() != null ? McaClientScreenBridge.constraintNames(lastInput.hostScreen()) : Set.of(),
                ClientChoiceMessages.state().offer().isPresent(),
                ClientSocialSink.activeGroup().isPresent());
        for (CinematicGuiExtensionSpi ext : SocialExtensionRegistry.instance().cinematicGuiExtensions()) {
            if (!entry.extensionId().equals(ext.id())) {
                continue;
            }
            try {
                if (ext.invokeHeaderAction(entry.spec().id(), ctx)) {
                    DialogueUiSounds.focus();
                    return;
                }
                if (ext.supplementalPanelLines(entry.spec().id(), ctx).isPresent()) {
                    if (activeDrawer == UtilityDrawer.EXTENSION
                            && entry.extensionId().equals(activeExtensionDrawerExtId)
                            && entry.spec().id().equals(activeExtensionDrawerPanelId)) {
                        closeUtilityDrawer();
                    } else {
                        activeDrawer = UtilityDrawer.EXTENSION;
                        activeExtensionDrawerExtId = entry.extensionId();
                        activeExtensionDrawerPanelId = entry.spec().id();
                        drawerScroll = 0;
                        DialogueUiSounds.focus();
                    }
                    return;
                }
            } catch (Throwable ignored) {
            }
        }
    }

    private void activateOption(CinematicMenuModel.OptionEntry opt) {
        if (opt == null || !opt.enabled() || lastInput == null) {
            return;
        }
        switch (opt.actionKind()) {
            case DIALOGUE_CHOICE -> triggerDialogueChoice(opt.dialogueIndex());
            case MCA_DIALOGUE_ANSWER -> {
                DialogueUiSounds.focus();
                if (lastInput.submitMcaDialogueAnswer() != null && lastInput.activeQuestionId() != null) {
                    lastInput.submitMcaDialogueAnswer().accept(lastInput.activeQuestionId(), opt.mcaButtonId());
                    scheduleInteractRefresh(3);
                }
            }
            case START_TALK -> {
                DialogueUiSounds.focus();
                if (lastInput.hostScreen() != null) {
                    dev.otectus.mcaconversations.client.townstead.TalkOwnershipCoordinator
                            .requestManualTalk(lastInput.hostScreen(), lastInput.speaker());
                }
            }
            case MCA_BUTTON, OPEN_FAMILY_TREE -> {
                DialogueUiSounds.focus();
                if (lastInput.hostScreen() != null && opt.rawMcaButton() != null) {
                    boolean poseHandoff = "gui.button.pose".equals(opt.mcaButtonId());
                    if (poseHandoff) {
                        dev.otectus.mcaconversations.client.townstead.TownsteadDialogueGuiOverride
                                .beginChildScreenHandoff(lastInput.villagerId(), lastInput.hostScreen());
                    }
                    boolean pressed = McaClientScreenBridge.pressMcaButton(
                            lastInput.hostScreen(), opt.rawMcaButton());
                    if (poseHandoff && !pressed) {
                        dev.otectus.mcaconversations.client.townstead.TownsteadDialogueGuiOverride
                                .cancelPendingHandoff(lastInput.hostScreen());
                    }
                    if (!isScreenExitingButton(opt)) {
                        scheduleInteractRefresh(3);
                    }
                }
            }
            case RELABELED_TRADE -> {
                DialogueUiSounds.focus();
                if (!harvester.invokeRelabeledTrade() && lastInput.hostScreen() != null && opt.rawMcaButton() != null) {
                    McaClientScreenBridge.pressMcaButton(lastInput.hostScreen(), opt.rawMcaButton());
                }
            }
            case HARVESTED_WIDGET -> {
                DialogueUiSounds.focus();
                if (opt.harvestedWidget() != null) {
                    EcosystemWidgetHarvester.invokeWidget(opt.harvestedWidget().widget());
                }
            }
            case OPEN_SOCIAL_JOURNAL -> {
                DialogueUiSounds.focus();
                JournalSurfaceBridge.openSocialJournal(Minecraft.getInstance(), 0);
            }
            case INVITATION_ACCEPT -> {
                if (opt.invitationId() != null) {
                    DialogueUiSounds.page();
                    ConversationsNetwork.sendSocialAction(new SocialJournalActionC2SPacket(
                            SocialJournalActionC2SPacket.Action.INVITATION_ACCEPT,
                            Optional.of(opt.invitationId()), ""));
                }
            }
            case INVITATION_DECLINE -> {
                if (opt.invitationId() != null) {
                    DialogueUiSounds.focus();
                    ConversationsNetwork.sendSocialAction(new SocialJournalActionC2SPacket(
                            SocialJournalActionC2SPacket.Action.INVITATION_DECLINE,
                            Optional.of(opt.invitationId()), ""));
                }
            }
            case ACTIVITY_BEGIN -> {
                if (opt.invitationId() != null) {
                    DialogueUiSounds.page();
                    ConversationsNetwork.sendSocialAction(new SocialJournalActionC2SPacket(
                            SocialJournalActionC2SPacket.Action.ACTIVITY_STEP,
                            Optional.of(opt.invitationId()), SocialJournalActionC2SPacket.STEP_BEGIN));
                }
            }
            case ACTIVITY_CHOICE -> {
                if (opt.invitationId() != null) {
                    DialogueUiSounds.focus();
                    ConversationsNetwork.sendSocialAction(new SocialJournalActionC2SPacket(
                            SocialJournalActionC2SPacket.Action.ACTIVITY_MICRO_CHOICE,
                            Optional.of(opt.invitationId()),
                            opt.id().substring(CinematicMenuModel.ACTIVITY_CHOICE_PREFIX.length())));
                }
            }
            case ACTIVITY_CANCEL -> {
                DialogueUiSounds.focus();
                ConversationsNetwork.sendSocialAction(new SocialJournalActionC2SPacket(
                        SocialJournalActionC2SPacket.Action.ACTIVITY_CANCEL,
                        Optional.ofNullable(opt.invitationId()), opt.id().substring(CinematicMenuModel.ACTIVITY_STOP_ID.length() + 1)));
            }
            case SPI_OPTION -> {
                if (opt.spiExtensionId() != null && opt.spiOptionId() != null) {
                    CinematicExtensionContext ctx = new CinematicExtensionContext(
                            lastInput.villagerId(),
                            lastInput.speakerName(),
                            lastInput.hostScreen() != null
                                    ? McaClientScreenBridge.activeScreen(lastInput.hostScreen()) : "main",
                            lastInput.activeQuestionId(),
                            lastInput.hostScreen() != null
                                    ? McaClientScreenBridge.constraintNames(lastInput.hostScreen()) : Set.of(),
                            ClientChoiceMessages.state().offer().isPresent(),
                            ClientSocialSink.activeGroup().isPresent());
                    for (CinematicGuiExtensionSpi ext : SocialExtensionRegistry.instance().cinematicGuiExtensions()) {
                        if (opt.spiExtensionId().equals(ext.id())) {
                            try {
                                if (ext.invokeOption(opt.spiOptionId(), ctx)) {
                                    DialogueUiSounds.focus();
                                }
                            } catch (Throwable ignored) {
                            }
                            break;
                        }
                    }
                }
            }
            case CUSTOM_CALLBACK -> {
                if (opt.customAction() != null) {
                    DialogueUiSounds.focus();
                    opt.customAction().run();
                }
            }
            case LAPSE_RETURN -> {
                DialogueUiSounds.focus();
                ClientChoiceController.returnToTopics(lastInput.villagerId());
            }
            case LAPSE_CLOSE -> {
                DialogueUiSounds.focus();
                if (lastInput.hostScreen() != null) {
                    lastInput.hostScreen().onClose();
                }
            }
        }
    }

    private void triggerDialogueChoice(int absoluteIndex) {
        if (lastInput == null || absoluteIndex < 0) {
            return;
        }
        if (lastInput.previewProvider() != null) {
            ClientChoiceMessages.state().lock(absoluteIndex);
            DialogueUiSounds.focus();
            return;
        }
        if (!ClientChoiceMessages.agreement().answerable()) {
            return;
        }
        if (lastInput.submitConversationsChoice() != null) {
            lastInput.submitConversationsChoice().accept(absoluteIndex);
            scheduleInteractRefresh(3);
        }
    }

    private void scheduleInteractRefresh(int delayTicks) {
        if (lastInput != null && lastInput.previewProvider() == null) {
            pendingInteractRefreshTicks = Math.max(pendingInteractRefreshTicks, delayTicks);
        }
    }

    private void exitGiftModeAndRefresh() {
        if (lastInput != null && lastInput.exitGiftMode() != null) {
            lastInput.exitGiftMode().run();
        }
        scheduleInteractRefresh(2);
    }

    private static boolean isScreenExitingButton(CinematicMenuModel.OptionEntry opt) {
        if (opt == null || opt.actionKind() != CinematicMenuModel.ActionKind.MCA_BUTTON) {
            return true;
        }
        String id = opt.mcaButtonId();
        if (id == null) {
            return false;
        }
        return switch (id) {
            case "gui.button.trade", "gui.button.inventory", "gui.button.pick_up",
                    "gui.button.ridehorse", "gui.button.familyTree", "gui.button.family_tree",
                    "gui.button.gift", "gui.button.gohome",
                    "gui.button.mcamobcompat_other", "gui.button.pose",
                    "gui.button.townstead_persona_leave" -> true;
            default -> false;
        };
    }

    private static FormattedText resolveRawQuestionText(RenderInput in) {
        return in.exactQuestion() != null
                ? in.exactQuestion()
                : SpeakerTextStyler.fromLegacy(in.legacyQuestion());
    }

    private long computeQuestionKey(RenderInput in, ClientChoiceState.ClientChoiceOffer offer,
                                    ClientChoiceState.Lapse lapse) {
        if (isDynamicAudienceCategory(in.villagerId(), selectedCategoryId)) {
            var dynPrompt = dev.otectus.mcaconversations.client.kingdoms.ClientDynamicAudienceState
                    .spokenPromptFor(in.villagerId(), selectedCategoryId);
            if (dynPrompt.isPresent()) {
                var p = dev.otectus.mcaconversations.client.kingdoms.ClientDynamicAudienceState
                        .pageFor(in.villagerId()).orElse(null);
                if (p != null) {
                    return 0x4B494E47L ^ (p.pageRevision() * 31L) ^ p.speakerLine().hashCode();
                }
            }
        }
        if (lapse != null) {
            return 0x4C415053L ^ lapse.revision() ^ lapse.reason().ordinal();
        }
        long qRev = in.questionRevision();
        long oRev = offer != null ? offer.revision() : 0L;
        return qRev * 31L + oRev;
    }

    private long computeWrapKey(RenderInput in, long questionKey) {
        if (isDynamicAudienceCategory(in.villagerId(), selectedCategoryId)) {
            int inputHash = dev.otectus.mcaconversations.client.kingdoms.ClientDynamicAudienceState
                    .inputBuffer().hashCode();
            return questionKey ^ ((long) inputHash * 17L) ^ selectedCategoryId.hashCode();
        }
        return questionKey;
    }

    private void ensureWrappedQuestion(
            Font font, int width, long questionKey, long wrapKey, RenderInput in, ClientChoiceState.Lapse lapse) {
        int fontId = System.identityHashCode(font);
        int resGen = ClientUiResourceGeneration.current();
        int emotionStamp = EmotionClientSettings.cacheStamp();
        if (questionKey == cachedQuestionKey && wrapKey == cachedWrapKey && width == cachedQuestionWidth
                && fontId == cachedFontId && resGen == cachedResGen
                && emotionStamp == cachedEmotionStamp) {
            return;
        }
        cachedQuestionKey = questionKey;
        cachedWrapKey = wrapKey;
        cachedQuestionWidth = width;
        cachedFontId = fontId;
        cachedResGen = resGen;
        cachedEmotionStamp = emotionStamp;
        dialogueScroll = 0;

        EmotionMarkupParser.ParsedDialogue parsed;
        if (isDynamicAudienceCategory(in.villagerId(), selectedCategoryId)) {
            var dynPrompt = dev.otectus.mcaconversations.client.kingdoms.ClientDynamicAudienceState
                    .spokenPromptFor(in.villagerId(), selectedCategoryId);
            if (dynPrompt.isPresent()) {
                parsed = EmotionMarkupParser.parse(Component.literal(dynPrompt.get()));
            } else {
                FormattedText raw = resolveRawQuestionText(in);
                parsed = EmotionSourceResolver.resolve(raw, in.speakerName(), in.silent())
                        .stripLeadingSpeakerPrefix(in.speakerName(), in.silent());
            }
        } else if (lapse != null) {
            parsed = EmotionMarkupParser.parse(ClientChoiceMessages.explanation(lapse.reason()));
        } else {
            FormattedText raw = resolveRawQuestionText(in);
            parsed = EmotionSourceResolver.resolve(raw, in.speakerName(), in.silent())
                    .stripLeadingSpeakerPrefix(in.speakerName(), in.silent());
        }
        if (parsed.plainText().isBlank()) {
            parsed = EmotionMarkupParser.parse(
                    Component.translatable("gui.mcaconversations.cinematic.waiting_prompt"));
        }
        questionLayout = EmotionLineLayout.build(
                parsed,
                font,
                Math.max(40, width),
                EmotionProfile.SurfaceTone.LIGHT,
                EmotionClientSettings.formattingEnabled(),
                ClientChoiceController.questionRevealMode(),
                ClientChoiceController.textSpeedMultiplier(),
                EmotionClientSettings.typewriterPacingEnabled(),
                questionKey);
        wrappedQuestion = questionLayout.staticSequences().isEmpty()
                ? List.of(FormattedCharSequence.EMPTY)
                : questionLayout.staticSequences();
    }

    /**
     * Removes redundant {@code "<SpeakerName>: "} prefix from the parchment body since the
     * speaker is already named prominently on the gold nameplate above it.
     */
    public static FormattedText stripLeadingSpeakerPrefix(
            FormattedText source, Component speakerName, boolean silent) {
        if (source == null || silent || speakerName == null || speakerName.getString().isBlank()) {
            return source;
        }
        String plain = source.getString();
        String name = speakerName.getString();
        int sep = plain.indexOf(": ");
        if (sep <= 0) {
            return source;
        }
        String label = plain.substring(0, sep);
        if (!label.endsWith(name)) {
            return source;
        }
        int nameStart = sep - name.length();
        if (nameStart > 0) {
            String prefix = label.substring(0, nameStart);
            if (!prefix.endsWith("] ") && !prefix.endsWith("> ") && !prefix.endsWith("\u00BB ")) {
                return source;
            }
        }
        int cutIndex = sep + 2;
        if (cutIndex >= plain.length()) {
            return Component.empty();
        }
        MutableComponent out = Component.empty();
        int[] offset = {0};
        source.visit((style, segment) -> {
            int start = offset[0];
            int end = start + segment.length();
            offset[0] = end;
            if (end <= cutIndex) {
                return Optional.empty();
            }
            String kept = start < cutIndex ? segment.substring(cutIndex - start) : segment;
            if (!kept.isEmpty()) {
                out.append(Component.literal(kept).setStyle(style));
            }
            return Optional.empty();
        }, Style.EMPTY);
        return out;
    }

    private void syncConfirmationArming() {
        try {
            long window = Minecraft.getInstance().getWindow().getWindow();
            arming.sync(control -> isControlDown(window, control));
        } catch (Throwable ignored) {
        }
    }

    private static boolean isControlDown(long window, int control) {
        if (control == ConfirmationArming.POINTER) {
            return GLFW.glfwGetMouseButton(window, GLFW.GLFW_MOUSE_BUTTON_LEFT) != GLFW.GLFW_RELEASE;
        }
        if (control == ConfirmationArming.POINTER_RIGHT) {
            return GLFW.glfwGetMouseButton(window, GLFW.GLFW_MOUSE_BUTTON_RIGHT) != GLFW.GLFW_RELEASE;
        }
        return GLFW.glfwGetKey(window, control) != GLFW.GLFW_RELEASE;
    }

    /** Returns the resolved label for a Conversations dialogue choice index, for history tracking. */
    public Component answerText(int absoluteIndex) {
        if (lastSnapshot == null) {
            return null;
        }
        for (CinematicMenuModel.OptionEntry opt : lastSnapshot.optionsFor(CinematicMenuModel.CAT_CONVERSATIONS)) {
            if (opt.actionKind() == CinematicMenuModel.ActionKind.DIALOGUE_CHOICE
                    && opt.dialogueIndex() == absoluteIndex) {
                return opt.label();
            }
        }
        return null;
    }
}
