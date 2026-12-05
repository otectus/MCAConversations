package dev.otectus.mcaconversations.compat.townstead.v1;

import dev.otectus.mcaconversations.compat.TownsteadSignal;
import dev.otectus.mcaconversations.compat.TownsteadSignal.Kind;
import dev.otectus.mcaconversations.compat.townstead.v1.TownsteadV1Binding.Member;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Function;

import static dev.otectus.mcaconversations.compat.townstead.v1.ApiV1TownsteadBridge.optional;
import static dev.otectus.mcaconversations.compat.townstead.v1.ApiV1TownsteadBridge.str;

/**
 * Copies each Townstead API v1 event record into a {@link TownsteadSignal} on the listener's own
 * thread, before anything else sees it, so no Townstead record, entity or level outlives the call.
 *
 * <p>Only fields are read here; nothing is decided. Interpretation — a {@code townstead:cured}
 * crisis is an all-clear, recovery is from collapse only, a work completion is not news — belongs to
 * {@code TownsteadEventIngest}.
 */
final class V1EventTranslator {

    private final TownsteadV1Binding.Resolution r;
    private final BiConsumer<String, Throwable> report;

    V1EventTranslator(TownsteadV1Binding.Resolution resolution, BiConsumer<String, Throwable> report) {
        this.r = resolution;
        this.report = report;
    }

