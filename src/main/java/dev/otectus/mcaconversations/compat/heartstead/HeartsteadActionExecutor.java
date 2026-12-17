package dev.otectus.mcaconversations.compat.heartstead;

import dev.otectus.mcaconversations.compat.HeartsteadCapability;
import dev.otectus.mcaconversations.compat.McaCompat;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Locale;

/**
 * Validated server-side mutation executor delegating strictly to Heartstead's own authoritative
 * methods so cooldowns, rank gates, inventory consumption, and rewards cannot be bypassed.
 */
final class HeartsteadActionExecutor {

    private HeartsteadActionExecutor() {
    }

    static boolean applyMoodlet(Entity villager, String id, int value, float hours, String icon, String text) {
        if (!HeartsteadHandles.has(HeartsteadCapability.WRITE_MOOD_AND_REACTIONS)
                || villager == null || !McaCompat.isMcaVillager(villager)
                || !(villager.level() instanceof ServerLevel)) {
            return false;
        }
        try {
            String safeText = text == null ? "" : (String) HeartsteadHandles.H_L_F.invoke(text, new Object[0]);
            HeartsteadHandles.H_RUTINA_ANIMO.invoke(villager, id, value, hours, icon, safeText);
            return true;
        } catch (Throwable t) {
            HeartsteadHandles.reportOnce("applyMoodlet", t);
            return false;
        }
    }

    static boolean triggerEmoteAndGesture(
            Entity villager, String emotionName, int emotionTicks, String gestureName, @Nullable Entity target) {
        if (!HeartsteadHandles.has(HeartsteadCapability.WRITE_MOOD_AND_REACTIONS)
                || villager == null || !McaCompat.isMcaVillager(villager)) {
            return false;
        }
        try {
            boolean did = false;
            if (emotionName != null && !emotionName.isBlank()) {
                Object emo = HeartsteadHandles.H_EMOTION_VALUE_OF.invoke(emotionName.trim().toUpperCase(Locale.ROOT));
                if (emo != null) {
                    HeartsteadHandles.H_LIFE_EMOTE.invoke(villager, emo, Math.max(20, Math.min(600, emotionTicks)));
                    did = true;
                }
            }
            if (gestureName != null && !gestureName.isBlank()) {
                Object gest = HeartsteadHandles.H_GESTURE_VALUE_OF.invoke(gestureName.trim().toUpperCase(Locale.ROOT));
                if (gest != null) {
                    HeartsteadHandles.H_LIFE_GESTURE.invoke(villager, gest, target);
                    did = true;
                }
            }
            return did;
        } catch (Throwable t) {
            HeartsteadHandles.reportOnce("triggerEmoteAndGesture", t);
            return false;
        }
    }

    static boolean sayInBubble(Entity villager, String text, int ticks, int colorRgb) {
        if (!HeartsteadHandles.has(HeartsteadCapability.WRITE_MOOD_AND_REACTIONS)
                || villager == null || text == null || text.isBlank()) {
            return false;
        }
        try {
            HeartsteadHandles.H_LIFE_SAY.invoke(villager, text, Math.max(20, Math.min(200, ticks)), colorRgb);
            return true;
        } catch (Throwable t) {
            HeartsteadHandles.reportOnce("sayInBubble", t);
            return false;
        }
    }

    static boolean triggerPairGesture(Entity a, Entity b, String gestureName, int ticks) {
        if (!HeartsteadHandles.has(HeartsteadCapability.WRITE_MOOD_AND_REACTIONS)
                || a == null || b == null || gestureName == null || gestureName.isBlank()) {
            return false;
        }
        try {
            Object gest = HeartsteadHandles.H_GESTURE_VALUE_OF.invoke(gestureName.trim().toUpperCase(Locale.ROOT));
            if (gest == null) {
                return false;
            }
            HeartsteadHandles.H_COUPLE_TOGETHER.invoke(a, b, gest, Math.max(20, Math.min(200, ticks)));
            return true;
        } catch (Throwable t) {
            HeartsteadHandles.reportOnce("triggerPairGesture", t);
            return false;
        }
    }

    static boolean runSocialAction(ServerPlayer player, Entity villager, String actionId) {
        if (!HeartsteadHandles.has(HeartsteadCapability.WRITE_SOCIAL_ACTIONS)
                || player == null || villager == null || actionId == null || actionId.isBlank()
                || !McaCompat.isMcaVillager(villager)) {
            return false;
        }
        try {
            HeartsteadHandles.H_ACTIONS_RUN.invoke(player, villager.getId(), actionId.trim());
            return true;
        } catch (Throwable t) {
            HeartsteadHandles.reportOnce("runSocialAction", t);
            return false;
        }
    }

