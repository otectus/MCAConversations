package dev.otectus.mcaconversations.client.dialogue.cinematic.crime;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.client.dialogue.ClientChoiceMessages;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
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
import java.lang.reflect.Method;
import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Client-only, reflection-safe bridge from the CINEMATIC Crime category to MCA: Crime's native
 * server-authoritative action menu.
 *
 * <p>No {@code dev.otectus.mcacrime.*} type ever appears in this class's constant pool. Selecting
 * the Crime category sends Crime's own {@code RequestActionMenuC2SPacket}; when Crime builds and
 * tries to open {@code CrimeInteractionScreen} (or {@code CaptiveActionScreen}), this bridge
 * intercepts {@link ScreenEvent.Opening}, cancels the replacement, and surfaces every server-authored
 * action row (with legality, requirements, and disabled reasons) inside CINEMATIC GUI. Clicking an
 * available row opens a focused native Crime screen for that single action so confirmation and
 * {@code StartActionC2SPacket} remain solely owned and revalidated by MCA: Crime.
 */
@Mod.EventBusSubscriber(modid = McaConversations.MOD_ID, value = Dist.CLIENT)
public final class CrimeCinematicBridge {

    private static final String CRIME_MOD_ID = "mcacrime";
    private static final String CRIME_SCREEN = "dev.otectus.mcacrime.client.screen.CrimeInteractionScreen";
    private static final String CRIME_NETWORK = "dev.otectus.mcacrime.network.CrimeNetwork";
    private static final String REQUEST_PACKET = "dev.otectus.mcacrime.network.RequestActionMenuC2SPacket";

    /** Crime authorizes menus for 200 server ticks; expire early so stale rows refresh automatically. */
    static final int SNAPSHOT_TTL_TICKS = 160;
    /** Retain in-flight correlation long enough to swallow a late native response safely. */
    static final int PENDING_TTL_TICKS = 220;

    public enum State {
        IDLE,
        LOADING,
        READY,
        EMPTY,
        UNAVAILABLE,
        ERROR
    }

    public record Row(
            ResourceLocation id,
            Component label,
            Optional<Component> description,
            String categoryName,
            String legalityName,
            String legalityLabelKey,
            int legalityRgb,
            List<String> requirementKeys,
            boolean hostile,
            boolean enabled,
            Optional<Component> disabledReason,
            int sortOrder,
            Runnable click) {

        public Row {
            label = label == null ? Component.empty() : label;
            description = description == null ? Optional.empty() : description;
            categoryName = categoryName == null ? "SPECIAL" : categoryName;
            legalityName = legalityName == null ? "CONTEXTUAL" : legalityName;
            legalityLabelKey = legalityLabelKey == null ? "" : legalityLabelKey;
            requirementKeys = requirementKeys == null ? List.of() : List.copyOf(requirementKeys);
            disabledReason = disabledReason == null ? Optional.empty() : disabledReason;
        }
    }

