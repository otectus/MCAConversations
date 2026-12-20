package dev.otectus.mcaconversations.client.dialogue.cinematic;

import dev.otectus.mcaconversations.client.dialogue.cinematic.CinematicTextures.Icon;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Resolves unique, cohesive 32x32 RPG pixel-art icons from {@link CinematicTextures#ICONS} (and
 * optional verified external sprites) so every option across every CINEMATIC menu and drawer is
 * visually distinct without stamped blotches or raw block textures.
 */
public final class CinematicOptionArt {

    public record Sprite(ResourceLocation texture, int u, int v, int srcW, int srcH, int width, int height) {
        static Sprite icon(Icon icon) {
            return new Sprite(CinematicTextures.ICONS, icon.u(), icon.v(),
                    CinematicTextures.ICON_SIZE, CinematicTextures.ICON_SIZE,
                    CinematicTextures.ICON_ATLAS_SIZE, CinematicTextures.ICON_ATLAS_SIZE);
        }

        void draw(GuiGraphics g, int x, int y, float alpha) {
            CinematicNineSlice.blitSprite(g, texture, x, y, 16, 16, u, v, srcW, srcH, width, height, alpha);
        }
    }

    private static final Map<String, Icon> EXACT = new HashMap<>();

    static {
        // Navigation / back / lapse
        put(Icon.BACK, "back", "backarrow", "lapse", "return");
        put(Icon.VERB_LEAVE, "leave", "close");

        // Conversations hub categories
        put(Icon.NEW_STAR, "attention");
        put(Icon.CHITCHAT_MUG, "chitchat");
        put(Icon.PROFESSION_ANVIL, "profession", "professions");
        put(Icon.VILLAGE_ROOFS, "village");
        put(Icon.EVENTS_BELL, "events");
        put(Icon.MIND, "personal", "mind");
        put(Icon.RELATIONSHIPS, "relationships", "familytree");
        put(Icon.TOWNSTEAD_LANTERN, "townstead");
        put(Icon.FAMILY_HEARTH, "heartstead");
        put(Icon.GROUP, "mobcompat");
        put(Icon.BABBLE, "babble");

        // Heartstead subtopics & actions
        put(Icon.WELLBEING_POTION, "heartstead_needs_moods");
        put(Icon.DAILY_SUNDIAL, "heartstead_daily_life");
        put(Icon.US_TWIN_HEARTS, "heartstead_relationships_romance");
        put(Icon.FOOD_BREAD, "heartstead_restaurants_food");
        put(Icon.JOKE_ANIMAL, "heartstead_pets_zoo");
        put(Icon.VILLAGE_ROOFS, "heartstead_settlement_village");
        put(Icon.QUESTS, "heartstead_favors_quests");
        put(Icon.PROF_GUARD, "heartstead_rpg_military");
        put(Icon.UTIL_SETTINGS, "open_heartstead_aerial", "open_heartstead_skills", "open_heartstead_missions");
        put(Icon.QUEST_COMBAT, "recruit_troop", "guard_patrol", "defend_village");
        put(Icon.ACTIVITIES, "invite_dinner", "invite_zoo", "invite_walk", "invite_fish", "comfort", "encourage", "celebrate");

        // MCA native main dialogue options
        put(Icon.RPS_HAND, "rock_paper_scissor");
        put(Icon.RPS_ROCK, "rock");
        put(Icon.RPS_PAPER, "paper");
        put(Icon.RPS_SCISSORS, "scissor", "scissors");
        put(Icon.HIRE, "hire");
        put(Icon.HIRE_LONG, "long");
        put(Icon.STAY, "stay");
        put(Icon.APOLOGIZE, "apologize");
        put(Icon.RUMORS, "rumors", "rumor");
        put(Icon.CHAT_BUBBLES, "chat", "talk", "start_talk");
        put(Icon.JOKE, "joke");
        put(Icon.JOKE_CREATIVE, "creative");
        put(Icon.JOKE_ANIMAL, "animal");
        put(Icon.JOKE_MONSTER, "monster");
        put(Icon.STORY, "story", "generic");
        put(Icon.STORY_EXPLORE, "exploring");
        put(Icon.STORY_NETHER, "nether");
        put(Icon.STORY_DRAGON, "enderdragon");
        put(Icon.STORY_WITHER, "wither");
        put(Icon.HUG, "hug");
        put(Icon.FLIRT, "flirt");
        put(Icon.KISS, "kiss");
        put(Icon.PROCREATE, "procreate");
        put(Icon.WEDDING_RINGS, "procreate_engaged");
        put(Icon.DIVORCE_PAPERS, "divorcepapers");
        put(Icon.DIVORCE_INITIATE, "divorceinitiate", "divorce");
        put(Icon.ADOPT, "adopt");
        put(Icon.GREET_WAVE, "short", "kind");
        put(Icon.EXECUTE_AXE, "illager_ways");
        put(Icon.WELLBEING_POTION, "witch_craft");
        put(Icon.SEASON_LEAF, "ribbit_ways");
        put(Icon.MASTERY_HAMMER, "dwarf_ways");
        put(Icon.CRIME_PURSE, "goblin_ways");
        put(Icon.SECRET_KEY, "kobold_ways");
        put(Icon.WORK_FISHING, "sea_dweller_ways");
        put(Icon.MOVE_BOOTS, "wanderer_ways");
        put(Icon.FEELINGS_FLAME, "arcane_ways");
        put(Icon.PROF_GUARD, "service_ways");
        put(Icon.APOLOGIZE, "surrender_parley");
        put(Icon.NEW_STAR, "redeemed_life");
        put(Icon.SHAKE_HAND, "shake_hand", "handshake");
        put(Icon.VERB_ACCEPT, "confirm", "accept", "yes", "agree", "offer_redemption");
        put(Icon.VERB_DECLINE, "cancel", "decline", "refuse", "refuse_rudely");

        // Chitchat
        put(Icon.DAY_SUN, "day", "reveal");
        put(Icon.FOOD_BREAD, "food", "share", "meal");
        put(Icon.WEATHER_CLOUD, "weather");
        put(Icon.SEASON_LEAF, "season");
        put(Icon.ROUTINE_WATCH, "routine");

        // Profession & Work
        put(Icon.WORK, "work");
        put(Icon.WORK_OFFER, "work_offer");
        put(Icon.WORK_FISHING, "fishing");
        put(Icon.WORK_HARVESTING, "harvesting");
        put(Icon.WORK_HUNTING, "hunting");
        put(Icon.WORK_CHOPPING, "chopping");
        put(Icon.STOP_WORKING, "stopworking");
        put(Icon.PROF_NONE, "none");
        put(Icon.PROF_GUARD, "guard");
        put(Icon.PROF_ARCHER, "archer");

        // Village & Realm
        put(Icon.PEOPLE_TRIO, "people");
        put(Icon.LAUREL_STANDING, "standing");
        put(Icon.NEIGHBOUR_GATE, "neighbour", "neighbor");
        put(Icon.LOCATION, "place");
        put(Icon.STANDING, "crown");
        put(Icon.COURT_GAVEL, "court");
        put(Icon.NOBLE_HOUSE, "house");
        put(Icon.REALM_CASTLE, "realm");
        put(Icon.GUILD_SEAL, "guild_contact", "guild");
        put(Icon.REALM_COURT, "realm_court", "kingdom_politics_staffing", "kingdom_diplomacy");
        put(Icon.LOCATION, "kingdom_local_affairs", "kingdom_public_concerns");
        put(Icon.TRADE, "kingdom_treasury");
        put(Icon.COURT_GAVEL, "kingdom_justice");
        put(Icon.ARMOR, "kingdom_defence");

        // Events & Story Topics
        put(Icon.INFORMATION, "news", "information", "explain", "tell_more");
        put(Icon.NOTICED_SPYGLASS, "noticed");
        put(Icon.SHARED_HISTORY, "shared_history", "stories");

        // Personal
        put(Icon.LIFE_QUILL, "life", "letters");
        put(Icon.DREAMS_MOON, "dreams");
        put(Icon.FEARS_SHADOW, "fears");
        put(Icon.HOPES_SPROUT, "hopes");
        put(Icon.FEELINGS_FLAME, "feelings");
        put(Icon.REGRETS_HOURGLASS, "regrets");
        put(Icon.SECRET_KEY, "secret");
        put(Icon.INTERESTS_LYRE, "interests");
        put(Icon.VALUES_COMPASS, "values");
        put(Icon.PLAYER_HELM, "player");
        put(Icon.ORIGIN_ROOTS, "origin");
        put(Icon.CAMPFIRE_NIGHT, "vampirism_night_routine");
        put(Icon.AGE_OAK, "werewolves_after_the_change");
        put(Icon.PROF_GUARD, "vampirism_hunter_watch");
        put(Icon.EVENTS_BELL, "vampirism_village_shadow");
        put(Icon.WEDDING_RINGS, "romantic_engagement_and_vows");
        put(Icon.WEATHER_CLOUD, "romantic_shared_umbrella");
        put(Icon.CHAT_BUBBLES, "social_expansion_correspondence");
        put(Icon.APOLOGIZE, "social_expansion_repair");

        // Relationships & Family
        put(Icon.US_TWIN_HEARTS, "us");
        put(Icon.FAMILY_HEARTH, "family");
        put(Icon.CHILDREN_STAR, "their_children", "checkin_child");
        put(Icon.HEART, "happy", "romance", "affection");
        put(Icon.FIRST_MET, "firstmet");
        put(Icon.FUTURE_HORIZON, "future");
        put(Icon.WORRIES_CLOUD, "worries");
        put(Icon.FAMILY_TREE, "ask_parent");
        put(Icon.MEMORIES_ALBUM, "memories");

        // Townstead
        put(Icon.WELLBEING_POTION, "wellbeing");
        put(Icon.DAILY_SUNDIAL, "daily_rhythm");
        put(Icon.MASTERY_HAMMER, "mastery");
        put(Icon.AGE_OAK, "age_and_life");
        put(Icon.ROOTS_GOLD, "roots", "open_heritage", "heritage");
        put(Icon.TOWNSTEAD_LANTERN, "townstead", "townstead_more", "pose", "give_hat", "townstead_persona_leave");
        put(Icon.HOME, "home_and_place", "home");
        put(Icon.CAMPFIRE_NIGHT, "community");
        put(Icon.CALENDAR_PAGE, "calendar");

        // MCA Actions & Locations
        put(Icon.TRADE, "trade");
        put(Icon.INVENTORY, "inventory");
        put(Icon.GIFT, "gift");
        put(Icon.PICK_UP, "pick_up");
        put(Icon.FOLLOW, "follow");
        put(Icon.MOVE_BOOTS, "move");
        put(Icon.HORSE, "ridehorse", "horse");
        put(Icon.ARMOR, "armor");
        put(Icon.EXECUTE_AXE, "execute");
        put(Icon.PARDON_DOVE, "pardon");
        put(Icon.SETHOME_PIN, "sethome");
        put(Icon.SETWORKPLACE_SIGN, "setworkplace", "workplace");
        put(Icon.GOHOME_DOOR, "gohome");
        put(Icon.SOCIAL_JOURNAL, "social_journal", "journal");

        // Common scene & arc dialogue responses
        put(Icon.VERB_ENCOURAGE, "encourage", "honest", "proud", "steady", "commit", "temper", "advise");
        put(Icon.VERB_ASK, "ask", "ask_more", "ask_progress", "ask_how", "ask_detail", "ask_later");
        put(Icon.VERB_LENS, "probe", "check_in", "ask_what_helps", "ask_since", "ask_who_knows", "reference");
        put(Icon.VERB_COMFORT, "comfort", "warm", "reassure", "validate", "just_listen", "sympathise", "give_space");
        put(Icon.VERB_CHALLENGE, "challenge", "doubt", "press", "dismiss", "brush_off");
        put(Icon.VERB_PRAISE, "praise", "celebrate", "admire", "value", "say_it_matters");
        put(Icon.VERB_PROMISE, "promise", "keep_promise", "recall_promise", "hold_you_to_it");
        put(Icon.VERB_PLAN, "plan", "offer_plan", "refine", "practical", "name_a_step", "offer_step");
        put(Icon.VERB_THANKS, "thank", "thanks", "say_thanks", "thank_you_for_telling", "glad", "glad_it_helped");
        put(Icon.VERB_EYE, "connect", "ill_find_out", "what_i_know", "ask_next");
        put(Icon.ACTIVITIES, "help", "offer_to_help");
        put(Icon.SHAKE_HAND, "offer_hands");
        put(Icon.VERB_PLAN, "help_solve");
        put(Icon.WORK_OFFER, "offer");
        put(Icon.CRIME_COIN, "offer_anyway", "ask_terms", "ask_coin");
        put(Icon.STORY_EXPLORE, "settled", "settling", "spent_night");

        // Crime actions (every CrimeActionIds entry mapped distinctly)
        put(Icon.CRIME_PURSE, "pickpocket", "mug", "rob", "extort", "steal");
        put(Icon.CRIME_SHACKLES, "restrain", "cuff", "tie", "hogtie");
        put(Icon.VERB_LENS, "search", "frisk", "inspect_suspect");
        put(Icon.CRIME_QUILL, "report", "report_crime", "accuse", "file_report", "open_case");
        put(Icon.CRIME_JAIL, "handover", "guard_handover", "escort_prisoner", "arrest", "imprison");
        put(Icon.CRIME_MASK, "mask", "disguise", "conspire", "bribe_lookout", "ask_escape_help");
        put(Icon.CRIME_LOCKPICK, "lockpick", "escape", "pick_lock");
        put(Icon.CRIME_BADGE, "enlist", "guard_enlist", "badge", "duty", "guard_duty");
        put(Icon.CRIME_COIN, "bail", "pay_bail", "pay_fine", "restitution", "pay_ransom");
        put(Icon.CRIME_STOP, "surrender", "yield");
        put(Icon.EVENTS_BELL, "call_for_help");
        put(Icon.HIRE_LONG, "ransom");
        put(Icon.COURT_GAVEL, "settle_case");
        put(Icon.SECRET_KEY, "release_captive");
        put(Icon.SHAKE_HAND, "rescue");
        put(Icon.TRADE, "fence_trade");
        put(Icon.NOTICED_SPYGLASS, "ask_lookout");
        put(Icon.JOKE_CREATIVE, "ask_distraction");
        put(Icon.WORK, "civic_service");
        put(Icon.REALM_COURT, "royal_decree");
        put(Icon.CHAT_BUBBLES, "guard_interview");
        put(Icon.INFORMATION, "inspect_cases");

        // Presentation settings & drawers
        put(Icon.SET_STYLE, "style");
        put(Icon.SET_CAMERA, "cinematic_camera");
        put(Icon.SET_HUD, "cinematic_hide_hud");
        put(Icon.SET_AUTO, "cinematic_auto_dialogue");
        put(Icon.SET_SCALE, "dialogue_scale", "scale");
        put(Icon.SET_SPEED, "text_speed", "reveal");
        put(Icon.SET_MOTION, "motion");
        put(Icon.SET_HINTS, "hints");
        put(Icon.SET_VOLUME, "volume", "signals");
        put(Icon.SET_SPEECH, "spoken_lines");
        put(Icon.SET_MUTE, "mute_villager", "mute_category", "unmute_category");
        put(Icon.SET_RESET, "reset");
        put(Icon.ROUTINE_WATCH, "remind_later");
        put(Icon.STORY, "invitations");
        put(Icon.LIFE_QUILL, "letters");
    }

