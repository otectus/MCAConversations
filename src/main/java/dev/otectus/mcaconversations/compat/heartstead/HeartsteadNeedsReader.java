package dev.otectus.mcaconversations.compat.heartstead;

import dev.otectus.mcaconversations.compat.HeartsteadCapability;
import dev.otectus.mcaconversations.compat.HeartsteadIdentityView;
import dev.otectus.mcaconversations.compat.HeartsteadNeedsView;
import dev.otectus.mcaconversations.compat.HeartsteadScheduleView;
import dev.otectus.mcaconversations.compat.McaCompat;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Modular reader for Heartstead needs, moodlets, base emotions, schedules, activities,
 * tastes, and life skills.
 */
final class HeartsteadNeedsReader {

    private static final String[] NEED_NAMES = {"hunger", "energy", "social", "fun", "comfort"};

    private HeartsteadNeedsReader() {
    }

    static HeartsteadNeedsView readNeeds(Entity villager) {
        if (!HeartsteadHandles.has(HeartsteadCapability.READ_NEEDS)
                || !(villager != null && villager.level() instanceof ServerLevel level)
                || !McaCompat.isMcaVillager(villager)) {
            return HeartsteadNeedsView.EMPTY;
        }
        try {
            float[] raw = (float[]) HeartsteadHandles.H_RUTINA_NECESIDADES.invoke(level, villager);
            float hunger = raw != null && raw.length > 0 ? raw[0] : 80.0F;
            float energy = raw != null && raw.length > 1 ? raw[1] : 85.0F;
            float social = raw != null && raw.length > 2 ? raw[2] : 70.0F;
            float fun = raw != null && raw.length > 3 ? raw[3] : 70.0F;
            float comfort = raw != null && raw.length > 4 ? raw[4] : 80.0F;

            int humor = (int) HeartsteadHandles.H_RUTINA_HUMOR.invoke(level, villager);
            Object emoObj = HeartsteadHandles.H_LIFE_EMOTION.invoke(villager);
            String emotion = emoObj instanceof Enum<?> e
                    ? e.name().toLowerCase(Locale.ROOT)
                    : "neutral";
            boolean positive = emoObj != null && (boolean) HeartsteadHandles.H_EMOTION_POSITIVE.invoke(emoObj);

            float[] arr = {hunger, energy, social, fun, comfort};
            int minIdx = 0;
            for (int i = 1; i < arr.length; i++) {
                if (arr[i] < arr[minIdx]) {
                    minIdx = i;
                }
            }

            List<HeartsteadNeedsView.Moodlet> moodlets = new ArrayList<>();
            Object nObj = HeartsteadHandles.H_RUTINA_OF.invoke(level, villager);
            if (nObj != null && HeartsteadHandles.H_RUTINA_N_ANIMOS.invoke(nObj) instanceof List<?> list) {
                long now = level.getGameTime();
                for (Object item : list) {
                    if (item == null) {
                        continue;
                    }
                    long hasta = (long) HeartsteadHandles.H_ANIMO_HASTA.invoke(item);
                    if (hasta <= now) {
                        continue;
                    }
                    String id = asString(HeartsteadHandles.H_ANIMO_ID.invoke(item));
                    String text = HeartsteadHandles.decode(asString(HeartsteadHandles.H_ANIMO_TEXTO.invoke(item)));
                    String icon = asString(HeartsteadHandles.H_ANIMO_ICONO.invoke(item));
                    int val = (int) HeartsteadHandles.H_ANIMO_VALOR.invoke(item);
                    moodlets.add(new HeartsteadNeedsView.Moodlet(id, text, icon, val, val >= 0));
                }
            }

            boolean townsteadActive = (boolean) HeartsteadHandles.H_TOWNSTEAD_ACTIVO.invoke();
            return new HeartsteadNeedsView(
                    hunger, energy, social, fun, comfort,
                    humor, emotion, positive,
                    NEED_NAMES[minIdx], arr[minIdx],
                    moodlets, townsteadActive, true);
        } catch (Throwable t) {
            HeartsteadHandles.reportOnce("needs", t);
            return HeartsteadNeedsView.EMPTY;
        }
    }