    public record Snapshot(
            @Nullable UUID targetId,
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

    private record Pending(UUID targetId, @Nullable Screen hostScreen, int requestedAt, boolean discarded) {
        Pending asDiscarded() {
            return new Pending(targetId, hostScreen, requestedAt, true);
        }
    }

    private record CapturedMenu(
            UUID targetId,
            Screen nativeScreen,
            Object nativeMenu,
            Map<ResourceLocation, Object> nativeRowsById,
            int capturedAt) {
    }

    private static long revision;
    private static int clientTick;
    private static Snapshot snapshot = Snapshot.idle(0L);
    private static final Map<UUID, Pending> PENDING = new LinkedHashMap<>();
    @Nullable
    private static CapturedMenu captured;

    private CrimeCinematicBridge() {
    }

    public static boolean isCrimeLoaded() {
        ModList list = ModList.get();
        return list != null && list.isLoaded(CRIME_MOD_ID);
    }

    public static long revision() {
        return revision;
    }

    public static Snapshot snapshot(@Nullable UUID targetId) {
        if (targetId == null) {
            return new Snapshot(null, revision, State.IDLE, List.of());
        }
        if (snapshot.targetId() == null || !targetId.equals(snapshot.targetId())) {
            Pending p = PENDING.get(targetId);
            if (p != null && !p.discarded()) {
                return new Snapshot(targetId, revision, State.LOADING, List.of());
            }
            return new Snapshot(targetId, revision, State.IDLE, List.of());
        }
        if (snapshot.state() == State.READY && !isFresh(captured, targetId)) {
            captured = null;
            publish(targetId, State.IDLE, List.of());
            return snapshot;
        }
        return snapshot;
    }

    /**
     * Requests MCA: Crime's authoritative menu snapshot for {@code targetId}.
     *
     * @param hostScreen the active interaction screen that must remain open while captured
     * @return true if a request was sent or fresh data is already active
     */
    public static boolean request(@Nullable UUID targetId, @Nullable Screen hostScreen) {
        if (targetId == null || hostScreen == null || !isCrimeLoaded()) {
            publish(targetId, State.UNAVAILABLE, List.of());
            return false;
        }
        if (isFresh(captured, targetId) && snapshot.state() == State.READY && targetId.equals(snapshot.targetId())) {
            return true;
        }
        Pending existing = PENDING.get(targetId);
        if (existing != null) {
            if (existing.discarded()) {
                // Re-activate correlation on the open request instead of sending a duplicate wire packet.
                PENDING.put(targetId, new Pending(targetId, hostScreen, existing.requestedAt(), false));
                publish(targetId, State.LOADING, List.of());
            }
            return true;
        }

        captured = null;
        PENDING.put(targetId, new Pending(targetId, hostScreen, clientTick, false));
        publish(targetId, State.LOADING, List.of());
        try {
            sendNativeMenuRequest(targetId);
            return true;
        } catch (Throwable t) {
            PENDING.remove(targetId);
            publish(targetId, State.ERROR, List.of());
            McaConversations.LOGGER.debug("MCA: Crime cinematic menu request failed", t);
            return false;
        }
    }

    /** Marks outstanding requests discarded when leaving the Crime category or closing dialogue. */
    public static void onCategoryDeactivated() {
        for (Map.Entry<UUID, Pending> entry : PENDING.entrySet()) {
            entry.setValue(entry.getValue().asDiscarded());
        }
    }

    public static void onDialogueClosed(@Nullable UUID villagerId) {
        for (Map.Entry<UUID, Pending> entry : PENDING.entrySet()) {
            if (villagerId == null || villagerId.equals(entry.getKey())) {
                entry.setValue(entry.getValue().asDiscarded());
            }
        }
        captured = null;
        publish(null, State.IDLE, List.of());
    }

    public static void reset() {
        onDialogueClosed(null);
    }

    @SubscribeEvent
    public static void onScreenOpening(ScreenEvent.Opening event) {
        Screen candidate = event.getNewScreen();
        if (PENDING.isEmpty() || !isCrimeInteractionScreen(candidate)) {
            return;
        }
        try {
            Object nativeMenu = readField(candidate, "menu");
            UUID targetId = (UUID) invoke(nativeMenu, "targetId");
            Pending request = PENDING.get(targetId);
            if (request == null) {
                return;
            }
            Object rawActions = invoke(nativeMenu, "actions");
            if (!(rawActions instanceof List<?> nativeRows)) {
                throw new ReflectiveOperationException("ActionMenuS2CPacket.actions was not a List");
            }

            Map<ResourceLocation, Object> rawById = new LinkedHashMap<>();
            List<Row> rows = new ArrayList<>(nativeRows.size());
            int order = 0;
            for (Object nativeRow : nativeRows) {
                Row row = toRow(targetId, nativeRow, order++);
                rawById.put(row.id(), nativeRow);
                rows.add(row);
            }
            rows.sort(Comparator.comparing((Row r) -> !r.enabled()).thenComparingInt(Row::sortOrder));

            event.setCanceled(true);
            ClientChoiceMessages.unregisterChildScreen(candidate);
            PENDING.remove(targetId);
            if (request.discarded() || event.getCurrentScreen() != request.hostScreen()) {
                captured = null;
                publish(null, State.IDLE, List.of());
                return;
            }

            captured = new CapturedMenu(targetId, candidate, nativeMenu, Map.copyOf(rawById), clientTick);
            publish(targetId, rows.isEmpty() ? State.EMPTY : State.READY, rows);
        } catch (Throwable t) {
            PENDING.clear();
            captured = null;
            publish(null, State.ERROR, List.of());
            McaConversations.LOGGER.warn("Could not adapt MCA: Crime action menu; opening native UI", t);
        }
    }

    @SubscribeEvent
    public static void onScreenClosing(ScreenEvent.Closing event) {
        for (Map.Entry<UUID, Pending> entry : PENDING.entrySet()) {
            if (entry.getValue().hostScreen() == event.getScreen()) {
                entry.setValue(entry.getValue().asDiscarded());
            }
        }
        if (captured != null && captured.nativeScreen() == event.getScreen()) {
            captured = null;
        }
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        clientTick++;
        if (captured != null && !isFresh(captured, captured.targetId())) {
            UUID staleTarget = captured.targetId();
            captured = null;
            if (staleTarget.equals(snapshot.targetId()) && snapshot.state() == State.READY) {
                publish(staleTarget, State.IDLE, List.of());
            }
        }
        Iterator<Map.Entry<UUID, Pending>> it = PENDING.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, Pending> entry = it.next();
            Pending p = entry.getValue();
            int age = clientTick - p.requestedAt();
            if (!p.discarded() && age > 100) {
                entry.setValue(p.asDiscarded());
                if (p.targetId().equals(snapshot.targetId()) && snapshot.state() == State.LOADING) {
                    publish(p.targetId(), State.ERROR, List.of());
                }
            } else if (age > PENDING_TTL_TICKS) {
                it.remove();
            }
        }
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        PENDING.clear();
        captured = null;
        clientTick = 0;
        publish(null, State.IDLE, List.of());
    }