    private static void put(Icon icon, String... keys) {
        for (String key : keys) {
            EXACT.put(key, icon);
        }
    }

    private static final List<Icon> INQUIRY_RING = List.of(
            Icon.VERB_ASK, Icon.VERB_LENS, Icon.VERB_EYE, Icon.LIFE_QUILL,
            Icon.INFORMATION, Icon.NOTICED_SPYGLASS, Icon.TOWNSTEAD_LANTERN,
            Icon.VALUES_COMPASS, Icon.ROUTINE_WATCH, Icon.CALENDAR_PAGE, Icon.QUESTS
    );

    private static final List<Icon> SOCIAL_RING = List.of(
            Icon.VERB_ENCOURAGE, Icon.VERB_COMFORT, Icon.VERB_PRAISE, Icon.VERB_THANKS,
            Icon.VERB_PROMISE, Icon.VERB_PLAN, Icon.VERB_CHALLENGE, Icon.VERB_ACCEPT,
            Icon.VERB_DECLINE, Icon.VERB_LEAVE, Icon.CHAT_BUBBLES, Icon.HEART,
            Icon.US_TWIN_HEARTS, Icon.SHAKE_HAND, Icon.APOLOGIZE, Icon.ACTIVITIES
    );

    private static final List<Icon> ACTION_RING = List.of(
            Icon.ACTIONS, Icon.TRADE, Icon.INVENTORY, Icon.GIFT, Icon.PICK_UP,
            Icon.FOLLOW, Icon.STAY, Icon.MOVE_BOOTS, Icon.HORSE, Icon.ARMOR,
            Icon.PROFESSIONS_BADGE, Icon.SETHOME_PIN, Icon.SETWORKPLACE_SIGN,
            Icon.GOHOME_DOOR, Icon.EXECUTE_AXE, Icon.PARDON_DOVE
    );