    static boolean runDialogueReply(ServerPlayer player, Entity villager, String topic, String choiceId) {
        if (!HeartsteadHandles.has(HeartsteadCapability.WRITE_SOCIAL_ACTIONS)
                || player == null || villager == null || topic == null || choiceId == null) {
            return false;
        }
        try {
            HeartsteadHandles.H_REPLIES_ANSWER.invoke(player,
                    List.of(String.valueOf(villager.getId()), topic, choiceId));
            return true;
        } catch (Throwable t) {
            HeartsteadHandles.reportOnce("runDialogueReply", t);
            return false;
        }
    }

    static boolean questCommand(ServerPlayer player, Entity villager, String kind, String questId) {
        if (!HeartsteadHandles.has(HeartsteadCapability.WRITE_QUESTS)
                || player == null || villager == null || kind == null || kind.isBlank()) {
            return false;
        }
        try {
            List<String> args = switch (kind) {
                case "mision_abandonar" -> List.of(questId == null ? "" : questId);
                case "mision_aceptar", "mision_entregar" ->
                        List.of(String.valueOf(villager.getId()), questId == null ? "" : questId);
                case "mision_ver" -> List.of(String.valueOf(villager.getId()));
                default -> List.of();
            };
            if (args.isEmpty()) {
                return false;
            }
            HeartsteadHandles.H_MISIONES_COMMAND.invoke(player, kind, args);
            return true;
        } catch (Throwable t) {
            HeartsteadHandles.reportOnce("questCommand", t);
            return false;
        }
    }

    static boolean pauseForActivity(Entity villager, boolean stopCurrentActivity) {
        if (!HeartsteadHandles.has(HeartsteadCapability.WRITE_ACTIVITY_CONTROL)
                || villager == null || !(villager.level() instanceof ServerLevel level)
                || !McaCompat.isMcaVillager(villager)) {
            return false;
        }
        try {
            if (stopCurrentActivity) {
                HeartsteadHandles.H_DIRECTOR_STOP.invoke(level, villager);
            }
            return true;
        } catch (Throwable t) {
            HeartsteadHandles.reportOnce("pauseForActivity", t);
            return false;
        }
    }

    static boolean startDineOut(Entity villager, @Nullable Entity partner) {
        if (!HeartsteadHandles.has(HeartsteadCapability.WRITE_ACTIVITY_CONTROL)
                || villager == null || !(villager.level() instanceof ServerLevel level)
                || !McaCompat.isMcaVillager(villager)) {
            return false;
        }
        try {
            Object act = HeartsteadHandles.H_LOCALES_SALIR_FORCED.invoke(
                    level, villager, level.getRandom(), level.getGameTime(), true);
            if (act == null) {
                return false;
            }
            HeartsteadHandles.H_DIRECTOR_STOP.invoke(level, villager);
            HeartsteadHandles.H_DIRECTOR_ORDEN.invoke(level, act);
            return true;
        } catch (Throwable t) {
            HeartsteadHandles.reportOnce("startDineOut", t);
            return false;
        }
    }

    static boolean startZooVisit(Entity villager) {
        if (!HeartsteadHandles.has(HeartsteadCapability.WRITE_ACTIVITY_CONTROL)
                || villager == null || !(villager.level() instanceof ServerLevel level)
                || !McaCompat.isMcaVillager(villager)) {
            return false;
        }
        try {
            Object stateObj = HeartsteadHandles.H_ZOO_STATE.invoke();
            if (!(stateObj instanceof java.util.Map<?, ?> stateMap) || stateMap.isEmpty()) {
                return false;
            }
            BlockPos bestPanel = null;
            BlockPos bestSpot = null;
            int bestScore = 0;
            String bestBiome = "";
            for (java.util.Map.Entry<?, ?> entry : stateMap.entrySet()) {
                if (!(entry.getKey() instanceof Long panelLong) || entry.getValue() == null) {
                    continue;
                }
                Object viewsObj = HeartsteadHandles.H_ZRECINTO_VIEWS.invoke(entry.getValue());
                if (!(viewsObj instanceof List<?> views) || views.isEmpty()) {
                    continue;
                }
                int sc = (int) HeartsteadHandles.H_ZRECINTO_SCORE.invoke(entry.getValue());
                if (sc >= bestScore && views.get(0) instanceof BlockPos spot) {
                    bestScore = sc;
                    bestPanel = BlockPos.of(panelLong);
                    bestSpot = spot;
                    Object bio = HeartsteadHandles.H_ZRECINTO_BIOMA.invoke(entry.getValue());
                    bestBiome = bio instanceof String s ? s : "";
                }
            }
            if (bestPanel == null || bestSpot == null) {
                return false;
            }
            Object visit = HeartsteadHandles.H_ZOOVISIT_CTOR.invoke(
                    villager, bestPanel, bestSpot, bestScore, bestBiome);
            if (visit == null) {
                return false;
            }
            HeartsteadHandles.H_DIRECTOR_STOP.invoke(level, villager);
            HeartsteadHandles.H_DIRECTOR_ORDEN.invoke(level, visit);
            return true;
        } catch (Throwable t) {
            HeartsteadHandles.reportOnce("startZooVisit", t);
            return false;
        }
    }