    /** Event type member to translator, for every event this build interprets. */
    Map<Member, Function<Object, TownsteadSignal>> translators() {
        Map<Member, Function<Object, TownsteadSignal>> out = new LinkedHashMap<>();
        out.put(TownsteadV1Binding.E_TIER, e -> entity(Kind.TIER_CHANGED, e, TownsteadV1Binding.E_TIER_UUID,
                TownsteadV1Binding.E_TIER_WORKER, data -> {
                    data.put("profession", s(e, TownsteadV1Binding.E_TIER_PROFESSION));
                    data.put("before", i(e, TownsteadV1Binding.E_TIER_BEFORE));
                    data.put("after", i(e, TownsteadV1Binding.E_TIER_AFTER));
                }));
        out.put(TownsteadV1Binding.E_PROFESSION, e -> entity(Kind.PROFESSION_CHANGED, e,
                TownsteadV1Binding.E_PROFESSION_UUID, TownsteadV1Binding.E_PROFESSION_VILLAGER, data -> {
                    data.put("before", s(e, TownsteadV1Binding.E_PROFESSION_BEFORE));
                    data.put("after", s(e, TownsteadV1Binding.E_PROFESSION_AFTER));
                }));
        out.put(TownsteadV1Binding.E_SKILL, e -> entity(Kind.SKILL_LEARNED, e, TownsteadV1Binding.E_SKILL_UUID,
                TownsteadV1Binding.E_SKILL_ENTITY, data -> {
                    data.put("skill", s(e, TownsteadV1Binding.E_SKILL_ID));
                    data.put("forced", b(e, TownsteadV1Binding.E_SKILL_FORCED));
                }));
        out.put(TownsteadV1Binding.E_FORGOT, e -> entity(Kind.SKILL_FORGOTTEN, e, TownsteadV1Binding.E_FORGOT_UUID,
                TownsteadV1Binding.E_FORGOT_ENTITY, data -> data.put("skill", s(e, TownsteadV1Binding.E_FORGOT_ID))));
        out.put(TownsteadV1Binding.E_STAGE, e -> entity(Kind.LIFE_STAGE_CHANGED, e, TownsteadV1Binding.E_STAGE_UUID,
                TownsteadV1Binding.E_STAGE_VILLAGER, data -> {
                    data.put("before", s(e, TownsteadV1Binding.E_STAGE_BEFORE));
                    data.put("after", s(e, TownsteadV1Binding.E_STAGE_AFTER));
                    data.put("senior", b(e, TownsteadV1Binding.E_STAGE_SENIOR));
                }));
        out.put(TownsteadV1Binding.E_ROOT, e -> entity(Kind.ROOT_CHANGED, e, TownsteadV1Binding.E_ROOT_UUID,
                TownsteadV1Binding.E_ROOT_ENTITY, data -> {
                    data.put("before", s(e, TownsteadV1Binding.E_ROOT_BEFORE));
                    data.put("after", s(e, TownsteadV1Binding.E_ROOT_AFTER));
                    data.put("player", b(e, TownsteadV1Binding.E_ROOT_PLAYER));
                }));
        out.put(TownsteadV1Binding.E_CRISIS, e -> entity(Kind.CRISIS, e, TownsteadV1Binding.E_CRISIS_UUID,
                TownsteadV1Binding.E_CRISIS_VILLAGER, data -> data.put("kind", s(e, TownsteadV1Binding.E_CRISIS_KIND))));
        out.put(TownsteadV1Binding.E_COLLAPSED, e -> entity(Kind.COLLAPSED, e, TownsteadV1Binding.E_COLLAPSED_UUID,
                TownsteadV1Binding.E_COLLAPSED_VILLAGER,
                data -> data.put("energy", i(e, TownsteadV1Binding.E_COLLAPSED_ENERGY))));
        out.put(TownsteadV1Binding.E_RECOVERED, e -> entity(Kind.RECOVERED, e, TownsteadV1Binding.E_RECOVERED_UUID,
                TownsteadV1Binding.E_RECOVERED_VILLAGER,
                data -> data.put("energy", i(e, TownsteadV1Binding.E_RECOVERED_ENERGY))));
        out.put(TownsteadV1Binding.E_REFUELED, e -> entity(Kind.REFUELED, e, TownsteadV1Binding.E_REFUELED_UUID,
                TownsteadV1Binding.E_REFUELED_VILLAGER, data -> {
                    data.put("item", s(e, TownsteadV1Binding.E_REFUELED_ITEM));
                    data.put("hunger_before", i(e, TownsteadV1Binding.E_REFUELED_HUNGER_BEFORE));
                    data.put("hunger_after", i(e, TownsteadV1Binding.E_REFUELED_HUNGER_AFTER));
                    data.put("thirst_before", i(e, TownsteadV1Binding.E_REFUELED_THIRST_BEFORE));
                    data.put("thirst_after", i(e, TownsteadV1Binding.E_REFUELED_THIRST_AFTER));
                    data.put("energy_before", i(e, TownsteadV1Binding.E_REFUELED_ENERGY_BEFORE));
                    data.put("energy_after", i(e, TownsteadV1Binding.E_REFUELED_ENERGY_AFTER));
                }));
        out.put(TownsteadV1Binding.E_DIED, e -> entity(Kind.DIED, e, TownsteadV1Binding.E_DIED_UUID,
                TownsteadV1Binding.E_DIED_VILLAGER, data -> data.put("cause", s(e, TownsteadV1Binding.E_DIED_CAUSE))));
        out.put(TownsteadV1Binding.E_VILLAGE, e -> {
            Map<String, String> data = new HashMap<>();
            data.put("name", s(e, TownsteadV1Binding.E_VILLAGE_NAME));
            data.put("before", villageKey(optional(get(e, TownsteadV1Binding.E_VILLAGE_BEFORE))));
            Object after = get(e, TownsteadV1Binding.E_VILLAGE_AFTER);
            data.put("after", villageKey(after));
            return new TownsteadSignal(Kind.VILLAGE_CHANGED, uuid(get(e, TownsteadV1Binding.E_VILLAGE_UUID)), null,
                    dimensionOf(after), villageIdOf(after), -1L, -1L, data);
        });
        out.put(TownsteadV1Binding.E_BUILT, e -> village(Kind.BUILDING_ESTABLISHED, get(e, TownsteadV1Binding.E_BUILT_VILLAGE),
                data -> {
                    data.put("building", i(e, TownsteadV1Binding.E_BUILT_ID));
                    data.put("type", s(e, TownsteadV1Binding.E_BUILT_TYPE));
                    data.put("family", s(e, TownsteadV1Binding.E_BUILT_FAMILY));
                    data.put("tier", i(e, TownsteadV1Binding.E_BUILT_TIER));
                }));
        out.put(TownsteadV1Binding.E_RAZED, e -> village(Kind.BUILDING_REMOVED, get(e, TownsteadV1Binding.E_RAZED_VILLAGE),
                data -> {
                    data.put("building", i(e, TownsteadV1Binding.E_RAZED_ID));
                    data.put("type", s(e, TownsteadV1Binding.E_RAZED_TYPE));
                }));
        out.put(TownsteadV1Binding.E_UPGRADED, e -> village(Kind.BUILDING_UPGRADED,
                get(e, TownsteadV1Binding.E_UPGRADED_VILLAGE), data -> {
                    data.put("building", i(e, TownsteadV1Binding.E_UPGRADED_ID));
                    data.put("type_before", s(e, TownsteadV1Binding.E_UPGRADED_TYPE_BEFORE));
                    data.put("type_after", s(e, TownsteadV1Binding.E_UPGRADED_TYPE_AFTER));
                    data.put("tier_before", i(e, TownsteadV1Binding.E_UPGRADED_TIER_BEFORE));
                    data.put("tier_after", i(e, TownsteadV1Binding.E_UPGRADED_TIER_AFTER));
                }));
        out.put(TownsteadV1Binding.E_SPIRIT, e -> village(Kind.SPIRIT_CHANGED, get(e, TownsteadV1Binding.E_SPIRIT_VILLAGE),
                data -> {
                    Object after = get(e, TownsteadV1Binding.E_SPIRIT_AFTER);
                    if (after != null) {
                        data.put("primary", str(optional(get(after, TownsteadV1Binding.SP_PRIMARY))));
                        data.put("secondary", str(optional(get(after, TownsteadV1Binding.SP_SECONDARY))));
                        data.put("tier", i(after, TownsteadV1Binding.SP_TIER));
                        data.put("classification", str(get(after, TownsteadV1Binding.SP_CLASSIFICATION)).toLowerCase(java.util.Locale.ROOT));
                    }
                }));
        out.put(TownsteadV1Binding.E_HANGOUT_START, e -> {
            Object visit = get(e, TownsteadV1Binding.E_HANGOUT_START_VISIT);
            return entity(Kind.HANGOUT_STARTED, e, TownsteadV1Binding.E_HANGOUT_START_UUID,
                    TownsteadV1Binding.E_HANGOUT_START_VILLAGER, data -> {
                        data.put("venue", visit == null ? "" : str(get(visit, TownsteadV1Binding.HV_VENUE)));
                        data.put("phase", visit == null ? "" : str(get(visit, TownsteadV1Binding.HV_PHASE)));
                    });
        });
        out.put(TownsteadV1Binding.E_HANGOUT_END, e -> {
            Object visit = get(e, TownsteadV1Binding.E_HANGOUT_END_VISIT);
            Map<String, String> data = new HashMap<>();
            data.put("venue", visit == null ? "" : str(get(visit, TownsteadV1Binding.HV_VENUE)));
            data.put("phase", visit == null ? "" : str(get(visit, TownsteadV1Binding.HV_PHASE)));
            data.put("exit_reason", visit == null ? "" : str(get(visit, TownsteadV1Binding.HV_EXIT)));
            data.put("success", b(e, TownsteadV1Binding.E_HANGOUT_END_SUCCESS));
            return new TownsteadSignal(Kind.HANGOUT_ENDED, uuid(get(e, TownsteadV1Binding.E_HANGOUT_END_UUID)), null,
                    visit == null ? "" : str(get(visit, TownsteadV1Binding.HV_DIMENSION)), -1, -1L, -1L, data);
        });
        out.put(TownsteadV1Binding.E_ROLLOVER, e -> new TownsteadSignal(Kind.CALENDAR_ROLLOVER, null, null, "", -1,
                -1L, -1L, Map.of("kind", s(e, TownsteadV1Binding.E_ROLLOVER_KIND))));
        out.put(TownsteadV1Binding.E_SETTINGS, e -> new TownsteadSignal(Kind.SETTINGS_CHANGED, null, null, "", -1,
                -1L, -1L, Map.of("on", joined(get(e, TownsteadV1Binding.E_SETTINGS_ON)),
                "off", joined(get(e, TownsteadV1Binding.E_SETTINGS_OFF)))));
        out.put(TownsteadV1Binding.E_CHRONICLE, e -> {
            Object view = get(e, TownsteadV1Binding.E_CHRONICLE_EVENT);
            if (view == null) {
                return null;
            }
            Object village = optional(get(view, TownsteadV1Binding.CE_VILLAGE));
            Map<String, String> data = new HashMap<>();
            data.put("template", s(view, TownsteadV1Binding.CE_TEMPLATE));
            data.put("category", s(view, TownsteadV1Binding.CE_CATEGORY));
            data.put("reach", s(view, TownsteadV1Binding.CE_REACH));
            data.put("day", Long.toString(asLong(get(view, TownsteadV1Binding.CE_DAY))));
            data.put("kept", b(view, TownsteadV1Binding.CE_KEPT));
            String dimension = village != null ? dimensionOf(village) : s(view, TownsteadV1Binding.CE_DIMENSION);
            return new TownsteadSignal(Kind.CHRONICLE_RECORDED, null, null, dimension, villageIdOf(village),
                    asLong(get(view, TownsteadV1Binding.CE_ID)), -1L, data);
        });
        out.put(TownsteadV1Binding.E_OPENED, e -> {
            Object player = get(e, TownsteadV1Binding.E_OPENED_PLAYER);
            Object villager = get(e, TownsteadV1Binding.E_OPENED_VILLAGER);
            return new TownsteadSignal(Kind.DIALOGUE_OPENED, uuid(get(e, TownsteadV1Binding.E_OPENED_UUID)),
                    player instanceof Entity p ? p.getUUID() : null, dimensionOf(villager), -1, -1L, -1L, Map.of());
        });
        out.put(TownsteadV1Binding.E_CLOSED, e -> {
            Object player = get(e, TownsteadV1Binding.E_CLOSED_PLAYER);
            Object villager = get(e, TownsteadV1Binding.E_CLOSED_VILLAGER);
            return new TownsteadSignal(Kind.DIALOGUE_CLOSED, uuid(get(e, TownsteadV1Binding.E_CLOSED_UUID)),
                    player instanceof Entity p ? p.getUUID() : null, dimensionOf(villager), -1, -1L, -1L,
                    Map.of("heart_delta", i(e, TownsteadV1Binding.E_CLOSED_HEARTS)));
        });
        out.put(TownsteadV1Binding.E_HELD, e -> entity(Kind.CONVERSATION_HELD, e, TownsteadV1Binding.E_HELD_INITIATOR_UUID,
                TownsteadV1Binding.E_HELD_INITIATOR, data -> {
                    data.put("responder", s(e, TownsteadV1Binding.E_HELD_RESPONDER_UUID));
                    data.put("topic", s(e, TownsteadV1Binding.E_HELD_TOPIC));
                    data.put("outcome", s(e, TownsteadV1Binding.E_HELD_OUTCOME));
                }));
        out.put(TownsteadV1Binding.E_WORK, e -> entity(Kind.WORK_COMPLETED, e, TownsteadV1Binding.E_WORK_UUID,
                TownsteadV1Binding.E_WORK_WORKER, data -> {
                    data.put("profession", s(e, TownsteadV1Binding.E_WORK_PROFESSION));
                    data.put("verb", s(e, TownsteadV1Binding.E_WORK_VERB));
                    data.put("tier_before", i(e, TownsteadV1Binding.E_WORK_TIER_BEFORE));
                    data.put("tier_after", i(e, TownsteadV1Binding.E_WORK_TIER_AFTER));
                }));
        out.put(TownsteadV1Binding.E_SITE_ADDED, e -> worksite(Kind.WORKSITE_REGISTERED,
                get(e, TownsteadV1Binding.E_SITE_ADDED_SITE)));
        out.put(TownsteadV1Binding.E_SITE_REMOVED, e -> worksite(Kind.WORKSITE_REMOVED,
                get(e, TownsteadV1Binding.E_SITE_REMOVED_SITE)));
        return out;
    }