    private static final List<Icon> QUEST_RING = List.of(
            Icon.QUESTS, Icon.QUEST_READY, Icon.QUEST_ACTIVE, Icon.QUEST_COMBAT,
            Icon.QUEST_PROJECT, Icon.STORY_EXPLORE, Icon.MASTERY_HAMMER, Icon.WORK_OFFER,
            Icon.PEOPLE_TRIO, Icon.LOCATION, Icon.CALENDAR_PAGE, Icon.TRADE
    );

    private static final List<Icon> CRIME_RING = List.of(
            Icon.CRIME, Icon.CRIME_PURSE, Icon.CRIME_SHACKLES, Icon.CRIME_QUILL,
            Icon.CRIME_JAIL, Icon.CRIME_MASK, Icon.CRIME_LOCKPICK, Icon.CRIME_BADGE,
            Icon.CRIME_COIN, Icon.CRIME_STOP, Icon.COURT_GAVEL, Icon.VERB_LENS,
            Icon.EXECUTE_AXE, Icon.PARDON_DOVE
    );

    @Nullable
    public static Icon resolveExact(@Nullable String key) {
        if (key == null || key.isBlank()) {
            return null;
        }
        return EXACT.get(key.toLowerCase(Locale.ROOT));
    }

    /** Semantic fallback when an answer or widget key is dynamically generated (e.g. {@code ask_*}). */
    public static Icon resolveSemantic(@Nullable String idOrKey, Icon fallback) {
        if (idOrKey == null || idOrKey.isBlank()) {
            return fallback;
        }
        String raw = idOrKey.toLowerCase(Locale.ROOT);
        String tail = raw.substring(raw.lastIndexOf('.') + 1);
        Icon direct = EXACT.get(tail);
        if (direct != null) {
            return direct;
        }
        int underscore = tail.indexOf('_');
        if (underscore > 0) {
            String suffix = tail.substring(underscore + 1);
            Icon bySuffix = EXACT.get(suffix);
            if (bySuffix != null) {
                return bySuffix;
            }
        }
        if (tail.contains("coin") || tail.contains("pay") || tail.contains("price") || tail.contains("bail")
                || tail.contains("ransom") || tail.contains("unpaid")) {
            return Icon.CRIME_COIN;
        }
        if (tail.contains("blade") || tail.contains("sword") || tail.contains("raid") || tail.contains("fight")
                || tail.contains("bolt") || tail.contains("slay")) {
            return Icon.QUEST_COMBAT;
        }
        if (tail.contains("farm") || tail.contains("wheat") || tail.contains("harvest") || tail.contains("seed")) {
            return Icon.WORK_HARVESTING;
        }
        if (tail.contains("fish")) {
            return Icon.WORK_FISHING;
        }
        if (tail.contains("wood") || tail.contains("beam") || tail.contains("saw") || tail.contains("door")
                || tail.contains("stair") || tail.contains("chair") || tail.contains("furniture")) {
            return Icon.WORK_CHOPPING;
        }
        if (tail.contains("letter") || tail.contains("written") || tail.contains("write")) {
            return Icon.LIFE_QUILL;
        }
        if (tail.contains("child") || tail.contains("cradle")) {
            return Icon.CHILDREN_STAR;
        }
        if (tail.contains("teach") || tail.contains("learn") || tail.contains("book") || tail.contains("know")) {
            return Icon.INFORMATION;
        }
        if (tail.contains("when") || tail.contains("days") || tail.contains("time") || tail.contains("often")
                || tail.contains("waiting") || tail.contains("queue")) {
            return Icon.ROUTINE_WATCH;
        }
        if (tail.contains("who") || tail.contains("people") || tail.contains("name") || tail.contains("someone")) {
            return Icon.PEOPLE_TRIO;
        }
        if (tail.contains("where") || tail.contains("place") || tail.contains("home") || tail.contains("village")) {
            return Icon.LOCATION;
        }
        if (tail.contains("mask") || tail.contains("secret") || tail.contains("hide")) {
            return Icon.CRIME_MASK;
        }
        if (tail.contains("jail") || tail.contains("cell") || tail.contains("prison") || tail.contains("custody")) {
            return Icon.CRIME_JAIL;
        }
        if (tail.contains("arrest") || tail.contains("handover") || tail.contains("shackle") || tail.contains("cuff")) {
            return Icon.CRIME_SHACKLES;
        }
        if (tail.contains("steal") || tail.contains("mug") || tail.contains("rob") || tail.contains("purse")
                || tail.contains("pickpocket")) {
            return Icon.CRIME_PURSE;
        }
        if (tail.contains("frisk") || tail.contains("search") || tail.contains("inspect")) {
            return Icon.VERB_LENS;
        }
        if (tail.contains("ask_") || tail.startsWith("ask")) {
            return Icon.VERB_ASK;
        }
        if (tail.contains("thank") || tail.contains("grat")) {
            return Icon.VERB_THANKS;
        }
        if (tail.contains("promise")) {
            return Icon.VERB_PROMISE;
        }
        if (tail.contains("comfort") || tail.contains("listen") || tail.contains("apolog")) {
            return Icon.VERB_COMFORT;
        }
        if (tail.contains("praise") || tail.contains("admire")) {
            return Icon.VERB_PRAISE;
        }
        if (tail.contains("leave") || tail.contains("bye") || tail.contains("farewell")) {
            return Icon.VERB_LEAVE;
        }
        if (underscore > 0) {
            Icon byPrefix = EXACT.get(tail.substring(0, underscore));
            if (byPrefix != null) {
                return byPrefix;
            }
        }
        return fallback;
    }

