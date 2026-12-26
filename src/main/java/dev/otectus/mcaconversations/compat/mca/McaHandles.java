package dev.otectus.mcaconversations.compat.mca;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandleProxies;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.stream.Stream;

/**
 * The typed facade over {@link McaBinding}: MCA's API expressed entirely in vanilla and JDK types.
 *
 * <p>Every field here is {@code static final} and assigned once in {@code <clinit>}, which is what
 * keeps this fast — HotSpot constant-folds a {@code static final} {@link Class} or
 * {@link MethodHandle}, so {@link #isVillager} folds to the same check {@code instanceof} would emit
 * and a bound handle inlines through to MCA's method. That matters: {@code VillagerFinder} calls
 * {@link #isVillager} on every entity near a talking player, and the dialogue conditions registered
 * through {@link #registerCondition} are evaluated once per candidate result per interaction.
 *
 * <p><b>Nothing in this class can throw.</b> Unbound members are constant stubs (see
 * {@link McaBinding.Resolution#handle}) and every accessor additionally swallows {@link Throwable}
 * and returns its documented empty value.
 *
 * <p>Keep {@link McaBinding}'s core (root probe, {@code Member}, {@code Resolution}, stub synthesis)
 * identical to the copies in MCA: Quests and MCA: Crime. Only the manifest and this facade differ per
 * mod — and only this one needs {@link #registerCondition}/{@link #registerAction}, because
 * Conversations is the only mod in the suite that hands implementations <em>back</em> to MCA.
 */
public final class McaHandles {

    private static final McaBinding.Resolution R = resolveQuietly();
    private static final MethodHandles.Lookup LOOKUP = MethodHandles.lookup();

    private McaHandles() {
    }

    private static McaBinding.Resolution resolveQuietly() {
        try {
            return McaBinding.resolveAgainst(McaHandles.class.getClassLoader());
        } catch (Throwable t) {
            return McaBinding.absent();
        }
    }

    /** The live resolution, for logging and {@code /conversations debug mca}. */
    public static McaBinding.Resolution resolution() {
        return R;
    }

    /** True when MCA bound well enough to be useful. */
    public static boolean available() {
        return VILLAGER != null;
    }

    // --- classes -----------------------------------------------------------------------------------
    private static final Class<?> VILLAGER = R.cls(McaBinding.VILLAGER_CLASS);
    private static final Class<?> VILLAGER_LIKE = R.cls(McaBinding.VILLAGER_LIKE_CLASS);
    private static final Class<?> QUESTION_RESPONSE = R.cls(McaBinding.QUESTION_RESPONSE_CLASS);
    private static final Class<?> DIALOGUE_RESPONSE = R.cls(McaBinding.DIALOGUE_RESPONSE_CLASS);
    private static final Class<?> ANALYSIS_RESULTS = R.cls(McaBinding.ANALYSIS_RESULTS_CLASS);
    private static final Class<?> VILLAGER_MESSAGE = R.cls(McaBinding.VILLAGER_MESSAGE_CLASS);
    private static final Class<?> ACTIONS_FACTORY = R.cls(McaBinding.ACTIONS_FACTORY_CLASS);
    private static final Class<?> ACTIONS_ACTION = R.cls(McaBinding.ACTIONS_ACTION_CLASS);
    private static final Class<?> GIFT_FACTORY = R.cls(McaBinding.GIFT_FACTORY_CLASS);
    private static final Class<?> GIFT_CONDITION = R.cls(McaBinding.GIFT_CONDITION_CLASS);

    // --- handles -----------------------------------------------------------------------------------
    private static final MethodHandle H_BRAIN = R.handle(McaBinding.GET_VILLAGER_BRAIN);
    private static final MethodHandle H_MEMORY = R.handle(McaBinding.GET_LONG_TERM_MEMORY);
    private static final MethodHandle H_RESIDENCY = R.handle(McaBinding.GET_RESIDENCY);
    private static final MethodHandle H_INTERACTIONS = R.handle(McaBinding.GET_INTERACTIONS);
    private static final MethodHandle H_TRANSLATABLE = R.handle(McaBinding.GET_TRANSLATABLE);
    private static final MethodHandle H_PROFESSION_TEXT = R.handle(McaBinding.GET_PROFESSION_TEXT);
    private static final MethodHandle H_AGE_STATE = R.handle(McaBinding.GET_AGE_STATE);
    private static final MethodHandle H_MEMORIES_FOR = R.handle(McaBinding.GET_MEMORIES_FOR_PLAYER);
    private static final MethodHandle H_REWARD_HEARTS = R.handle(McaBinding.REWARD_HEARTS);
    private static final MethodHandle H_PERSONALITY = R.handle(McaBinding.GET_PERSONALITY);
    private static final MethodHandle H_MOOD = R.handle(McaBinding.GET_MOOD);
    private static final MethodHandle H_HEARTS = R.handle(McaBinding.GET_HEARTS);
    private static final MethodHandle H_MOOD_NAME = R.handle(McaBinding.MOOD_GET_NAME);
    private static final MethodHandle H_REMEMBER_FOREVER = R.handle(McaBinding.MEMORY_REMEMBER_FOREVER);
    private static final MethodHandle H_REMEMBER_FOR = R.handle(McaBinding.MEMORY_REMEMBER_FOR);
    private static final MethodHandle H_MEMORY_GET = R.handle(McaBinding.MEMORY_GET);
    private static final MethodHandle H_PARSE_ID = R.handle(McaBinding.MEMORY_PARSE_ID);
    private static final MethodHandle H_HOME_VILLAGE = R.handle(McaBinding.GET_HOME_VILLAGE);
    private static final MethodHandle H_VILLAGE_ID = R.handle(McaBinding.VILLAGE_GET_ID);
    private static final MethodHandle H_VILLAGE_NAME = R.handle(McaBinding.VILLAGE_GET_NAME);
    private static final MethodHandle H_RESIDENT_UUIDS = R.handle(McaBinding.VILLAGE_RESIDENT_UUIDS);
    private static final MethodHandle H_RESIDENT_NAMES = R.handle(McaBinding.VILLAGE_RESIDENT_NAMES);
    private static final MethodHandle H_GET_RESIDENTS = R.handle(McaBinding.VILLAGE_GET_RESIDENTS);
    private static final MethodHandle H_VILLAGE_REPUTATION = R.handle(McaBinding.VILLAGE_GET_REPUTATION);
    private static final MethodHandle H_MANAGER_GET = R.handle(McaBinding.VILLAGE_MANAGER_GET);
    private static final MethodHandle H_MANAGER_GET_OR_EMPTY = R.handle(McaBinding.VILLAGE_MANAGER_GET_OR_EMPTY);
    private static final MethodHandle H_NEAREST_VILLAGE = R.handle(McaBinding.FIND_NEAREST_VILLAGE);
    private static final MethodHandle H_RELATIONSHIP_OF = R.handle(McaBinding.RELATIONSHIP_OF);
    private static final MethodHandle H_PARTNER_UUID = R.handle(McaBinding.GET_PARTNER_UUID);
    private static final MethodHandle H_RELATIONSHIP_WORLD = R.handle(McaBinding.GET_RELATIONSHIP_WORLD);
    private static final MethodHandle H_RELATIONSHIP_UUID = R.handle(McaBinding.GET_RELATIONSHIP_UUID);
    private static final MethodHandle H_PARTNER_NAME = R.handle(McaBinding.GET_PARTNER_NAME);
    private static final MethodHandle H_IS_MARRIED = R.handle(McaBinding.IS_MARRIED);
    private static final MethodHandle H_IS_MARRIED_TO = R.handle(McaBinding.IS_MARRIED_TO);
    private static final MethodHandle H_FAMILY_TREE_GET = R.handle(McaBinding.FAMILY_TREE_GET);
    private static final MethodHandle H_TREE_GET_OR_EMPTY = R.handle(McaBinding.FAMILY_TREE_GET_OR_EMPTY);
    private static final MethodHandle H_NODE_NAME = R.handle(McaBinding.NODE_GET_NAME);
    private static final MethodHandle H_NODE_SET_NAME = R.handle(McaBinding.NODE_SET_NAME);
    private static final MethodHandle H_ATTRACTION = R.handle(McaBinding.ATTRACTED_TO_PLAYER);
    private static final MethodHandle H_SAVE_GET = R.handle(McaBinding.PLAYER_SAVE_GET);
    private static final MethodHandle H_SAVE_ENTITY_DATA = R.handle(McaBinding.PLAYER_SAVE_ENTITY_DATA);
    private static final MethodHandle H_SAVE_FAMILY_ENTRY = R.handle(McaBinding.PLAYER_SAVE_FAMILY_ENTRY);
    private static final MethodHandle H_INTERACTING_PLAYER = R.handle(McaBinding.GET_INTERACTING_PLAYER);
    private static final MethodHandle H_STOP_INTERACTING = R.handle(McaBinding.STOP_INTERACTING);
    private static final MethodHandle H_SET_INTERACTING_PLAYER = R.handle(McaBinding.SET_INTERACTING_PLAYER);
    private static final MethodHandle H_COMMAND_HANDLE = R.handle(McaBinding.COMMAND_HANDLER_HANDLE);
    private static final MethodHandle H_DIALOGUES = R.handle(McaBinding.DIALOGUES_GET_INSTANCE);
    private static final MethodHandle H_SELECT_ANSWER = R.handle(McaBinding.DIALOGUES_SELECT_ANSWER);
    private static final MethodHandle H_GET_QUESTION = R.handle(McaBinding.DIALOGUES_GET_QUESTION);
    private static final MethodHandle H_QUESTION_GET_NAME = R.handle(McaBinding.QUESTION_GET_NAME);
    private static final MethodHandle H_QUESTION_IS_AUTO = R.handle(McaBinding.QUESTION_IS_AUTO);
    private static final MethodHandle H_QUESTION_GET_RANDOM_ANSWER = R.handle(McaBinding.QUESTION_GET_RANDOM_ANSWER);
    private static final MethodHandle H_GET_ANSWER = R.handle(McaBinding.QUESTION_GET_ANSWER);
    private static final MethodHandle H_ANSWER_GET_NAME = R.handle(McaBinding.ANSWER_GET_NAME);
    private static final MethodHandle H_QUESTION_GET_ANSWERS = R.handle(McaBinding.QUESTION_GET_ANSWERS);
    private static final MethodHandle H_ANSWER_GET_RESULTS = R.handle(McaBinding.ANSWER_GET_RESULTS);
    private static final MethodHandle H_RESULT_FROM_JSON = R.handle(McaBinding.RESULT_FROM_JSON);
    private static final MethodHandle H_VALID_FOR_CONSTRAINT = R.handle(McaBinding.ANSWER_VALID_FOR_CONSTRAINT);
    private static final MethodHandle H_ALL_MATCHING = R.handle(McaBinding.CONSTRAINT_ALL_MATCHING);
    private static final MethodHandle H_SEND_TO_PLAYER = R.handle(McaBinding.NETWORK_SEND_TO_PLAYER);
    private static final MethodHandle H_NEW_QUESTION_RESPONSE = R.handle(McaBinding.QUESTION_RESPONSE_NEW);
    private static final MethodHandle H_NEW_DIALOGUE_RESPONSE = R.handle(McaBinding.DIALOGUE_RESPONSE_NEW);
    private static final MethodHandle H_ASK_QUESTION = R.handle(McaBinding.ASK_QUESTION);
    private static final MethodHandle H_IS_QUESTION_PENDING = R.handle(McaBinding.IS_QUESTION_PENDING);
    private static final MethodHandle H_QUESTION_TEXT = R.handle(McaBinding.QUESTION_RESPONSE_TEXT);
    private static final MethodHandle H_QUESTION_SILENT = R.handle(McaBinding.QUESTION_RESPONSE_SILENT);
    private static final MethodHandle H_RESPONSE_QUESTION = R.handle(McaBinding.DIALOGUE_RESPONSE_QUESTION);
    private static final MethodHandle H_RESPONSE_ANSWERS = R.handle(McaBinding.DIALOGUE_RESPONSE_ANSWERS);
    private static final MethodHandle H_VILLAGER_MESSAGE_UUID = R.handle(McaBinding.VILLAGER_MESSAGE_UUID);
    private static final MethodHandle H_VILLAGER_MESSAGE_TEXT = R.handle(McaBinding.VILLAGER_MESSAGE_TEXT);
    private static final MethodHandle H_CONFIG_INSTANCE = R.handle(McaBinding.CONFIG_GET_INSTANCE);
    private static final MethodHandle H_ONLINE_TTS = R.handle(McaBinding.CONFIG_ONLINE_TTS);
    private static final MethodHandle H_ACTIONS_REGISTER = R.handle(McaBinding.ACTIONS_REGISTER);
    private static final MethodHandle H_GIFT_REGISTER = R.handle(McaBinding.GIFT_REGISTER);