    // --- shapes -----------------------------------------------------------------------------------

    private TownsteadSignal entity(Kind kind, Object event, Member uuid, Member entity,
                                   java.util.function.Consumer<Map<String, String>> fill) {
        Map<String, String> data = new HashMap<>();
        fill.accept(data);
        Object subject = get(event, entity);
        return new TownsteadSignal(kind, uuid(get(event, uuid)), null, dimensionOf(subject), -1, -1L,
                subject instanceof Entity e && e.level() != null ? e.level().getGameTime() : -1L, data);
    }

    private TownsteadSignal village(Kind kind, @Nullable Object villageId,
                                    java.util.function.Consumer<Map<String, String>> fill) {
        Map<String, String> data = new HashMap<>();
        fill.accept(data);
        return new TownsteadSignal(kind, null, null, dimensionOf(villageId), villageIdOf(villageId), -1L, -1L, data);
    }

    @Nullable
    private TownsteadSignal worksite(Kind kind, @Nullable Object site) {
        if (site == null) {
            return null;
        }
        Object village = optional(get(site, TownsteadV1Binding.WS_VILLAGE));
        Map<String, String> data = new HashMap<>();
        data.put("worksite", Long.toString(asLong(get(site, TownsteadV1Binding.WS_ID))));
        data.put("driver", str(optional(get(site, TownsteadV1Binding.WS_DRIVER))));
        return new TownsteadSignal(kind, null, null, str(get(site, TownsteadV1Binding.WS_DIMENSION)),
                villageIdOf(village), -1L, -1L, data);
    }

