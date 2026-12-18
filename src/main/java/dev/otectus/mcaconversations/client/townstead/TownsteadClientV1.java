package dev.otectus.mcaconversations.client.townstead;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.client.dialogue.ClientChoiceController;
import net.minecraft.client.gui.screens.Screen;

import javax.annotation.Nullable;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * Townstead's public client API v1 ({@code TownsteadClientApiV1}, Townstead 0.8.0 and later), bound
 * by name on the client only (plan "Dialogue screens and input ownership").
 *
 * <p>On a Townstead with this API the legacy choice-panel decoration is not applied at all
 * ({@code MixinTargetPlugin}); Conversations instead
 *
 * <ul>
 *   <li>asks Townstead to draw its own numbers, once, through {@code setChoiceNumbering} with a
 *       <b>non-null</b> supplier that reads Conversations' live display preference — {@code null} would
 *       restore Townstead's default numbering rather than turn it off;</li>
 *   <li>selects a row only through {@code visibleChoices} and {@code selectChoice}, passing the visible
 *       row's own {@code index()}, never an ordinal and never a hand-built MCA answer, so story choices,
 *       career menus, hubs, submenus and Back keep Townstead's native dispatch.</li>
 * </ul>
 *
 * <p>The numbering request is last-caller-wins with no ownership handle, so it is made once per client
 * session and never repeated per frame; the supplier is read when the panel lays out, so a config change
 * applies to the next choice list. Nothing here touches Townstead's private state.
 */
public final class TownsteadClientV1 {

    private static final String ENTRY = "com.aetherianartificer.townstead.api.v1.client.TownsteadClientApiV1";
    private static final String ROW = "com.aetherianartificer.townstead.api.v1.client.ChoiceRow";
    private static final int SUPPORTED_GENERATION = 1;

    private record Binding(Object api, MethodHandle isDialogueScreen, MethodHandle visibleChoices,
                           MethodHandle selectChoice, MethodHandle setNumbering, MethodHandle rowIndex,
                           int revision) {
    }

    private static volatile boolean resolved;
    @Nullable
    private static volatile Binding binding;
    @Nullable
    private static volatile String failure;
    private static volatile boolean numberingInstalled;

    private TownsteadClientV1() {
    }

    /** True when Townstead's client API v1 bound on this client. */
    public static boolean available() {
        return bind() != null;
    }

    /** Why it did not bind, for {@code /conversations client diagnose}; empty when it did or Townstead is absent. */
    public static String failure() {
        bind();
        return failure == null ? "" : failure;
    }

    /** The API revision Townstead reported, or 0. */
    public static int revision() {
        Binding b = bind();
        return b == null ? 0 : b.revision();
    }

    /** True when {@code screen} is Townstead's dialogue screen with its choices showing. */
    public static boolean isDialogueScreen(Screen screen) {
        Binding b = bind();
        if (b == null || screen == null) {
            return false;
        }
        try {
            return (boolean) b.isDialogueScreen().invoke(b.api(), screen);
        } catch (Throwable t) {
            return false;
        }
    }

    /** The {@code index()} of each currently visible choice row, top to bottom. Re-read on every input. */
    public static List<Integer> visibleRowIndices(Screen screen) {
        Binding b = bind();
        if (b == null || screen == null) {
            return List.of();
        }
        try {
            Object rows = b.visibleChoices().invoke(b.api(), screen);
            if (!(rows instanceof List<?> list)) {
                return List.of();
            }
            List<Integer> out = new ArrayList<>(list.size());
            for (Object row : list) {
                out.add((int) b.rowIndex().invoke(row));
            }
            return List.copyOf(out);
        } catch (Throwable t) {
            return List.of();
        }
    }

    private static final String RPG_DIALOGUE_SCREEN =
            "com.aetherianartificer.townstead.client.gui.dialogue.RpgDialogueScreen";
    private static final String TOWNSTEAD_PACKAGE = "com.aetherianartificer.townstead.";
    private static final String STATE_FORM_CLIENT =
            "com.aetherianartificer.townstead.client.state.StateFormClient";
    private static final String STORY_CLIENT =
            "com.aetherianartificer.townstead.client.story.StoryClient";
    private static final String STORY_C2S =
            "com.aetherianartificer.townstead.story.net.StoryC2SPayload";
    private static final String CAREER_C2S =
            "com.aetherianartificer.townstead.profession.career.CareerTreeRequestC2SPayload";
    private static final String TOWNSTEAD_NETWORK =
            "com.aetherianartificer.townstead.TownsteadNetwork";

    private static volatile boolean extraHandlesResolved;
    private static volatile Method canTalkMethod;
    private static volatile java.lang.reflect.Constructor<?> rpgScreenCtor;
    private static volatile java.lang.reflect.Field rpgInitializedField;
    private static volatile Method rpgAwaitStoryMethod;
    private static volatile java.lang.reflect.Constructor<?> storyPayloadCtor;
    private static volatile Method storyClientSendMethod;
    private static volatile java.lang.reflect.Constructor<?> careerPayloadCtor;
    private static volatile Method networkSendToServerMethod;

