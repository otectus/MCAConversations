package dev.otectus.mcaconversations.client.kingdoms;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.client.dialogue.ClientChoiceMessages;
import dev.otectus.mcaconversations.network.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

import java.lang.reflect.Method;
import java.util.*;

/**
 * Physical-client state for protocol 11 dynamic conversational governance pages (MCA: Kingdoms 0.6.0+).
 *
 * <p>Strictly matched to {@code (sessionId, villagerId)} and monotonic {@code pageRevision}. Manages
 * optional bounded inline text input (never submitted on focus loss or movement) and reflective specialist
 * handoffs to Kingdoms' Task Hub / War Room wrapped with {@link ClientChoiceMessages#registerChildScreen}.
 */
public final class ClientDynamicAudienceState implements DynamicAudiencePacketSink {

    public static final ClientDynamicAudienceState INSTANCE = new ClientDynamicAudienceState();

    private static volatile DynamicAudiencePageS2C currentPage;
    private static volatile String inputBuffer = "";
    private static volatile boolean specialistHandoffPendingRefresh;
    private static volatile UUID specialistHandoffVillager;

    private ClientDynamicAudienceState() {
    }

    @Override
    public void onPage(DynamicAudiencePageS2C packet) {
        if (packet == null) return;
        ConversationRef live = safeLiveRef();
        if (live != null && live.identified() && packet.ref() != null && packet.ref().identified()
                && !live.sessionId().equals(packet.ref().sessionId())) {
            return;
        }
        DynamicAudiencePageS2C prev = currentPage;
        if (prev != null && prev.ref() != null && packet.ref() != null
                && Objects.equals(prev.ref().sessionId(), packet.ref().sessionId())
                && packet.pageRevision() < prev.pageRevision()) {
            return;
        }
        currentPage = packet;
        inputBuffer = "";
        // If the server explicitly requested a specialist handoff as an outcome, launch it cleanly.
        if (packet.handoffTarget() != null && !packet.handoffTarget().isBlank()
                && packet.ref() != null && packet.ref().villagerId() != null) {
            openKingdomsSpecialist(packet.handoffTarget(), packet.handoffTaskId(), packet.handoffPrefill(),
                    packet.ref().villagerId());
        }
    }

    @Override
    public void onClear(DynamicAudienceClearS2C packet) {
        if (packet == null) {
            clear();
            return;
        }
        DynamicAudiencePageS2C prev = currentPage;
        if (prev == null) return;
        if (packet.ref() == null || !packet.ref().identified()
                || prev.ref() == null || Objects.equals(prev.ref().sessionId(), packet.ref().sessionId())) {
            clear();
        }
    }

    private static ConversationRef safeLiveRef() {
        return Minecraft.getInstance() == null ? ConversationRef.NONE : ClientChoiceMessages.currentRef();
    }

    public static void clear() {
        currentPage = null;
        inputBuffer = "";
        specialistHandoffPendingRefresh = false;
        specialistHandoffVillager = null;
    }

    public static Optional<DynamicAudiencePageS2C> pageFor(UUID villagerId) {
        DynamicAudiencePageS2C page = currentPage;
        if (page == null || villagerId == null || page.ref() == null) {
            return Optional.empty();
        }
        if (!villagerId.equals(page.ref().villagerId())) {
            return Optional.empty();
        }
        ConversationRef live = safeLiveRef();
        if (live != null && live.identified() && page.ref().identified()
                && !live.sessionId().equals(page.ref().sessionId())) {
            return Optional.empty();
        }
        return Optional.of(page);
    }

    public static boolean hasActivePageFor(UUID villagerId) {
        return pageFor(villagerId).map(p -> !p.categories().isEmpty()).orElse(false);
    }

    /** Called when InteractScreen regains focus after a specialist child screen closed; refreshes facts cleanly. */
    public static void onHostScreenResumed(UUID villagerId) {
        if (specialistHandoffPendingRefresh && villagerId != null && villagerId.equals(specialistHandoffVillager)) {
            specialistHandoffPendingRefresh = false;
            specialistHandoffVillager = null;
            ConversationRef ref = ClientChoiceMessages.refFor(villagerId);
            if (ref.identified()) {
                ConversationsNetwork.sendDynamicAudienceAction(
                        new DynamicAudienceActionC2S(ref, DynamicAudienceActionC2S.Action.OPEN, ""));
            }
        }
    }

    public static String inputBuffer() {
        return inputBuffer;
    }

    public static void appendInputChar(char ch) {
        if (ch < 32 || ch == 127) return;
        String cur = inputBuffer;
        if (cur.length() < DynamicAudienceSelectC2S.MAX_INPUT) {
            inputBuffer = cur + ch;
        }
    }

    public static void backspaceInput() {
        String cur = inputBuffer;
        if (!cur.isEmpty()) {
            inputBuffer = cur.substring(0, cur.length() - 1);
        }
    }

    public static void clearInput() {
        inputBuffer = "";
    }

