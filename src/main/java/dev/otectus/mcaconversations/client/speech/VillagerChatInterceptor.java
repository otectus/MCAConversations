package dev.otectus.mcaconversations.client.speech;

import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.client.ClientPresentation;
import dev.otectus.mcaconversations.client.dialogue.ClientChoiceMessages;
import dev.otectus.mcaconversations.client.dialogue.ClientUtteranceLedger;
import dev.otectus.mcaconversations.client.dialogue.dev.ClientDiagnostics;
import dev.otectus.mcaconversations.client.dialogue.emotion.EmotionSourceResolver;
import dev.otectus.mcaconversations.client.townstead.TownsteadClientV1;
import dev.otectus.mcaconversations.compat.mca.McaHandles;
import dev.otectus.mcaconversations.conversation.UtteranceTag;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Coordinates the three client-side interception tiers that route MCA villager messages into
 * overhead speech bubbles ({@link dev.otectus.mcaconversations.client.attention.SpokenLines}) and keep
 * them out of the chat log when {@code [signals] spokenLineBubbles} is enabled:
 *
 * <ol>
 *   <li><b>Pending {@code VillagerMessage} correlation (Tier 2):</b> exact UUID and pre-formatted
 *       component carried from {@code VillagerMessageMixin.getMessage()} across both MCA's native
 *       dispatch and Townstead's literal-stripped re-dispatch.</li>
 *   <li><b>Tagged Conversations utterances (Tier 1):</b> {@link UtteranceTag.Kind#NPC_LINE} with
 *       preservation of interactive options and action-bar heart feedback.</li>
 *   <li><b>Untagged system chat (Tier 3):</b> {@link VillagerChatParser} + {@link VillagerSpeakerMatcher}
 *       catching Townstead {@code StoryCalls}, MCA: Crime, MCA: Quests, MCA: Activities, and other
 *       MCA add-ons when a live tracked MCA villager matches the speaker.</li>
 * </ol>
 */
public final class VillagerChatInterceptor {

    /** Decision returned to {@code ChatListenerSpeechMixin.handleSystemMessage}. */
    public record Result(boolean suppressChat, @Nullable Component replacementChat) {
        public static final Result PASS = new Result(false, null);
        public static final Result SUPPRESS = new Result(true, null);
    }

    /** Short-lived handoff armed by {@code VillagerMessageMixin.getMessage()} for the synchronous chat call. */
    record PendingVillagerMessage(
            @Nullable UUID speaker,
            @Nullable Component content,
            Component renderedMessage,
            String normalizedPlainText,
            boolean fromDialogueGui,
            long armedNanos) {
    }

    static final long PENDING_TTL_NANOS = 500_000_000L;

    private static final ThreadLocal<Integer> DIALOGUE_GUI_PHRASE_DEPTH = ThreadLocal.withInitial(() -> 0);
    private static final ThreadLocal<PendingVillagerMessage> PENDING_VILLAGER_MESSAGE = new ThreadLocal<>();

    private VillagerChatInterceptor() {
    }

    // --- Thread-confined GUI phrase & VillagerMessage correlation -------------------------------

    public static void enterDialogueGuiPhrase() {
        DIALOGUE_GUI_PHRASE_DEPTH.set(DIALOGUE_GUI_PHRASE_DEPTH.get() + 1);
    }

    public static void exitDialogueGuiPhrase() {
        int next = DIALOGUE_GUI_PHRASE_DEPTH.get() - 1;
        if (next <= 0) {
            DIALOGUE_GUI_PHRASE_DEPTH.remove();
        } else {
            DIALOGUE_GUI_PHRASE_DEPTH.set(next);
        }
    }

    public static boolean inDialogueGuiPhrase() {
        return DIALOGUE_GUI_PHRASE_DEPTH.get() > 0;
    }

    public static void armVillagerMessage(
            @Nullable UUID speaker,
            @Nullable Component content,
            @Nullable Component renderedMessage,
            boolean fromDialogueGui) {
        if (renderedMessage == null || (speaker == null && !fromDialogueGui)) {
            return;
        }
        String normalized = VillagerChatParser.stripLegacyAndMarkup(renderedMessage.getString());
        PENDING_VILLAGER_MESSAGE.set(new PendingVillagerMessage(
                speaker, content, renderedMessage, normalized, fromDialogueGui, System.nanoTime()));
    }

    public static void clearPending() {
        PENDING_VILLAGER_MESSAGE.remove();
        DIALOGUE_GUI_PHRASE_DEPTH.remove();
    }

    @Nullable
    static PendingVillagerMessage peekPending() {
        return PENDING_VILLAGER_MESSAGE.get();
    }

    static boolean matchesPending(
            @Nullable PendingVillagerMessage pending,
            @Nullable Component message,
            long nowNanos) {
        if (pending == null || message == null || (nowNanos - pending.armedNanos()) > PENDING_TTL_NANOS) {
            return false;
        }
        if (message == pending.renderedMessage()) {
            return true;
        }
        if (pending.normalizedPlainText().isEmpty()) {
            return false;
        }
        return VillagerChatParser.stripLegacyAndMarkup(message.getString()).equals(pending.normalizedPlainText());
    }

    // --- Pure tagged decision seam (unit-tested) ---------------------------------------------------

    /** Pure tagged-line decision taking Townstead's RPG screen state into account. */
    public static Result decideTagged(boolean townsteadRpgOpen, boolean bubblesEnabled,
                                      UtteranceTag.Located primary, UtteranceTag.Located feedback) {
        if (townsteadRpgOpen) {
            return Result.PASS;
        }
        return decideTagged(bubblesEnabled, primary, feedback);
    }

    /**
     * Decides chat suppression/replacement for a message carrying a Conversations {@link UtteranceTag}.
     * Pure and free of {@link Minecraft#getInstance()}.
     */
    public static Result decideTagged(
            boolean bubblesEnabled,
            @Nullable UtteranceTag.Located primary,
            @Nullable UtteranceTag.Located feedback) {
        if (!bubblesEnabled || primary == null) {
            return Result.PASS;
        }
        UtteranceTag.Kind kind = primary.id().kind();
        if (kind == UtteranceTag.Kind.SILENT_PROMPT) {
            return Result.SUPPRESS;
        }
        if (kind == UtteranceTag.Kind.FEEDBACK) {
            return Result.PASS;
        }
        // Kind.NPC_LINE
        if (feedback != null && VillagerChatParser.containsClickEvent(feedback.carrier())) {
            Component optionsOnly = VillagerChatParser.trimLeadingBreaks(feedback.carrier());
            if (!VillagerChatParser.stripLegacyAndMarkup(optionsOnly.getString()).isEmpty()) {
                return new Result(false, optionsOnly);
            }
        }
        return Result.SUPPRESS;
    }

    // --- Live client entry point -------------------------------------------------------------------

    static Result interceptSystemMessage(Component message, boolean overlay) {
        if (overlay || message == null) {
            return Result.PASS;
        }
        if (townsteadScreenOpen()) {
            PENDING_VILLAGER_MESSAGE.remove();
            return Result.PASS;
        }
        boolean bubblesEnabled = McaConversationsConfig.spokenLineBubbles();

        // Tier 2: exact correlation from VillagerMessageMixin.getMessage()
        PendingVillagerMessage pending = PENDING_VILLAGER_MESSAGE.get();
        if (matchesPending(pending, message, System.nanoTime())) {
            PENDING_VILLAGER_MESSAGE.remove();
            return handleMatchedVillagerMessage(pending, message, bubblesEnabled);
        }

        // Tier 1: tagged MCA: Conversations lines (chat mode, greetings, fallbacks, MobCompat surrenders)
        Optional<UtteranceTag.Located> located = UtteranceTag.locate(message);
        if (located.isPresent()) {
            return handleTaggedMessage(message, located.get(), bubblesEnabled);
        }

        if (!bubblesEnabled) {
            return Result.PASS;
        }

        // Tier 3: untagged system chat emitted by Townstead / MCA add-ons
        return handleUntaggedMessage(message);
    }

    private static Result handleMatchedVillagerMessage(
            PendingVillagerMessage pending, Component message, boolean bubblesEnabled) {
        if (!bubblesEnabled) {
            return Result.PASS;
        }
        UUID speaker = pending.speaker();
        boolean activeGui = pending.fromDialogueGui() || isActiveDialoguePartner(speaker);
        if (!activeGui) {
            if (speaker == null || !isWithinBubbleRange(speaker)) {
                return Result.PASS;
            }
            Component bubbleContent = pending.content() != null ? pending.content() : message;
            if (!ClientPresentation.spokenExternalOrTaggedLine(speaker, bubbleContent)) {
                return Result.PASS;
            }
            ClientDiagnostics.recordBubbleIntercepted();
        }
        ClientDiagnostics.recordChatSuppressed();
        return Result.SUPPRESS;
    }

    private static Result handleTaggedMessage(
            Component message, UtteranceTag.Located primary, boolean bubblesEnabled) {
        UtteranceTag.Id id = primary.id();
        Component carrier = primary.carrier();
        long tick = clientTick();
        ClientUtteranceLedger ledger = ClientUtteranceLedger.get();
        ledger.record(id, carrier, ClientUtteranceLedger.Surface.CHAT, tick);

        boolean activeGui = isActiveDialoguePartner(id.speaker());
        boolean bubbleShown = false;
        if (bubblesEnabled && !activeGui && isWithinBubbleRange(id.speaker())
                && ClientPresentation.spokenLine(id, carrier)) {
            ClientDiagnostics.recordBubbleIntercepted();
            bubbleShown = true;
        }
        if (McaConversationsConfig.chatModeSpeech() && ChatModeSpeech.speakable(id) && !townsteadScreenOpen()) {
            if (ledger.claimSpeech(id, carrier, tick)) {
                Component spoken = SpeechAssociation.beforeSpeech(carrier, id.speaker());
                spoken = EmotionSourceResolver.sanitizeForSpeech(spoken);
                McaHandles.Speech.onChatMessage(spoken, id.speaker());
            }
        }

        Optional<UtteranceTag.Located> feedback = UtteranceTag.locateFeedback(message);
        Result decision = decideTagged(bubblesEnabled, primary, feedback.orElse(null));
        // If this was an ordinary NPC line outside a dialogue GUI and no visible bubble could be
        // displayed (speaker out of range / unloaded / cap rejected), fall back to chat rather than
        // silently dropping the villager's message.
        if (decision.suppressChat() && !activeGui && id.kind() == UtteranceTag.Kind.NPC_LINE && !bubbleShown) {
            return Result.PASS;
        }
        if (decision.suppressChat()) {
            ClientDiagnostics.recordChatSuppressed();
            if (feedback.isPresent() && !VillagerChatParser.containsClickEvent(feedback.get().carrier())) {
                showHeartOverlay(id.speaker(), message, feedback.get().carrier());
            }
        } else if (decision.replacementChat() != null) {
            ClientDiagnostics.recordChatSuppressed();
        }
        return decision;
    }

    private static Result handleUntaggedMessage(Component message) {
        if (VillagerChatParser.containsClickEvent(message)) {
            return Result.PASS;
        }
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        LocalPlayer player = minecraft.player;
        if (level == null || player == null) {
            return Result.PASS;
        }
        Optional<VillagerChatParser.ParsedLine> parsed = VillagerChatParser.parse(
                message, McaConversationsConfig.chatModeMessageFormat());
        if (parsed.isEmpty()) {
            return Result.PASS;
        }
        Set<String> playerNames = collectPlayerNames(level, minecraft.getConnection());
        List<VillagerSpeakerMatcher.Candidate> candidates = collectVillagerCandidates(level, player);
        Optional<VillagerSpeakerMatcher.Candidate> matched = VillagerSpeakerMatcher.match(
                parsed.get().speakerName(), playerNames, candidates);
        if (matched.isEmpty()) {
            return Result.PASS;
        }
        UUID speaker = matched.get().uuid();
        if (!isActiveDialoguePartner(speaker)) {
            if (!isWithinBubbleRange(speaker)
                    || !ClientPresentation.spokenExternalOrTaggedLine(speaker, parsed.get().body())) {
                return Result.PASS;
            }
            ClientDiagnostics.recordBubbleIntercepted();
        }
        ClientDiagnostics.recordChatSuppressed();
        return Result.SUPPRESS;
    }

    private static boolean isWithinBubbleRange(@Nullable UUID speaker) {
        if (speaker == null || McaConversationsConfig.maxVisibleBubbles() <= 0) {
            return false;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.level == null || mc.player == null) {
            return false;
        }
        Entity entity = ClientPresentation.findLoadedEntity(mc.level, speaker);
        if (entity == null || !entity.isAlive() || entity.isRemoved()) {
            return false;
        }
        Entity visible = MobCompatClientBridge.visibleBodyOf(entity);
        Entity anchor = visible != null && visible.isAlive() && !visible.isRemoved() ? visible : entity;
        if (anchor.isInvisibleTo(mc.player)) {
            return false;
        }
        double spokenRange = Math.max(McaConversationsConfig.bubbleDistance(), 24.0D);
        return anchor.distanceToSqr(mc.player) <= spokenRange * spokenRange;
    }

    private static void showHeartOverlay(@Nullable UUID speaker, Component fullMessage, Component feedbackCarrier) {
        String delta = VillagerChatParser.stripLegacyAndMarkup(feedbackCarrier.getString());
        if (delta.isEmpty()) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.gui == null) {
            return;
        }
        Component speakerName = resolveSpeakerName(minecraft.level, speaker, fullMessage);
        Component notice = Component.empty()
                .append(speakerName.copy().withStyle(ChatFormatting.WHITE))
                .append(Component.literal(" " + delta).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
        minecraft.gui.setOverlayMessage(notice, false);
    }

    private static Component resolveSpeakerName(
            @Nullable ClientLevel level, @Nullable UUID speaker, Component fullMessage) {
        Entity entity = ClientPresentation.findLoadedEntity(level, speaker);
        if (entity != null) {
            Entity visible = MobCompatClientBridge.visibleBodyOf(entity);
            Entity named = visible != null ? visible : entity;
            return named.getDisplayName();
        }
        Optional<VillagerChatParser.ParsedLine> parsed = VillagerChatParser.parse(
                fullMessage, McaConversationsConfig.chatModeMessageFormat());
        if (parsed.isPresent() && !parsed.get().speakerName().isBlank()) {
            return Component.literal(parsed.get().speakerName());
        }
        return Component.literal("Villager");
    }

    private static Set<String> collectPlayerNames(ClientLevel level, @Nullable ClientPacketListener connection) {
        Set<String> names = new HashSet<>();
        for (Player p : level.players()) {
            if (p.getGameProfile() != null && p.getGameProfile().getName() != null) {
                names.add(p.getGameProfile().getName());
            }
            if (p.getName() != null) {
                names.add(p.getName().getString());
            }
            if (p.getDisplayName() != null) {
                names.add(p.getDisplayName().getString());
            }
        }
        if (connection != null) {
            for (PlayerInfo info : connection.getOnlinePlayers()) {
                if (info.getProfile() != null && info.getProfile().getName() != null) {
                    names.add(info.getProfile().getName());
                }
                if (info.getTabListDisplayName() != null) {
                    names.add(info.getTabListDisplayName().getString());
                }
            }
        }
        return names;
    }

    private static List<VillagerSpeakerMatcher.Candidate> collectVillagerCandidates(
            ClientLevel level, LocalPlayer player) {
        Vec3 eye = player.getEyePosition(1.0F);
        Vec3 look = player.getViewVector(1.0F);
        List<VillagerSpeakerMatcher.Candidate> candidates = new ArrayList<>();
        for (Entity entity : level.entitiesForRendering()) {
            if (entity == null || !entity.isAlive() || entity.isRemoved() || !McaHandles.isVillagerLike(entity)) {
                continue;
            }
            List<String> names = new ArrayList<>(5);
            addEntityNames(entity, names);
            Entity visible = MobCompatClientBridge.visibleBodyOf(entity);
            Entity anchor = entity;
            if (visible != null) {
                addEntityNames(visible, names);
                if (visible.isAlive() && !visible.isRemoved()) {
                    anchor = visible;
                }
            }
            if (names.isEmpty()) {
                continue;
            }
            double distSqr = anchor.distanceToSqr(player);
            Vec3 to = anchor.getEyePosition(1.0F).subtract(eye);
            boolean looked = to.lengthSqr() > 1.0E-6 && look.dot(to.normalize()) > 0.97D;
            candidates.add(new VillagerSpeakerMatcher.Candidate(
                    entity.getUUID(), entity.getId(), names, distSqr, looked));
        }
        return candidates;
    }

    private static void addEntityNames(Entity entity, List<String> names) {
        dev.otectus.mcaconversations.compat.McaCompat.getVillagerName(entity)
                .filter(n -> !n.isBlank())
                .ifPresent(names::add);
        if (entity.getName() != null) {
            names.add(entity.getName().getString());
        }
        if (entity.getDisplayName() != null) {
            names.add(entity.getDisplayName().getString());
        }
        if (entity.hasCustomName() && entity.getCustomName() != null) {
            names.add(entity.getCustomName().getString());
        }
    }

    private static boolean isActiveDialoguePartner(@Nullable UUID speaker) {
        if (speaker == null) {
            return false;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen == null || minecraft.screen instanceof ChatScreen) {
            return false;
        }
        boolean townsteadDialogue = dev.otectus.mcaconversations.client.townstead.TownsteadClientV1
                .isRpgDialogueScreen(minecraft.screen);
        boolean ownedGui = ClientChoiceMessages.isOwnedDialogueScreen(minecraft.screen);
        if (!townsteadDialogue && !ownedGui) {
            return false;
        }
        UUID partner = ClientChoiceMessages.screenVillagerId();
        if (partner == null) {
            partner = ClientChoiceMessages.currentRef().villagerId();
        }
        if (partner == null && townsteadDialogue && minecraft.crosshairPickEntity != null) {
            partner = minecraft.crosshairPickEntity.getUUID();
        }
        return speaker.equals(partner);
    }

    static boolean townsteadScreenOpen() {
        Minecraft minecraft = Minecraft.getInstance();
        return dev.otectus.mcaconversations.client.townstead.TownsteadClientV1
                .isRpgDialogueScreen(minecraft.screen);
    }

    private static long clientTick() {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.player == null ? 0L : minecraft.player.tickCount;
    }
}
