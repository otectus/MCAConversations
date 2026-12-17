package dev.otectus.mcaconversations.compat.heartstead;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.compat.HeartsteadCapability;
import dev.otectus.mcaconversations.compat.HeartsteadSettingsView;

import javax.annotation.Nullable;
import java.lang.invoke.MethodHandle;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Low-level static MethodHandle holder for Heartstead ({@code pueblovivo}).
 * Zero Heartstead objects or types escape {@code compat.heartstead}.
 */
final class HeartsteadHandles {

    private static final HeartsteadBinding.Resolution R = resolveQuietly();
    private static final Map<String, String> REPORTED = new ConcurrentHashMap<>();

    static final MethodHandle H_API_EMOTION = R.handle(HeartsteadBinding.API_EMOTION);
    static final MethodHandle H_API_GOSSIP = R.handle(HeartsteadBinding.API_GOSSIP);
    static final MethodHandle H_API_DESCRIBE = R.handle(HeartsteadBinding.API_DESCRIBE);
    static final MethodHandle H_L_STR = R.handle(HeartsteadBinding.L_STR);
    static final MethodHandle H_L_ES = R.handle(HeartsteadBinding.L_ES);
    static final MethodHandle H_L_F = R.handle(HeartsteadBinding.L_F);

    static final MethodHandle H_VIL_CAN_ACT = R.handle(HeartsteadBinding.VIL_CAN_ACT);
    static final MethodHandle H_VIL_ASLEEP = R.handle(HeartsteadBinding.VIL_ASLEEP);
    static final MethodHandle H_VIL_BUSY = R.handle(HeartsteadBinding.VIL_BUSY);
    static final MethodHandle H_VIL_ADULT = R.handle(HeartsteadBinding.VIL_ADULT);

    static final MethodHandle H_LIFE_PEEK = R.handle(HeartsteadBinding.LIFE_PEEK);
    static final MethodHandle H_LIFE_EMOTION = R.handle(HeartsteadBinding.LIFE_EMOTION);
    static final MethodHandle H_LIFE_IN_ACTIVITY = R.handle(HeartsteadBinding.LIFE_IN_ACTIVITY);
    static final MethodHandle H_LIFE_DAY = R.handle(HeartsteadBinding.LIFE_DAY);
    static final MethodHandle H_LIFE_SOCIAL = R.handle(HeartsteadBinding.LIFE_SOCIAL);
    static final MethodHandle H_STATE_ACTIVITY = R.handle(HeartsteadBinding.STATE_ACTIVITY);
    static final MethodHandle H_EMOTION_VALUE_OF = R.handle(HeartsteadBinding.EMOTION_VALUE_OF);
    static final MethodHandle H_EMOTION_LABEL = R.handle(HeartsteadBinding.EMOTION_LABEL);
    static final MethodHandle H_EMOTION_POSITIVE = R.handle(HeartsteadBinding.EMOTION_POSITIVE);
    static final MethodHandle H_GESTURE_VALUE_OF = R.handle(HeartsteadBinding.GESTURE_VALUE_OF);

    static final MethodHandle H_RUTINA_NECESIDADES = R.handle(HeartsteadBinding.RUTINA_NECESIDADES);
    static final MethodHandle H_RUTINA_HUMOR = R.handle(HeartsteadBinding.RUTINA_HUMOR);
    static final MethodHandle H_RUTINA_OF = R.handle(HeartsteadBinding.RUTINA_OF);
    static final MethodHandle H_RUTINA_N_ANIMOS = R.handle(HeartsteadBinding.RUTINA_N_ANIMOS);
    static final MethodHandle H_ANIMO_ID = R.handle(HeartsteadBinding.ANIMO_ID);
    static final MethodHandle H_ANIMO_TEXTO = R.handle(HeartsteadBinding.ANIMO_TEXTO);
    static final MethodHandle H_ANIMO_ICONO = R.handle(HeartsteadBinding.ANIMO_ICONO);
    static final MethodHandle H_ANIMO_VALOR = R.handle(HeartsteadBinding.ANIMO_VALOR);
    static final MethodHandle H_ANIMO_HASTA = R.handle(HeartsteadBinding.ANIMO_HASTA);
    static final MethodHandle H_TOWNSTEAD_ACTIVO = R.handle(HeartsteadBinding.TOWNSTEAD_ACTIVO);