    /** Per-list icon tracker ensuring every visible option row receives a unique, polished icon. */
    public static final class UniqueResolver {
        private final Set<Icon> used = EnumSet.noneOf(Icon.class);

        public Icon claim(String id, Icon preferred, String categoryId) {
            Icon resolved = resolveSemantic(id, preferred);
            if (used.add(resolved)) {
                return resolved;
            }
            List<Icon> ring = switch (categoryId == null ? "" : categoryId) {
                case CinematicMenuModel.CAT_QUESTS -> QUEST_RING;
                case CinematicMenuModel.CAT_CRIME -> CRIME_RING;
                case CinematicMenuModel.CAT_ACTIONS, CinematicMenuModel.CAT_WORK -> ACTION_RING;
                case CinematicMenuModel.CAT_CONVERSATIONS ->
                        (id != null && id.contains("ask")) ? INQUIRY_RING : SOCIAL_RING;
                default -> SOCIAL_RING;
            };
            int start = id == null ? 0 : Math.floorMod(id.hashCode(), ring.size());
            for (int i = 0; i < ring.size(); i++) {
                Icon candidate = ring.get((start + i) % ring.size());
                if (used.add(candidate)) {
                    return candidate;
                }
            }
            for (Icon candidate : Icon.values()) {
                if (isUtilityOnly(candidate)) {
                    continue;
                }
                if (used.add(candidate)) {
                    return candidate;
                }
            }
            return resolved;
        }