    // Living-histories context capabilities (spec §7.3).
    private static final MethodHandle H_PROFESSION_ID = R.handle(McaBinding.GET_PROFESSION_ID);
    private static final MethodHandle H_VILLAGER_INVENTORY = R.handle(McaBinding.GET_VILLAGER_INVENTORY);
    private static final MethodHandle H_VILLAGER_INVENTORY_FIELD =
            R.handle(McaBinding.VILLAGER_INVENTORY_FIELD);
    private static final MethodHandle H_GET_TRAITS = R.handle(McaBinding.GET_TRAITS);
    private static final MethodHandle H_TRAITS_SET = R.handle(McaBinding.TRAITS_GET_TRAITS);
    private static final MethodHandle H_TRAIT_ID = R.handle(McaBinding.TRAIT_GET_ID);
    private static final MethodHandle H_TRAIT_ID_LEGACY = R.handle(McaBinding.TRAIT_ID_LEGACY);
    private static final MethodHandle H_CURRENT_JOB = R.handle(McaBinding.BRAIN_GET_CURRENT_JOB);
    private static final MethodHandle H_IS_PANICKING = R.handle(McaBinding.BRAIN_IS_PANICKING);
    private static final MethodHandle H_WORKPLACE = R.handle(McaBinding.RESIDENCY_GET_WORKPLACE);
    private static final MethodHandle H_HOME_POS = R.handle(McaBinding.RESIDENCY_GET_HOME);
    private static final MethodHandle H_NODE_DECEASED = R.handle(McaBinding.NODE_IS_DECEASED);
    private static final MethodHandle H_NODE_PARTNER = R.handle(McaBinding.NODE_PARTNER);
    private static final MethodHandle H_NODE_FATHER = R.handle(McaBinding.NODE_FATHER);
    private static final MethodHandle H_NODE_MOTHER = R.handle(McaBinding.NODE_MOTHER);
    private static final MethodHandle H_NODE_SIBLINGS = R.handle(McaBinding.NODE_SIBLINGS);
    private static final MethodHandle H_NODE_CHILDREN = R.handle(McaBinding.NODE_CHILDREN);
    private static final MethodHandle H_NODE_PROFESSION_ID = R.handle(McaBinding.NODE_PROFESSION_ID);
    private static final MethodHandle H_VILLAGE_POPULATION = R.handle(McaBinding.VILLAGE_GET_POPULATION);
    private static final MethodHandle H_BUILDING_AT = R.handle(McaBinding.VILLAGE_BUILDING_AT);
    private static final MethodHandle H_BUILDING_TYPE = R.handle(McaBinding.BUILDING_GET_TYPE);
    private static final MethodHandle H_VILLAGE_BUILDINGS = R.handle(McaBinding.VILLAGE_GET_BUILDINGS);
    private static final MethodHandle H_BUILDING_ID = R.handle(McaBinding.BUILDING_GET_ID);

    // MCA 2.0.0 optional social/relationship/village extensions.
    private static final MethodHandle H_REL_STATE = R.handle(McaBinding.REL_GET_STATE);
    private static final MethodHandle H_REL_ENGAGED = R.handle(McaBinding.REL_IS_ENGAGED);
    private static final MethodHandle H_REL_ENGAGED_WITH = R.handle(McaBinding.REL_IS_ENGAGED_WITH);
    private static final MethodHandle H_REL_PROMISED = R.handle(McaBinding.REL_IS_PROMISED);
    private static final MethodHandle H_REL_PROMISED_TO = R.handle(McaBinding.REL_IS_PROMISED_TO);
    private static final MethodHandle H_SAVE_GET_IF_PRESENT = R.handle(McaBinding.PLAYER_SAVE_GET_IF_PRESENT);
    private static final MethodHandle H_NODE_IS_PLAYER = R.handle(McaBinding.NODE_IS_PLAYER);
    private static final MethodHandle H_NODE_REL_STATE = R.handle(McaBinding.NODE_RELATIONSHIP_STATE);
    private static final MethodHandle H_NODE_RELATIVE = R.handle(McaBinding.NODE_IS_RELATIVE);
    private static final MethodHandle H_NODE_BLOOD_RELATIVE = R.handle(McaBinding.NODE_IS_BLOOD_RELATIVE);
    private static final MethodHandle H_NODE_GRAND_PARENT = R.handle(McaBinding.NODE_IS_GRAND_PARENT);
    private static final MethodHandle H_NODE_UNCLE = R.handle(McaBinding.NODE_IS_UNCLE);
    private static final MethodHandle H_NODE_GENDER = R.handle(McaBinding.NODE_GENDER);
    private static final MethodHandle H_BRAIN_MOOD_VALUE = R.handle(McaBinding.BRAIN_GET_MOOD_VALUE);
    private static final MethodHandle H_BRAIN_MOVE_STATE = R.handle(McaBinding.BRAIN_GET_MOVE_STATE);
    private static final MethodHandle H_MEMORIES_FATIGUE = R.handle(McaBinding.MEMORIES_GET_FATIGUE);
    private static final MethodHandle H_MEMORIES_LAST_SEEN = R.handle(McaBinding.MEMORIES_GET_LAST_SEEN);
    private static final MethodHandle H_VILLAGER_NICKNAME = R.handle(McaBinding.VILLAGER_GET_NICKNAME);
    private static final MethodHandle H_VILLAGE_CENTER = R.handle(McaBinding.VILLAGE_GET_CENTER);
    private static final MethodHandle H_VILLAGE_HAS_BUILDING = R.handle(McaBinding.VILLAGE_HAS_BUILDING);
    private static final MethodHandle H_VILLAGE_MAX_POP = R.handle(McaBinding.VILLAGE_GET_MAX_POPULATION);
    private static final MethodHandle H_VILLAGE_TAXES = R.handle(McaBinding.VILLAGE_GET_TAXES);

    // ==============================================================================================
    // Type tests
    // ==============================================================================================

    /** True for an MCA human villager (not the zombie variant). Cannot throw when MCA is absent. */
    public static boolean isVillager(Object entity) {
        Class<?> type = VILLAGER;
        return type != null && type.isInstance(entity);
    }

    /** True for anything implementing MCA's {@code VillagerLike}. */
    public static boolean isVillagerLike(Object entity) {
        Class<?> type = VILLAGER_LIKE;
        return type != null && type.isInstance(entity);
    }

    /** True for MCA's single-line dialogue packet — the one chat mode converts into a chat message. */
    public static boolean isQuestionResponse(Object message) {
        Class<?> type = QUESTION_RESPONSE;
        return type != null && type.isInstance(message);
    }

    /** True for MCA's question-with-answers packet, which chat mode records and swallows. */
    public static boolean isDialogueResponse(Object message) {
        Class<?> type = DIALOGUE_RESPONSE;
        return type != null && type.isInstance(message);
    }

    /** True for MCA's analysis packet, which has no chat equivalent and is dropped. */
    public static boolean isAnalysisResults(Object message) {
        Class<?> type = ANALYSIS_RESULTS;
        return type != null && type.isInstance(message);
    }

    /** True for MCA's villager chat S2C payload. */
    public static boolean isVillagerMessage(Object message) {
        Class<?> type = VILLAGER_MESSAGE;
        return type != null && type.isInstance(message);
    }

    // ==============================================================================================
    // Villager reads
    // ==============================================================================================

    /** The villager's localized profession text. */
    public static Component professionText(Object villager) {
        return isVillagerLike(villager) && ref(H_PROFESSION_TEXT, villager) instanceof Component c ? c : null;
    }

    /**
     * Lowercased {@code name()} of the villager's MCA age state ({@code baby} … {@code adult}), or
     * null. MCA enums never leave this class as MCA types.
     */
    public static String ageStateName(Object villager) {
        return isVillagerLike(villager) ? enumName(ref(H_AGE_STATE, villager)) : null;
    }

    /**
     * The raw {@code toString()} of MCA's personality object, or null. Deliberately unparsed here:
     * 7.6 yields {@code "ODD"} and 7.7 {@code "mca:odd"}, and {@code Personalities.normalize} owns
     * that difference.
     */
    public static String personalityString(Object villager) {
        Object personality = isVillager(villager) ? ref(H_PERSONALITY, brain(villager)) : null;
        return personality == null ? null : personality.toString();
    }

    /** MCA's current mood numeric value on the brain, if bound and readable. */
    public static OptionalInt moodValue(Object villager) {
        if (!isVillager(villager) || !R.has(McaBinding.BRAIN_GET_MOOD_VALUE)) {
            return OptionalInt.empty();
        }
        Object brain = brain(villager);
        if (brain == null) {
            return OptionalInt.empty();
        }
        try {
            return OptionalInt.of((int) H_BRAIN_MOOD_VALUE.invoke(brain));
        } catch (Throwable t) {
            return OptionalInt.empty();
        }
    }

    /** MCA's brain move state enum name lowercased ({@code follow}, {@code stay}, {@code move}). */
    public static Optional<String> moveState(Object villager) {
        if (!isVillager(villager) || !R.has(McaBinding.BRAIN_GET_MOVE_STATE)) {
            return Optional.empty();
        }
        return Optional.ofNullable(enumName(ref(H_BRAIN_MOVE_STATE, brain(villager))));
    }