    @SubscribeEvent
    public static void onClone(ClientPlayerNetworkEvent.Clone event) {
        PENDING.clear();
        captured = null;
        publish(null, State.IDLE, List.of());
    }

    private static Row toRow(UUID targetId, Object nativeRow, int order) throws ReflectiveOperationException {
        ResourceLocation id = (ResourceLocation) invoke(nativeRow, "actionId");
        String labelKey = String.valueOf(invoke(nativeRow, "labelKey"));
        String descKey = String.valueOf(invoke(nativeRow, "descriptionKey"));
        Object categoryObj = invoke(nativeRow, "category");
        Object legalityObj = invoke(nativeRow, "legality");
        String categoryName = categoryObj instanceof Enum<?> e ? e.name() : "SPECIAL";
        String legalityName = legalityObj instanceof Enum<?> e ? e.name() : "CONTEXTUAL";
        String legalityLabelKey = optionalInvoke(legalityObj, "labelKey")
                .map(String::valueOf)
                .orElse("gui.mcacrime.legality." + legalityName.toLowerCase(Locale.ROOT));
        int legalityRgb = optionalInvoke(legalityObj, "rgb")
                .filter(Integer.class::isInstance)
                .map(Integer.class::cast)
                .orElseGet(() -> defaultLegalityRgb(legalityName));

        List<String> reqs = new ArrayList<>();
        Object rawReqs = optionalInvoke(nativeRow, "requirementKeys").orElse(List.of());
        if (rawReqs instanceof List<?> list) {
            for (Object item : list) {
                if (item != null) {
                    reqs.add(String.valueOf(item));
                }
            }
        }
        boolean hostile = Boolean.TRUE.equals(optionalInvoke(nativeRow, "hostile").orElse(false));
        boolean available = Boolean.TRUE.equals(invoke(nativeRow, "available"));
        Object reasonRaw = optionalInvoke(nativeRow, "reasonKey").orElse("");
        String reasonKey = reasonRaw == null ? "" : String.valueOf(reasonRaw);
        Optional<Component> disabledReason = !available && !reasonKey.isBlank()
                ? Optional.of(Component.translatable(reasonKey))
                : Optional.empty();
        Optional<Component> description = descKey == null || descKey.isBlank()
                ? Optional.empty()
                : Optional.of(Component.translatable(descKey));

        return new Row(
                id,
                Component.translatable(labelKey),
                description,
                categoryName,
                legalityName,
                legalityLabelKey,
                legalityRgb,
                reqs,
                hostile,
                available,
                disabledReason,
                order,
                () -> openNative(targetId, id));
    }