    /** Formats the active speaker prompt + status line + optional inline input preview for parchment speech boxes. */
    public static Optional<String> spokenPromptFor(UUID villagerId, String selectedCategoryId) {
        if (selectedCategoryId == null || !selectedCategoryId.startsWith("mcakingdoms:")) {
            return Optional.empty();
        }
        return pageFor(villagerId).map(page -> {
            StringBuilder sb = new StringBuilder();
            if (!page.speakerLine().isBlank()) {
                sb.append(page.speakerLine());
            }
            if (!page.statusLine().isBlank()) {
                if (!sb.isEmpty()) sb.append("\n");
                sb.append(page.statusLine());
            }
            if (page.acceptsInput()) {
                if (!sb.isEmpty()) sb.append("\n");
                String hint = page.inputHint().isBlank() ? "Type optional note" : page.inputHint();
                sb.append("[").append(hint).append(": ").append(inputBuffer.isEmpty() ? "..." : inputBuffer).append("]");
            }
            return sb.toString();
        }).filter(s -> !s.isBlank());
    }

    /** Submits one server-minted dynamic choice handle cleanly over protocol 11. */
    public static boolean selectChoice(UUID villagerId, UUID choiceHandle) {
        Optional<DynamicAudiencePageS2C> opt = pageFor(villagerId);
        if (opt.isEmpty() || choiceHandle == null) return false;
        DynamicAudiencePageS2C page = opt.get();
        String note = page.acceptsInput() ? inputBuffer : "";
        ConversationsNetwork.sendDynamicAudienceSelect(
                new DynamicAudienceSelectC2S(page.ref(), page.pageRevision(), choiceHandle, note));
        inputBuffer = "";
        return true;
    }

    /** Requests a read-only check on the latest operation receipt without re-running any mutation. */
    public static boolean requestCheck(UUID villagerId, UUID operationId) {
        Optional<DynamicAudiencePageS2C> opt = pageFor(villagerId);
        if (opt.isEmpty() || operationId == null) return false;
        ConversationsNetwork.sendDynamicAudienceAction(
                new DynamicAudienceActionC2S(opt.get().ref(), DynamicAudienceActionC2S.Action.CHECK, operationId.toString()));
        return true;
    }

    /** Requests a server-side category switch so the speaker line updates to that category immediately. */
    public static boolean switchCategory(UUID villagerId, String categoryId) {
        Optional<DynamicAudiencePageS2C> opt = pageFor(villagerId);
        if (opt.isEmpty() || categoryId == null || categoryId.isBlank()) return false;
        ConversationsNetwork.sendDynamicAudienceAction(
                new DynamicAudienceActionC2S(opt.get().ref(), DynamicAudienceActionC2S.Action.CATEGORY, categoryId));
        return true;
    }

    /**
     * Reflection-only specialist handoff to MCA: Kingdoms' own InteractionClient / Task Hub / War Room screen,
     * keeping the conversation presence lease alive via {@link ClientChoiceMessages#registerChildScreen}.
     */
    public static boolean openKingdomsSpecialist(String target, String taskId, Map<String, String> prefill, UUID villagerId) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return false;
        Screen before = mc.screen;
        try {
            if ("war_room".equalsIgnoreCase(target)) {
                Class<?> wr = Class.forName("dev.otectus.mcakingdoms.client.warfare.WarRoomV2Screen");
                UUID settlementId = null;
                String settlementName = "";
                if (prefill != null) {
                    String rawSid = prefill.get("settlement");
                    if (rawSid != null && !rawSid.isBlank()) {
                        try { settlementId = UUID.fromString(rawSid); } catch (IllegalArgumentException ignored) {}
                    }
                    settlementName = prefill.getOrDefault("settlementName", "");
                }
                Screen warRoom = (Screen) wr.getConstructor(Screen.class, UUID.class, String.class)
                        .newInstance(before, settlementId, settlementName);
                mc.setScreen(warRoom);
            } else {
                Class<?> ic = Class.forName("dev.otectus.mcakingdoms.client.InteractionClient");
                String prefillJson = toJsonObject(prefill);
                Method openMethod = ic.getMethod("open", Screen.class, String.class, String.class, String.class);
                openMethod.invoke(null, before, taskId == null ? "" : taskId, "", prefillJson);
            }
            Screen after = mc.screen;
            if (after != null && after != before) {
                ClientChoiceMessages.registerChildScreen(after, villagerId);
                specialistHandoffPendingRefresh = true;
                specialistHandoffVillager = villagerId;
                return true;
            }
        } catch (Throwable failure) {
            McaConversations.LOGGER.debug("Kingdoms specialist handoff unavailable for {} ({}): {}",
                    target, taskId, failure.toString());
        }
        return false;
    }

    private static String toJsonObject(Map<String, String> map) {
        if (map == null || map.isEmpty()) return "";
        com.google.gson.JsonObject obj = new com.google.gson.JsonObject();
        for (Map.Entry<String, String> e : map.entrySet()) {
            if (e.getKey() != null && e.getValue() != null) {
                obj.addProperty(e.getKey(), e.getValue());
            }
        }
        return obj.toString();
    }
}