    static final MethodHandle H_RUTINA_AGENDA = R.handle(HeartsteadBinding.RUTINA_AGENDA);
    static final MethodHandle H_RUTINA_HORA = R.handle(HeartsteadBinding.RUTINA_HORA);
    static final MethodHandle H_ACTIVITY_DESCRIBE = R.handle(HeartsteadBinding.ACTIVITY_DESCRIBE);
    static final MethodHandle H_ACTIVITY_INTERRUPTIBLE = R.handle(HeartsteadBinding.ACTIVITY_INTERRUPTIBLE);
    static final MethodHandle H_ACTIVITY_PARTNER = R.handle(HeartsteadBinding.ACTIVITY_PARTNER);

    static final MethodHandle H_TASTES_OF = R.handle(HeartsteadBinding.TASTES_OF);
    static final MethodHandle H_PROFILE_FAV1 = R.handle(HeartsteadBinding.PROFILE_FAV1);
    static final MethodHandle H_PROFILE_FAV2 = R.handle(HeartsteadBinding.PROFILE_FAV2);
    static final MethodHandle H_PROFILE_HATE = R.handle(HeartsteadBinding.PROFILE_HATE);
    static final MethodHandle H_SKILLS_OF = R.handle(HeartsteadBinding.SKILLS_OF);
    static final MethodHandle H_SKILLS_LEVEL_INT = R.handle(HeartsteadBinding.SKILLS_LEVEL_INT);
    static final MethodHandle H_SKILL_VALUES = R.handle(HeartsteadBinding.SKILL_VALUES);

    static final MethodHandle H_SOCIAL_PEEK_MIND = R.handle(HeartsteadBinding.SOCIAL_PEEK_MIND);
    static final MethodHandle H_SOCIAL_PEEK_BOND = R.handle(HeartsteadBinding.SOCIAL_PEEK_BOND);
    static final MethodHandle H_SOCIAL_ALL = R.handle(HeartsteadBinding.SOCIAL_ALL);
    static final MethodHandle H_SOCIAL_HAS = R.handle(HeartsteadBinding.SOCIAL_HAS);
    static final MethodHandle H_SOCIAL_OTHER = R.handle(HeartsteadBinding.SOCIAL_OTHER);
    static final MethodHandle H_MIND_REQUEST = R.handle(HeartsteadBinding.MIND_REQUEST);
    static final MethodHandle H_MIND_REQUEST_UNTIL = R.handle(HeartsteadBinding.MIND_REQUEST_UNTIL);
    static final MethodHandle H_MIND_FLOWERS = R.handle(HeartsteadBinding.MIND_FLOWERS);
    static final MethodHandle H_MIND_MEMORIES = R.handle(HeartsteadBinding.MIND_MEMORIES);
    static final MethodHandle H_BOND_AFFINITY = R.handle(HeartsteadBinding.BOND_AFFINITY);
    static final MethodHandle H_BOND_FAMILIARITY = R.handle(HeartsteadBinding.BOND_FAMILIARITY);
    static final MethodHandle H_BOND_DATING = R.handle(HeartsteadBinding.BOND_DATING);
    static final MethodHandle H_BOND_FIGHTS = R.handle(HeartsteadBinding.BOND_FIGHTS);
    static final MethodHandle H_BOND_LAST_FIGHT = R.handle(HeartsteadBinding.BOND_LAST_FIGHT);
    static final MethodHandle H_RELATIONS_CLASSIFY = R.handle(HeartsteadBinding.RELATIONS_CLASSIFY);
    static final MethodHandle H_RELATIONS_CRUSH_ON = R.handle(HeartsteadBinding.RELATIONS_CRUSH_ON);
    static final MethodHandle H_REL_LABEL = R.handle(HeartsteadBinding.REL_LABEL);
    static final MethodHandle H_REL_COLOR = R.handle(HeartsteadBinding.REL_COLOR);
    static final MethodHandle H_REL_ROMANTIC = R.handle(HeartsteadBinding.REL_ROMANTIC);
    static final MethodHandle H_REL_FRIENDLY = R.handle(HeartsteadBinding.REL_FRIENDLY);
    static final MethodHandle H_REL_HOSTILE = R.handle(HeartsteadBinding.REL_HOSTILE);

