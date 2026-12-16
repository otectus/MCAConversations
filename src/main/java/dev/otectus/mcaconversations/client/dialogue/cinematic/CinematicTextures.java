package dev.otectus.mcaconversations.client.dialogue.cinematic;

import net.minecraft.resources.ResourceLocation;

import java.util.Locale;

/**
 * Texture locations and 32x32 pixel-art icon atlas coordinates for the CINEMATIC GUI.
 */
public final class CinematicTextures {

    private static final String MOD_ID = "mcaconversations";

    public static final ResourceLocation PANEL_CHARCOAL = tex("textures/gui/cinematic/panel_charcoal.png");
    public static final ResourceLocation PANEL_PARCHMENT = tex("textures/gui/cinematic/panel_parchment.png");
    public static final ResourceLocation PARCHMENT_TAIL = tex("textures/gui/cinematic/parchment_tail.png");
    public static final ResourceLocation NAMEPLATE_FRAME = tex("textures/gui/cinematic/nameplate_frame.png");
    public static final ResourceLocation PORTRAIT_FRAME = tex("textures/gui/cinematic/portrait_frame.png");
    public static final ResourceLocation SELECTION_CYAN = tex("textures/gui/cinematic/selection_cyan.png");
    public static final ResourceLocation ROW_IDLE = tex("textures/gui/cinematic/row_idle.png");
    public static final ResourceLocation ROW_HOVER = tex("textures/gui/cinematic/row_hover.png");
    public static final ResourceLocation ROW_DISABLED = tex("textures/gui/cinematic/row_disabled.png");
    public static final ResourceLocation UTILITY_BUTTON = tex("textures/gui/cinematic/utility_button.png");
    public static final ResourceLocation ORNAMENTS = tex("textures/gui/cinematic/ornaments.png");
    public static final ResourceLocation ICONS = tex("textures/gui/cinematic/icons.png");
    public static final ResourceLocation STAT_ICONS = tex("textures/gui/cinematic/stat_icons.png");
    public static final ResourceLocation STAT_WIDGETS = tex("textures/gui/cinematic/stat_widgets.png");

    public static final int ICON_ATLAS_SIZE = 512;
    public static final int ICON_SIZE = 32;
    public static final int STAT_ICON_ATLAS_W = 128;
    public static final int STAT_ICON_ATLAS_H = 16;
    public static final int STAT_ICON_CELL = 16;
    public static final int STAT_ICON_DRAW_SIZE = 12;
    public static final int STAT_WIDGETS_W = 64;
    public static final int STAT_WIDGETS_H = 32;

    /** Crisp 12x12 pixel-art stat icons centered inside 16x16 cells in {@link #STAT_ICONS}. */
    public enum StatIcon {
        HEALTH(0),
        HUNGER(1),
        THIRST(2),
        ENERGY(3),
        TEMPERATURE(4),
        SCHEDULE(5),
        FARMER(6),
        COOK(7);

        private final int col;

        StatIcon(int col) {
            this.col = col;
        }

        public int u() {
            return col * STAT_ICON_CELL;
        }

        public int v() {
            return 0;
        }

        public int tightU() {
            return col * STAT_ICON_CELL + 2;
        }

        public int tightV() {
            return 2;
        }
    }

    /** Coordinates inside the 512x512 {@link #ICONS} atlas (16x16 grid of 32x32 pixel-art sprites). */
    public enum Icon {
        // Row 0: Categories & Core
        CONVERSATIONS(0, 0),
        STORIES(1, 0),
        INFORMATION(2, 0),
        RELATIONSHIPS(3, 0),
        ACTIVITIES(4, 0),
        ACTIONS(5, 0),
        WORK(6, 0),
        QUESTS(7, 0),
        CHAT_BUBBLES(8, 0),
        CRIME(9, 0),
        STANDING(10, 0),
        FAMILY_TREE(11, 0),
        SOCIAL_JOURNAL(12, 0),
        CAMPFIRE_NIGHT(13, 0),
        TOWNSTEAD_LANTERN(14, 0),
        GROUP(15, 0),

        // Row 1: Core Topics & MCA Main Dialogues
        JOKE(0, 1),
        LOCATION(1, 1),
        RUMORS(2, 1),
        STORY(3, 1),
        MIND(4, 1),
        HEART(5, 1),
        GIFT(6, 1),
        TRADE(7, 1),
        JOKE_CREATIVE(8, 1),
        JOKE_ANIMAL(9, 1),
        JOKE_MONSTER(10, 1),
        STORY_EXPLORE(11, 1),
        STORY_NETHER(12, 1),
        STORY_DRAGON(13, 1),
        STORY_WITHER(14, 1),
        BABBLE(15, 1),

