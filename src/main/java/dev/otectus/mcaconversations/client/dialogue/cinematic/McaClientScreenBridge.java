package dev.otectus.mcaconversations.client.dialogue.cinematic;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.client.heartstead.HeartsteadClientInfoBridge;
import dev.otectus.mcaconversations.client.townstead.TownsteadClientInfoBridge;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Package-agnostic reflective bridge into MCA's client {@code InteractScreen},
 * {@code AbstractDynamicScreen}, {@code MCAScreens}, and {@code VillagerLike}.
 *
 * <p>Resolves every MCA class dynamically from the active screen instance's own package prefix
 * so zero MCA type names or slash-form descriptors ever appear in compiled bytecode.
 */
public final class McaClientScreenBridge {

    public record McaButtonSpec(
            Object rawButton,
            String identifier,
            boolean validForConstraints,
            boolean hideOnFail,
            boolean notifyServer) {
    }

    public record GeneEntry(String key, Component label, float value) {
    }

    public record TraitEntry(Component name, Component description) {
    }

    public record AnalysisEntry(Component label, int value, String formattedValue) {
    }

    public record VillagerProfile(
            UUID villagerId,
            Component name,
            Component professionOrAge,
            Component moodText,
            int moodColorArgb,
            Component personalityName,
            Component personalityDescription,
            List<Component> traits,
            List<TraitEntry> traitDetails,
            List<GeneEntry> genes,
            Component genderName,
            Component ageStageName,
            float health,
            float maxHealth,
            boolean infected,
            boolean pregnant,
            int hearts,
            String marriageStateKey,
            Component spouse,
            String father,
            String mother,
            String currentJob,
            String moveState,
            List<String> analysisSummands,
            List<AnalysisEntry> analysisEntries,
            String analysisTotal,
            TownsteadClientInfoBridge.TownsteadCharacterSnapshot townstead,
            HeartsteadClientInfoBridge.HeartsteadCharacterSnapshot heartstead) {

        /** Backward-compatible 27-arg constructor before Heartstead snapshot support. */
        public VillagerProfile(
                UUID villagerId,
                Component name,
                Component professionOrAge,
                Component moodText,
                int moodColorArgb,
                Component personalityName,
                Component personalityDescription,
                List<Component> traits,
                List<TraitEntry> traitDetails,
                List<GeneEntry> genes,
                Component genderName,
                Component ageStageName,
                float health,
                float maxHealth,
                boolean infected,
                boolean pregnant,
                int hearts,
                String marriageStateKey,
                Component spouse,
                String father,
                String mother,
                String currentJob,
                String moveState,
                List<String> analysisSummands,
                List<AnalysisEntry> analysisEntries,
                String analysisTotal,
                TownsteadClientInfoBridge.TownsteadCharacterSnapshot townstead) {
            this(villagerId, name, professionOrAge, moodText, moodColorArgb,
                    personalityName, personalityDescription, traits, traitDetails, genes,
                    genderName, ageStageName, health, maxHealth, infected, pregnant,
                    hearts, marriageStateKey, spouse, father, mother, currentJob, moveState,
                    analysisSummands, analysisEntries, analysisTotal, townstead,
                    HeartsteadClientInfoBridge.HeartsteadCharacterSnapshot.EMPTY);
        }

        /** Backward-compatible 16-arg constructor for synthetic preview providers and tests. */
        public VillagerProfile(
                UUID villagerId,
                Component name,
                Component professionOrAge,
                Component moodText,
                int moodColorArgb,
                Component personalityName,
                List<Component> traits,
                int hearts,
                String marriageStateKey,
                Component spouse,
                String father,
                String mother,
                String currentJob,
                String moveState,
                List<String> analysisSummands,
                String analysisTotal) {
            this(villagerId, name, professionOrAge, moodText, moodColorArgb,
                    personalityName, Component.empty(),
                    traits == null ? List.of() : traits, List.of(), List.of(),
                    Component.empty(), Component.empty(), 20.0F, 20.0F, false, false,
                    hearts, marriageStateKey, spouse, father, mother, currentJob, moveState,
                    analysisSummands == null ? List.of() : analysisSummands, List.of(),
                    analysisTotal == null ? "" : analysisTotal,
                    TownsteadClientInfoBridge.TownsteadCharacterSnapshot.EMPTY,
                    HeartsteadClientInfoBridge.HeartsteadCharacterSnapshot.EMPTY);
        }
    }

