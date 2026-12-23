package dev.otectus.mcaconversations.compat.werewolves;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.compat.Townstead;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * Pure reflection binding for optional {@code werewolves} APIs and entities.
 *
 * <p>Zero static bytecode references to {@code de.teamlapen.werewolves.*} or {@code vampirism}.
 */
final class WerewolvesBinding {

    private static final String MOD_ID = "werewolves";
    private static final String WREFERENCE_CLASS = "de.teamlapen.werewolves.api.WReference";
    private static final String TRANSFORMABLE_CLASS = "de.teamlapen.werewolves.api.entities.werewolf.WerewolfTransformable";
    private static final String FORM_CLASS = "de.teamlapen.werewolves.api.entities.werewolf.WerewolfForm";
    private static final String WEREWOLF_PLAYER_CLASS = "de.teamlapen.werewolves.entities.player.werewolf.WerewolfPlayer";
    private static final String HUMAN_WEREWOLF_CLASS = "de.teamlapen.werewolves.entities.werewolf.HumanWerewolfEntity";
    private static final String BASIC_WEREWOLF_CLASS = "de.teamlapen.werewolves.entities.werewolf.BasicWerewolfEntity";
    private static final String ALPHA_WEREWOLF_CLASS = "de.teamlapen.werewolves.entities.werewolf.WerewolfAlphaEntity";
    private static final String TASK_MASTER_CLASS = "de.teamlapen.werewolves.entities.werewolf.WerewolfTaskMasterEntity";
    private static final String IFACTION_PLAYER_CLASS = "de.teamlapen.vampirism.api.entity.player.IFactionPlayer";

    private static final String TOWNSTEAD_WILD_COSTUME = "com.aetherianartificer.townstead.replace.WildCostume";
    private static final String TOWNSTEAD_STATE_FORMS = "com.aetherianartificer.townstead.pheno.state.StateForms";
    private static final String TOWNSTEAD_ENTITY_STATES = "com.aetherianartificer.townstead.pheno.state.EntityStates";

    private static volatile boolean probed;
    private static volatile EnumSet<WerewolvesCapability> capabilities = EnumSet.noneOf(WerewolvesCapability.class);

    private static Field werewolfFactionField;
    private static Class<?> transformableClass;
    private static Method transformableGetFormMethod;
    private static Method formGetNameMethod;
    private static Method formIsHumanLikeMethod;
    private static Method formIsTransformedMethod;
    private static Method werewolfPlayerGetOptMethod;
    private static Method playerGetFormMethod;
    private static Method factionPlayerIsDisguisedMethod;

    private static Class<?> humanWerewolfClass;
    private static Class<?> basicWerewolfClass;
    private static Class<?> alphaWerewolfClass;
    private static Class<?> taskMasterClass;

    // Optional Townstead helpers (reflective only)
    private static Method wildCostumeWearerMethod;
    private static Method stateFormsRigMethod;
    private static Method entityStatesResolveMethod;
    private static Method resolvedActiveMethod;
    private static Method resolvedAmountMethod;

    private WerewolvesBinding() {
    }

    static boolean isModLoaded() {
        try {
            var mods = net.minecraftforge.fml.ModList.get();
            return mods != null && mods.isLoaded(MOD_ID);
        } catch (Throwable ignored) {
            return false;
        }
    }

    static Set<WerewolvesCapability> capabilities() {
        ensureProbed();
        return Set.copyOf(capabilities);
    }

    static void resetForTest() {
        probed = false;
        capabilities = EnumSet.noneOf(WerewolvesCapability.class);
    }

    /** Resolves all Werewolves capabilities against an isolated probe classloader without mutating runtime state. */
    public static Set<WerewolvesCapability> probeAgainst(ClassLoader loader) {
        return probeInternal(loader, false);
    }

    private static void ensureProbed() {
        if (probed) {
            return;
        }
        synchronized (WerewolvesBinding.class) {
            if (probed) {
                return;
            }
            if (!isModLoaded()) {
                capabilities = EnumSet.noneOf(WerewolvesCapability.class);
                probed = true;
                return;
            }
            capabilities = probeInternal(WerewolvesBinding.class.getClassLoader(), true);
            probed = true;
        }
    }

