package dev.otectus.mcaconversations.client.dialogue.cinematic.quests;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.client.dialogue.ClientChoiceMessages;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.RecordComponent;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Client-only, reflection-safe bridge from the cinematic Quests category to MCA: Quests' native
 * villager menu.
 *
 * <p>MCA: Quests deliberately decides offers on the server. Consequently this bridge does not try to
 * rebuild eligibility from client data. {@link #request(UUID, Screen)} sends Quests' own
 * {@code OpenQuestMenuC2SPacket}; when its ordinary {@code QuestMenuScreen} opens, the Forge opening
 * event is used to retain that native screen and expose its server-authored cards as lightweight
 * {@link Row}s. Clicking a row opens the retained native screen with that card selected. All accepts,
 * deliveries, turn-ins and refusal notices therefore remain owned and revalidated by MCA: Quests.
 *
 * <p>No MCA: Quests type appears in this class's constant pool. An install without Quests can safely
 * load it, and a version whose private screen shape has drifted degrades to {@link State#ERROR}.
 */
@Mod.EventBusSubscriber(modid = McaConversations.MOD_ID, value = Dist.CLIENT)
public final class QuestCinematicBridge {

    private static final String QUESTS_MOD_ID = "mcaquests";
    private static final String QUEST_SCREEN = "dev.otectus.mcaquests.client.QuestMenuScreen";
    private static final String OPEN_PACKET = "dev.otectus.mcaquests.network.OpenQuestMenuC2SPacket";
    private static final String QUEST_NETWORK = "dev.otectus.mcaquests.network.QuestNetwork";
    private static final String QUESTS_CONVERSATIONS_BRIDGE =
            "dev.otectus.mcaquests.client.ConversationsUiBridge";
    private static final String CLIENT_QUEST_DATA = "dev.otectus.mcaquests.client.ClientQuestData";

    private static final long REQUEST_TIMEOUT_NANOS = 5_000_000_000L;
    private static final long LATE_REPLY_GUARD_NANOS = 30_000_000_000L;

    private static long revision;
    private static Snapshot snapshot = Snapshot.idle(0L);
    @Nullable
    private static Pending pending;
    @Nullable
    private static CapturedMenu captured;

    private QuestCinematicBridge() {
    }

    /** The lifecycle state rendered by the Quests category. */
    public enum State {
        IDLE,
        LOADING,
        READY,
        EMPTY,
        UNAVAILABLE,
        ERROR
    }

    /**
     * A server-authored native quest card, adapted for the cinematic list.
     *
     * @param id stable within the native quest/instance represented by this card
     * @param questId the quest resource identifier, if supplied
     * @param label the native card title
     * @param chainLabel the quest chain subtitle, when present
     * @param subtitle the native giver dialogue, when present
     * @param objectiveLines summarized objective lines for hover tooltip
     * @param icon the first objective/reward item the native card supplied, when present
     * @param difficulty quest difficulty tier ({@code easy}, {@code medium}, {@code hard}, or empty)
     * @param enabled whether opening the native detail is meaningful
     * @param ready whether the card is ready to turn in
     * @param inProgress whether the card is currently active/in progress
     * @param status MCA: Quests' native card status name
     * @param cardIndex original index inside {@code QuestMenuDataS2CPacket.cards}
     * @param click opens MCA: Quests' retained native screen focused to this card
     */
    public record Row(
            String id,
            @Nullable ResourceLocation questId,
            Component label,
            Optional<Component> chainLabel,
            Optional<Component> subtitle,
            List<Component> objectiveLines,
            Optional<ItemStack> icon,
            String difficulty,
            boolean enabled,
            boolean ready,
            boolean inProgress,
            String status,
            int cardIndex,
            Runnable click) {

        public Row {
            label = label == null ? Component.empty() : label;
            chainLabel = chainLabel == null ? Optional.empty() : chainLabel;
            subtitle = subtitle == null ? Optional.empty() : subtitle;
            objectiveLines = objectiveLines == null ? List.of() : List.copyOf(objectiveLines);
            icon = icon == null ? Optional.empty() : icon.map(ItemStack::copy);
            difficulty = difficulty == null ? "" : difficulty;
            status = status == null ? "" : status;
        }
    }

    /** Immutable view consumed by the cinematic GUI. */
    public record Snapshot(
            @Nullable UUID villagerId,
            long revision,
            State state,
            List<Row> rows) {

        public Snapshot {
            rows = rows == null ? List.of() : List.copyOf(rows);
        }

        private static Snapshot idle(long revision) {
            return new Snapshot(null, revision, State.IDLE, List.of());
        }
    }

    public static boolean isQuestsLoaded() {
        ModList list = ModList.get();
        return list != null && list.isLoaded(QUESTS_MOD_ID);
    }

    /** Returns true when client quest data reports a ready quest waiting for turn-in on {@code villagerId}. */
    public static boolean hasReadyOrActiveQuestFor(@Nullable UUID villagerId) {
        if (villagerId == null || !isQuestsLoaded()) {
            return false;
        }
        try {
            Class<?> dataCls = Class.forName(CLIENT_QUEST_DATA, false, QuestCinematicBridge.class.getClassLoader());
            Object activeObj = dataCls.getMethod("active").invoke(null);
            if (activeObj instanceof List<?> entries) {
                for (Object entry : entries) {
                    if (entry == null) {
                        continue;
                    }
                    Object targetUuid = entry.getClass().getMethod("villagerUuid").invoke(entry);
                    if (villagerId.equals(targetUuid)) {
                        Object ready = entry.getClass().getMethod("ready").invoke(entry);
                        if (Boolean.TRUE.equals(ready)) {
                            return true;
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    /** Monotonically increases whenever {@link #snapshot(UUID)} can produce different output. */
    public static long revision() {
        return revision;
    }

    /** Current state for this partner. A different partner never sees stale rows. */
    public static Snapshot snapshot(@Nullable UUID villagerId) {
        if (villagerId == null || !villagerId.equals(snapshot.villagerId())) {
            Pending inFlight = pending;
            if (villagerId != null && inFlight != null && !inFlight.discard()
                    && villagerId.equals(inFlight.villagerId())) {
                return new Snapshot(villagerId, revision, State.LOADING, List.of());
            }
            return new Snapshot(villagerId, revision, State.IDLE, List.of());
        }
        return snapshot;
    }

    /**
     * Requests an authoritative native menu snapshot for {@code villagerId}.
     *
     * @param hostScreen the cinematic/MCA screen which must remain open while the response is captured
     * @return true when the native request was sent
     */
    public static boolean request(@Nullable UUID villagerId, @Nullable Screen hostScreen) {
        if (villagerId == null || hostScreen == null || !isQuestsLoaded()) {
            publish(villagerId, State.UNAVAILABLE, List.of());
            return false;
        }

        // Re-selecting a loaded category reuses/refreshes cleanly; repeated render calls while one
        // request is in flight do not create indistinguishable native packets.
        Pending inFlight = pending;
        if (inFlight != null && villagerId.equals(inFlight.villagerId())) {
            if (inFlight.discard()) {
                pending = new Pending(villagerId, hostScreen, inFlight.startedAtNanos(), false);
                publish(villagerId, State.LOADING, List.of());
            }
            return true;
        }

        captured = null;
        pending = new Pending(villagerId, hostScreen, System.nanoTime(), false);
        publish(villagerId, State.LOADING, List.of());
        try {
            captureNativeReturnScreen(hostScreen, villagerId);
            ClassLoader loader = QuestCinematicBridge.class.getClassLoader();
            Class<?> packetClass = Class.forName(OPEN_PACKET, false, loader);
            Object packet = packetClass.getConstructor(UUID.class).newInstance(villagerId);
            Class<?> networkClass = Class.forName(QUEST_NETWORK, false, loader);
            Object channel = networkClass.getField("CHANNEL").get(null);
            channel.getClass().getMethod("sendToServer", Object.class).invoke(channel, packet);
            return true;
        } catch (Throwable t) {
            pending = null;
            publish(villagerId, State.ERROR, List.of());
            McaConversations.LOGGER.debug("MCA: Quests cinematic menu request failed", t);
            return false;
        }
    }

    /** Marks any in-flight request discarded when the user navigates away from Quests. */
    public static void onCategoryDeactivated() {
        Pending inFlight = pending;
        if (inFlight != null && !inFlight.discard()) {
            pending = new Pending(inFlight.villagerId(), inFlight.hostScreen(),
                    inFlight.startedAtNanos(), true);
        }
    }

    /** Cancels any pending capture/discard guard before an explicit user-triggered Quests menu open. */
    public static void cancelPendingCapture(@Nullable UUID villagerId) {
        Pending inFlight = pending;
        if (inFlight != null && (villagerId == null || villagerId.equals(inFlight.villagerId()))) {
            pending = null;
        }
    }

    /**
     * Stops presenting rows for a dialogue. An already-sent reply is still consumed and discarded so
     * it cannot unexpectedly replace the next screen after the conversation closes.
     */
    public static void onDialogueClosed(@Nullable UUID villagerId) {
        Pending inFlight = pending;
        if (inFlight != null && (villagerId == null || villagerId.equals(inFlight.villagerId()))) {
            pending = new Pending(inFlight.villagerId(), inFlight.hostScreen(), System.nanoTime(), true);
        }
        captured = null;
        publish(null, State.IDLE, List.of());
    }

    /** Clears retained native screens and marks any in-flight response for disposal. */
    public static void reset() {
        onDialogueClosed(null);
    }

    /** Captures MCA: Quests' server-built screen before it replaces the cinematic host. */
    @SubscribeEvent
    public static void onScreenOpening(ScreenEvent.Opening event) {
        Screen newScreen = event.getNewScreen();
        if (newScreen == null || !QUEST_SCREEN.equals(newScreen.getClass().getName())) {
            return;
        }
        Pending request = pending;
        if (request == null) {
            return;
        }

        try {
            Field dataField = findMenuDataField(newScreen.getClass());
            Object data = dataField.get(newScreen);
            UUID responseVillager = (UUID) invoke(data, "villagerUuid");
            if (!request.villagerId().equals(responseVillager)) {
                return;
            }

            // Opening is cancellable on Forge 47. Cancelling consumes the native response without
            // closing or re-initializing the cinematic host; the retained screen can be opened later.
            event.setCanceled(true);
            ClientChoiceMessages.unregisterChildScreen(newScreen);
            pending = null;
            if (request.discard() || event.getCurrentScreen() != request.hostScreen()) {
                captured = null;
                publish(null, State.IDLE, List.of());
                return;
            }

            List<?> cards = asList(invoke(data, "cards"));
            if (cards.isEmpty()) {
                captured = new CapturedMenu(responseVillager, newScreen, dataField, data, Map.of());
                publish(responseVillager, State.EMPTY, List.of());
                return;
            }

            Map<String, Object> cardsByRow = new LinkedHashMap<>();
            List<Row> rows = new ArrayList<>(cards.size());
            for (int index = 0; index < cards.size(); index++) {
                Object card = cards.get(index);
                String id = stableRowId(card, index);
                cardsByRow.put(id, card);
                rows.add(toRow(responseVillager, id, card, index));
            }
            captured = new CapturedMenu(responseVillager, newScreen, dataField, data,
                    Map.copyOf(cardsByRow));
            publish(responseVillager, State.READY, rows);
        } catch (Throwable t) {
            pending = null;
            captured = null;
            publish(request.villagerId(), State.ERROR, List.of());
            McaConversations.LOGGER.debug("Could not read MCA: Quests' native quest menu", t);
        }
    }

    /** Times requests out, while retaining a short guard that consumes an unusually late reply. */
    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || pending == null) {
            return;
        }
        long age = System.nanoTime() - pending.startedAtNanos();
        if (!pending.discard() && age >= REQUEST_TIMEOUT_NANOS) {
            Pending expired = pending;
            pending = new Pending(expired.villagerId(), expired.hostScreen(), System.nanoTime(), true);
            publish(expired.villagerId(), State.ERROR, List.of());
        } else if (pending.discard() && age >= LATE_REPLY_GUARD_NANOS) {
            pending = null;
        }
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        pending = null;
        captured = null;
        publish(null, State.IDLE, List.of());
    }

    @SubscribeEvent
    public static void onClone(ClientPlayerNetworkEvent.Clone event) {
        pending = null;
        captured = null;
        publish(null, State.IDLE, List.of());
    }

    private static Row toRow(UUID villagerId, String id, Object card, int index)
            throws ReflectiveOperationException {
        Object qidRaw = optionalInvoke(card, "questId").orElse(null);
        ResourceLocation questId = qidRaw instanceof ResourceLocation rl ? rl : null;
        Component title = component(invoke(card, "title"));
        Component chain = component(optionalInvoke(card, "chainLabel").orElse(null));
        Component dialogue = component(invoke(card, "dialogue"));
        String difficulty = String.valueOf(optionalInvoke(card, "difficulty").orElse(""));
        String status = enumName(optionalInvoke(card, "state").orElse(null));
        boolean ready = "READY".equals(status);
        boolean inProgress = "IN_PROGRESS".equals(status);
        boolean enabled = !"NO_QUESTS".equals(status);
        Optional<ItemStack> icon = firstIcon(card);
        Optional<Component> chainOpt = chain.getString().isBlank() ? Optional.empty() : Optional.of(chain);
        Optional<Component> subtitle = dialogue.getString().isBlank() ? Optional.empty() : Optional.of(dialogue);
        List<Component> objectiveLines = readObjectiveLines(card);
        return new Row(id, questId, title, chainOpt, subtitle, objectiveLines, icon, difficulty,
                enabled, ready, inProgress, status, index, () -> openCaptured(villagerId, id, index));
    }

    private static List<Component> readObjectiveLines(Object card) {
        List<Component> out = new ArrayList<>();
        try {
            for (Object objective : asList(invoke(card, "objectives"))) {
                Component text = component(optionalInvoke(objective, "text").orElse(null));
                if (!text.getString().isBlank()) {
                    out.add(text);
                }
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    private static Optional<ItemStack> firstIcon(Object card) {
        try {
            for (Object objective : asList(invoke(card, "objectives"))) {
                Object value = invoke(objective, "icon");
                if (value instanceof ItemStack stack && !stack.isEmpty()) {
                    return Optional.of(stack.copy());
                }
            }
            for (Object value : asList(invoke(card, "rewardIcons"))) {
                if (value instanceof ItemStack stack && !stack.isEmpty()) {
                    return Optional.of(stack.copy());
                }
            }
        } catch (Throwable ignored) {
        }
        return Optional.empty();
    }

    private static void openCaptured(UUID villagerId, String rowId, int cardIndex) {
        CapturedMenu menu = captured;
        if (menu == null || !villagerId.equals(menu.villagerId())) {
            return;
        }
        Object selected = menu.cardsByRow().get(rowId);
        if (selected == null) {
            return;
        }
        try {
            Object focusedData = withSingleCard(menu.data(), selected);
            menu.dataField().set(menu.screen(), focusedData);
        } catch (Throwable t) {
            try {
                Field selIdx = menu.screen().getClass().getDeclaredField("selectedCardIndex");
                selIdx.setAccessible(true);
                selIdx.setInt(menu.screen(), Math.max(0, cardIndex));
            } catch (Throwable ignored) {
            }
            McaConversations.LOGGER.debug("Could not focus MCA: Quests' native menu to {}", rowId, t);
        }
        captured = null;
        publish(null, State.IDLE, List.of());
        ClientChoiceMessages.registerChildScreen(menu.screen(), villagerId);
        Minecraft.getInstance().setScreen(menu.screen());
    }

    private static Object withSingleCard(Object data, Object selected) throws ReflectiveOperationException {
        Class<?> type = data.getClass();
        if (!type.isRecord()) {
            throw new ReflectiveOperationException(type.getName() + " is not a record");
        }
        RecordComponent[] components = type.getRecordComponents();
        Class<?>[] types = new Class<?>[components.length];
        Object[] values = new Object[components.length];
        boolean replaced = false;
        for (int i = 0; i < components.length; i++) {
            RecordComponent component = components[i];
            types[i] = component.getType();
            values[i] = component.getAccessor().invoke(data);
            if ("cards".equals(component.getName())) {
                values[i] = List.of(selected);
                replaced = true;
            }
        }
        if (!replaced) {
            throw new NoSuchFieldException(type.getName() + ".cards");
        }
        Constructor<?> constructor = type.getDeclaredConstructor(types);
        constructor.setAccessible(true);
        return constructor.newInstance(values);
    }

    private static Field findMenuDataField(Class<?> screenClass) throws NoSuchFieldException {
        for (Class<?> cursor = screenClass; cursor != null; cursor = cursor.getSuperclass()) {
            for (Field field : cursor.getDeclaredFields()) {
                if (field.getType().getName().endsWith(".QuestMenuDataS2CPacket")) {
                    field.setAccessible(true);
                    return field;
                }
            }
        }
        throw new NoSuchFieldException(screenClass.getName() + " quest menu data");
    }

    private static String stableRowId(Object card, int index) throws ReflectiveOperationException {
        String questId = String.valueOf(invoke(card, "questId"));
        Object instanceValue = optionalInvoke(card, "instance").orElse(Optional.empty());
        String instance = instanceValue instanceof Optional<?> value && value.isPresent()
                ? String.valueOf(value.get())
                : "offer-" + index;
        UUID digest = UUID.nameUUIDFromBytes((questId + '\u0000' + instance)
                .getBytes(StandardCharsets.UTF_8));
        return questId + "#" + digest;
    }

    private static void captureNativeReturnScreen(Screen hostScreen, UUID villagerId) {
        try {
            Class<?> bridge = Class.forName(QUESTS_CONVERSATIONS_BRIDGE, false,
                    QuestCinematicBridge.class.getClassLoader());
            bridge.getMethod("captureReturnScreen", Screen.class, UUID.class)
                    .invoke(null, hostScreen, villagerId);
        } catch (Throwable ignored) {
            // Older Quests builds have no return-screen helper; capture itself still works.
        }
    }

    private static Object invoke(Object target, String method) throws ReflectiveOperationException {
        return target.getClass().getMethod(method).invoke(target);
    }

    private static Optional<Object> optionalInvoke(@Nullable Object target, String method) {
        if (target == null) {
            return Optional.empty();
        }
        try {
            return Optional.ofNullable(invoke(target, method));
        } catch (ReflectiveOperationException ignored) {
            return Optional.empty();
        }
    }

    private static List<?> asList(Object value) {
        return value instanceof List<?> list ? list : List.of();
    }

    private static Component component(@Nullable Object value) {
        return value instanceof Component component ? component : Component.empty();
    }

    private static String enumName(@Nullable Object value) {
        return value instanceof Enum<?> enumValue ? enumValue.name() : "";
    }

    private static void publish(@Nullable UUID villagerId, State state, List<Row> rows) {
        revision++;
        snapshot = new Snapshot(villagerId, revision, state, rows);
    }

    private record Pending(UUID villagerId, Screen hostScreen, long startedAtNanos, boolean discard) {
    }

    private record CapturedMenu(
            UUID villagerId,
            Screen screen,
            Field dataField,
            Object data,
            Map<String, Object> cardsByRow) {
    }
}