    private static Class<?> cachedScreenClass;
    private static Field villagerField;
    private static Field timeSinceLastClickField;
    private static Field analysisField;
    private static Method getActiveScreenMethod;
    private static Method getConstraintsMethod;
    private static Method setLayoutMethod;
    private static Method buttonPressedMethod;
    private static Method mcaScreensGetInstanceMethod;
    private static Method mcaScreensGetScreenMethod;
    private static boolean screenResolutionFailed;

    private static Class<?> cachedButtonClass;
    private static Method btnIdentifierMethod;
    private static Method btnIsValidMethod;
    private static Method btnHideOnFailMethod;
    private static Method btnNotifyServerMethod;

    private static Class<?> cachedButtonExClass;
    private static Method btnExGetApiButtonMethod;

    private static Class<?> cachedNetworkScreenClass;
    private static Constructor<?> dialogueMsgCtor;
    private static Constructor<?> dialogueInitMsgCtor;
    private static Constructor<?> interactDataReqUuidCtor;
    private static Constructor<?> interactDataReqIdCtor;
    private static Method sendDialogueToServerMethod;
    private static boolean dialogueNetworkFailed;

    private McaClientScreenBridge() {
    }

    public static boolean isMcaInteractScreen(Screen screen) {
        return screen != null && screen.getClass().getName().endsWith(".client.gui.InteractScreen");
    }

    private static synchronized void ensureScreenHandles(Screen screen) {
        if (screen == null) {
            return;
        }
        Class<?> cls = screen.getClass();
        if (cls == cachedScreenClass) {
            return;
        }
        cachedScreenClass = cls;
        screenResolutionFailed = false;
        try {
            villagerField = findField(cls, "villager");
            timeSinceLastClickField = findField(cls, "timeSinceLastClick");
            analysisField = findField(cls, "analysis");
            getActiveScreenMethod = findMethod(cls, "getActiveScreen", 0);
            getConstraintsMethod = findMethod(cls, "getConstraints", 0);
            setLayoutMethod = findMethod(cls, "setLayout", 1);
            buttonPressedMethod = findMethod(cls, "buttonPressed", 1);

            String pkg = cls.getPackageName(); // <mca_root>.client.gui
            ClassLoader loader = cls.getClassLoader();
            Class<?> mcaScreensClass = Class.forName(pkg + ".MCAScreens", false, loader);
            mcaScreensGetInstanceMethod = findMethod(mcaScreensClass, "getInstance", 0);
            mcaScreensGetScreenMethod = findMethod(mcaScreensClass, "getScreen", 1);
        } catch (Throwable t) {
            screenResolutionFailed = true;
            McaConversations.LOGGER.debug("Failed to resolve MCA client screen handles", t);
        }
    }

    private static synchronized void ensureButtonHandles(Object apiButton) {
        if (apiButton == null) {
            return;
        }
        Class<?> cls = apiButton.getClass();
        if (cls == cachedButtonClass) {
            return;
        }
        cachedButtonClass = cls;
        btnIdentifierMethod = findMethod(cls, "identifier", 0);
        btnIsValidMethod = findMethod(cls, "isValidForConstraint", 1);
        btnHideOnFailMethod = findMethod(cls, "hideOnFail", 0);
        btnNotifyServerMethod = findMethod(cls, "notifyServer", 0);
    }

    private static synchronized void ensureButtonExHandles(Object widget) {
        if (widget == null) {
            return;
        }
        Class<?> cls = widget.getClass();
        if (cls == cachedButtonExClass) {
            return;
        }
        if (cls.getName().endsWith("AbstractDynamicScreen$ButtonEx")) {
            cachedButtonExClass = cls;
            btnExGetApiButtonMethod = findMethod(cls, "getApiButton", 0);
        }
    }

    public static boolean isMcaButtonWidget(Object widget) {
        return widget != null && widget.getClass().getName().endsWith("AbstractDynamicScreen$ButtonEx");
    }