    static final MethodHandle H_AJUSTES_VIDA_PROPIA = R.handle(HeartsteadBinding.AJUSTES_VIDA_PROPIA);
    static final MethodHandle H_AJUSTES_FRECUENCIA = R.handle(HeartsteadBinding.AJUSTES_FRECUENCIA);
    static final MethodHandle H_AJUSTES_NECESIDADES = R.handle(HeartsteadBinding.AJUSTES_NECESIDADES);
    static final MethodHandle H_AJUSTES_REACCIONES = R.handle(HeartsteadBinding.AJUSTES_REACCIONES);
    static final MethodHandle H_AJUSTES_MISIONES = R.handle(HeartsteadBinding.AJUSTES_MISIONES);
    static final MethodHandle H_AJUSTES_LOCALES = R.handle(HeartsteadBinding.AJUSTES_LOCALES);
    static final MethodHandle H_AJUSTES_NACIONES = R.handle(HeartsteadBinding.AJUSTES_NACIONES);
    static final MethodHandle H_AJUSTES_MASCOTAS = R.handle(HeartsteadBinding.AJUSTES_MASCOTAS);
    static final MethodHandle H_AJUSTES_ZOO = R.handle(HeartsteadBinding.AJUSTES_ZOO);
    static final MethodHandle H_AJUSTES_RPG = R.handle(HeartsteadBinding.AJUSTES_RPG);
    static final MethodHandle H_OP_ON = R.handle(HeartsteadBinding.OP_ON);
    static final MethodHandle H_OP_NUM = R.handle(HeartsteadBinding.OP_NUM);

    static final MethodHandle H_LOCALES_SAVED = R.handle(HeartsteadBinding.LOCALES_SAVED);
    static final MethodHandle H_LOCALES_DE_CHEF = R.handle(HeartsteadBinding.LOCALES_DE_CHEF);
    static final MethodHandle H_LOCALES_EN_HORA = R.handle(HeartsteadBinding.LOCALES_EN_HORA);
    static final MethodHandle H_LOCALES_MEDIR = R.handle(HeartsteadBinding.LOCALES_MEDIR);
    static final MethodHandle H_LOCALES_TIPOS = R.handle(HeartsteadBinding.LOCALES_TIPOS);
    static final MethodHandle H_LSAVED_LOCALES = R.handle(HeartsteadBinding.LSAVED_LOCALES);
    static final MethodHandle H_LSAVED_MEMORIA = R.handle(HeartsteadBinding.LSAVED_MEMORIA);
    static final MethodHandle H_LOCAL_POS = R.handle(HeartsteadBinding.LOCAL_POS);
    static final MethodHandle H_LOCAL_NOMBRE = R.handle(HeartsteadBinding.LOCAL_NOMBRE);
    static final MethodHandle H_LOCAL_TIPO = R.handle(HeartsteadBinding.LOCAL_TIPO);
    static final MethodHandle H_LOCAL_RESENAS = R.handle(HeartsteadBinding.LOCAL_RESENAS);