    private static EnumSet<WerewolvesCapability> probeInternal(ClassLoader loader, boolean assignStatics) {
        EnumSet<WerewolvesCapability> found = EnumSet.noneOf(WerewolvesCapability.class);
        try {
            try {
                Class<?> wref = Class.forName(WREFERENCE_CLASS, false, loader);
                Field wfF = wref.getField("WEREWOLF_FACTION");
                if (assignStatics) {
                    werewolfFactionField = wfF;
                }
                found.add(WerewolvesCapability.FACTION);
            } catch (Throwable t) {
                McaConversations.LOGGER.debug("Werewolves FACTION capability incomplete: {}", t.toString());
            }

            try {
                Class<?> tc = Class.forName(TRANSFORMABLE_CLASS, false, loader);
                Method getFormM = tc.getMethod("getForm");
                if (assignStatics) {
                    transformableClass = tc;
                    transformableGetFormMethod = getFormM;
                }
                found.add(WerewolvesCapability.TRANSFORMABLE);
            } catch (Throwable t) {
                McaConversations.LOGGER.debug("Werewolves TRANSFORMABLE capability incomplete: {}", t.toString());
            }

            try {
                Class<?> formClass = Class.forName(FORM_CLASS, false, loader);
                Method gnM = formClass.getMethod("getName");
                Method hlM = formClass.getMethod("isHumanLike");
                Method trM = formClass.getMethod("isTransformed");
                if (assignStatics) {
                    formGetNameMethod = gnM;
                    formIsHumanLikeMethod = hlM;
                    formIsTransformedMethod = trM;
                }
                found.add(WerewolvesCapability.FORM);
            } catch (Throwable t) {
                McaConversations.LOGGER.debug("Werewolves FORM capability incomplete: {}", t.toString());
            }

            try {
                Class<?> wpClass = Class.forName(WEREWOLF_PLAYER_CLASS, false, loader);
                Method optM = wpClass.getMethod("getOpt", Player.class);
                Method pfM = wpClass.getMethod("getForm");
                Method disgM = null;
                try {
                    Class<?> fpClass = Class.forName(IFACTION_PLAYER_CLASS, false, loader);
                    disgM = fpClass.getMethod("isDisguised");
                } catch (Throwable ignored) {
                }
                if (assignStatics) {
                    werewolfPlayerGetOptMethod = optM;
                    playerGetFormMethod = pfM;
                    factionPlayerIsDisguisedMethod = disgM;
                }
                found.add(WerewolvesCapability.PLAYER);
            } catch (Throwable t) {
                McaConversations.LOGGER.debug("Werewolves PLAYER capability incomplete: {}", t.toString());
            }

            try {
                Class<?> hwC = Class.forName(HUMAN_WEREWOLF_CLASS, false, loader);
                Class<?> bwC = Class.forName(BASIC_WEREWOLF_CLASS, false, loader);
                Class<?> awC = Class.forName(ALPHA_WEREWOLF_CLASS, false, loader);
                Class<?> tmC = Class.forName(TASK_MASTER_CLASS, false, loader);
                if (assignStatics) {
                    humanWerewolfClass = hwC;
                    basicWerewolfClass = bwC;
                    alphaWerewolfClass = awC;
                    taskMasterClass = tmC;
                }
                found.add(WerewolvesCapability.ENTITIES);
            } catch (Throwable t) {
                McaConversations.LOGGER.debug("Werewolves ENTITIES capability incomplete: {}", t.toString());
            }

            if (assignStatics) {
                probeTownsteadHelpers(loader);
            }
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("Werewolves API bind failed; degrading gracefully", t);
        }
        return found;
    }

    private static void probeTownsteadHelpers(ClassLoader loader) {
        try {
            var mods = net.minecraftforge.fml.ModList.get();
            if (mods == null || !mods.isLoaded("townstead")) {
                return;
            }
            Class<?> wc = Class.forName(TOWNSTEAD_WILD_COSTUME, false, loader);
            wildCostumeWearerMethod = wc.getMethod("wearer", LivingEntity.class);
            Class<?> sf = Class.forName(TOWNSTEAD_STATE_FORMS, false, loader);
            stateFormsRigMethod = sf.getMethod("rig", Entity.class);
            Class<?> es = Class.forName(TOWNSTEAD_ENTITY_STATES, false, loader);
            entityStatesResolveMethod = es.getMethod(
                    "resolve", LivingEntity.class, net.minecraft.resources.ResourceLocation.class);
            Class<?> resolvedClass = Class.forName(TOWNSTEAD_ENTITY_STATES + "$Resolved", false, loader);
            resolvedActiveMethod = resolvedClass.getMethod("active");
            resolvedAmountMethod = resolvedClass.getMethod("amount");
        } catch (Throwable ignored) {
        }
    }