        private static boolean isUtilityOnly(Icon icon) {
            return icon == Icon.UTIL_HEART || icon == Icon.UTIL_PEOPLE
                    || icon == Icon.UTIL_HISTORY || icon == Icon.UTIL_SETTINGS
                    || icon == Icon.LOCKED;
        }
    }

    /** Resolves an intuitive icon for a quest card when it has no ItemStack preview. */
    public static Icon resolveQuestIcon(@Nullable String status, @Nullable String titleOrId) {
        if ("READY".equalsIgnoreCase(status)) {
            return Icon.QUEST_READY;
        }
        if ("IN_PROGRESS".equalsIgnoreCase(status)) {
            return Icon.QUEST_ACTIVE;
        }
        String text = titleOrId == null ? "" : titleOrId.toLowerCase(Locale.ROOT);
        if (text.contains("slay") || text.contains("kill") || text.contains("hunt")
                || text.contains("combat") || text.contains("raid") || text.contains("guard")) {
            return Icon.QUEST_COMBAT;
        }
        if (text.contains("build") || text.contains("project") || text.contains("repair")
                || text.contains("craft") || text.contains("forge")) {
            return Icon.QUEST_PROJECT;
        }
        if (text.contains("explore") || text.contains("scout") || text.contains("map")
                || text.contains("visit") || text.contains("find")) {
            return Icon.STORY_EXPLORE;
        }
        if (text.contains("deliver") || text.contains("gather") || text.contains("harvest")
                || text.contains("supply") || text.contains("crop")) {
            return Icon.WORK_HARVESTING;
        }
        if (text.contains("talk") || text.contains("speak") || text.contains("ask")
                || text.contains("message") || text.contains("news")) {
            return Icon.CHAT_BUBBLES;
        }
        return Icon.QUESTS;
    }