    static final MethodHandle H_HOME_PET_OF = R.handle(HeartsteadBinding.HOME_PET_OF);
    static final MethodHandle H_PETS_KIND = R.handle(HeartsteadBinding.PETS_KIND);
    static final MethodHandle H_PETS_TRICKS = R.handle(HeartsteadBinding.PETS_TRICKS);
    static final MethodHandle H_PETS_TRICK_LABEL = R.handle(HeartsteadBinding.PETS_TRICK_LABEL);
    static final MethodHandle H_PETS_PRACTICE = R.handle(HeartsteadBinding.PETS_PRACTICE);
    static final MethodHandle H_PETLIFE_TRAIT = R.handle(HeartsteadBinding.PETLIFE_TRAIT);
    static final MethodHandle H_PETLIFE_LOVE = R.handle(HeartsteadBinding.PETLIFE_LOVE);
    static final MethodHandle H_ZOO_SAVED = R.handle(HeartsteadBinding.ZOO_SAVED);
    static final MethodHandle H_ZOO_STATE = R.handle(HeartsteadBinding.ZOO_STATE);
    static final MethodHandle H_ZSAVED_PANELS = R.handle(HeartsteadBinding.ZSAVED_PANELS);
    static final MethodHandle H_ZSAVED_MEJOR = R.handle(HeartsteadBinding.ZSAVED_MEJOR);
    static final MethodHandle H_ZSAVED_DONADO_HOY = R.handle(HeartsteadBinding.ZSAVED_DONADO_HOY);
    static final MethodHandle H_ZRECINTO_SCORE = R.handle(HeartsteadBinding.ZRECINTO_SCORE);
    static final MethodHandle H_ZRECINTO_VIEWS = R.handle(HeartsteadBinding.ZRECINTO_VIEWS);
    static final MethodHandle H_ZRECINTO_BIOMA = R.handle(HeartsteadBinding.ZRECINTO_BIOMA);

    static final MethodHandle H_HOME_HOUSE = R.handle(HeartsteadBinding.HOME_HOUSE);
    static final MethodHandle H_HOUSE_STATS = R.handle(HeartsteadBinding.HOUSE_STATS);
    static final MethodHandle H_HSTATS_LEVEL = R.handle(HeartsteadBinding.HSTATS_LEVEL);
    static final MethodHandle H_HSTATS_HAPPY = R.handle(HeartsteadBinding.HSTATS_HAPPY);
    static final MethodHandle H_HSTATS_FOOD = R.handle(HeartsteadBinding.HSTATS_FOOD);
    static final MethodHandle H_HSTATS_BEDS = R.handle(HeartsteadBinding.HSTATS_BEDS);
    static final MethodHandle H_HSTATS_KIND = R.handle(HeartsteadBinding.HSTATS_KIND);
    static final MethodHandle H_HSTATS_TIP = R.handle(HeartsteadBinding.HSTATS_TIP);
    static final MethodHandle H_PERKS_DESCRIBE = R.handle(HeartsteadBinding.PERKS_DESCRIBE);
    static final MethodHandle H_NATION_TIER = R.handle(HeartsteadBinding.NATION_TIER);
    static final MethodHandle H_NATION_BUILDINGS = R.handle(HeartsteadBinding.NATION_BUILDINGS);
    static final MethodHandle H_TIER_TITLE = R.handle(HeartsteadBinding.TIER_TITLE);
    static final MethodHandle H_TIER_STARS = R.handle(HeartsteadBinding.TIER_STARS);
    static final MethodHandle H_TIER_MISSING = R.handle(HeartsteadBinding.TIER_MISSING);
    static final MethodHandle H_CLAN_MEMBER_OF = R.handle(HeartsteadBinding.CLAN_MEMBER_OF);