    static WerewolvesSnapshot capture(Entity speaker, Player viewer) {
        ensureProbed();
        if (!isModLoaded() || capabilities.isEmpty()) {
            return WerewolvesSnapshot.ABSENT;
        }

        Entity subject = unwrapTownsteadWearer(speaker);
        boolean isTaskMaster = taskMasterClass != null && subject != null && taskMasterClass.isInstance(subject);
        boolean isAlpha = alphaWerewolfClass != null && subject != null && alphaWerewolfClass.isInstance(subject);
        boolean isHumanWerewolfEntity = humanWerewolfClass != null && subject != null && humanWerewolfClass.isInstance(subject);
        boolean isBasicBeast = basicWerewolfClass != null && subject != null && basicWerewolfClass.isInstance(subject);

        boolean speakerIsWerewolf = isHumanWerewolfEntity || isBasicBeast || isAlpha || isTaskMaster;
        String speakerForm = WerewolvesSnapshot.FORM_NONE;
        boolean speakerHumanLike = true;
        boolean speakerTransformed = false;

        if (isHumanWerewolfEntity || isTaskMaster) {
            speakerIsWerewolf = true;
            speakerForm = WerewolvesSnapshot.FORM_HUMAN;
            speakerHumanLike = true;
            speakerTransformed = false;
        } else if (isBasicBeast || isAlpha) {
            speakerIsWerewolf = true;
            speakerForm = WerewolvesSnapshot.FORM_BEAST;
            speakerHumanLike = false;
            speakerTransformed = true;
            if (subject != null && transformableClass != null && transformableClass.isInstance(subject)
                    && transformableGetFormMethod != null) {
                try {
                    Object form = transformableGetFormMethod.invoke(subject);
                    String fn = formName(form);
                    if (fn != null && !fn.isBlank() && !WerewolvesSnapshot.FORM_UNKNOWN.equals(fn)) {
                        speakerForm = fn;
                    }
                } catch (Throwable ignored) {
                }
            }
        }

        // Check public Townstead werewolf / beast_form states on MCA villagers cleanly (never < 1.0 latent infection).
        if (speaker instanceof LivingEntity living && !speakerIsWerewolf) {
            if (isPublicStateActive(living, "werewolf", 1.0D)) {
                speakerIsWerewolf = true;
                speakerForm = WerewolvesSnapshot.FORM_HUMAN;
            }
            if (isPublicStateActive(living, "beast_form", 1.0D)) {
                speakerIsWerewolf = true;
                speakerForm = WerewolvesSnapshot.FORM_BEAST;
                speakerHumanLike = false;
                speakerTransformed = true;
            } else if (stateFormsRigMethod != null) {
                try {
                    Object rig = stateFormsRigMethod.invoke(null, speaker);
                    if (rig instanceof String s && s.toLowerCase(Locale.ROOT).contains("werewolf")) {
                        speakerIsWerewolf = true;
                        speakerForm = WerewolvesSnapshot.FORM_BEAST;
                        speakerHumanLike = false;
                        speakerTransformed = true;
                    }
                } catch (Throwable ignored) {
                }
            }
        }

        boolean townsteadCanTalk = speaker == null || Townstead.canTalk(speaker);
        boolean speakerCanTalk = !speakerTransformed && townsteadCanTalk;

        boolean viewerIsWerewolf = false;
        boolean viewerTransformed = false;
        boolean viewerDisguised = false;
        String viewerForm = WerewolvesSnapshot.FORM_NONE;
        if (viewer != null && werewolfPlayerGetOptMethod != null && playerGetFormMethod != null) {
            try {
                Object wp = unwrapResult(werewolfPlayerGetOptMethod.invoke(null, viewer));
                if (wp != null) {
                    viewerIsWerewolf = true;
                    Object form = playerGetFormMethod.invoke(wp);
                    if (form != null) {
                        viewerForm = formName(form);
                        viewerTransformed = formTransformed(form);
                    }
                    if (factionPlayerIsDisguisedMethod != null) {
                        viewerDisguised = Boolean.TRUE.equals(factionPlayerIsDisguisedMethod.invoke(wp));
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        // Only reveal a viewer as a werewolf to NPCs if transformed and not disguised.
        boolean viewerPublicWerewolf = viewerIsWerewolf && viewerTransformed && !viewerDisguised;

        boolean fullMoon = false;
        var level = speaker != null ? speaker.level() : (viewer != null ? viewer.level() : null);
        if (level != null) {
            fullMoon = level.getMoonPhase() == 0 && !level.isDay();
        }

        return new WerewolvesSnapshot(
                true,
                speakerIsWerewolf,
                speakerForm,
                speakerHumanLike,
                speakerTransformed,
                speakerCanTalk,
                isAlpha,
                isTaskMaster,
                viewerIsWerewolf,
                viewerPublicWerewolf,
                viewerForm,
                viewerTransformed,
                fullMoon);
    }

    static boolean isHumanFormWerewolfNpc(Entity entity) {
        ensureProbed();
        Entity subject = unwrapTownsteadWearer(entity);
        if (subject == null) {
            return false;
        }
        if (taskMasterClass != null && taskMasterClass.isInstance(subject)) {
            return false;
        }
        if (alphaWerewolfClass != null && alphaWerewolfClass.isInstance(subject)) {
            return false;
        }
        if (humanWerewolfClass != null && humanWerewolfClass.isInstance(subject)) {
            return true;
        }
        return false;
    }

    private static Entity unwrapTownsteadWearer(Entity entity) {
        if (entity instanceof LivingEntity living && wildCostumeWearerMethod != null) {
            try {
                Object wearer = wildCostumeWearerMethod.invoke(null, living);
                if (wearer instanceof Entity mob) {
                    return mob;
                }
            } catch (Throwable ignored) {
            }
        }
        return entity;
    }

    private static boolean isPublicStateActive(LivingEntity living, String path, double minAmount) {
        if (entityStatesResolveMethod == null || resolvedActiveMethod == null || resolvedAmountMethod == null) {
            return false;
        }
        try {
            var id = net.minecraft.resources.ResourceLocation.tryBuild("townstead_state", path);
            if (id == null) {
                return false;
            }
            Object resolved = entityStatesResolveMethod.invoke(null, living, id);
            if (resolved == null) {
                return false;
            }
            boolean active = Boolean.TRUE.equals(resolvedActiveMethod.invoke(resolved));
            double amount = ((Number) resolvedAmountMethod.invoke(resolved)).doubleValue();
            return active && amount >= minAmount;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static String formName(Object form) {
        if (form == null || formGetNameMethod == null) {
            return WerewolvesSnapshot.FORM_UNKNOWN;
        }
        try {
            Object raw = formGetNameMethod.invoke(form);
            return raw == null ? WerewolvesSnapshot.FORM_UNKNOWN : raw.toString().trim().toLowerCase(Locale.ROOT);
        } catch (Throwable ignored) {
            return WerewolvesSnapshot.FORM_UNKNOWN;
        }
    }

    private static boolean formHumanLike(Object form) {
        if (form == null || formIsHumanLikeMethod == null) {
            return true;
        }
        try {
            return Boolean.TRUE.equals(formIsHumanLikeMethod.invoke(form));
        } catch (Throwable ignored) {
            return true;
        }
    }

    private static boolean formTransformed(Object form) {
        if (form == null || formIsTransformedMethod == null) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(formIsTransformedMethod.invoke(form));
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static Object unwrapResult(Object result) {
        if (result == null) {
            return null;
        }
        if (result instanceof Optional<?> opt) {
            return opt.orElse(null);
        }
        try {
            Method resolve = result.getClass().getMethod("resolve");
            if (Optional.class.isAssignableFrom(resolve.getReturnType())) {
                Object inner = resolve.invoke(result);
                return inner instanceof Optional<?> opt ? opt.orElse(null) : null;
            }
        } catch (NoSuchMethodException ignored) {
            return result;
        } catch (Throwable ignored) {
            return null;
        }
        return result;
    }
}
