package dev.otectus.mcaconversations.compat;

import dev.otectus.mcaconversations.network.TownsteadSpecialActionsS2C;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.lang.reflect.Method;
import java.util.Optional;
import java.util.UUID;

/**
 * Server-side optional inspection of Townstead's villager-specific special flows (Personas, Story
 * offers such as Huntmaster / Resident Vampire / Grieving Thrall, and on-duty Scribe Career Trees)
 * without any static bytecode link to Townstead.
 */
public final class TownsteadSpecialActions {

    private static final String STORY_SERVICE = "com.aetherianartificer.townstead.story.StoryService";
    private static final String STORY_DEF = "com.aetherianartificer.townstead.story.StoryDefinition";
    private static final String CAREER_OPENER = "com.aetherianartificer.townstead.profession.career.CareerTreeOpener";

    private static volatile boolean handlesResolved;
    private static volatile Method storyOfMethod;
    private static volatile Method offerTextsMethod;
    private static volatile Method offerTextsLabelMethod;
    private static volatile Method storyIdMethod;
    private static volatile Method storyLabelMethod;
    private static volatile Method isScribeMethod;
    private static volatile Method isOnDutyMethod;

    private TownsteadSpecialActions() {
    }

    public static Optional<TownsteadSpecialActionsS2C> inspect(ServerPlayer player, Entity villager) {
        if (player == null || villager == null || !Townstead.isLoaded() || !McaCompat.isMcaVillager(villager)) {
            return Optional.empty();
        }
        if (!Townstead.canTalk(villager)) {
            return Optional.empty();
        }
        resolveHandles();

        UUID villagerId = villager.getUUID();
        boolean persona = false;
        try {
            TownsteadPersonaView p = Townstead.persona(villager);
            persona = p.known() && p.persona();
        } catch (Throwable ignored) {
        }

        String storyId = "";
        String storyLabel = "";
        if (Townstead.system(TownsteadSystems.STORIES) && storyOfMethod != null) {
            try {
                Object story = storyOfMethod.invoke(null, player, villager);
                if (story != null) {
                    if (storyIdMethod != null) {
                        Object id = storyIdMethod.invoke(story);
                        if (id != null) {
                            storyId = id.toString();
                        }
                    }
                    if (offerTextsMethod != null && offerTextsLabelMethod != null) {
                        Object offerTexts = offerTextsMethod.invoke(null, player, villager, story);
                        if (offerTexts != null) {
                            Object lbl = offerTextsLabelMethod.invoke(offerTexts);
                            if (lbl instanceof String s && !s.isBlank()) {
                                storyLabel = s;
                            }
                        }
                    }
                    if (storyLabel.isBlank() && storyLabelMethod != null) {
                        Object lbl = storyLabelMethod.invoke(story);
                        if (lbl instanceof String s && !s.isBlank()) {
                            storyLabel = s;
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
        }

        boolean careerTree = false;
        if (Townstead.system(TownsteadSystems.CAREERS) && isScribeMethod != null && isOnDutyMethod != null) {
            try {
                careerTree = Boolean.TRUE.equals(isScribeMethod.invoke(null, villager))
                        && Boolean.TRUE.equals(isOnDutyMethod.invoke(null, villager));
            } catch (Throwable ignored) {
            }
        }

        if (!persona && storyId.isBlank() && storyLabel.isBlank() && !careerTree) {
            return Optional.empty();
        }
        return Optional.of(new TownsteadSpecialActionsS2C(
                villagerId, villager.getId(), persona, storyId, storyLabel, careerTree));
    }

    private static void resolveHandles() {
        if (handlesResolved) {
            return;
        }
        synchronized (TownsteadSpecialActions.class) {
            if (handlesResolved) {
                return;
            }
            ClassLoader loader = TownsteadSpecialActions.class.getClassLoader();
            try {
                Class<?> storySvc = Class.forName(STORY_SERVICE, false, loader);
                Class<?> storyDef = Class.forName(STORY_DEF, false, loader);
                for (Method m : storySvc.getDeclaredMethods()) {
                    if ("storyOf".equals(m.getName()) && m.getParameterCount() == 2) {
                        m.setAccessible(true);
                        storyOfMethod = m;
                    } else if ("offerTexts".equals(m.getName()) && m.getParameterCount() == 3) {
                        m.setAccessible(true);
                        offerTextsMethod = m;
                        Class<?> ot = m.getReturnType();
                        try {
                            Method lbl = ot.getDeclaredMethod("label");
                            lbl.setAccessible(true);
                            offerTextsLabelMethod = lbl;
                        } catch (NoSuchMethodException ignored) {
                        }
                    }
                }
                storyIdMethod = storyDef.getMethod("id");
                storyLabelMethod = storyDef.getMethod("label");
            } catch (Throwable ignored) {
            }
            try {
                Class<?> career = Class.forName(CAREER_OPENER, false, loader);
                for (Method m : career.getDeclaredMethods()) {
                    if ("isScribe".equals(m.getName()) && m.getParameterCount() == 1) {
                        m.setAccessible(true);
                        isScribeMethod = m;
                    } else if ("isOnDuty".equals(m.getName()) && m.getParameterCount() == 1) {
                        m.setAccessible(true);
                        isOnDutyMethod = m;
                    }
                }
            } catch (Throwable ignored) {
            }
            handlesResolved = true;
        }
    }
}