    /**
     * True whenever {@code screen} is Townstead's {@code RpgDialogueScreen} regardless of its
     * internal {@code DialogueState} (e.g. typewriter playing, awaiting story, ending).
     */
    public static boolean isRpgDialogueScreen(@Nullable Screen screen) {
        return screen != null && isRpgDialogueClassName(screen.getClass().getName());
    }

    public static boolean isRpgDialogueClassName(@Nullable String className) {
        return RPG_DIALOGUE_SCREEN.equals(className);
    }

    /** True when {@code screen} belongs to any Townstead client UI package. */
    public static boolean isTownsteadScreen(@Nullable Screen screen) {
        return screen != null && screen.getClass().getName().startsWith(TOWNSTEAD_PACKAGE);
    }

    /** Client-side {@code StateFormClient.canTalk(entityId)}; true when Townstead or data is absent. */
    public static boolean canTalk(int entityId) {
        if (entityId < 0) {
            return false;
        }
        resolveExtraHandles();
        Method m = canTalkMethod;
        if (m == null) {
            return true;
        }
        try {
            Object result = m.invoke(null, entityId);
            return !(result instanceof Boolean b) || b;
        } catch (Throwable ignored) {
            return true;
        }
    }

    @Nullable
    public static Screen createRpgDialogueScreen(@Nullable Object villagerLike) {
        if (villagerLike == null) {
            return null;
        }
        resolveExtraHandles();
        if (rpgScreenCtor == null) {
            return null;
        }
        try {
            Object screen = rpgScreenCtor.newInstance(villagerLike);
            return screen instanceof Screen s ? s : null;
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("Failed to construct Townstead RpgDialogueScreen", t);
            return null;
        }
    }

    public static void markRpgInitialized(@Nullable Object rpgScreen) {
        if (rpgScreen == null) {
            return;
        }
        resolveExtraHandles();
        if (rpgInitializedField != null) {
            try {
                rpgInitializedField.setBoolean(rpgScreen, true);
            } catch (Throwable ignored) {
            }
        }
    }

    public static boolean startStoryTalk(@Nullable Object rpgScreen, int entityId) {
        if (rpgScreen == null || entityId < 0) {
            return false;
        }
        resolveExtraHandles();
        if (storyPayloadCtor == null || storyClientSendMethod == null) {
            return false;
        }
        try {
            if (rpgAwaitStoryMethod != null) {
                rpgAwaitStoryMethod.invoke(rpgScreen);
            }
            Object payload = storyPayloadCtor.newInstance(entityId, (byte) 1, 0);
            storyClientSendMethod.invoke(null, payload);
            return true;
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("Failed to start Townstead story talk", t);
            return false;
        }
    }

    public static boolean sendCareerTreeRequest(int entityId) {
        if (entityId < 0) {
            return false;
        }
        resolveExtraHandles();
        if (careerPayloadCtor == null || networkSendToServerMethod == null) {
            return false;
        }
        try {
            Object payload = careerPayloadCtor.newInstance(entityId);
            networkSendToServerMethod.invoke(null, payload);
            return true;
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("Failed to request Townstead career tree", t);
            return false;
        }
    }

    private static void resolveExtraHandles() {
        if (extraHandlesResolved) {
            return;
        }
        synchronized (TownsteadClientV1.class) {
            if (extraHandlesResolved) {
                return;
            }
            ClassLoader loader = TownsteadClientV1.class.getClassLoader();
            try {
                Class<?> stateForm = Class.forName(STATE_FORM_CLIENT, false, loader);
                Method m = stateForm.getDeclaredMethod("canTalk", int.class);
                m.setAccessible(true);
                canTalkMethod = m;
            } catch (Throwable ignored) {
            }
            try {
                Class<?> screenCls = Class.forName(RPG_DIALOGUE_SCREEN, false, loader);
                for (var ctor : screenCls.getDeclaredConstructors()) {
                    if (ctor.getParameterCount() == 1) {
                        ctor.setAccessible(true);
                        rpgScreenCtor = ctor;
                        break;
                    }
                }
                java.lang.reflect.Field initF = screenCls.getDeclaredField("initialized");
                initF.setAccessible(true);
                rpgInitializedField = initF;
                try {
                    Method awaitM = screenCls.getDeclaredMethod("awaitStory");
                    awaitM.setAccessible(true);
                    rpgAwaitStoryMethod = awaitM;
                } catch (NoSuchMethodException ignored) {
                }
            } catch (Throwable ignored) {
            }
            try {
                Class<?> payloadCls = Class.forName(STORY_C2S, false, loader);
                var ctor = payloadCls.getDeclaredConstructor(int.class, byte.class, int.class);
                ctor.setAccessible(true);
                storyPayloadCtor = ctor;
                Class<?> clientCls = Class.forName(STORY_CLIENT, false, loader);
                Method sendM = clientCls.getDeclaredMethod("send", payloadCls);
                sendM.setAccessible(true);
                storyClientSendMethod = sendM;
            } catch (Throwable ignored) {
            }
            try {
                Class<?> careerCls = Class.forName(CAREER_C2S, false, loader);
                var ctor = careerCls.getDeclaredConstructor(int.class);
                ctor.setAccessible(true);
                careerPayloadCtor = ctor;
                Class<?> netCls = Class.forName(TOWNSTEAD_NETWORK, false, loader);
                Method sendToServer = netCls.getDeclaredMethod("sendToServer", Object.class);
                sendToServer.setAccessible(true);
                networkSendToServerMethod = sendToServer;
            } catch (Throwable ignored) {
            }
            extraHandlesResolved = true;
        }
    }