    static final MethodHandle H_MISIONES_DATOS = R.handle(HeartsteadBinding.MISIONES_DATOS);
    static final MethodHandle H_MISIONES_TITULO = R.handle(HeartsteadBinding.MISIONES_TITULO);
    static final MethodHandle H_MISIONES_OBJETIVO = R.handle(HeartsteadBinding.MISIONES_OBJETIVO);
    static final MethodHandle H_MISIONES_TIENE = R.handle(HeartsteadBinding.MISIONES_TIENE);
    static final MethodHandle H_MISIONES_LISTA = R.handle(HeartsteadBinding.MISIONES_LISTA);
    static final MethodHandle H_MISIONES_ENTREGA_A = R.handle(HeartsteadBinding.MISIONES_ENTREGA_A);
    static final MethodHandle H_MDATOS_OFERTAS = R.handle(HeartsteadBinding.MDATOS_OFERTAS);
    static final MethodHandle H_MDATOS_ACTIVAS = R.handle(HeartsteadBinding.MDATOS_ACTIVAS);
    static final MethodHandle H_MDATOS_HECHAS = R.handle(HeartsteadBinding.MDATOS_HECHAS);
    static final MethodHandle H_MISION_ID = R.handle(HeartsteadBinding.MISION_ID);
    static final MethodHandle H_MISION_TIPO = R.handle(HeartsteadBinding.MISION_TIPO);
    static final MethodHandle H_MISION_CANT = R.handle(HeartsteadBinding.MISION_CANT);
    static final MethodHandle H_MISION_DIFF = R.handle(HeartsteadBinding.MISION_DIFF);
    static final MethodHandle H_MISION_EMER = R.handle(HeartsteadBinding.MISION_EMER);
    static final MethodHandle H_MISION_XP = R.handle(HeartsteadBinding.MISION_XP);
    static final MethodHandle H_MISION_HEARTS = R.handle(HeartsteadBinding.MISION_HEARTS);
    static final MethodHandle H_MISION_PREMIO = R.handle(HeartsteadBinding.MISION_PREMIO);
    static final MethodHandle H_MISION_PREMIO_CANT = R.handle(HeartsteadBinding.MISION_PREMIO_CANT);
    static final MethodHandle H_MISION_DADOR = R.handle(HeartsteadBinding.MISION_DADOR);
    static final MethodHandle H_MISION_DESTINO = R.handle(HeartsteadBinding.MISION_DESTINO);
    static final MethodHandle H_MISION_DADOR_N = R.handle(HeartsteadBinding.MISION_DADOR_N);
    static final MethodHandle H_MISION_DESTINO_N = R.handle(HeartsteadBinding.MISION_DESTINO_N);
    static final MethodHandle H_MISION_VENCE = R.handle(HeartsteadBinding.MISION_VENCE);
    static final MethodHandle H_MISIONES_COMMAND = R.handle(HeartsteadBinding.MISIONES_COMMAND);

    static final MethodHandle H_RPG_PEEK = R.handle(HeartsteadBinding.RPG_PEEK);
    static final MethodHandle H_RPG_CLASE = R.handle(HeartsteadBinding.RPG_CLASE);
    static final MethodHandle H_RPG_HAS_ORDER = R.handle(HeartsteadBinding.RPG_HAS_ORDER);
    static final MethodHandle H_RPGD_LEVEL = R.handle(HeartsteadBinding.RPGD_LEVEL);
    static final MethodHandle H_RPGD_XP = R.handle(HeartsteadBinding.RPGD_XP);
    static final MethodHandle H_RPGD_NODES = R.handle(HeartsteadBinding.RPGD_NODES);
    static final MethodHandle H_RPGD_SOLDIER = R.handle(HeartsteadBinding.RPGD_SOLDIER);
    static final MethodHandle H_RPGD_ORDER = R.handle(HeartsteadBinding.RPGD_ORDER);
    static final MethodHandle H_RPGSKILLS_POINTS_FOR = R.handle(HeartsteadBinding.RPGSKILLS_POINTS_FOR);
    static final MethodHandle H_RPGSKILLS_SPENT = R.handle(HeartsteadBinding.RPGSKILLS_SPENT);

