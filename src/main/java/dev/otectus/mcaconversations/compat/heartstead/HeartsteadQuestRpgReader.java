package dev.otectus.mcaconversations.compat.heartstead;

import dev.otectus.mcaconversations.compat.HeartsteadCapability;
import dev.otectus.mcaconversations.compat.HeartsteadQuestView;
import dev.otectus.mcaconversations.compat.HeartsteadRpgView;
import dev.otectus.mcaconversations.compat.McaCompat;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Modular reader for Heartstead quests/favors (`Misiones`) and RPG combat progression (`Rpg`/`Skills`).
 */
final class HeartsteadQuestRpgReader {

    private HeartsteadQuestRpgReader() {
    }

    static HeartsteadQuestView readQuest(Entity villager, @Nullable ServerPlayer viewer) {
        if (!HeartsteadHandles.has(HeartsteadCapability.READ_QUESTS)
                || !(villager != null && villager.level() instanceof ServerLevel level)
                || !McaCompat.isMcaVillager(villager)) {
            return HeartsteadQuestView.EMPTY;
        }
        try {
            Object datos = HeartsteadHandles.H_MISIONES_DATOS.invoke(level);
            if (datos == null) {
                return HeartsteadQuestView.EMPTY;
            }
            Map<?, ?> ofertas = HeartsteadHandles.H_MDATOS_OFERTAS.invoke(datos) instanceof Map<?, ?> m ? m : Map.of();
            Map<?, ?> activasMap = HeartsteadHandles.H_MDATOS_ACTIVAS.invoke(datos) instanceof Map<?, ?> m ? m : Map.of();
            Map<?, ?> hechasMap = HeartsteadHandles.H_MDATOS_HECHAS.invoke(datos) instanceof Map<?, ?> m ? m : Map.of();

            UUID vUuid = villager.getUUID();
            int playerActiveCount = 0;
            int playerCompletedCount = 0;
            Object selected = null;
            String state = "none";

            if (viewer != null) {
                Object completedObj = hechasMap.get(viewer.getUUID());
                if (completedObj instanceof Integer c) {
                    playerCompletedCount = c;
                }
                List<?> activeList = activasMap.get(viewer.getUUID()) instanceof List<?> l ? l : List.of();
                playerActiveCount = activeList.size();
                for (Object m : activeList) {
                    if (m == null) {
                        continue;
                    }
                    Object entregaA = HeartsteadHandles.H_MISIONES_ENTREGA_A.invoke(m);
                    boolean isTurnIn = vUuid.equals(entregaA) && (boolean) HeartsteadHandles.H_MISIONES_LISTA.invoke(viewer, m);
                    if (isTurnIn) {
                        selected = m;
                        state = "ready";
                        break;
                    }
                }
                if (selected == null) {
                    for (Object m : activeList) {
                        if (m == null) {
                            continue;
                        }
                        Object dador = HeartsteadHandles.H_MISION_DADOR.invoke(m);
                        Object destino = HeartsteadHandles.H_MISION_DESTINO.invoke(m);
                        if (vUuid.equals(dador) || vUuid.equals(destino)) {
                            selected = m;
                            state = "active";
                            break;
                        }
                    }
                }
            }

            if (selected == null && ofertas.containsKey(vUuid)) {
                Object offer = ofertas.get(vUuid);
                if (offer != null) {
                    selected = offer;
                    state = "offer";
                }
            }

            if (selected == null) {
                return new HeartsteadQuestView(
                        "none", "", -1, "none", "", "",
                        0, 0, 0, 0, "", 0, 0, 0, "", "", 0,
                        playerActiveCount, playerCompletedCount, true);
            }

            String id = asString(HeartsteadHandles.H_MISION_ID.invoke(selected));
            int tipo = (int) HeartsteadHandles.H_MISION_TIPO.invoke(selected);
            int targetCount = (int) HeartsteadHandles.H_MISION_CANT.invoke(selected);
            int diff = (int) HeartsteadHandles.H_MISION_DIFF.invoke(selected);
            int emeralds = (int) HeartsteadHandles.H_MISION_EMER.invoke(selected);
            int xp = (int) HeartsteadHandles.H_MISION_XP.invoke(selected);
            int hearts = (int) HeartsteadHandles.H_MISION_HEARTS.invoke(selected);
            String bonus = asString(HeartsteadHandles.H_MISION_PREMIO.invoke(selected));
            int bonusCount = (int) HeartsteadHandles.H_MISION_PREMIO_CANT.invoke(selected);
            String giverName = asString(HeartsteadHandles.H_MISION_DADOR_N.invoke(selected));
            String targetName = asString(HeartsteadHandles.H_MISION_DESTINO_N.invoke(selected));
            long vence = (long) HeartsteadHandles.H_MISION_VENCE.invoke(selected);
            int daysLeft = vence == Long.MAX_VALUE ? -1
                    : (int) Math.max(0L, (vence - level.getGameTime()) / 24000L);

            String title = HeartsteadHandles.decode(asString(HeartsteadHandles.H_MISIONES_TITULO.invoke(selected)));
            String objective = HeartsteadHandles.decode(asString(HeartsteadHandles.H_MISIONES_OBJETIVO.invoke(selected)));
            int progress = viewer == null || "offer".equals(state) ? 0
                    : Math.min(targetCount, (int) HeartsteadHandles.H_MISIONES_TIENE.invoke(viewer, selected));

            return new HeartsteadQuestView(
                    state, id, tipo, HeartsteadQuestView.kindKeyOf(tipo),
                    title, objective, progress, targetCount, diff,
                    emeralds, bonus, bonusCount, xp, hearts,
                    giverName, targetName, daysLeft,
                    playerActiveCount, playerCompletedCount, true);
        } catch (Throwable t) {
            HeartsteadHandles.reportOnce("quest", t);
            return HeartsteadQuestView.EMPTY;
        }
    }