    /** Resolves an intuitive icon for an MCA: Crime action row. */
    public static Icon resolveCrimeIcon(@Nullable String actionPath, @Nullable String categoryName) {
        if (actionPath != null) {
            Icon exact = EXACT.get(actionPath.toLowerCase(Locale.ROOT));
            if (exact != null) {
                return exact;
            }
            Icon semantic = resolveSemantic(actionPath, Icon.CRIME);
            if (semantic != Icon.CRIME) {
                return semantic;
            }
        }
        if (categoryName == null) {
            return Icon.CRIME;
        }
        return switch (categoryName.toUpperCase(Locale.ROOT)) {
            case "COERCE" -> Icon.CRIME_PURSE;
            case "RESTRAIN" -> Icon.CRIME_SHACKLES;
            case "REPORT" -> Icon.CRIME_QUILL;
            case "INVESTIGATE" -> Icon.VERB_LENS;
            case "ENFORCE" -> Icon.CRIME_BADGE;
            case "RESOLVE" -> Icon.COURT_GAVEL;
            case "CONSPIRE" -> Icon.CRIME_MASK;
            default -> Icon.CRIME;
        };
    }

    static Sprite forOption(CinematicMenuModel.OptionEntry option, UniqueResolver resolver) {
        if (option.customIconTexture() != null && isTextureAvailable(option.customIconTexture())) {
            return new Sprite(option.customIconTexture(), option.customU(), option.customV(),
                    option.customW(), option.customH(), option.texW(), option.texH());
        }
        String key = option.mcaButtonId().isEmpty()
                ? EcosystemWidgetHarvester.extractKey(option.label())
                : option.mcaButtonId();
        Icon unique = resolver.claim(key, option.fallbackIcon(), option.categoryId());
        return Sprite.icon(unique);
    }

    static Sprite forDrawerKey(String key, UniqueResolver resolver) {
        Icon unique = resolver.claim(key, CinematicTextures.resolveForButtonId(key), "drawer");
        return Sprite.icon(unique);
    }

    private static boolean isTextureAvailable(ResourceLocation texture) {
        try {
            Minecraft mc = Minecraft.getInstance();
            return mc != null && mc.getResourceManager() != null
                    && mc.getResourceManager().getResource(texture).isPresent();
        } catch (Throwable ignored) {
            return false;
        }
    }

    private CinematicOptionArt() {
    }
}