    static final MethodHandle H_RUTINA_ANIMO = R.handle(HeartsteadBinding.RUTINA_ANIMO);
    static final MethodHandle H_LIFE_EMOTE = R.handle(HeartsteadBinding.LIFE_EMOTE);
    static final MethodHandle H_LIFE_GESTURE = R.handle(HeartsteadBinding.LIFE_GESTURE);
    static final MethodHandle H_LIFE_SAY = R.handle(HeartsteadBinding.LIFE_SAY);
    static final MethodHandle H_COUPLE_TOGETHER = R.handle(HeartsteadBinding.COUPLE_TOGETHER);
    static final MethodHandle H_ACTIONS_RUN = R.handle(HeartsteadBinding.ACTIONS_RUN);
    static final MethodHandle H_REPLIES_ANSWER = R.handle(HeartsteadBinding.REPLIES_ANSWER);
    static final MethodHandle H_DIRECTOR_STOP = R.handle(HeartsteadBinding.DIRECTOR_STOP);
    static final MethodHandle H_DIRECTOR_ORDEN = R.handle(HeartsteadBinding.DIRECTOR_ORDEN);
    static final MethodHandle H_LOCALES_SALIR_FORCED = R.handle(HeartsteadBinding.LOCALES_SALIR_FORCED);
    static final MethodHandle H_ZOOVISIT_CTOR = R.handle(HeartsteadBinding.ZOOVISIT_CTOR);
    static final MethodHandle H_JOBS_FISH = R.handle(HeartsteadBinding.JOBS_FISH);
    static final MethodHandle H_STROLL_OF = R.handle(HeartsteadBinding.STROLL_OF);
    static final MethodHandle H_HOME_CARE = R.handle(HeartsteadBinding.HOME_CARE);
    static final MethodHandle H_HOME_CUDDLE = R.handle(HeartsteadBinding.HOME_CUDDLE);
    static final MethodHandle H_CMDS_GOTO_CTOR = R.handle(HeartsteadBinding.CMDS_GOTO_CTOR);
    static final MethodHandle H_ENCOUNTER_KIND_VALUE_OF = R.handle(HeartsteadBinding.ENCOUNTER_KIND_VALUE_OF);
    static final MethodHandle H_ENCOUNTER_CTOR = R.handle(HeartsteadBinding.ENCOUNTER_CTOR);

    private HeartsteadHandles() {
    }

    private static HeartsteadBinding.Resolution resolveQuietly() {
        try {
            return HeartsteadBinding.resolveAgainst(HeartsteadHandles.class.getClassLoader());
        } catch (Throwable t) {
            return HeartsteadBinding.absent();
        }
    }

    static HeartsteadBinding.Resolution resolution() {
        return R;
    }

    static boolean has(HeartsteadCapability capability) {
        return R.has(capability);
    }

    static List<String> failedReads() {
        return List.copyOf(REPORTED.values());
    }

    static void reportOnce(String site, Throwable t) {
        if (REPORTED.size() < 64 && REPORTED.putIfAbsent(site, site + ": " + t.getClass().getSimpleName()
                + (t.getMessage() != null ? " (" + t.getMessage() + ")" : "")) == null) {
            McaConversations.LOGGER.warn("Heartstead compat read failed at {}: {}", site, t.toString());
        }
    }

    static String decode(@Nullable String raw) {
        return HeartsteadTextDecoder.decode(raw, H_L_STR, H_L_ES);
    }

    static HeartsteadSettingsView settings() {
        boolean townsteadDetected = false;
        try {
            townsteadDetected = (boolean) H_TOWNSTEAD_ACTIVO.invoke();
        } catch (Throwable ignored) {
        }
        if (!has(HeartsteadCapability.READ_SETTINGS)) {
            return new HeartsteadSettingsView(
                    true, 1.0F, true, true, true, true, true, true, true, true,
                    townsteadDetected, false);
        }
        try {
            return new HeartsteadSettingsView(
                    opOn(H_AJUSTES_VIDA_PROPIA, true),
                    opNum(H_AJUSTES_FRECUENCIA, 1.0F),
                    opOn(H_AJUSTES_NECESIDADES, true),
                    opOn(H_AJUSTES_REACCIONES, true),
                    opOn(H_AJUSTES_MISIONES, true),
                    opOn(H_AJUSTES_LOCALES, true),
                    opOn(H_AJUSTES_NACIONES, true),
                    opOn(H_AJUSTES_MASCOTAS, true),
                    opOn(H_AJUSTES_ZOO, true),
                    opOn(H_AJUSTES_RPG, true),
                    townsteadDetected,
                    true);
        } catch (Throwable t) {
            reportOnce("settings", t);
            return HeartsteadSettingsView.DEFAULT;
        }
    }

    private static boolean opOn(MethodHandle fieldHandle, boolean fallback) {
        try {
            Object op = fieldHandle.invoke();
            return op == null ? fallback : (boolean) H_OP_ON.invoke(op);
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    private static float opNum(MethodHandle fieldHandle, float fallback) {
        try {
            Object op = fieldHandle.invoke();
            return op == null ? fallback : (float) H_OP_NUM.invoke(op);
        } catch (Throwable ignored) {
            return fallback;
        }
    }
}