    static HeartsteadRpgView readRpg(Entity villager) {
        if (!HeartsteadHandles.has(HeartsteadCapability.READ_RPG)
                || !(villager != null && villager.level() instanceof ServerLevel level)
                || !McaCompat.isMcaVillager(villager)) {
            return HeartsteadRpgView.EMPTY;
        }
        try {
            Object d = HeartsteadHandles.H_RPG_PEEK.invoke(level, villager);
            Object clsObj = HeartsteadHandles.H_RPG_CLASE.invoke(villager, d);
            String cls = asString(clsObj).toLowerCase(Locale.ROOT);
            boolean combatant = !cls.isBlank();
            if (!combatant && d == null) {
                return new HeartsteadRpgView(false, "", 0, 0, 0, false, "", List.of(), true);
            }
            int levelVal = d == null ? 1 : (int) HeartsteadHandles.H_RPGD_LEVEL.invoke(d);
            int xpVal = d == null ? 0 : (int) HeartsteadHandles.H_RPGD_XP.invoke(d);
            boolean soldier = d != null && (boolean) HeartsteadHandles.H_RPGD_SOLDIER.invoke(d);
            String order = d == null ? "" : asString(HeartsteadHandles.H_RPGD_ORDER.invoke(d)).toLowerCase(Locale.ROOT);
            List<String> nodes = new ArrayList<>();
            int spent = 0;
            if (d != null && HeartsteadHandles.H_RPGD_NODES.invoke(d) instanceof Collection<?> col) {
                for (Object n : col) {
                    if (n instanceof String s && !s.isBlank()) {
                        nodes.add(s);
                    }
                }
                spent = (int) HeartsteadHandles.H_RPGSKILLS_SPENT.invoke(col);
            }
            int pointsFor = (int) HeartsteadHandles.H_RPGSKILLS_POINTS_FOR.invoke(levelVal);
            int unspent = Math.max(0, pointsFor - spent);
            return new HeartsteadRpgView(combatant, cls, levelVal, xpVal, unspent, soldier, order, nodes, true);
        } catch (Throwable t) {
            HeartsteadHandles.reportOnce("rpg", t);
            return HeartsteadRpgView.EMPTY;
        }
    }

    private static String asString(Object o) {
        return o instanceof String s ? s : "";
    }
}