    static HeartsteadScheduleView readSchedule(Entity villager) {
        if (!HeartsteadHandles.has(HeartsteadCapability.READ_SCHEDULE)
                || !(villager != null && villager.level() instanceof ServerLevel level)
                || !McaCompat.isMcaVillager(villager)) {
            return HeartsteadScheduleView.EMPTY;
        }
        try {
            String agenda = asString(HeartsteadHandles.H_RUTINA_AGENDA.invoke(level, villager));
            int hour = (int) HeartsteadHandles.H_RUTINA_HORA.invoke(level);
            String currentSlot = (hour >= 0 && hour < agenda.length()) ? slotName(agenda.charAt(hour)) : "unknown";
            int nextHour = hour >= 0 ? (hour + 1) % 24 : -1;
            String plannedSlot = (nextHour >= 0 && nextHour < agenda.length()) ? slotName(agenda.charAt(nextHour)) : "unknown";

            Object state = HeartsteadHandles.H_LIFE_PEEK.invoke(villager.getUUID());
            Object activity = state == null ? null : HeartsteadHandles.H_STATE_ACTIVITY.invoke(state);
            boolean inActivity = activity != null;
            String activeDesc = "";
            String activeKey = "idle";
            boolean interruptible = true;
            String partnerName = "";
            if (activity != null) {
                activeDesc = HeartsteadHandles.decode(asString(HeartsteadHandles.H_ACTIVITY_DESCRIBE.invoke(activity)));
                activeKey = classifyActivity(activity.getClass().getSimpleName(), activeDesc);
                interruptible = (boolean) HeartsteadHandles.H_ACTIVITY_INTERRUPTIBLE.invoke(activity);
                Object partner = HeartsteadHandles.H_ACTIVITY_PARTNER.invoke(activity);
                if (partner instanceof Entity p) {
                    partnerName = p.getName().getString();
                }
            }
            boolean ordered = activity != null && "GoTo".equals(activity.getClass().getSimpleName());
            boolean townsteadActive = (boolean) HeartsteadHandles.H_TOWNSTEAD_ACTIVO.invoke();
            return new HeartsteadScheduleView(
                    agenda, hour, currentSlot, plannedSlot,
                    activeDesc, activeKey, inActivity, interruptible, partnerName, ordered, townsteadActive, true);
        } catch (Throwable t) {
            HeartsteadHandles.reportOnce("schedule", t);
            return HeartsteadScheduleView.EMPTY;
        }
    }

    static HeartsteadIdentityView readIdentity(Entity villager) {
        if (!HeartsteadHandles.has(HeartsteadCapability.READ_IDENTITY)
                || !(villager != null && villager.level() instanceof ServerLevel level)
                || !McaCompat.isMcaVillager(villager)) {
            return HeartsteadIdentityView.EMPTY;
        }
        try {
            Object profile = HeartsteadHandles.H_TASTES_OF.invoke(villager);
            String fav1 = "";
            String fav2 = "";
            String hate = "";
            if (profile != null) {
                fav1 = enumKey(HeartsteadHandles.H_PROFILE_FAV1.invoke(profile));
                fav2 = enumKey(HeartsteadHandles.H_PROFILE_FAV2.invoke(profile));
                hate = enumKey(HeartsteadHandles.H_PROFILE_HATE.invoke(profile));
            }

            Map<String, Integer> levels = new LinkedHashMap<>();
            Map<String, Integer> xpMap = new LinkedHashMap<>();
            String topId = "";
            int topLv = 0;

            Object skillsObj = HeartsteadHandles.H_SKILLS_OF.invoke(level, villager);
            Object enumVals = HeartsteadHandles.H_SKILL_VALUES.invoke();
            if (skillsObj instanceof int[] xp && enumVals instanceof Enum<?>[] vals) {
                int len = Math.min(xp.length, vals.length);
                for (int i = 0; i < len; i++) {
                    String id = vals[i].name().toLowerCase(Locale.ROOT);
                    int lv = (int) HeartsteadHandles.H_SKILLS_LEVEL_INT.invoke(xp[i]);
                    xpMap.put(id, xp[i]);
                    levels.put(id, lv);
                    if (lv > topLv) {
                        topLv = lv;
                        topId = id;
                    }
                }
            }

            int h = Math.floorMod(villager.getUUID().hashCode(), 3);
            String chronotype = h == 0 ? "early_bird" : (h == 1 ? "night_owl" : "balanced");

            return new HeartsteadIdentityView(fav1, fav2, hate, topId, topLv, levels, xpMap, chronotype, true);
        } catch (Throwable t) {
            HeartsteadHandles.reportOnce("identity", t);
            return HeartsteadIdentityView.EMPTY;
        }
    }

