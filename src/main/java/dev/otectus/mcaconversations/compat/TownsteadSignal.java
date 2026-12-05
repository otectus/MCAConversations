package dev.otectus.mcaconversations.compat;

import java.util.Map;
import java.util.UUID;

/**
 * One Townstead event, copied into Conversations' own vocabulary the moment its listener runs (plan
 * "Events and Chronicles integration"). Plain data only: no entity, level or Townstead record is
 * kept, so a queued signal can never hold a previous world's objects alive or touch them late.
 *
 * <p>{@link #data()} holds the kind-specific fields as strings, keyed as documented on each
 * {@link Kind}. Event payloads are interpreted, not just their class names: a
 * {@link Kind#CRISIS} whose {@code kind} is {@code townstead:cured} is an all-clear, not an emergency,
 * and {@link Kind#RECOVERED} is recovery from collapse only.
 *
 * @param subject     the villager or entity the event is about, or the nil UUID for a village event
 * @param player      the player involved (dialogue events), or the nil UUID
 * @param dimension   the subject's or village's dimension id, empty when Townstead did not say
 * @param villageId   the MCA village id within that dimension, {@code -1} when none
 * @param chronicleId the Chronicle event id for {@link Kind#CHRONICLE_RECORDED}, else {@code -1}
 * @param gameTime    the overworld game time the signal was received
 */
public record TownsteadSignal(Kind kind, UUID subject, UUID player, String dimension, int villageId,
                              long chronicleId, long gameTime, Map<String, String> data) {

    public static final UUID NIL = new UUID(0L, 0L);

    public enum Kind {
        /** {@code profession}, {@code before}, {@code after}, {@code applied}. */
        TIER_CHANGED,
        /** {@code before}, {@code after}. */
        PROFESSION_CHANGED,
        /** {@code skill}, {@code forced}. */
        SKILL_LEARNED,
        /** {@code skill}. */
        SKILL_FORGOTTEN,
        /** {@code before}, {@code after}, {@code senior}. */
        LIFE_STAGE_CHANGED,
        /** {@code before}, {@code after}, {@code player}. */
        ROOT_CHANGED,
        /** {@code kind}: {@code townstead:starving}, {@code townstead:freezing}, … or {@code townstead:cured}. */
        CRISIS,
        /** {@code energy}. */
        COLLAPSED,
        /** {@code energy}: recovered from collapse. */
        RECOVERED,
        /** {@code item} and before/after readings: {@code hunger_before} … {@code energy_after}. */
        REFUELED,
        /** {@code cause}. */
        DIED,
        BORN,
        /** {@code spouse} (may be empty). */
        MARRIED,
        /** {@code name}, {@code before} (a village key or empty), {@code after}. */
        VILLAGE_CHANGED,
        /** {@code building}, {@code type}, {@code family}, {@code tier}. */
        BUILDING_ESTABLISHED,
        /** {@code building}, {@code type}. */
        BUILDING_REMOVED,
        /** {@code building}, {@code type_before}, {@code type_after}, {@code tier_before}, {@code tier_after}. */
        BUILDING_UPGRADED,
        /** {@code primary}, {@code secondary}, {@code tier}, {@code classification} (after the change). */
        SPIRIT_CHANGED,
        /** {@code need}, {@code before}, {@code after}. */
        VILLAGE_NEEDS_BAND,
        /** {@code venue}, {@code phase}. */
        HANGOUT_STARTED,
        /** {@code venue}, {@code phase}, {@code success}, {@code exit_reason}. */
        HANGOUT_ENDED,
        /** {@code kind}: day, week, month, season or year. */
        CALENDAR_ROLLOVER,
        /** {@code on}, {@code off}: comma-joined system ids that switched. */
        SETTINGS_CHANGED,
        /** {@code template}, {@code category}, {@code reach}, {@code day}, {@code kept}. */
        CHRONICLE_RECORDED,
        /** A dialogue opened between {@link #subject} and {@link #player}. */
        DIALOGUE_OPENED,
        /** {@code heart_delta}. */
        DIALOGUE_CLOSED,
        /** {@code responder}, {@code topic}, {@code outcome}: two villagers finished talking. */
        CONVERSATION_HELD,
        /** {@code profession}, {@code verb}, {@code object}, {@code tier_before}, {@code tier_after}. */
        WORK_COMPLETED,
        /** {@code worksite}, {@code driver}. */
        WORKSITE_REGISTERED,
        /** {@code worksite}, {@code driver}. */
        WORKSITE_REMOVED
    }

    public TownsteadSignal {
        subject = subject == null ? NIL : subject;
        player = player == null ? NIL : player;
        dimension = dimension == null ? "" : dimension;
        data = data == null ? Map.of() : Map.copyOf(data);
    }

    public String get(String key) {
        String value = data.get(key);
        return value == null ? "" : value;
    }

    public int getInt(String key, int fallback) {
        try {
            return Integer.parseInt(get(key));
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    public boolean hasSubject() {
        return !NIL.equals(subject);
    }
}