    /** MCA's player-specific interaction fatigue counter, if readable. */
    public static OptionalInt interactionFatigue(Object villager, Player player) {
        if (!isVillager(villager) || player == null || !R.has(McaBinding.MEMORIES_GET_FATIGUE)) {
            return OptionalInt.empty();
        }
        Object memories = ref(H_MEMORIES_FOR, brain(villager), player);
        if (memories == null) {
            return OptionalInt.empty();
        }
        try {
            return OptionalInt.of((int) H_MEMORIES_FATIGUE.invoke(memories));
        } catch (Throwable t) {
            return OptionalInt.empty();
        }
    }

    /** MCA's player-specific {@code getLastSeen()} timestamp, if readable. */
    public static OptionalLong lastSeenTick(Object villager, Player player) {
        if (!isVillager(villager) || player == null || !R.has(McaBinding.MEMORIES_GET_LAST_SEEN)) {
            return OptionalLong.empty();
        }
        Object memories = ref(H_MEMORIES_FOR, brain(villager), player);
        if (memories == null) {
            return OptionalLong.empty();
        }
        try {
            return OptionalLong.of((long) H_MEMORIES_LAST_SEEN.invoke(memories));
        } catch (Throwable t) {
            return OptionalLong.empty();
        }
    }

    /** Player-specific nickname recorded on MCA 7.7+ villagers; empty when unset. */
    public static Optional<String> nicknameFor(Object villager, UUID playerUuid) {
        if (!isVillager(villager) || playerUuid == null || !R.has(McaBinding.VILLAGER_GET_NICKNAME)) {
            return Optional.empty();
        }
        return ref(H_VILLAGER_NICKNAME, villager, playerUuid) instanceof String s && !s.isBlank()
                ? Optional.of(s)
                : Optional.empty();
    }

    /** The villager's current MCA mood name (e.g. {@code sad}), or null. */
    public static String moodName(Object villager) {
        Object mood = isVillager(villager) ? ref(H_MOOD, brain(villager)) : null;
        return ref(H_MOOD_NAME, mood) instanceof String s ? s : null;
    }

    /** The player's relationship hearts with this villager. Safe default: 0. */
    public static int hearts(Object villager, Player player) {
        if (!isVillager(villager) || player == null) {
            return 0;
        }
        Object memories = ref(H_MEMORIES_FOR, brain(villager), player);
        if (memories == null) {
            return 0;
        }
        try {
            return (int) H_HEARTS.invoke(memories);
        } catch (Throwable t) {
            return 0;
        }
    }

    /** Moves hearts through MCA's own reward path (particle, fatigue, advancement, mood all fire). */
    public static void rewardHearts(Object villager, ServerPlayer player, int delta) {
        Object brain = isVillager(villager) ? brain(villager) : null;
        if (brain == null || player == null) {
            return;
        }
        try {
            H_REWARD_HEARTS.invoke(brain, player, delta);
        } catch (Throwable ignored) {
            // Hearts are progression, never correctness; a failed payout must not kill the tick.
        }
    }

    /** The UUID of the player currently in a GUI interaction with this villager. Fail-open: empty. */
    public static Optional<UUID> interactingPlayer(Object villager) {
        Object handler = isVillager(villager) ? ref(H_INTERACTIONS, villager) : null;
        Object present = unwrap(ref(H_INTERACTING_PLAYER, handler));
        return present instanceof Player p ? Optional.ofNullable(p.getUUID()) : Optional.empty();
    }

    /**
     * Ends MCA's own interaction with this villager, but only while it still belongs to
     * {@code playerId} (teardown stage 6, spec §4.5).
     *
     * <p>The condition is the whole point. {@code stopInteracting} clears whoever the interacting
     * player currently is and closes <em>their</em> screen; calling it unconditionally from one
     * player's teardown is how a second player, who has since been handed the villager, loses the
     * window they are reading. So the current holder is read first, and a villager who has moved on
     * to somebody else — or to no one — is left alone.
     *
     * @return true when MCA's interaction was actually ended
     */
    public static boolean stopInteractingIfOwned(Object villager, UUID playerId) {
        if (playerId == null || !isVillager(villager)) {
            return false;
        }
        Object handler = ref(H_INTERACTIONS, villager);
        if (handler == null) {
            return false;
        }
        Object present = unwrap(ref(H_INTERACTING_PLAYER, handler));
        if (!(present instanceof Player p) || !playerId.equals(p.getUUID())) {
            return false;
        }
        try {
            if (R.has(McaBinding.SET_INTERACTING_PLAYER)) {
                H_SET_INTERACTING_PLAYER.invoke(handler, (Object) null);
            } else {
                H_STOP_INTERACTING.invoke(handler);
            }
            return true;
        } catch (Throwable t) {
            // A native close that fails costs one stale MCA screen, never the teardown that called it.
            return false;
        }
    }

    private static Object brain(Object villager) {
        return ref(H_BRAIN, villager);
    }

    // ==============================================================================================
    // LongTermMemory
    // ==============================================================================================

    /** Writes a memory entry expiring {@code durationTicks} from now. */
    public static void remember(Object villager, String id, long durationTicks) {
        Object memory = isVillager(villager) ? ref(H_MEMORY, villager) : null;
        if (memory == null || id == null) {
            return;
        }
        try {
            H_REMEMBER_FOR.invoke(memory, id, durationTicks);
        } catch (Throwable ignored) {
            // A dropped memory costs a repeated line, never a crash.
        }
    }

    /** Writes a permanent (never-expiring) memory entry. */
    public static void rememberForever(Object villager, String id) {
        Object memory = isVillager(villager) ? ref(H_MEMORY, villager) : null;
        if (memory == null || id == null) {
            return;
        }
        try {
            H_REMEMBER_FOREVER.invoke(memory, id);
        } catch (Throwable ignored) {
            // As above.
        }
    }

    /** Ticks remaining on a memory (0 = missing/expired), or empty when unreadable. */
    public static OptionalLong memoryTicks(Object villager, String id) {
        Object memory = isVillager(villager) ? ref(H_MEMORY, villager) : null;
        if (memory == null || id == null) {
            return OptionalLong.empty();
        }
        try {
            return OptionalLong.of((long) H_MEMORY_GET.invoke(memory, id));
        } catch (Throwable t) {
            return OptionalLong.empty();
        }
    }

    /** MCA's own memory-id parsing, so our {@code var} scoping matches its native {@code remember}. */
    public static String parseMemoryId(JsonObject json, ServerPlayer player) {
        try {
            return H_PARSE_ID.invoke(json, player) instanceof String s ? s : null;
        } catch (Throwable t) {
            return null;
        }
    }

    // ==============================================================================================
    // Dialogue lines and delivery
    // ==============================================================================================

    /**
     * MCA's {@code getTranslatable}: spouse-aware player name at {@code %1$s}, the personality/age lang
     * overlay markers, and (client-side) random {@code /N} variants.
     *
     * <p>{@code getTranslatable} is varargs, so the bound handle's third parameter is the
     * {@code Object[]} itself: {@code McaBinding.erase} pins the handle to fixed arity, which is what
     * makes the array pass straight through rather than be wrapped in a second array.
     */
    public static MutableComponent translatable(Object villager, ServerPlayer player, String key, Object[] args) {
        if (!isVillager(villager)) {
            return null;
        }
        try {
            Object line = H_TRANSLATABLE.invoke(villager, player, key, args == null ? new Object[0] : args);
            return line instanceof MutableComponent c ? c : null;
        } catch (Throwable t) {
            return null;
        }
    }

    /**
     * Builds MCA's single-line dialogue packet and sends it through MCA's own network handler, so the
     * line lands in the open interact screen exactly as its native {@code say} action would.
     * Returns false when either half is unavailable, so the caller can fall back to plain chat.
     */
    public static boolean sendDialogueLine(ServerPlayer player, Component line) {
        return sendDialogueLine(player, line, false);
    }