    static boolean isTalkable(Entity entity) {
        if (entity == null || !McaCompat.isMcaVillager(entity)) {
            return false;
        }
        try {
            return (boolean) HeartsteadHandles.H_VIL_CAN_ACT.invoke(entity);
        } catch (Throwable t) {
            return false;
        }
    }

    static boolean isAsleep(Entity entity) {
        if (entity == null || !McaCompat.isMcaVillager(entity)) {
            return false;
        }
        try {
            return (boolean) HeartsteadHandles.H_VIL_ASLEEP.invoke(entity);
        } catch (Throwable t) {
            return false;
        }
    }

    static boolean isBusy(Entity entity) {
        if (entity == null || !McaCompat.isMcaVillager(entity)) {
            return false;
        }
        try {
            return (boolean) HeartsteadHandles.H_VIL_BUSY.invoke(entity);
        } catch (Throwable t) {
            return false;
        }
    }

    private static String slotName(char ch) {
        return switch (ch) {
            case 'd' -> "sleep";
            case 'a' -> "meal";
            case 't' -> "work";
            case 'f' -> "family";
            case 's' -> "social";
            case 'l' -> "leisure";
            default -> "unknown";
        };
    }

    private static String classifyActivity(String simpleName, String desc) {
        String s = (simpleName == null ? "" : simpleName.toLowerCase(Locale.ROOT));
        String d = (desc == null ? "" : desc.toLowerCase(Locale.ROOT));
        if (s.contains("turno")) return "venue_shift";
        if (s.contains("comensal")) return "dining_out";
        if (s.contains("kitchen") || d.contains("cocin")) return "cooking";
        if (s.contains("fish") || d.contains("pesc")) return "fishing";
        if (s.contains("chop") || d.contains("tal") || d.contains("leña")) return "woodcutting";
        if (s.contains("mine") || d.contains("min")) return "mining";
        if (s.contains("eat") || d.contains("com")) return "eating";
        if (s.contains("station") || d.contains("puesto")) return "workstation";
        if (s.contains("encounter")) return "encounter";
        if (s.contains("group")) return "group_chat";
        if (s.contains("stroll") || d.contains("pase")) return "stroll";
        if (s.contains("zoo")) return "zoo_visit";
        if (s.contains("decorate") || d.contains("decor")) return "decorating";
        if (s.contains("adopt") || s.contains("cuddle") || s.contains("care") || d.contains("mascot")) return "pet_care";
        if (s.contains("gift")) return "gift_reaction";
        if (s.contains("goto")) return "traveling";
        return "activity";
    }

    private static String asString(Object o) {
        return o instanceof String s ? s : "";
    }

    private static String enumKey(Object o) {
        return o instanceof Enum<?> e ? e.name().toLowerCase(Locale.ROOT) : "";
    }
}