        // Row 2: Villager Orders, Equipment & Professions
        FOLLOW(0, 2),
        STAY(1, 2),
        HOME(2, 2),
        ARMOR(3, 2),
        HORSE(4, 2),
        INVENTORY(5, 2),
        PICK_UP(6, 2),
        MOVE_BOOTS(7, 2),
        EXECUTE_AXE(8, 2),
        PARDON_DOVE(9, 2),
        PROFESSIONS_BADGE(10, 2),
        PROF_NONE(11, 2),
        PROF_GUARD(12, 2),
        PROF_ARCHER(13, 2),
        SETHOME_PIN(14, 2),
        SETWORKPLACE_SIGN(15, 2),

        // Row 3: Utilities, Work Chores & Hire
        UTIL_HEART(0, 3),
        UTIL_PEOPLE(1, 3),
        UTIL_HISTORY(2, 3),
        UTIL_SETTINGS(3, 3),
        BACK(4, 3),
        LOCKED(5, 3),
        NEW_STAR(6, 3),
        GOHOME_DOOR(7, 3),
        WORK_FISHING(8, 3),
        WORK_HARVESTING(9, 3),
        WORK_HUNTING(10, 3),
        WORK_CHOPPING(11, 3),
        STOP_WORKING(12, 3),
        HIRE(13, 3),
        HIRE_LONG(14, 3),
        APOLOGIZE(15, 3),

        // Row 4: Social Gestures & Family
        RPS_HAND(0, 4),
        HUG(1, 4),
        KISS(2, 4),
        FLIRT(3, 4),
        RPS_ROCK(4, 4),
        RPS_PAPER(5, 4),
        RPS_SCISSORS(6, 4),
        GREET_WAVE(7, 4),
        SHAKE_HAND(8, 4),
        PROCREATE(9, 4),
        WEDDING_RINGS(10, 4),
        ADOPT(11, 4),
        DIVORCE_PAPERS(12, 4),
        DIVORCE_INITIATE(13, 4),
        US_TWIN_HEARTS(14, 4),
        FAMILY_HEARTH(15, 4),

        // Row 5: Chitchat, Profession, Village & Realm
        CHITCHAT_MUG(0, 5),
        DAY_SUN(1, 5),
        FOOD_BREAD(2, 5),
        WEATHER_CLOUD(3, 5),
        SEASON_LEAF(4, 5),
        ROUTINE_WATCH(5, 5),
        PROFESSION_ANVIL(6, 5),
        WORK_OFFER(7, 5),
        VILLAGE_ROOFS(8, 5),
        PEOPLE_TRIO(9, 5),
        LAUREL_STANDING(10, 5),
        NEIGHBOUR_GATE(11, 5),
        COURT_GAVEL(12, 5),
        NOBLE_HOUSE(13, 5),
        REALM_CASTLE(14, 5),
        GUILD_SEAL(15, 5),

        // Row 6: Personal, Events & Children
        REALM_COURT(0, 6),
        EVENTS_BELL(1, 6),
        NOTICED_SPYGLASS(2, 6),
        SHARED_HISTORY(3, 6),
        LIFE_QUILL(4, 6),
        DREAMS_MOON(5, 6),
        FEARS_SHADOW(6, 6),
        HOPES_SPROUT(7, 6),
        FEELINGS_FLAME(8, 6),
        REGRETS_HOURGLASS(9, 6),
        SECRET_KEY(10, 6),
        INTERESTS_LYRE(11, 6),
        VALUES_COMPASS(12, 6),
        PLAYER_HELM(13, 6),
        ORIGIN_ROOTS(14, 6),
        CHILDREN_STAR(15, 6),

        // Row 7: Relationships, Townstead & Scene Verbs
        FIRST_MET(0, 7),
        FUTURE_HORIZON(1, 7),
        WORRIES_CLOUD(2, 7),
        MEMORIES_ALBUM(3, 7),
        WELLBEING_POTION(4, 7),
        DAILY_SUNDIAL(5, 7),
        MASTERY_HAMMER(6, 7),
        AGE_OAK(7, 7),
        ROOTS_GOLD(8, 7),
        CALENDAR_PAGE(9, 7),
        VERB_ENCOURAGE(10, 7),
        VERB_ASK(11, 7),
        VERB_LENS(12, 7),
        VERB_COMFORT(13, 7),
        VERB_CHALLENGE(14, 7),
        VERB_PRAISE(15, 7),