    /** Selects one row by its {@code index()} through Townstead's own routine. */
    public static boolean select(Screen screen, int rowIndex) {
        Binding b = bind();
        if (b == null || screen == null) {
            return false;
        }
        try {
            return (boolean) b.selectChoice().invoke(b.api(), screen, rowIndex);
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("Townstead selectChoice failed", t);
            return false;
        }
    }

    /**
     * Pure: which row a number key selects. The {@code digit}-th visible row (1-based) by its own
     * index, or -1 when there is no such row.
     */
    public static int rowForDigit(List<Integer> visibleRowIndices, int digit) {
        int ordinal = digit - 1;
        return visibleRowIndices != null && ordinal >= 0 && ordinal < visibleRowIndices.size()
                ? visibleRowIndices.get(ordinal) : -1;
    }

    /**
     * Asks Townstead to number its rows exactly when Conversations' display preference says so. Made
     * once per client session; a later call is a no-op.
     */
    public static void installNumberingPolicy() {
        Binding b = bind();
        if (b == null || numberingInstalled) {
            return;
        }
        try {
            BooleanSupplier numbered = ClientChoiceController::numberingEnabled;
            b.setNumbering().invoke(b.api(), numbered);
            numberingInstalled = true;
        } catch (Throwable t) {
            McaConversations.LOGGER.warn("Could not hand Townstead the choice-numbering preference; its default "
                    + "numbering stays in effect", t);
        }
    }

    public static boolean numberingInstalled() {
        return numberingInstalled;
    }

    @Nullable
    private static Binding bind() {
        if (resolved) {
            return binding;
        }
        synchronized (TownsteadClientV1.class) {
            if (resolved) {
                return binding;
            }
            resolved = true;
            try {
                ClassLoader loader = TownsteadClientV1.class.getClassLoader();
                Class<?> entry;
                try {
                    entry = Class.forName(ENTRY, false, loader);
                } catch (ClassNotFoundException absent) {
                    return null; // no Townstead, or a Townstead before 0.8.0: the legacy adapter applies
                }
                Object api = entry.getMethod("get").invoke(null);
                MethodHandles.Lookup lookup = MethodHandles.lookup();
                int generation = (int) entry.getMethod("getApiVersion").invoke(api);
                if (generation != SUPPORTED_GENERATION) {
                    failure = "unsupported Townstead client API generation " + generation;
                    return null;
                }
                int revision = (int) entry.getMethod("getApiRevision").invoke(api);
                MethodHandle isDialogue = handle(lookup, entry.getMethod("isDialogueScreen", Screen.class),
                        MethodType.methodType(boolean.class, Object.class, Object.class));
                MethodHandle visible = handle(lookup, entry.getMethod("visibleChoices", Screen.class),
                        MethodType.methodType(Object.class, Object.class, Object.class));
                MethodHandle select = handle(lookup, entry.getMethod("selectChoice", Screen.class, int.class),
                        MethodType.methodType(boolean.class, Object.class, Object.class, int.class));
                MethodHandle numbering = handle(lookup, entry.getMethod("setChoiceNumbering", BooleanSupplier.class),
                        MethodType.methodType(void.class, Object.class, Object.class));
                Class<?> row = Class.forName(ROW, false, loader);
                MethodHandle index = handle(lookup, row.getMethod("index"),
                        MethodType.methodType(int.class, Object.class));
                binding = new Binding(api, isDialogue, visible, select, numbering, index, revision);
                return binding;
            } catch (Throwable t) {
                failure = t.getClass().getSimpleName() + (t.getMessage() == null ? "" : ": " + t.getMessage());
                McaConversations.LOGGER.warn("Townstead's client API v1 is present but could not be bound; its "
                        + "screen keeps its native controls", t);
                return null;
            }
        }
    }

    private static MethodHandle handle(MethodHandles.Lookup lookup, Method method, MethodType erased) throws Throwable {
        try {
            method.setAccessible(true);
        } catch (Throwable ignored) {
            // Public anyway.
        }
        return lookup.unreflect(method).asFixedArity().asType(erased);
    }
}