    public static String buttonIdentifier(Object apiButton) {
        if (apiButton == null) {
            return null;
        }
        try {
            ensureButtonHandles(apiButton);
            return btnIdentifierMethod != null && btnIdentifierMethod.invoke(apiButton) instanceof String id ? id : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static String mcaWidgetIdentifier(Object widget) {
        if (!isMcaButtonWidget(widget)) {
            return null;
        }
        try {
            ensureButtonExHandles(widget);
            if (btnExGetApiButtonMethod == null) {
                return null;
            }
            Object apiBtn = btnExGetApiButtonMethod.invoke(widget);
            if (apiBtn == null) {
                return null;
            }
            ensureButtonHandles(apiBtn);
            return btnIdentifierMethod != null && btnIdentifierMethod.invoke(apiBtn) instanceof String id ? id : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static String activeScreen(Screen screen) {
        if (!isMcaInteractScreen(screen)) {
            return "";
        }
        ensureScreenHandles(screen);
        if (screenResolutionFailed || getActiveScreenMethod == null) {
            return "";
        }
        try {
            return getActiveScreenMethod.invoke(screen) instanceof String s ? s : "";
        } catch (Throwable ignored) {
            return "";
        }
    }

    @SuppressWarnings("unchecked")
    public static Set<Object> rawConstraints(Screen screen) {
        if (!isMcaInteractScreen(screen)) {
            return Set.of();
        }
        ensureScreenHandles(screen);
        if (screenResolutionFailed || getConstraintsMethod == null) {
            return Set.of();
        }
        try {
            Object res = getConstraintsMethod.invoke(screen);
            return res instanceof Set<?> set ? (Set<Object>) set : Set.of();
        } catch (Throwable ignored) {
            return Set.of();
        }
    }

    public static Set<String> constraintNames(Screen screen) {
        Set<Object> raw = rawConstraints(screen);
        if (raw.isEmpty()) {
            return Set.of();
        }
        Set<String> out = new HashSet<>(raw.size());
        for (Object o : raw) {
            if (o != null) {
                out.add(o.toString().toLowerCase(Locale.ROOT));
            }
        }
        return Collections.unmodifiableSet(out);
    }

    public static List<McaButtonSpec> buttonsForLayout(Screen screen, String layoutName) {
        if (!isMcaInteractScreen(screen) || layoutName == null) {
            return List.of();
        }
        ensureScreenHandles(screen);
        if (screenResolutionFailed || mcaScreensGetInstanceMethod == null || mcaScreensGetScreenMethod == null) {
            return List.of();
        }
        try {
            Object instance = mcaScreensGetInstanceMethod.invoke(null);
            if (instance == null) {
                return List.of();
            }
            Object opt = mcaScreensGetScreenMethod.invoke(instance, layoutName);
            if (!(opt instanceof java.util.Optional<?> optional) || optional.isEmpty()) {
                return List.of();
            }
            Object raw = optional.get();
            if (!(raw instanceof Object[] buttons)) {
                return List.of();
            }
            Set<Object> constraints = rawConstraints(screen);
            Set<String> hiddenButtonKeys = Set.of();
            if (layoutName.equals(activeScreen(screen))) {
                hiddenButtonKeys = new HashSet<>();
                for (GuiEventListener child : screen.children()) {
                    if (child instanceof AbstractWidget widget && !widget.visible
                            && widget.getMessage().getContents() instanceof TranslatableContents tc) {
                        hiddenButtonKeys.add(tc.getKey());
                    }
                }
            }
            List<McaButtonSpec> result = new ArrayList<>(buttons.length);
            for (Object btn : buttons) {
                if (btn == null) {
                    continue;
                }
                ensureButtonHandles(btn);
                String id = btnIdentifierMethod != null && btnIdentifierMethod.invoke(btn) instanceof String s ? s : "";
                boolean valid = btnIsValidMethod == null || Boolean.TRUE.equals(btnIsValidMethod.invoke(btn, constraints));
                boolean hideOnFail = btnHideOnFailMethod != null && Boolean.TRUE.equals(btnHideOnFailMethod.invoke(btn));
                boolean notifyServer = btnNotifyServerMethod != null && Boolean.TRUE.equals(btnNotifyServerMethod.invoke(btn));
                if ((!valid && hideOnFail) || (!id.isEmpty() && hiddenButtonKeys.contains(id))) {
                    continue;
                }
                result.add(new McaButtonSpec(btn, id, valid, hideOnFail, notifyServer));
            }
            return List.copyOf(result);
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("Failed to read MCA layout '{}'", layoutName, t);
            return List.of();
        }
    }

    /** Invokes an MCA {@code Button} / {@code MCAButton} directly through {@code buttonPressed}. */
    public static boolean pressMcaButton(Screen screen, Object rawButton) {
        if (!isMcaInteractScreen(screen) || rawButton == null) {
            return false;
        }
        ensureScreenHandles(screen);
        if (screenResolutionFailed || buttonPressedMethod == null) {
            return false;
        }
        try {
            // InteractScreen.buttonPressed ignores clicks while timeSinceLastClick <= 2; ensure our
            // deliberate UI action isn't dropped by MCA's internal click throttle.
            if (timeSinceLastClickField != null) {
                int current = timeSinceLastClickField.getInt(screen);
                if (current <= 2) {
                    timeSinceLastClickField.setInt(screen, 10);
                }
            }
            buttonPressedMethod.invoke(screen, rawButton);
            return true;
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("Failed to invoke MCA button", t);
            return false;
        }
    }

    public static boolean pressLayoutButtonById(Screen screen, String layoutName, String identifier) {
        for (McaButtonSpec spec : buttonsForLayout(screen, layoutName)) {
            if (identifier.equals(spec.identifier())) {
                return pressMcaButton(screen, spec.rawButton());
            }
        }
        return false;
    }

    public static boolean setLayout(Screen screen, String layoutName) {
        if (!isMcaInteractScreen(screen) || layoutName == null) {
            return false;
        }
        ensureScreenHandles(screen);
        if (screenResolutionFailed || setLayoutMethod == null) {
            return false;
        }
        try {
            setLayoutMethod.invoke(screen, layoutName);
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * Submits a native MCA dialogue question/answer selection across both MCA 1.20.1
     * ({@code cobalt.network.NetworkHandler#sendToServer}) and MCA 1.21.1
     * ({@code network.Network#sendToServer}) without static references to any MCA class.
     */
    public static boolean sendMcaDialogueAnswer(
            Screen screen, UUID villagerId, String questionId, String answerId) {
        if (!isMcaInteractScreen(screen) || villagerId == null
                || questionId == null || answerId == null) {
            return false;
        }
        ensureDialogueNetworkHandles(screen);
        if (dialogueNetworkFailed || dialogueMsgCtor == null || sendDialogueToServerMethod == null) {
            return false;
        }
        try {
            Object packet = dialogueMsgCtor.newInstance(villagerId, questionId, answerId);
            sendDialogueToServerMethod.invoke(null, packet);
            return true;
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("Failed to send native MCA dialogue answer", t);
            return false;
        }
    }

    /** True when the reflective handles to send MCA's {@code InteractionDialogueInitMessage} resolved. */
    public static boolean canSendMcaDialogueInit(Screen screen) {
        if (!isMcaInteractScreen(screen)) {
            return false;
        }
        ensureDialogueNetworkHandles(screen);
        return !dialogueNetworkFailed && dialogueInitMsgCtor != null && sendDialogueToServerMethod != null;
    }

    /**
     * Sends MCA's dialogue init request for {@code villagerId} without closing the active
     * {@code InteractScreen}. Used when intercepting Townstead's {@code RpgDialogueScreen} before
     * MCA's Talk button packet could be sent.
     */
    public static boolean sendMcaDialogueInit(Screen screen, UUID villagerId) {
        if (!isMcaInteractScreen(screen) || villagerId == null) {
            return false;
        }
        ensureDialogueNetworkHandles(screen);
        if (dialogueNetworkFailed || dialogueInitMsgCtor == null || sendDialogueToServerMethod == null) {
            return false;
        }
        try {
            Object packet = dialogueInitMsgCtor.newInstance(villagerId);
            sendDialogueToServerMethod.invoke(null, packet);
            return true;
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("Failed to send MCA dialogue init message", t);
            return false;
        }
    }

    /**
     * Constructs MCA's {@code InteractScreen} for {@code villagerLike} reflectively with zero
     * static MCA type links, or {@code null} if {@code villagerLike} is not a {@code VillagerLike}.
     */
    public static Screen createInteractScreen(Object villagerLike) {
        if (villagerLike == null) {
            return null;
        }
        try {
            Class<?> villagerLikeIface = findVillagerLikeInterface(villagerLike.getClass());
            if (villagerLikeIface == null) {
                return null;
            }
            String ifaceName = villagerLikeIface.getName();
            String suffix = ".entity.VillagerLike";
            String mcaRoot = ifaceName.substring(0, ifaceName.length() - suffix.length());
            Class<?> screenCls = Class.forName(
                    mcaRoot + ".client.gui.InteractScreen", false, villagerLikeIface.getClassLoader());
            Constructor<?> ctor = screenCls.getConstructor(villagerLikeIface);
            Object instance = ctor.newInstance(villagerLike);
            return instance instanceof Screen s ? s : null;
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("Failed to construct MCA InteractScreen reflectively", t);
            return null;
        }
    }

    private static Class<?> findVillagerLikeInterface(Class<?> start) {
        java.util.ArrayDeque<Class<?>> queue = new java.util.ArrayDeque<>();
        java.util.Set<Class<?>> visited = new java.util.HashSet<>();
        for (Class<?> c = start; c != null && c != Object.class; c = c.getSuperclass()) {
            queue.add(c);
        }
        while (!queue.isEmpty()) {
            Class<?> current = queue.poll();
            if (!visited.add(current)) {
                continue;
            }
            if (current.isInterface() && current.getName().endsWith(".entity.VillagerLike")) {
                return current;
            }
            Collections.addAll(queue, current.getInterfaces());
        }
        return null;
    }

    /**
     * Requests a fresh villager interaction state snapshot from MCA so constraint-gated buttons,
     * hearts, and work/home states stay synchronized without closing the screen.
     */
    public static boolean requestInteractDataRefresh(Screen screen, Entity villager) {
        if (!isMcaInteractScreen(screen) || villager == null) {
            return false;
        }
        ensureDialogueNetworkHandles(screen);
        if (sendDialogueToServerMethod == null
                || (interactDataReqUuidCtor == null && interactDataReqIdCtor == null)) {
            return false;
        }
        try {
            Object packet = interactDataReqUuidCtor != null
                    ? interactDataReqUuidCtor.newInstance(villager.getUUID())
                    : interactDataReqIdCtor.newInstance(villager.getId());
            sendDialogueToServerMethod.invoke(null, packet);
            return true;
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("Failed to request MCA interact data refresh", t);
            return false;
        }
    }

    /** Whether one of MCA's layout buttons sends its command to the server when pressed. */
    public static boolean notifiesServer(Object mcaButton) {
        return Boolean.TRUE.equals(invokeZero(mcaButton, "notifyServer"));
    }

    private static synchronized void ensureDialogueNetworkHandles(Screen screen) {
        Class<?> cls = screen.getClass();
        if (cls == cachedNetworkScreenClass) {
            return;
        }
        cachedNetworkScreenClass = cls;
        dialogueNetworkFailed = false;
        dialogueMsgCtor = null;
        dialogueInitMsgCtor = null;
        interactDataReqUuidCtor = null;
        interactDataReqIdCtor = null;
        sendDialogueToServerMethod = null;
        try {
            String pkg = cls.getPackageName(); // <mca_root>.client.gui
            String suffix = ".client.gui";
            if (!pkg.endsWith(suffix)) {
                dialogueNetworkFailed = true;
                return;
            }
            String mcaRoot = pkg.substring(0, pkg.length() - suffix.length());
            ClassLoader loader = cls.getClassLoader();
            Class<?> msgCls = Class.forName(mcaRoot + ".network.c2s.InteractionDialogueMessage", false, loader);
            dialogueMsgCtor = msgCls.getConstructor(UUID.class, String.class, String.class);

            try {
                Class<?> initCls = Class.forName(
                        mcaRoot + ".network.c2s.InteractionDialogueInitMessage", false, loader);
                dialogueInitMsgCtor = initCls.getConstructor(UUID.class);
            } catch (Throwable ignored) {
                // Keep dialogue submission working even if InteractionDialogueInitMessage differs.
            }

            Method sender = resolveSendToServerMethod(mcaRoot + ".network.Network", loader);
            if (sender == null) {
                sender = resolveSendToServerMethod(mcaRoot + ".cobalt.network.NetworkHandler", loader);
            }
            if (sender == null) {
                dialogueNetworkFailed = true;
                return;
            }
            sendDialogueToServerMethod = sender;

            try {
                Class<?> reqCls = Class.forName(mcaRoot + ".network.c2s.GetInteractDataRequest", false, loader);
                try {
                    interactDataReqUuidCtor = reqCls.getConstructor(UUID.class);
                } catch (NoSuchMethodException ignored) {
                    interactDataReqIdCtor = reqCls.getConstructor(int.class);
                }
            } catch (Throwable ignored) {
                // Keep native dialogue submission functional even if GetInteractDataRequest differs.
            }
        } catch (Throwable t) {
            dialogueNetworkFailed = true;
            McaConversations.LOGGER.debug("Failed to resolve MCA dialogue network sender", t);
        }
    }

    private static Method resolveSendToServerMethod(String className, ClassLoader loader) {
        try {
            Class<?> handlerCls = Class.forName(className, false, loader);
            return findMethod(handlerCls, "sendToServer", 1);
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static Object villagerHandle(Screen screen) {
        if (!isMcaInteractScreen(screen)) {
            return null;
        }
        ensureScreenHandles(screen);
        if (villagerField == null) {
            return null;
        }
        try {
            return villagerField.get(screen);
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** Extracts a rich, safe snapshot of the interacting villager for the Info drawer and nameplate. */
    public static VillagerProfile readVillagerProfile(
            Screen screen,
            Entity fallbackEntity,
            Component fallbackName,
            String father,
            String mother,
            String marriageStateKey,
            Component spouse) {
        Object villagerLike = villagerHandle(screen);
        Entity entity = fallbackEntity;
        if (entity == null && villagerLike != null) {
            Object asEnt = invokeZero(villagerLike, "asEntity");
            if (asEnt instanceof Entity e) {
                entity = e;
            }
        }
        UUID id = entity != null ? entity.getUUID() : null;
        Component name = entity != null ? entity.getName() : (fallbackName != null ? fallbackName : Component.empty());
        Component professionOrAge = Component.empty();
        Component moodText = Component.empty();
        int moodColorArgb = 0xFFE8E2D4;
        Component personalityName = Component.empty();
        Component personalityDescription = Component.empty();
        List<Component> traits = new ArrayList<>();
        List<TraitEntry> traitDetails = new ArrayList<>();
        List<GeneEntry> genes = new ArrayList<>();
        Component genderName = Component.empty();
        Component ageStageName = Component.empty();
        float health = entity instanceof LivingEntity le ? le.getHealth() : 0.0F;
        float maxHealth = entity instanceof LivingEntity le ? le.getMaxHealth() : 0.0F;
        boolean infected = false;
        boolean pregnant = false;
        int hearts = 0;
        String currentJob = "";
        String moveState = "";

        if (villagerLike != null) {
            Object ageState = invokeZero(villagerLike, "getAgeState");
            if (ageState != null && invokeZero(ageState, "getName") instanceof Component ac) {
                ageStageName = ac;
            }
            boolean isBaby = entity instanceof LivingEntity le && le.isBaby();
            if (isBaby) {
                if (!ageStageName.getString().isBlank()) {
                    professionOrAge = ageStageName;
                }
            } else {
                Optional<Component> mobCompatRole = MobCompatClientRoleBridge.roleTitle(entity);
                if (mobCompatRole.isPresent()) {
                    professionOrAge = mobCompatRole.get();
                } else {
                    Object prof = invokeZero(villagerLike, "getProfessionText");
                    if (prof instanceof Component c) {
                        professionOrAge = c;
                    }
                }
            }

            if (invokeZero(villagerLike, "isInfected") instanceof Boolean inf) {
                infected = inf;
            }
            Object rels = invokeZero(villagerLike, "getRelationships");
            if (rels != null) {
                Object preg = invokeZero(rels, "getPregnancy");
                if (preg != null && invokeZero(preg, "isPregnant") instanceof Boolean pr) {
                    pregnant = pr;
                }
            }

            Object brain = invokeZero(villagerLike, "getVillagerBrain");
            if (brain != null) {
                Object mood = invokeZero(brain, "getMood");
                if (mood != null) {
                    if (invokeZero(mood, "getText") instanceof Component mc) {
                        moodText = mc;
                    }
                    if (invokeZero(mood, "getColor") instanceof ChatFormatting fmt && fmt.getColor() != null) {
                        moodColorArgb = 0xFF000000 | fmt.getColor();
                    }
                }
                Object personality = invokeZero(brain, "getPersonality");
                if (personality != null) {
                    if (invokeZero(personality, "getName") instanceof Component pc) {
                        personalityName = pc;
                    }
                    if (invokeZero(personality, "getDescription") instanceof Component pd) {
                        personalityDescription = pd;
                    }
                }
                Player player = Minecraft.getInstance().player;
                if (player != null) {
                    Object memories = invokeOne(brain, "getMemoriesForPlayer", Player.class, player);
                    if (memories != null && invokeZero(memories, "getHearts") instanceof Integer h) {
                        hearts = h;
                    }
                }
                Object job = invokeZero(brain, "getCurrentJob");
                if (job != null) {
                    currentJob = job.toString().toLowerCase(Locale.ROOT);
                }
                Object move = invokeZero(brain, "getMoveState");
                if (move != null) {
                    moveState = move.toString().toLowerCase(Locale.ROOT);
                }
            }

            Object traitsObj = invokeZero(villagerLike, "getTraits");
            if (traitsObj != null && invokeZero(traitsObj, "getTraits") instanceof Iterable<?> iterable) {
                for (Object trait : iterable) {
                    if (trait != null && invokeZero(trait, "getName") instanceof Component tc) {
                        traits.add(tc);
                        Component desc = invokeZero(trait, "getDescription") instanceof Component dc ? dc : Component.empty();
                        traitDetails.add(new TraitEntry(tc, desc));
                    }
                }
            }

            Object geneticsObj = invokeZero(villagerLike, "getGenetics");
            if (geneticsObj != null) {
                Object genderObj = invokeZero(geneticsObj, "getGender");
                if (genderObj != null) {
                    genderName = resolveGenderText(genderObj);
                }
                if (geneticsObj instanceof Iterable<?> geneIter) {
                    for (Object gene : geneIter) {
                        if (gene == null) {
                            continue;
                        }
                        Object type = invokeZero(gene, "getType");
                        Object rawVal = invokeZero(gene, "get");
                        if (type != null && rawVal instanceof Number num) {
                            String key = invokeZero(type, "getTranslationKey") instanceof String k
                                    ? k
                                    : (invokeZero(type, "key") instanceof String k2 ? "gene." + k2 : "");
                            if (!key.isBlank()) {
                                genes.add(new GeneEntry(key, Component.translatable(key), num.floatValue()));
                            }
                        }
                    }
                }
            }
        }

        List<String> summands = new ArrayList<>();
        List<AnalysisEntry> analysisEntries = new ArrayList<>();
        String analysisTotal = "";
        if (screen != null) {
            ensureScreenHandles(screen);
            if (analysisField != null) {
                try {
                    Object analysis = analysisField.get(null);
                    if (analysis != null) {
                        if (invokeZero(analysis, "getTotalAsString") instanceof String tot) {
                            analysisTotal = tot;
                        }
                        if (analysis instanceof Iterable<?> iter) {
                            for (Object elem : iter) {
                                if (elem != null) {
                                    String summand = analysisSummand(elem);
                                    if (summand != null) {
                                        summands.add(summand);
                                    }
                                    AnalysisEntry localized = analysisEntry(elem);
                                    if (localized != null) {
                                        analysisEntries.add(localized);
                                    }
                                }
                            }
                        }
                    }
                } catch (Throwable ignored) {
                }
            }
        }

        TownsteadClientInfoBridge.TownsteadCharacterSnapshot townstead =
                TownsteadClientInfoBridge.snapshot(entity, villagerLike != null);
        HeartsteadClientInfoBridge.HeartsteadCharacterSnapshot heartstead =
                HeartsteadClientInfoBridge.snapshot(entity, villagerLike != null);
        if (!townstead.customPersonalityName().getString().isBlank()) {
            personalityName = townstead.customPersonalityName();
        }
        if (!townstead.customPersonalityDesc().getString().isBlank()) {
            personalityDescription = townstead.customPersonalityDesc();
        }

        return new VillagerProfile(
                id,
                name,
                professionOrAge,
                moodText,
                moodColorArgb,
                personalityName,
                personalityDescription,
                List.copyOf(traits),
                List.copyOf(traitDetails),
                List.copyOf(genes),
                genderName,
                ageStageName,
                health,
                maxHealth,
                infected,
                pregnant,
                hearts,
                marriageStateKey == null ? "" : marriageStateKey,
                spouse == null ? Component.empty() : spouse,
                father,
                mother,
                currentJob,
                moveState,
                List.copyOf(summands),
                List.copyOf(analysisEntries),
                analysisTotal,
                townstead,
                heartstead);
    }

    private static Component resolveGenderText(Object genderObj) {
        try {
            Method m = genderObj.getClass().getMethod("getText", genderObj.getClass());
            Object res = m.invoke(null, genderObj);
            if (res instanceof Component c) {
                return c;
            }
        } catch (Throwable ignored) {
        }
        if (invokeZero(genderObj, "getName") instanceof Component c) {
            return c;
        }
        String raw = invokeZero(genderObj, "getDataName") instanceof String dn ? dn : genderObj.toString().toLowerCase(Locale.ROOT);
        return raw.isBlank() ? Component.empty() : Component.translatable("gui.villager_editor." + raw);
    }

    static AnalysisEntry analysisEntry(Object element) {
        Object keyObj = invokeZero(element, "getKey");
        if (keyObj == null) {
            keyObj = invokeZero(element, "key");
        }
        Object valObj = invokeZero(element, "getValue");
        if (valObj == null) {
            valObj = invokeZero(element, "value");
        }
        if (keyObj == null || !(valObj instanceof Number num)) {
            return null;
        }
        String key = keyObj.toString();
        int value = num.intValue();
        String formatted = (value > 0 ? "+" : "") + value;
        Component label = key.contains(".") ? Component.translatable(key) : Component.translatable("analysis." + key);
        return new AnalysisEntry(label, value, formatted);
    }

    /**
     * One line of MCA's interaction analysis as {@code key: value}. On 1.20.1 the element is a bean
     * ({@code getKey}/{@code getValue}); on 1.21.1 it is a record ({@code key}/{@code value}).
     */
    static String analysisSummand(Object element) {
        Object key = invokeZero(element, "getKey");
        if (key == null) {
            key = invokeZero(element, "key");
        }
        Object value = invokeZero(element, "getValue");
        if (value == null) {
            value = invokeZero(element, "value");
        }
        return key == null || value == null ? null : key + ": " + value;
    }

    private static Object invokeZero(Object target, String name) {
        if (target == null) {
            return null;
        }
        try {
            Method m = findMethod(target.getClass(), name, 0);
            return m == null ? null : m.invoke(target);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Object invokeOne(Object target, String name, Class<?> paramType, Object arg) {
        if (target == null) {
            return null;
        }
        try {
            Method m = target.getClass().getMethod(name, paramType);
            m.setAccessible(true);
            return m.invoke(target, arg);
        } catch (Throwable ignored) {
            return null;
        }
    }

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

    private static Method findMethod(Class<?> cls, String name, int arity) {
        for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
            for (Method m : c.getDeclaredMethods()) {
                if (!m.isBridge() && m.getName().equals(name) && m.getParameterCount() == arity) {
                    m.setAccessible(true);
                    return m;
                }
            }
        }
        for (Method m : cls.getMethods()) {
            if (!m.isBridge() && m.getName().equals(name) && m.getParameterCount() == arity) {
                m.setAccessible(true);
                return m;
            }
        }
        return null;
    }
}