        // Row 8: Verbs, Quests & Crime
        VERB_PROMISE(0, 8),
        VERB_PLAN(1, 8),
        VERB_ACCEPT(2, 8),
        VERB_DECLINE(3, 8),
        VERB_LEAVE(4, 8),
        QUEST_READY(5, 8),
        QUEST_ACTIVE(6, 8),
        QUEST_COMBAT(7, 8),
        QUEST_PROJECT(8, 8),
        CRIME_PURSE(9, 8),
        CRIME_SHACKLES(10, 8),
        CRIME_QUILL(11, 8),
        CRIME_JAIL(12, 8),
        CRIME_MASK(13, 8),
        CRIME_LOCKPICK(14, 8),
        CRIME_BADGE(15, 8),

        // Row 9: Crime & Settings
        CRIME_COIN(0, 9),
        CRIME_STOP(1, 9),
        SET_STYLE(2, 9),
        SET_CAMERA(3, 9),
        SET_HUD(4, 9),
        SET_AUTO(5, 9),
        SET_SCALE(6, 9),
        SET_SPEED(7, 9),
        SET_MOTION(8, 9),
        SET_HINTS(9, 9),
        SET_VOLUME(10, 9),
        SET_SPEECH(11, 9),
        SET_MUTE(12, 9),
        SET_RESET(13, 9),
        VERB_EYE(14, 9),
        VERB_THANKS(15, 9);

        private final int u;
        private final int v;

        Icon(int col, int row) {
            this.u = col * ICON_SIZE;
            this.v = row * ICON_SIZE;
        }

        public int u() {
            return u;
        }

        public int v() {
            return v;
        }
    }

    private CinematicTextures() {
    }

    private static ResourceLocation tex(String path) {
        return ResourceLocation.tryBuild(MOD_ID, path);
    }

    /** Resolves an intuitive 16x16 icon for a dialogue question + answer id. */
    public static Icon resolveForDialogueAnswer(String questionId, String answerId) {
        String q = questionId == null ? "" : questionId.toLowerCase(Locale.ROOT);
        String a = answerId == null ? "" : answerId.toLowerCase(Locale.ROOT);
        Icon direct = CinematicOptionArt.resolveExact(a);
        if (direct != null) {
            return direct;
        }
        if (q.endsWith(".joke") || q.equals("joke")) {
            return switch (a) {
                case "creative" -> Icon.JOKE_CREATIVE;
                case "animal" -> Icon.JOKE_ANIMAL;
                case "monster" -> Icon.JOKE_MONSTER;
                default -> Icon.JOKE;
            };
        }
        if (q.endsWith(".story") || q.equals("story")) {
            return switch (a) {
                case "exploring" -> Icon.STORY_EXPLORE;
                case "nether" -> Icon.STORY_NETHER;
                case "enderdragon" -> Icon.STORY_DRAGON;
                case "wither" -> Icon.STORY_WITHER;
                default -> Icon.STORY;
            };
        }
        if (q.contains("cat.personal")) {
            return Icon.MIND;
        }
        if (q.contains("cat.profession")) {
            return Icon.PROFESSION_ANVIL;
        }
        if (q.contains("cat.village")) {
            return Icon.VILLAGE_ROOFS;
        }
        if (q.contains("cat.townstead")) {
            return Icon.TOWNSTEAD_LANTERN;
        }
        if (q.contains("cat.events")) {
            return Icon.EVENTS_BELL;
        }
        if (q.contains("cat.relationships")) {
            return Icon.US_TWIN_HEARTS;
        }
        return CinematicOptionArt.resolveSemantic(a, Icon.CONVERSATIONS);
    }

    /** Resolves an intuitive 16x16 icon for an MCA interaction button identifier or sibling widget key. */
    public static Icon resolveForButtonId(String identifier) {
        if (identifier == null || identifier.isBlank()) {
            return Icon.ACTIONS;
        }
        String id = identifier.toLowerCase(Locale.ROOT);
        Icon exact = CinematicOptionArt.resolveExact(id.substring(id.lastIndexOf('.') + 1));
        if (exact != null) {
            return exact;
        }
        return CinematicOptionArt.resolveSemantic(id, Icon.ACTIONS);
    }
}