    static boolean startFishing(Entity villager) {
        if (!HeartsteadHandles.has(HeartsteadCapability.WRITE_ACTIVITY_CONTROL)
                || villager == null || !(villager.level() instanceof ServerLevel level)
                || !McaCompat.isMcaVillager(villager)) {
            return false;
        }
        try {
            Object act = HeartsteadHandles.H_JOBS_FISH.invoke(level, villager);
            if (act == null) {
                return false;
            }
            HeartsteadHandles.H_DIRECTOR_STOP.invoke(level, villager);
            HeartsteadHandles.H_DIRECTOR_ORDEN.invoke(level, act);
            return true;
        } catch (Throwable t) {
            HeartsteadHandles.reportOnce("startFishing", t);
            return false;
        }
    }

    static boolean startStroll(Entity villager) {
        if (!HeartsteadHandles.has(HeartsteadCapability.WRITE_ACTIVITY_CONTROL)
                || villager == null || !(villager.level() instanceof ServerLevel level)
                || !McaCompat.isMcaVillager(villager)) {
            return false;
        }
        try {
            Object act = HeartsteadHandles.H_STROLL_OF.invoke(level, villager, level.getRandom());
            if (act == null) {
                return false;
            }
            HeartsteadHandles.H_DIRECTOR_STOP.invoke(level, villager);
            HeartsteadHandles.H_DIRECTOR_ORDEN.invoke(level, act);
            return true;
        } catch (Throwable t) {
            HeartsteadHandles.reportOnce("startStroll", t);
            return false;
        }
    }

    static boolean startPetCare(Entity villager) {
        if (!HeartsteadHandles.has(HeartsteadCapability.WRITE_ACTIVITY_CONTROL)
                || villager == null || !(villager.level() instanceof ServerLevel level)
                || !McaCompat.isMcaVillager(villager)) {
            return false;
        }
        try {
            Object act = HeartsteadHandles.H_HOME_CUDDLE.invoke(level, villager);
            if (act == null) {
                act = HeartsteadHandles.H_HOME_CARE.invoke(level, villager);
            }
            if (act == null) {
                return false;
            }
            HeartsteadHandles.H_DIRECTOR_STOP.invoke(level, villager);
            HeartsteadHandles.H_DIRECTOR_ORDEN.invoke(level, act);
            return true;
        } catch (Throwable t) {
            HeartsteadHandles.reportOnce("startPetCare", t);
            return false;
        }
    }

    static boolean walkTo(Entity villager, BlockPos targetPos, int maxTicks) {
        if (!HeartsteadHandles.has(HeartsteadCapability.WRITE_ACTIVITY_CONTROL)
                || villager == null || targetPos == null || !(villager.level() instanceof ServerLevel level)
                || !McaCompat.isMcaVillager(villager)) {
            return false;
        }
        try {
            String desc = (String) HeartsteadHandles.H_L_F.invoke("acompañando", new Object[0]);
            Object goTo = HeartsteadHandles.H_CMDS_GOTO_CTOR.invoke(
                    villager, targetPos, Math.max(100, Math.min(2400, maxTicks)), desc);
            if (goTo == null) {
                return false;
            }
            HeartsteadHandles.H_DIRECTOR_STOP.invoke(level, villager);
            HeartsteadHandles.H_DIRECTOR_ORDEN.invoke(level, goTo);
            return true;
        } catch (Throwable t) {
            HeartsteadHandles.reportOnce("walkTo", t);
            return false;
        }
    }

    static boolean startNpcEncounter(Entity a, Entity b, String encounterKind) {
        if (!HeartsteadHandles.has(HeartsteadCapability.WRITE_ACTIVITY_CONTROL)
                || a == null || b == null || a == b || encounterKind == null
                || !(a.level() instanceof ServerLevel level)
                || !McaCompat.isMcaVillager(a) || !McaCompat.isMcaVillager(b)) {
            return false;
        }
        try {
            Object kind = HeartsteadHandles.H_ENCOUNTER_KIND_VALUE_OF.invoke(
                    encounterKind.trim().toUpperCase(Locale.ROOT));
            if (kind == null) {
                return false;
            }
            Object enc = HeartsteadHandles.H_ENCOUNTER_CTOR.invoke(a, b, kind);
            if (enc == null) {
                return false;
            }
            HeartsteadHandles.H_DIRECTOR_STOP.invoke(level, a);
            HeartsteadHandles.H_DIRECTOR_STOP.invoke(level, b);
            HeartsteadHandles.H_DIRECTOR_ORDEN.invoke(level, enc);
            return true;
        } catch (Throwable t) {
            HeartsteadHandles.reportOnce("startNpcEncounter", t);
            return false;
        }
    }
}