    // --- reads ------------------------------------------------------------------------------------

    @Nullable
    private Object get(@Nullable Object record, Member accessor) {
        if (record == null) {
            return null;
        }
        try {
            return r.handle(accessor).invoke(record);
        } catch (Throwable t) {
            report.accept("event field " + accessor, t);
            return null;
        }
    }

    private String s(Object record, Member accessor) {
        return str(get(record, accessor));
    }

    private String i(Object record, Member accessor) {
        Object value = get(record, accessor);
        return value instanceof Number number ? Integer.toString(number.intValue()) : "0";
    }

    private String b(Object record, Member accessor) {
        return Boolean.toString(Boolean.TRUE.equals(get(record, accessor)));
    }

    private static long asLong(@Nullable Object value) {
        return value instanceof Number number ? number.longValue() : -1L;
    }

    private String dimensionOf(@Nullable Object value) {
        if (value instanceof Entity entity) {
            return entity.level() == null ? "" : entity.level().dimension().location().toString();
        }
        if (value == null) {
            return "";
        }
        return str(get(value, TownsteadV1Binding.VID_DIMENSION));
    }

    private int villageIdOf(@Nullable Object villageId) {
        if (villageId == null || villageId instanceof Entity) {
            return -1;
        }
        Object id = get(villageId, TownsteadV1Binding.VID_ID);
        return id instanceof Number number ? number.intValue() : -1;
    }

    private String villageKey(@Nullable Object villageId) {
        return villageId == null ? "" : dimensionOf(villageId) + "/" + villageIdOf(villageId);
    }

    private static String joined(@Nullable Object value) {
        if (!(value instanceof Iterable<?> items)) {
            return "";
        }
        StringBuilder out = new StringBuilder();
        for (Object item : items) {
            if (out.length() > 0) {
                out.append(',');
            }
            out.append(str(item));
        }
        return out.toString();
    }

    private static UUID uuid(@Nullable Object value) {
        if (value instanceof UUID uuid) {
            return uuid;
        }
        try {
            return value == null ? null : UUID.fromString(value.toString());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