    /**
     * As above with MCA's silent flag, for re-sending one of MCA's own page prompts with its
     * utterance tag: a silent prompt is shown but never echoed to chat or spoken, and that has to
     * survive the rebuild.
     */
    public static boolean sendDialogueLine(ServerPlayer player, Component line, boolean silent) {
        if (player == null || line == null) {
            return false;
        }
        try {
            // 1.21.1 MCA: InteractionDialogueQuestionResponse is a record (Component questionText,
            // boolean silent) - the 1.20.1 constructor took (boolean, Component). The handle is bound
            // by arity, so the argument order here is the only place the difference shows; the wrong
            // order would fail the asType cast and silently fall back to plain chat.
            Object packet = H_NEW_QUESTION_RESPONSE.invoke(line, silent);
            if (packet == null) {
                return false;
            }
            H_SEND_TO_PLAYER.invoke(packet, player);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /** The rendered line carried by MCA's single-line dialogue packet. */
    public static MutableComponent questionText(Object message) {
        return ref(H_QUESTION_TEXT, message) instanceof MutableComponent c ? c : null;
    }

    /** Whether MCA marked this dialogue packet silent (no TTS / no chime). */
    public static boolean isSilentQuestion(Object message) {
        try {
            return message != null && H_QUESTION_SILENT.invoke(message) instanceof Boolean b && b;
        } catch (Throwable t) {
            return false;
        }
    }

    /** The question id carried by MCA's question-with-answers packet. */
    public static String responseQuestion(Object message) {
        return ref(H_RESPONSE_QUESTION, message) instanceof String s ? s : null;
    }

    /** The constraint-filtered answer names MCA offered for that question. */
    @SuppressWarnings("unchecked")
    public static List<String> responseAnswers(Object message) {
        Object answers = ref(H_RESPONSE_ANSWERS, message);
        if (answers instanceof List<?> list) {
            try {
                return new ArrayList<>((List<String>) list);
            } catch (Throwable t) {
                return List.of();
            }
        }
        return List.of();
    }

    /** The villager UUID carried by MCA's {@code VillagerMessage} payload, or null. */
    public static UUID villagerMessageUuid(Object message) {
        return isVillagerMessage(message) && ref(H_VILLAGER_MESSAGE_UUID, message) instanceof UUID id ? id : null;
    }

    /** Extracts the spoken content component directly from {@code VillagerMessage}'s {@code message} field. */
    public static MutableComponent villagerMessageContent(Object message) {
        if (!isVillagerMessage(message)) {
            return null;
        }
        Object raw = ref(H_VILLAGER_MESSAGE_TEXT, message);
        if (raw instanceof Component component) {
            return component.copy();
        }
        return null;
    }

    // ==============================================================================================
    // The dialogue engine
    // ==============================================================================================

    /**
     * Tri-state execution outcome for server-side MCA dialogue dispatch (C06).
     * Callers may fall through to MCA's native handler ONLY on {@link #NOT_DISPATCHED}; both
     * {@link #COMPLETED} and {@link #FAILED_AFTER_ENTRY} MUST cancel native fallthrough so side
     * effects (hearts, items, memories, speech) are never executed twice.
     */
    public enum DispatchResult {
        NOT_DISPATCHED,
        COMPLETED,
        FAILED_AFTER_ENTRY;

        public boolean enteredMca() {
            return this != NOT_DISPATCHED;
        }
    }

    /** Drives MCA's engine exactly as a GUI button click would, distinguishing pre-dispatch vs post-entry failure. */
    public static DispatchResult selectAnswerDetailed(Object villager, ServerPlayer player,
                                                      String questionId, String answerName) {
        if (!isVillager(villager) || player == null || !R.has(McaBinding.DIALOGUES_SELECT_ANSWER)) {
            return DispatchResult.NOT_DISPATCHED;
        }
        Object dialogues = dialogues();
        if (dialogues == null) {
            return DispatchResult.NOT_DISPATCHED;
        }
        try {
            H_SELECT_ANSWER.invoke(dialogues, villager, player, questionId, answerName);
            return DispatchResult.COMPLETED;
        } catch (Throwable t) {
            dev.otectus.mcaconversations.McaConversations.LOGGER.warn(
                    "MCA selectAnswer threw after entry (question={}, answer={}): {}",
                    questionId, answerName, t.toString());
            dev.otectus.mcaconversations.McaConversations.LOGGER.debug(
                    "MCA selectAnswer post-entry stacktrace", t);
            return DispatchResult.FAILED_AFTER_ENTRY;
        }
    }

    /** Drives MCA's engine exactly as a GUI button click would. Returns false on any failure. */
    public static boolean selectAnswer(Object villager, ServerPlayer player, String questionId, String answerName) {
        return selectAnswerDetailed(villager, player, questionId, answerName) == DispatchResult.COMPLETED;
    }

    /** Builds a fresh constraint-filtered menu through MCA's own response constructor. Runs no actions. */
    public static boolean sendDialogueMenu(Object villager, ServerPlayer player, String questionId) {
        if (!isVillager(villager) || player == null) {
            return false;
        }
        Object question = ref(H_GET_QUESTION, dialogues(), questionId);
        if (question == null) {
            return false;
        }
        try {
            return putQuestion(villager, player, question);
        } catch (Throwable t) {
            dev.otectus.mcaconversations.McaConversations.LOGGER.debug(
                    "could not send MCA's '{}' menu", questionId, t);
            return false;
        }
    }

    /**
     * Shows a question to the player the way MCA itself does. From 7.8.6 on that is {@code askQuestion},
     * which also records the question as pending: a menu sent past it looks right and then has every
     * answer refused.
     */
    private static boolean putQuestion(Object villager, ServerPlayer player, Object question) throws Throwable {
        if (R.has(McaBinding.ASK_QUESTION)) {
            Object handler = ref(H_INTERACTIONS, villager);
            if (handler == null) {
                return false;
            }
            H_ASK_QUESTION.invoke(handler, player, question);
            return true;
        }
        Object packet = H_NEW_DIALOGUE_RESPONSE.invoke(question, player, villager);
        if (packet == null) {
            return false;
        }
        H_SEND_TO_PLAYER.invoke(packet, player);
        return true;
    }

    /** Whether this MCA remembers which question it asked, and so can refuse an answer to another. */
    public static boolean tracksPendingQuestions() {
        return R.has(McaBinding.IS_QUESTION_PENDING);
    }

    /**
     * MCA's own word on whether this villager is waiting for an answer to {@code questionId}. Empty
     * when this MCA does not keep track. A read that fails counts as not pending.
     */
    public static java.util.Optional<Boolean> isQuestionPending(Object villager, ServerPlayer player, String questionId) {
        if (!tracksPendingQuestions()) {
            return java.util.Optional.empty();
        }
        if (!isVillager(villager) || player == null || questionId == null) {
            return java.util.Optional.of(Boolean.FALSE);
        }
        try {
            Object handler = ref(H_INTERACTIONS, villager);
            return java.util.Optional.of(handler != null
                    && (boolean) H_IS_QUESTION_PENDING.invoke(handler, player, questionId));
        } catch (Throwable t) {
            return java.util.Optional.of(Boolean.FALSE);
        }
    }

    /** Whether MCA's loaded dialogue data contains this question. */
    public static boolean hasQuestion(String questionId) {
        return questionId != null && ref(H_GET_QUESTION, dialogues(), questionId) != null;
    }

    public static boolean hasValidOpening() {
        return validOpening(ref(H_GET_QUESTION, dialogues(), "root"));
    }

    private static boolean validOpening(Object root) {
        if (!"root".equals(ref(H_QUESTION_GET_NAME, root))
                || !(ref(H_QUESTION_IS_AUTO, root) instanceof Boolean auto)) return false;
        List<Object> answers = questionAnswers(root);
        if (answers.isEmpty()) return false;
        for (Object answer : answers) {
            // MCA's automatic root legitimately uses an unnamed answer.
            if (!(ref(H_ANSWER_GET_NAME, answer) instanceof String name)
                    || (!auto && name.isBlank()) || ref(H_GET_ANSWER, root, name) != answer) return false;
            List<Object> results = answerResults(answer);
            if (results == null || results.isEmpty() || results.stream().anyMatch(java.util.Objects::isNull)) {
                return false;
            }
        }
        return true;
    }

    /** True when all reflective handles required for root dialogue initialization resolved. */
    public static boolean supportsDialogueInit() {
        return R.has(McaBinding.DIALOGUES_GET_INSTANCE)
                && R.has(McaBinding.DIALOGUES_GET_QUESTION)
                && R.has(McaBinding.QUESTION_GET_NAME)
                && R.has(McaBinding.QUESTION_IS_AUTO)
                && R.has(McaBinding.QUESTION_GET_RANDOM_ANSWER)
                && R.has(McaBinding.ANSWER_GET_NAME)
                && R.has(McaBinding.DIALOGUES_SELECT_ANSWER)
                && R.has(McaBinding.DIALOGUE_RESPONSE_NEW)
                && R.has(McaBinding.NETWORK_SEND_TO_PLAYER);
    }

    /** Replicates MCA's {@code InteractionDialogueInitMessage} server flow with pre/post-entry distinction (C06). */
    public static DispatchResult initRootDialogueDetailed(Object villager, ServerPlayer player) {
        if (!isVillager(villager) || player == null || !supportsDialogueInit()) {
            return DispatchResult.NOT_DISPATCHED;
        }
        Object dialogues = dialogues();
        Object root = ref(H_GET_QUESTION, dialogues, "root");
        if (!validOpening(root)) {
            return DispatchResult.FAILED_AFTER_ENTRY;
        }
        boolean entered = false;
        try {
            boolean auto = (boolean) H_QUESTION_IS_AUTO.invoke(root);
            if (auto) {
                entered = true;
                Object answer = H_QUESTION_GET_RANDOM_ANSWER.invoke(root);
                String qName = ref(H_QUESTION_GET_NAME, root) instanceof String s ? s : "root";
                String aName = ref(H_ANSWER_GET_NAME, answer) instanceof String s ? s : null;
                if (aName == null) return DispatchResult.FAILED_AFTER_ENTRY;
                H_SELECT_ANSWER.invoke(dialogues, villager, player, qName, aName);
                return DispatchResult.COMPLETED;
            }
            entered = true;
            return putQuestion(villager, player, root) ? DispatchResult.COMPLETED : DispatchResult.NOT_DISPATCHED;
        } catch (Throwable t) {
            if (entered) {
                dev.otectus.mcaconversations.McaConversations.LOGGER.warn(
                        "MCA initRootDialogue threw after entry: {}", t.toString());
                dev.otectus.mcaconversations.McaConversations.LOGGER.debug(
                        "MCA initRootDialogue post-entry stacktrace", t);
                return DispatchResult.FAILED_AFTER_ENTRY;
            }
            dev.otectus.mcaconversations.McaConversations.LOGGER.debug(
                    "MCA initRootDialogue failed prior to entry", t);
            return DispatchResult.NOT_DISPATCHED;
        }
    }

    /** Replicates MCA's {@code InteractionDialogueInitMessage} server flow. */
    public static boolean initRootDialogue(Object villager, ServerPlayer player) {
        return initRootDialogueDetailed(villager, player) == DispatchResult.COMPLETED;
    }

    /** True when MCA's {@code EntityCommandHandler#handle(ServerPlayer, String)} resolved. */
    public static boolean supportsVillagerCommand() {
        return R.has(McaBinding.GET_INTERACTIONS) && R.has(McaBinding.COMMAND_HANDLER_HANDLE);
    }

    /** Dispatches an interaction command directly without trailing {@code stopInteracting()}. */
    public static boolean handleVillagerCommand(Object villager, ServerPlayer player, String command) {
        if (!isVillagerLike(villager) || player == null || command == null || !supportsVillagerCommand()) {
            return false;
        }
        Object handler = ref(H_INTERACTIONS, villager);
        if (handler == null) {
            return false;
        }
        try {
            return (boolean) H_COMMAND_HANDLE.invoke(handler, player, command);
        } catch (Throwable t) {
            // The caller has taken this command over from MCA, so a failure here is a button that does
            // nothing. Say so: without this line the player's report has no trace in any log.
            dev.otectus.mcaconversations.McaConversations.LOGGER.warn(
                    "MCA's villager command '{}' failed", command, t);
            return false;
        }
    }

    /**
     * Re-runs the constraint check the GUI does at render time, because MCA's {@code selectAnswer}
     * trusts the click and does not re-validate. <b>Fails closed</b>: any unreadable step is
     * "ineligible", never "allowed".
     */
    public static boolean checkConstraints(Object villager, ServerPlayer player, String questionId,
                                           String answerName) {
        if (!isVillagerLike(villager) || player == null) {
            return false;
        }
        Object dialogues = dialogues();
        Object question = ref(H_GET_QUESTION, dialogues, questionId);
        Object answer = ref(H_GET_ANSWER, question, answerName);
        if (answer == null) {
            return false;
        }
        try {
            Object satisfied = H_ALL_MATCHING.invoke(villager, player);
            return satisfied != null && (boolean) H_VALID_FOR_CONSTRAINT.invoke(answer, satisfied);
        } catch (Throwable t) {
            return false;
        }
    }

    private static Object dialogues() {
        try {
            return H_DIALOGUES.invoke();
        } catch (Throwable t) {
            return null;
        }
    }

    /** True when MCA's {@code Question#getAnswers}, {@code Answer#getResults}, and {@code Result.fromJson} bound. */
    public static boolean supportsRootResultInjection() {
        return R.has(McaBinding.QUESTION_GET_ANSWERS)
                && R.has(McaBinding.ANSWER_GET_RESULTS)
                && R.has(McaBinding.RESULT_FROM_JSON);
    }

    /** Answers list of an opaque MCA {@code Question}, or empty on miss. */
    @SuppressWarnings("unchecked")
    public static List<Object> questionAnswers(Object question) {
        if (question == null || !R.has(McaBinding.QUESTION_GET_ANSWERS)) {
            return List.of();
        }
        try {
            Object list = H_QUESTION_GET_ANSWERS.invoke(question);
            return list instanceof List<?> raw ? (List<Object>) raw : List.of();
        } catch (Throwable t) {
            return List.of();
        }
    }

    /** Mutable results list of an opaque MCA {@code Answer}, or null if unavailable. */
    @SuppressWarnings("unchecked")
    public static List<Object> answerResults(Object answer) {
        if (answer == null || !R.has(McaBinding.ANSWER_GET_RESULTS)) {
            return null;
        }
        try {
            Object list = H_ANSWER_GET_RESULTS.invoke(answer);
            return list instanceof List<?> raw ? (List<Object>) raw : null;
        } catch (Throwable t) {
            return null;
        }
    }

    /** Parses an opaque MCA {@code Result} from JSON using {@code Result.fromJson}, or null on failure. */
    public static Object resultFromJson(com.google.gson.JsonObject json) {
        if (json == null || !R.has(McaBinding.RESULT_FROM_JSON)) {
            return null;
        }
        try {
            return H_RESULT_FROM_JSON.invoke(json);
        } catch (Throwable t) {
            return null;
        }
    }

    // ==============================================================================================
    // Relationships and the family tree
    // ==============================================================================================

    /**
     * The villager behind a relationship handle, resolved through the relationship's own world.
     *
     * <p>Takes the relationship itself — an {@code EntityRelationship}, in practice the
     * {@code BreedableRelationship} a mixin is injecting into — not the villager, which is the thing
     * being looked up. Both accessors are inherited rather than declared on any concrete relationship
     * class, which is exactly why they are reached here rather than by {@code @Shadow}; see
     * {@link McaBinding#GET_RELATIONSHIP_WORLD}.
     *
     * <p>Safe default: empty, for an unbound member, a null world, or an entity that has since been
     * unloaded.
     */
    public static Optional<Entity> relationshipVillager(Object relationship) {
        if (relationship == null) {
            return Optional.empty();
        }
        try {
            if (!(ref(H_RELATIONSHIP_WORLD, relationship) instanceof ServerLevel level)) {
                return Optional.empty();
            }
            if (!(ref(H_RELATIONSHIP_UUID, relationship) instanceof UUID uuid)) {
                return Optional.empty();
            }
            return Optional.ofNullable(level.getEntity(uuid));
        } catch (Throwable t) {
            return Optional.empty();
        }
    }

    public static Optional<UUID> partnerUuid(Object entity) {
        Object relationship = relationshipOf(entity);
        return unwrap(ref(H_PARTNER_UUID, relationship)) instanceof UUID id ? Optional.of(id) : Optional.empty();
    }

    public static Optional<String> partnerName(Object entity) {
        Object relationship = relationshipOf(entity);
        return unwrap(ref(H_PARTNER_NAME, relationship)) instanceof Component c
                ? Optional.ofNullable(c.getString())
                : Optional.empty();
    }

    public static boolean isMarried(Object entity) {
        return boolOf(H_IS_MARRIED, relationshipOf(entity));
    }

    public static boolean isMarriedTo(Object entity, UUID playerUuid) {
        Object relationship = relationshipOf(entity);
        if (relationship == null || playerUuid == null) {
            return false;
        }
        try {
            return (boolean) H_IS_MARRIED_TO.invoke(relationship, playerUuid);
        } catch (Throwable t) {
            return false;
        }
    }

    public static Optional<String> relationshipState(Object entity) {
        if (!R.has(McaBinding.REL_GET_STATE)) {
            return Optional.empty();
        }
        return Optional.ofNullable(enumName(ref(H_REL_STATE, relationshipOf(entity))));
    }

    public static boolean isEngaged(Object entity) {
        return R.has(McaBinding.REL_IS_ENGAGED) && boolOf(H_REL_ENGAGED, relationshipOf(entity));
    }

    public static boolean isEngagedWith(Object entity, UUID targetUuid) {
        return R.has(McaBinding.REL_IS_ENGAGED_WITH) && boolArg(H_REL_ENGAGED_WITH, relationshipOf(entity), targetUuid);
    }

    public static boolean isPromised(Object entity) {
        return R.has(McaBinding.REL_IS_PROMISED) && boolOf(H_REL_PROMISED, relationshipOf(entity));
    }

    public static boolean isPromisedTo(Object entity, UUID targetUuid) {
        return R.has(McaBinding.REL_IS_PROMISED_TO) && boolArg(H_REL_PROMISED_TO, relationshipOf(entity), targetUuid);
    }

    /** Resolves a possibly-unloaded villager's name from MCA's family tree. */
    public static Optional<String> familyTreeName(ServerLevel level, UUID villagerUuid) {
        if (level == null || villagerUuid == null) {
            return Optional.empty();
        }
        Object tree = staticRef(H_FAMILY_TREE_GET, level);
        Object node = unwrap(ref(H_TREE_GET_OR_EMPTY, tree, villagerUuid));
        return ref(H_NODE_NAME, node) instanceof String s && !s.isBlank() ? Optional.of(s) : Optional.empty();
    }

    /**
     * Copies the player's chosen MCA name into their family-tree node, so MCA's {@code getTranslatable}
     * addresses them by it. No-op when they never chose one.
     */
    public static void syncPlayerFamilyName(ServerPlayer player) {
        if (player == null) {
            return;
        }
        Object data = staticRef(H_SAVE_GET, player);
        if (data == null) {
            return;
        }
        if (!(ref(H_SAVE_ENTITY_DATA, data) instanceof CompoundTag tag)) {
            return;
        }
        String chosen = tag.getString("villagerName");
        if (chosen == null || chosen.isBlank()) {
            return; // never chosen a name -> keep MCA's username fallback
        }
        Object node = ref(H_SAVE_FAMILY_ENTRY, data);
        if (node == null || chosen.equals(ref(H_NODE_NAME, node))) {
            return;
        }
        try {
            H_NODE_SET_NAME.invoke(node, chosen); // setName() -> markDirty() -> persists
        } catch (Throwable ignored) {
            // Cosmetic; the vanilla username remains a correct fallback.
        }
    }

    private static Object relationshipOf(Object entity) {
        if (entity == null) {
            return null;
        }
        try {
            return unwrap(H_RELATIONSHIP_OF.invoke(entity));
        } catch (Throwable t) {
            return null;
        }
    }

    // ==============================================================================================
    // Villages
    // ==============================================================================================

    public static OptionalInt homeVillageId(Object villager) {
        Object village = homeVillage(villager);
        return village == null ? OptionalInt.empty() : villageId(village);
    }

    public static Optional<String> homeVillageName(Object villager) {
        return ref(H_VILLAGE_NAME, homeVillage(villager)) instanceof String s ? Optional.of(s) : Optional.empty();
    }

    /**
     * A village's name by id, for callers that never hold one of its residents. MCA Capitals names a
     * capital for its village, and the poller reads that for villages whose every resident is
     * unloaded. Safe default: empty.
     */
    public static Optional<String> villageName(ServerLevel level, int villageId) {
        return ref(H_VILLAGE_NAME, village(level, villageId)) instanceof String s ? Optional.of(s)
                : Optional.empty();
    }

    /** MCA's own {@code Village} object, handed back opaquely for the Townstead binding. */
    public static Optional<Object> villageHandle(ServerLevel level, int villageId) {
        return Optional.ofNullable(village(level, villageId));
    }

    public static OptionalInt nearestVillageId(ServerLevel level, BlockPos pos, int radius) {
        Object manager = staticRef(H_MANAGER_GET, level);
        if (manager == null || pos == null) {
            return OptionalInt.empty();
        }
        try {
            Object village = unwrap(H_NEAREST_VILLAGE.invoke(manager, pos, radius));
            return village == null ? OptionalInt.empty() : villageId(village);
        } catch (Throwable t) {
            return OptionalInt.empty();
        }
    }

    public static List<Entity> loadedResidents(ServerLevel level, int villageId) {
        Object residents = ref(H_GET_RESIDENTS, village(level, villageId), level);
        List<Entity> out = new ArrayList<>();
        if (residents instanceof List<?> list) {
            for (Object o : list) {
                if (o instanceof Entity e) {
                    out.add(e);
                }
            }
        }
        return out;
    }

    public static Set<UUID> residentUuids(ServerLevel level, int villageId) {
        Object stream = ref(H_RESIDENT_UUIDS, village(level, villageId));
        Set<UUID> out = new HashSet<>();
        if (stream instanceof Stream<?> s) {
            try {
                s.forEach(e -> {
                    if (e instanceof UUID id) {
                        out.add(id);
                    }
                });
            } catch (Throwable ignored) {
                return out;
            }
        }
        return out;
    }

    public static Map<UUID, String> residentNames(ServerLevel level, int villageId) {
        Object names = ref(H_RESIDENT_NAMES, village(level, villageId));
        Map<UUID, String> out = new HashMap<>();
        if (names instanceof Map<?, ?> map) {
            for (Map.Entry<?, ?> e : map.entrySet()) {
                if (e.getKey() instanceof UUID id && e.getValue() instanceof String name) {
                    out.put(id, name);
                }
            }
        }
        return out;
    }

    private static Object homeVillage(Object villager) {
        Object residency = isVillager(villager) ? ref(H_RESIDENCY, villager) : null;
        return unwrap(ref(H_HOME_VILLAGE, residency));
    }

    private static Object village(ServerLevel level, int villageId) {
        Object manager = staticRef(H_MANAGER_GET, level);
        return unwrap(ref(H_MANAGER_GET_OR_EMPTY, manager, villageId));
    }

    private static OptionalInt villageId(Object village) {
        if (village == null || !R.has(McaBinding.VILLAGE_GET_ID)) {
            return OptionalInt.empty();
        }
        try {
            return OptionalInt.of((int) H_VILLAGE_ID.invoke(village));
        } catch (Throwable t) {
            // Distinguished from a real id of 0: an unreadable village is "no village", not village 0.
            return OptionalInt.empty();
        }
    }

    /**
     * MCA's own online-TTS switch. Read so the locale hook can re-test MCA's guard verbatim rather
     * than widening it: MCA's voice packs record one audio file per base key and cannot follow a
     * personality-specific key, so overriding that check would silently break voiced dialogue.
     * Defaults to {@code true} (i.e. "leave MCA's answer alone") when unreadable.
     */
    public static boolean onlineTtsEnabled() {
        try {
            Object config = H_CONFIG_INSTANCE.invoke();
            return config == null || !(H_ONLINE_TTS.invoke(config) instanceof Boolean b) || b;
        } catch (Throwable t) {
            return true;
        }
    }

    // ==============================================================================================
    // Registering our own conditions and actions with MCA
    // ==============================================================================================

    /** One dialogue condition body. Takes the villager as a vanilla {@link Entity}, never an MCA type. */
    @FunctionalInterface
    public interface ConditionBody {
        float test(Entity villager, ItemStack stack, ServerPlayer player);
    }

    /** One dialogue action body. */
    @FunctionalInterface
    public interface ActionBody {
        void trigger(Entity villager, ServerPlayer player);
    }

    /**
     * Registers a dialogue condition under MCA's gift-predicate registry, which its dialogue JSON
     * shares.
     *
     * <p>MCA's {@code Factory}/{@code Condition} are single-abstract-method interfaces, so
     * {@link MethodHandleProxies#asInterfaceInstance} can supply them: it returns an object that
     * genuinely implements the interface, which means {@code Condition.and(..)} — a {@code default}
     * method MCA calls when a result combines conditions — is inherited rather than something we would
     * have to reimplement. A bare {@link java.lang.reflect.Proxy} would route {@code and} to the
     * invocation handler and silently break combined conditions.
     *
     * <p>The parser argument is a plain JDK {@link BiFunction} and passes through untouched.
     */
    @SuppressWarnings("unchecked")
    public static <T> void registerCondition(String key, BiFunction<JsonElement, String, T> parser,
                                             Function<T, ConditionBody> factory) {
        // The cast is safe by construction: MCA only ever calls parse(..) with what our own parser
        // returned, and the erased Factory.parse signature is the reason it arrives as Object.
        register(H_GIFT_REGISTER, GIFT_FACTORY, GIFT_CONDITION, key, parser,
                parsed -> conditionInstance(factory.apply((T) parsed)));
    }

    /** Registers a dialogue action. Same proxy mechanism as {@link #registerCondition}. */
    @SuppressWarnings("unchecked")
    public static <T> void registerAction(String key, BiFunction<JsonElement, String, T> parser,
                                          Function<T, ActionBody> factory) {
        register(H_ACTIONS_REGISTER, ACTIONS_FACTORY, ACTIONS_ACTION, key, parser,
                parsed -> actionInstance(factory.apply((T) parsed)));
    }

    @SuppressWarnings("unchecked")
    private static <T> void register(MethodHandle registrar, Class<?> factoryType, Class<?> bodyType,
                                     String key, BiFunction<JsonElement, String, T> parser,
                                     Function<Object, Object> bodyFactory) {
        if (factoryType == null || bodyType == null) {
            return; // MCA absent or reshaped; the feature simply never appears
        }
        try {
            // Function.apply erases to (Object)Object; asType narrows the return to MCA's own
            // interface so the value handed back through parse(..) passes MCA's checkcast.
            MethodHandle apply = LOOKUP
                    .findVirtual(Function.class, "apply", MethodType.methodType(Object.class, Object.class))
                    .bindTo(bodyFactory)
                    .asType(MethodType.methodType(bodyType, Object.class));
            Object factoryProxy = MethodHandleProxies.asInterfaceInstance(factoryType, apply);
            registrar.invoke(key, parser, factoryProxy);
        } catch (Throwable t) {
            // A condition MCA never learned about scores 0 and an action never fires: the dialogue
            // still loads, which is the whole point of not throwing out of registration.
            dev.otectus.mcaconversations.McaConversations.LOGGER.debug(
                    "MCA registration of '{}' failed; that binding will be inert", key, t);
        }
    }

    private static Object conditionInstance(ConditionBody body) {
        return conditionInstance(GIFT_CONDITION, VILLAGER, body);
    }

    private static Object actionInstance(ActionBody body) {
        return actionInstance(ACTIONS_ACTION, VILLAGER, body);
    }

    /**
     * Wraps one of our condition bodies as MCA's {@code GiftPredicate.Condition}.
     *
     * <p>Package-private and parameterised on the two MCA classes rather than reading the static
     * fields, so {@code McaProxyBindingTest} can drive this exact code against a real MCA jar opened
     * in a throwaway class loader. This is the one genuinely novel step in the binding — everything
     * else only ever calls <em>into</em> MCA — so it is worth being able to test rather than only
     * observe in game.
     */
    static Object conditionInstance(Class<?> conditionType, Class<?> villagerType, ConditionBody body) {
        if (body == null || conditionType == null || villagerType == null) {
            return null;
        }
        try {
            return MethodHandleProxies.asInterfaceInstance(conditionType, conditionHandle(villagerType, body));
        } catch (Throwable t) {
            return null;
        }
    }

    /**
     * The handle {@link #conditionInstance} hands to {@code MethodHandleProxies}. Split out so
     * {@code McaProxyBindingTest} can assert its type is <em>exactly</em> MCA's
     * {@code Condition.test} signature: that equality is the whole contract
     * {@link MethodHandleProxies#asInterfaceInstance} enforces, and getting it wrong is the one way
     * registration fails silently.
     */
    static MethodHandle conditionHandle(Class<?> villagerType, ConditionBody body) throws Throwable {
        return LOOKUP
                .findVirtual(ConditionBody.class, "test",
                        MethodType.methodType(float.class, Entity.class, ItemStack.class, ServerPlayer.class))
                .bindTo(body)
                // MCA's Condition.test takes VillagerEntityMCA; widening it to Entity is what lets
                // the body be written against vanilla types.
                .asType(MethodType.methodType(float.class, villagerType, ItemStack.class, ServerPlayer.class));
    }

    /** Wraps one of our action bodies as MCA's {@code Actions.Action}. See the condition twin above. */
    static Object actionInstance(Class<?> actionType, Class<?> villagerType, ActionBody body) {
        if (body == null || actionType == null || villagerType == null) {
            return null;
        }
        try {
            return MethodHandleProxies.asInterfaceInstance(actionType, actionHandle(villagerType, body));
        } catch (Throwable t) {
            return null;
        }
    }

    /** The action twin of {@link #conditionHandle}. */
    static MethodHandle actionHandle(Class<?> villagerType, ActionBody body) throws Throwable {
        return LOOKUP
                .findVirtual(ActionBody.class, "trigger",
                        MethodType.methodType(void.class, Entity.class, ServerPlayer.class))
                .bindTo(body)
                .asType(MethodType.methodType(void.class, villagerType, ServerPlayer.class));
    }

    // ==============================================================================================
    // Living-histories context capabilities (spec §7.3)
    //
    // Every accessor here answers one field of ConversationContextSnapshot. They return Optional or an
    // empty collection on any miss, so the context source can report the field UNKNOWN rather than
    // inventing a default — the whole point of the capability group (spec §10.7).
    // ==============================================================================================

    /** The exact profession registry id, {@code "minecraft:farmer"}. Empty when unbound or unset. */
    public static Optional<String> professionId(Object villager) {
        if (!isVillager(villager)) {
            return Optional.empty();
        }
        Object id = ref(H_PROFESSION_ID, villager);
        return id == null ? Optional.empty() : Optional.of(id.toString());
    }

    /** MCA's assigned chore, lowercased ({@code none}, {@code harvest}, {@code fish}…). */
    public static Optional<String> currentChore(Object villager) {
        String name = isVillager(villager) ? enumName(ref(H_CURRENT_JOB, brain(villager))) : null;
        return name == null ? Optional.empty() : Optional.of(name);
    }

    /** True while MCA's brain says the villager is panicking — ordinary initiative must stay quiet. */
    public static boolean isPanicking(Object villager) {
        return isVillager(villager) && boolOf(H_IS_PANICKING, brain(villager));
    }

    /** MCA's grieve activity ({@code ActivitiesMCA.GRIEVE}, built from {@code MCA.locate("grieve")}). */
    private static final String GRIEVE_ACTIVITY = "mca:grieve";

    /**
     * True while MCA's brain is actively running the {@code mca:grieve} activity. Reads the vanilla
     * brain activity non-mutatingly without depending on {@code VillagerBrain#shouldGrieve()}, which
     * was removed in MCA 7.8.x and mutated {@code LAST_GRIEVE} on 7.7.x.
     */
    public static boolean isGrieving(Object villager) {
        if (!isVillager(villager) || !(villager instanceof net.minecraft.world.entity.LivingEntity living)) {
            return false;
        }
        try {
            return living.getBrain().getActiveNonCoreActivity()
                    .map(activity -> GRIEVE_ACTIVITY.equals(activity.getName()))
                    .orElse(false);
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** The assigned workplace block, if MCA has one for this villager. */
    public static Optional<BlockPos> workplace(Object villager) {
        Object residency = isVillager(villager) ? ref(H_RESIDENCY, villager) : null;
        // getWorkplace() returns a bare BlockPos, not an Optional: unwrapping it would always be null.
        return ref(H_WORKPLACE, residency) instanceof BlockPos pos ? Optional.of(pos) : Optional.empty();
    }

    /** The assigned home block, dropping the dimension of MCA's {@code GlobalPos}. */
    public static Optional<BlockPos> homePos(Object villager) {
        Object residency = isVillager(villager) ? ref(H_RESIDENCY, villager) : null;
        Object global = unwrap(ref(H_HOME_POS, residency));
        if (global instanceof net.minecraft.core.GlobalPos gp) {
            return Optional.of(gp.pos());
        }
        return Optional.empty();
    }

    /**
     * Registry ids of the villager's MCA traits.
     *
     * <p>Read through {@code Traits#getTraits} and {@code Trait#getId} rather than {@code hasTrait},
     * because {@code hasTrait} has two arity-1 overloads and would need a parameter hint for something
     * the set already answers.
     */
    public static Set<String> traitIds(Object villager) {
        Object traits = isVillagerLike(villager) ? ref(H_GET_TRAITS, villager) : null;
        Object set = ref(H_TRAITS_SET, traits);
        if (!(set instanceof Iterable<?> items)) {
            return Set.of();
        }
        Set<String> out = new HashSet<>();
        for (Object trait : items) {
            // 7.7's getId() first, then 7.6's id(). An unbound member is a stub returning null, so the
            // fallback costs one null check rather than a version test.
            Object id = ref(H_TRAIT_ID, trait);
            if (id == null) {
                id = ref(H_TRAIT_ID_LEGACY, trait);
            }
            if (id != null) {
                out.add(id.toString().toLowerCase(Locale.ROOT));
            }
        }
        return Set.copyOf(out);
    }

    /**
     * Which of {@code probes} the villager is carrying at least one of.
     *
     * <p>Presence only. A count would be an economy claim, and the plan is explicit that a villager
     * may say "I have iron" and may not say "the village consumed twelve iron" (spec §12.2).
     */
    public static Set<String> inventoryTags(Object villager, Collection<String> probes) {
        if (!isVillager(villager) || probes == null || probes.isEmpty()) {
            return Set.of();
        }
        // Vanilla InventoryCarrier#getInventory compiles directly to SRG m_35311_() on Forge 1.20.1;
        // fall back to reflective method/field lookup only for non-InventoryCarrier mocks or 7.6.20.
        Object inventory = villager instanceof net.minecraft.world.entity.npc.InventoryCarrier carrier
                ? carrier.getInventory()
                : ref(H_VILLAGER_INVENTORY, villager);
        if (inventory == null) {
            inventory = ref(H_VILLAGER_INVENTORY_FIELD, villager);
        }
        if (!(inventory instanceof net.minecraft.world.Container container)) {
            return Set.of();
        }
        Set<String> found = new HashSet<>();
        try {
            for (int slot = 0; slot < container.getContainerSize(); slot++) {
                ItemStack stack = container.getItem(slot);
                if (stack == null || stack.isEmpty()) {
                    continue;
                }
                for (String probe : probes) {
                    if (found.contains(probe)) {
                        continue;
                    }
                    net.minecraft.resources.ResourceLocation id =
                            net.minecraft.resources.ResourceLocation.tryParse(probe);
                    if (id != null && stack.is(net.minecraft.tags.TagKey.create(
                            net.minecraft.core.registries.Registries.ITEM, id))) {
                        found.add(probe);
                    }
                }
            }
        } catch (Throwable t) {
            return Set.copyOf(found);
        }
        return Set.copyOf(found);
    }

    // --- Family tree, read as the authoritative social graph (spec §16.1) -------------------------

    /** True when MCA's family tree records this villager as dead — the referent-drift guard. */
    public static boolean isDeceased(ServerLevel level, UUID villagerUuid) {
        return boolOf(H_NODE_DECEASED, familyNode(level, villagerUuid));
    }

    public static Optional<UUID> partnerOf(ServerLevel level, UUID villagerUuid) {
        return nodeUuid(H_NODE_PARTNER, familyNode(level, villagerUuid));
    }

    /** Father then mother, in that order, skipping absent and MCA's zero-UUID placeholder. */
    public static List<UUID> parentsOf(ServerLevel level, UUID villagerUuid) {
        Object node = familyNode(level, villagerUuid);
        List<UUID> out = new ArrayList<>();
        nodeUuid(H_NODE_FATHER, node).ifPresent(out::add);
        nodeUuid(H_NODE_MOTHER, node).ifPresent(out::add);
        return List.copyOf(out);
    }

    public static Set<UUID> siblingsOf(ServerLevel level, UUID villagerUuid) {
        return nodeUuidSet(H_NODE_SIBLINGS, familyNode(level, villagerUuid));
    }

    public static Set<UUID> childrenOf(ServerLevel level, UUID villagerUuid) {
        return nodeUuidSet(H_NODE_CHILDREN, familyNode(level, villagerUuid));
    }

    /** A family member's profession id, so "my sister the mason" is a fact rather than a guess. */
    public static Optional<String> familyTreeProfessionId(ServerLevel level, UUID villagerUuid) {
        Object id = ref(H_NODE_PROFESSION_ID, familyNode(level, villagerUuid));
        return id == null ? Optional.empty() : Optional.of(id.toString());
    }

    /** Require readable partner, lineage and MCA attraction checks, including its gender-check config. */
    public static boolean permitsRomance(net.minecraft.world.entity.Entity villager, ServerPlayer player) {
        Object save = staticRef(H_SAVE_GET, player);
        Object family = familyNode(player.serverLevel(), villager.getUUID());
        return save != null && R.has(McaBinding.ATTRACTED_TO_PLAYER) && R.has(McaBinding.NODE_IS_RELATIVE)
                && Boolean.FALSE.equals(ref(H_NODE_RELATIVE, family, player.getUUID()))
                && Boolean.TRUE.equals(ref(H_ATTRACTION, villager, save));
    }

    public static boolean isRelative(ServerLevel level, UUID villagerUuid, UUID otherUuid) {
        return R.has(McaBinding.NODE_IS_RELATIVE)
                && boolArg(H_NODE_RELATIVE, familyNode(level, villagerUuid), otherUuid);
    }

    public static boolean isBloodRelative(ServerLevel level, UUID villagerUuid, UUID otherUuid) {
        return R.has(McaBinding.NODE_IS_BLOOD_RELATIVE)
                && boolArg(H_NODE_BLOOD_RELATIVE, familyNode(level, villagerUuid), otherUuid);
    }

    public static boolean isGrandParent(ServerLevel level, UUID villagerUuid, UUID otherUuid) {
        return R.has(McaBinding.NODE_IS_GRAND_PARENT)
                && boolArg(H_NODE_GRAND_PARENT, familyNode(level, villagerUuid), otherUuid);
    }

    public static boolean isUncle(ServerLevel level, UUID villagerUuid, UUID otherUuid) {
        return R.has(McaBinding.NODE_IS_UNCLE)
                && boolArg(H_NODE_UNCLE, familyNode(level, villagerUuid), otherUuid);
    }

    public static Optional<String> familyTreeGender(ServerLevel level, UUID villagerUuid) {
        if (!R.has(McaBinding.NODE_GENDER)) {
            return Optional.empty();
        }
        return Optional.ofNullable(enumName(ref(H_NODE_GENDER, familyNode(level, villagerUuid))));
    }

    /**
     * Reads MCA's {@code PlayerSaveData.getRelationshipState()} for an online player without
     * mutating save data, falling back to their family tree node when needed.
     */
    public static Optional<String> playerRelationshipState(ServerPlayer player) {
        if (player == null) {
            return Optional.empty();
        }
        Object data = staticRef(H_SAVE_GET, player);
        if (data != null && R.has(McaBinding.REL_GET_STATE)) {
            String state = enumName(ref(H_REL_STATE, data));
            if (state != null) {
                return Optional.of(state);
            }
        }
        return playerRelationshipState(player.serverLevel(), player.getUUID());
    }

    /**
     * Reads MCA's relationship state for a UUID using {@code PlayerSaveData.getIfPresent(level, uuid)}
     * (never creating empty save data) and falling back to the family tree node.
     */
    public static Optional<String> playerRelationshipState(ServerLevel level, UUID playerUuid) {
        if (level == null || playerUuid == null) {
            return Optional.empty();
        }
        Object data = playerSaveIfPresent(level, playerUuid);
        if (data != null && R.has(McaBinding.REL_GET_STATE)) {
            String state = enumName(ref(H_REL_STATE, data));
            if (state != null) {
                return Optional.of(state);
            }
        }
        if (R.has(McaBinding.NODE_RELATIONSHIP_STATE)) {
            String state = enumName(ref(H_NODE_REL_STATE, familyNode(level, playerUuid)));
            if (state != null) {
                return Optional.of(state);
            }
        }
        return Optional.empty();
    }

    /** Reads MCA's partner UUID for an online player. */
    public static Optional<UUID> playerPartnerUuid(ServerPlayer player) {
        if (player == null) {
            return Optional.empty();
        }
        Object data = staticRef(H_SAVE_GET, player);
        if (data != null) {
            Object raw = unwrap(ref(H_PARTNER_UUID, data));
            if (raw instanceof UUID uuid
                    && (uuid.getMostSignificantBits() != 0L || uuid.getLeastSignificantBits() != 0L)) {
                return Optional.of(uuid);
            }
            Object node = ref(H_SAVE_FAMILY_ENTRY, data);
            Optional<UUID> fromNode = nodeUuid(H_NODE_PARTNER, node);
            if (fromNode.isPresent()) {
                return fromNode;
            }
        }
        return playerPartnerUuid(player.serverLevel(), player.getUUID());
    }

    /** Reads MCA's partner UUID for a UUID without creating empty {@code PlayerSaveData}. */
    public static Optional<UUID> playerPartnerUuid(ServerLevel level, UUID playerUuid) {
        if (level == null || playerUuid == null) {
            return Optional.empty();
        }
        Object data = playerSaveIfPresent(level, playerUuid);
        if (data != null) {
            Object raw = unwrap(ref(H_PARTNER_UUID, data));
            if (raw instanceof UUID uuid
                    && (uuid.getMostSignificantBits() != 0L || uuid.getLeastSignificantBits() != 0L)) {
                return Optional.of(uuid);
            }
        }
        return nodeUuid(H_NODE_PARTNER, familyNode(level, playerUuid));
    }

    /** Reads MCA's partner display name for an online player. */
    public static Optional<String> playerPartnerName(ServerPlayer player) {
        if (player == null) {
            return Optional.empty();
        }
        Object data = staticRef(H_SAVE_GET, player);
        if (data != null && unwrap(ref(H_PARTNER_NAME, data)) instanceof Component c) {
            String s = c.getString();
            if (s != null && !s.isBlank()) {
                return Optional.of(s);
            }
        }
        return playerPartnerUuid(player).flatMap(uuid -> familyTreeName(player.serverLevel(), uuid));
    }

    /** True when the family-tree entry represents a player rather than an NPC villager. */
    public static boolean isFamilyNodePlayer(ServerLevel level, UUID entityUuid) {
        if (level == null || entityUuid == null) {
            return false;
        }
        if (R.has(McaBinding.NODE_IS_PLAYER)) {
            Object node = familyNode(level, entityUuid);
            if (node != null && boolOf(H_NODE_IS_PLAYER, node)) {
                return true;
            }
        }
        return level.getServer() != null && level.getServer().getPlayerList().getPlayer(entityUuid) != null;
    }

    private static Object playerSaveIfPresent(ServerLevel level, UUID playerUuid) {
        if (level == null || playerUuid == null || !R.has(McaBinding.PLAYER_SAVE_GET_IF_PRESENT)) {
            return null;
        }
        try {
            return unwrap(H_SAVE_GET_IF_PRESENT.invoke(level, playerUuid));
        } catch (Throwable t) {
            return null;
        }
    }

    // --- Village and buildings --------------------------------------------------------------------

    public static OptionalInt villagePopulation(ServerLevel level, int villageId) {
        if (!R.has(McaBinding.VILLAGE_GET_POPULATION)) {
            return OptionalInt.empty();
        }
        Object village = village(level, villageId);
        if (village == null) {
            return OptionalInt.empty();
        }
        try {
            return OptionalInt.of((int) H_VILLAGE_POPULATION.invoke(village));
        } catch (Throwable t) {
            return OptionalInt.empty();
        }
    }

    /** Per-player reputation inside an MCA village ({@code Village.getReputation(Player)}). */
    public static OptionalInt villageReputation(ServerLevel level, int villageId, Player player) {
        if (level == null || player == null || !R.has(McaBinding.VILLAGE_GET_REPUTATION)) {
            return OptionalInt.empty();
        }
        Object village = village(level, villageId);
        if (village == null) {
            return OptionalInt.empty();
        }
        try {
            return OptionalInt.of((int) H_VILLAGE_REPUTATION.invoke(village, player));
        } catch (Throwable t) {
            return OptionalInt.empty();
        }
    }

    /** MCA's building type token at {@code pos} ({@code library}, {@code smithy}, {@code house}…). */
    public static Optional<String> buildingTypeAt(ServerLevel level, int villageId, BlockPos pos) {
        if (pos == null) {
            return Optional.empty();
        }
        Object building = unwrap(ref(H_BUILDING_AT, village(level, villageId), pos));
        return ref(H_BUILDING_TYPE, building) instanceof String type && !type.isBlank()
                ? Optional.of(type.toLowerCase(Locale.ROOT))
                : Optional.empty();
    }

    /** Opaque MCA {@code Building} handle at {@code pos}, or null. */
    public static Optional<Object> buildingHandleAt(ServerLevel level, int villageId, BlockPos pos) {
        if (level == null || pos == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(unwrap(ref(H_BUILDING_AT, village(level, villageId), pos)));
    }

    /** Id of an opaque MCA {@code Building} handle, or empty if unreadable. */
    public static OptionalInt buildingId(Object buildingHandle) {
        if (buildingHandle == null || !R.has(McaBinding.BUILDING_GET_ID)) {
            return OptionalInt.empty();
        }
        try {
            return OptionalInt.of((int) H_BUILDING_ID.invoke(buildingHandle));
        } catch (Throwable t) {
            return OptionalInt.empty();
        }
    }

    /**
     * Every building MCA has registered for a village, as id to lowercase type token. Empty when the
     * village cannot be read — which callers must treat as "unknown", never as "everything is gone".
     */
    public static Optional<Map<Integer, String>> villageBuildings(ServerLevel level, int villageId) {
        Object village = village(level, villageId);
        if (village == null) {
            return Optional.empty();
        }
        try {
            if (!(H_VILLAGE_BUILDINGS.invoke(village) instanceof Map<?, ?> buildings)) {
                return Optional.empty();
            }
            Map<Integer, String> out = new java.util.TreeMap<>();
            for (Object building : List.copyOf(buildings.values())) {
                if (building != null && ref(H_BUILDING_TYPE, building) instanceof String type && !type.isBlank()) {
                    out.put((int) H_BUILDING_ID.invoke(building), type.toLowerCase(Locale.ROOT));
                }
            }
            return Optional.of(out);
        } catch (Throwable t) {
            return Optional.empty();
        }
    }

    public static Optional<BlockPos> villageCenter(ServerLevel level, int villageId) {
        if (!R.has(McaBinding.VILLAGE_GET_CENTER)) {
            return Optional.empty();
        }
        Object center = ref(H_VILLAGE_CENTER, village(level, villageId));
        if (center instanceof BlockPos bp) {
            return Optional.of(bp);
        }
        if (center instanceof Vec3i vec) {
            return Optional.of(new BlockPos(vec));
        }
        return Optional.empty();
    }

    public static boolean villageHasBuilding(ServerLevel level, int villageId, String buildingType) {
        if (buildingType == null || buildingType.isBlank() || !R.has(McaBinding.VILLAGE_HAS_BUILDING)) {
            return false;
        }
        return boolArg(H_VILLAGE_HAS_BUILDING, village(level, villageId), buildingType);
    }

    public static OptionalInt villageMaxPopulation(ServerLevel level, int villageId) {
        if (!R.has(McaBinding.VILLAGE_GET_MAX_POPULATION)) {
            return OptionalInt.empty();
        }
        Object village = village(level, villageId);
        if (village == null) {
            return OptionalInt.empty();
        }
        try {
            return OptionalInt.of((int) H_VILLAGE_MAX_POP.invoke(village));
        } catch (Throwable t) {
            return OptionalInt.empty();
        }
    }

    public static OptionalDouble villageTaxes(ServerLevel level, int villageId) {
        if (!R.has(McaBinding.VILLAGE_GET_TAXES)) {
            return OptionalDouble.empty();
        }
        Object village = village(level, villageId);
        if (village == null) {
            return OptionalDouble.empty();
        }
        try {
            return OptionalDouble.of((float) H_VILLAGE_TAXES.invoke(village));
        } catch (Throwable t) {
            return OptionalDouble.empty();
        }
    }

    private static Object familyNode(ServerLevel level, UUID villagerUuid) {
        if (level == null || villagerUuid == null) {
            return null;
        }
        Object tree = staticRef(H_FAMILY_TREE_GET, level);
        return unwrap(ref(H_TREE_GET_OR_EMPTY, tree, villagerUuid));
    }

    /** MCA writes an all-zero UUID where a relation is absent; that is "nobody", not a resident. */
    private static Optional<UUID> nodeUuid(MethodHandle handle, Object node) {
        Object value = ref(handle, node);
        if (value instanceof UUID uuid
                && (uuid.getMostSignificantBits() != 0L || uuid.getLeastSignificantBits() != 0L)) {
            return Optional.of(uuid);
        }
        return Optional.empty();
    }

    private static Set<UUID> nodeUuidSet(MethodHandle handle, Object node) {
        Object value = ref(handle, node);
        if (!(value instanceof Iterable<?> items)) {
            return Set.of();
        }
        Set<UUID> out = new HashSet<>();
        for (Object item : items) {
            if (item instanceof UUID uuid
                    && (uuid.getMostSignificantBits() != 0L || uuid.getLeastSignificantBits() != 0L)) {
                out.add(uuid);
            }
        }
        return Set.copyOf(out);
    }

    // ==============================================================================================
    // Shared containment
    // ==============================================================================================

    private static Object ref(MethodHandle handle, Object receiver) {
        // The receiver null-check is not redundant with the stub contract: a *bound* handle would
        // throw NullPointerException on the receiver cast that asType inserted.
        if (receiver == null) {
            return null;
        }
        try {
            return handle.invoke(receiver);
        } catch (Throwable t) {
            return null;
        }
    }

    private static Object ref(MethodHandle handle, Object receiver, Object a) {
        if (receiver == null) {
            return null;
        }
        try {
            return handle.invoke(receiver, a);
        } catch (Throwable t) {
            return null;
        }
    }

    /** A static member: no receiver slot, so null arguments are the caller's business, not ours. */
    private static Object staticRef(MethodHandle handle, Object a) {
        if (a == null) {
            return null;
        }
        try {
            return handle.invoke(a);
        } catch (Throwable t) {
            return null;
        }
    }

    private static boolean boolOf(MethodHandle handle, Object receiver) {
        if (receiver == null) {
            return false;
        }
        try {
            return (boolean) handle.invoke(receiver);
        } catch (Throwable t) {
            return false;
        }
    }

    private static boolean boolArg(MethodHandle handle, Object receiver, Object arg) {
        if (receiver == null || arg == null) {
            return false;
        }
        try {
            return (boolean) handle.invoke(receiver, arg);
        } catch (Throwable t) {
            return false;
        }
    }

    private static Object unwrap(Object maybeOptional) {
        return maybeOptional instanceof Optional<?> opt ? opt.orElse(null) : null;
    }

    /** Lowercased {@code name()} of an MCA enum value, or null — how every enum read leaves this class. */
    private static String enumName(Object value) {
        return value instanceof Enum<?> e ? e.name().toLowerCase(Locale.ROOT) : null;
    }

    // ==============================================================================================
    // MCA's speech association — physical client only (feedback remediation §2.2)
    // ==============================================================================================

    /**
     * MCA's speech association, resolved from {@link McaBinding#CLIENT_MANIFEST} under the root this
     * class already matched.
     *
     * <p>A separate holder on purpose: its static initialiser loads MCA's {@code SpeechManager}, a
     * client class, so it must run only when client code first asks — never from this class's own
     * initialiser, which runs on dedicated servers too. Nothing here can throw; every accessor returns
     * its documented empty value when a member is unbound.
     */
    public static final class Speech {

        private static final McaBinding.Resolution C = resolveClientQuietly();
        private static final MethodHandle H_COMMON = C.handle(McaBinding.SPEECH_COMMON_INSTANCE);
        private static final MethodHandle H_LAST_KEY = C.handle(McaBinding.SPEECH_LAST_RESOLVED_KEY);
        private static final MethodHandle H_SET_LAST_KEY = C.handle(McaBinding.SPEECH_LAST_RESOLVED_KEY_SET);
        private static final MethodHandle H_TRANSLATIONS = C.handle(McaBinding.SPEECH_TRANSLATIONS);
        private static final MethodHandle H_APPLY_FALLBACK = C.handle(McaBinding.DIALOGUE_APPLY_FALLBACK);
        private static final MethodHandle H_APPLY_FALLBACK_GATED = C.handle(McaBinding.DIALOGUE_APPLY_FALLBACK_GATED);
        private static final MethodHandle H_EXPANDED_PERSONALITY = C.handle(McaBinding.CLIENT_EXPANDED_PERSONALITY);
        private static final MethodHandle H_MANAGER = C.handle(McaBinding.SPEECH_MANAGER_INSTANCE);
        private static final MethodHandle H_ON_CHAT_MESSAGE = C.handle(McaBinding.SPEECH_ON_CHAT_MESSAGE);
        private static final MethodHandle H_TTS_MODEL = C.handle(McaBinding.CONFIG_ONLINE_TTS_MODEL);

        private Speech() {
        }

        private static McaBinding.Resolution resolveClientQuietly() {
            try {
                return McaBinding.resolveClientAgainst(McaHandles.class.getClassLoader(), R.root());
            } catch (Throwable t) {
                return McaBinding.absent();
            }
        }

        /** The client resolution, for diagnostics. */
        public static McaBinding.Resolution resolution() {
            return C;
        }

        /** True when the association can be read and written at all. */
        public static boolean available() {
            return C.has(McaBinding.SPEECH_COMMON_INSTANCE) && C.has(McaBinding.SPEECH_TRANSLATIONS)
                    && C.has(McaBinding.SPEECH_LAST_RESOLVED_KEY_SET)
                    && (C.has(McaBinding.DIALOGUE_APPLY_FALLBACK) || C.has(McaBinding.DIALOGUE_APPLY_FALLBACK_GATED));
        }

        private static Object common() {
            try {
                return H_COMMON.invoke();
            } catch (Throwable t) {
                return null;
            }
        }

        /** MCA's {@code CommonSpeechManager.lastResolvedKey}, or null. */
        public static String lastResolvedKey() {
            Object common = common();
            return common != null && ref(H_LAST_KEY, common) instanceof String key ? key : null;
        }

        /** Writes {@code lastResolvedKey}. False when it could not be written. */
        public static boolean setLastResolvedKey(String key) {
            Object common = common();
            if (common == null) {
                return false;
            }
            try {
                H_SET_LAST_KEY.invoke(common, key);
                return C.has(McaBinding.SPEECH_LAST_RESOLVED_KEY_SET);
            } catch (Throwable t) {
                return false;
            }
        }

        /** MCA's {@code translations} map (component contents to resolved key), or null. */
        @SuppressWarnings("unchecked")
        public static Map<Object, String> translations() {
            Object common = common();
            return common != null && ref(H_TRANSLATIONS, common) instanceof Map<?, ?> map
                    ? (Map<Object, String>) map : null;
        }

        /**
         * {@code DialogueType.applyFallback(key)}: the variant this client resolves the key to. MCA 7.8.0-beta.1
         * added a gate, {@code applyFallback(key, MCAClient::useExpandedPersonalityTranslations)}; this passes
         * MCA's own gate so the key resolved here is the one MCA's language hook resolved (1.8.4).
         */
        public static String applyFallback(String key) {
            try {
                Object resolved = C.has(McaBinding.DIALOGUE_APPLY_FALLBACK_GATED)
                        ? H_APPLY_FALLBACK_GATED.invoke(key, (java.util.function.BooleanSupplier) Speech::expandedPersonality)
                        : H_APPLY_FALLBACK.invoke(key);
                return resolved instanceof String text ? text : null;
            } catch (Throwable t) {
                return null;
            }
        }

        private static boolean expandedPersonality() {
            try {
                return (boolean) H_EXPANDED_PERSONALITY.invoke();
            } catch (Throwable t) {
                return false;
            }
        }

        /** MCA's configured online TTS model name, or null when it cannot be read. */
        public static String onlineTtsModel() {
            try {
                Object config = H_CONFIG_INSTANCE.invoke();
                return config != null && ref(H_TTS_MODEL, config) instanceof String model ? model : null;
            } catch (Throwable t) {
                return null;
            }
        }

        /** Hands one line to MCA's speech exactly as its own villager-message handler does. */
        public static boolean onChatMessage(Component line, UUID speaker) {
            try {
                Object manager = H_MANAGER.invoke();
                if (manager == null || !C.has(McaBinding.SPEECH_ON_CHAT_MESSAGE)) {
                    return false;
                }
                H_ON_CHAT_MESSAGE.invoke(manager, line, speaker);
                return true;
            } catch (Throwable t) {
                return false;
            }
        }
    }
}