    private static int defaultLegalityRgb(String legalityName) {
        return switch (legalityName.toUpperCase(Locale.ROOT)) {
            case "LAWFUL" -> 0x55FF55;
            case "SUSPICIOUS" -> 0xFFAA00;
            case "CRIMINAL" -> 0xFF5555;
            default -> 0xAAAAAA;
        };
    }

    private static void openNative(UUID targetId, ResourceLocation actionId) {
        CapturedMenu menu = captured;
        if (menu == null || !isFresh(menu, targetId)) {
            return;
        }
        Object selectedRow = menu.nativeRowsById().get(actionId);
        if (selectedRow == null) {
            return;
        }
        try {
            Object oneRowMenu = copyRecordReplacingList(menu.nativeMenu(), "actions", List.of(selectedRow));
            Screen currentHost = Minecraft.getInstance().screen;
            Constructor<?> screenCtor = menu.nativeScreen().getClass()
                    .getConstructor(menu.nativeMenu().getClass(), Screen.class);
            Screen focused = (Screen) screenCtor.newInstance(oneRowMenu, currentHost);
            captured = null;
            PENDING.remove(targetId);
            publish(null, State.IDLE, List.of());
            ClientChoiceMessages.registerChildScreen(focused, targetId);
            Minecraft.getInstance().setScreen(focused);
        } catch (Throwable t) {
            McaConversations.LOGGER.warn("Could not open focused MCA: Crime screen for {}", actionId, t);
        }
    }

    private static void sendNativeMenuRequest(UUID targetId) throws ReflectiveOperationException {
        ClassLoader loader = CrimeCinematicBridge.class.getClassLoader();
        Class<?> requestType = Class.forName(REQUEST_PACKET, true, loader);
        Object packet = requestType.getConstructor(UUID.class).newInstance(targetId);
        Class<?> networkType = Class.forName(CRIME_NETWORK, true, loader);
        Object channel = networkType.getField("CHANNEL").get(null);
        channel.getClass().getMethod("sendToServer", Object.class).invoke(channel, packet);
    }

    private static boolean isCrimeInteractionScreen(@Nullable Screen screen) {
        if (screen == null) {
            return false;
        }
        for (Class<?> c = screen.getClass(); c != null; c = c.getSuperclass()) {
            if (CRIME_SCREEN.equals(c.getName())) {
                return true;
            }
        }
        return false;
    }

    private static Object readField(Object owner, String name) throws NoSuchFieldException, IllegalAccessException {
        for (Class<?> c = owner.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f.get(owner);
            } catch (NoSuchFieldException ignored) {
            }
        }
        throw new NoSuchFieldException(owner.getClass().getName() + "." + name);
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

    static Object copyRecordReplacingList(Object source, String componentName, List<?> replacement)
            throws ReflectiveOperationException {
        Class<?> type = source.getClass();
        RecordComponent[] components = type.getRecordComponents();
        if (components == null) {
            throw new ReflectiveOperationException(type.getName() + " is not a record");
        }
        Class<?>[] parameterTypes = new Class<?>[components.length];
        Object[] arguments = new Object[components.length];
        boolean replaced = false;
        for (int i = 0; i < components.length; i++) {
            RecordComponent component = components[i];
            parameterTypes[i] = component.getType();
            if (componentName.equals(component.getName())) {
                arguments[i] = replacement;
                replaced = true;
            } else {
                arguments[i] = component.getAccessor().invoke(source);
            }
        }
        if (!replaced) {
            throw new NoSuchFieldException(type.getName() + " has no " + componentName + " component");
        }
        Constructor<?> constructor = type.getDeclaredConstructor(parameterTypes);
        constructor.setAccessible(true);
        return constructor.newInstance(arguments);
    }

    private static boolean isFresh(@Nullable CapturedMenu menu, @Nullable UUID targetId) {
        return menu != null && targetId != null && targetId.equals(menu.targetId())
                && (clientTick - menu.capturedAt()) <= SNAPSHOT_TTL_TICKS;
    }

    private static void publish(@Nullable UUID targetId, State state, List<Row> rows) {
        revision++;
        snapshot = new Snapshot(targetId, revision, state, rows);
    }
}
