package dev.otectus.mcaconversations.compat.mobcompat;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.compat.mca.McaHandles;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Installs species- and subrole-aware greetings into MCA's automatic {@code root} dialogue
 * question on every datapack reload.
 *
 * <p>Precedence is calibrated to sit cleanly between {@code MCAMobCompatibility}'s own
 * owner-serving lines (weight {@code 100}) and MCA's generic greetings ({@code 5..30}):
 * <ul>
 *   <li>Calmly surrendered (betrayed before): weight {@code 94}; Calmly surrendered (default): {@code 92}</li>
 *   <li>Redeemed former outlaw (betrayed before: {@code 91}; warm 25+ hearts: {@code 90}; default: {@code 88})</li>
 *   <li>Distinctive sub-role overrides (e.g. Dwarf King, Goblin Drunk, Ribbit Guard, Kobold
 *       Pirate, Vinery Winemaker, Pillager, Evoker/Conjurer, Recruit Noble, Worker Cook):
 *       weight {@code 85}</li>
 *   <li>General species greetings (all 12 MobCompat species, including warm vs guarded splits):
 *       weight {@code 80}</li>
 * </ul>
 * Gated by both {@code conversations_enabled: "mobcompat_root"} and {@code conversations_mobcompat}
 * so disabling {@code [mobcompat] rootGreetings} sinks every added entry back to zero and restores
 * untouched vanilla MCA greetings immediately.
 */
public final class MobCompatRootDialogue {

    private static final String ROOT_QUESTION = "root";
    private static final int SPECIES_WEIGHT = 80;
    private static final int SUBROLE_WEIGHT = 85;
    private static final int REDEEMED_WEIGHT = 10000;
    private static final int REDEEMED_WARM_WEIGHT = 10050;
    private static final int REDEEMED_BETRAYED_WEIGHT = 10100;
    private static final int SURRENDER_WEIGHT = 10200;
    private static final int SURRENDER_BETRAYED_WEIGHT = 10400;
    /**
     * What an unmet condition subtracts. It has to outweigh every weight above on its own: MCA adds the
     * chances of all conditions that hold and rolls whatever is left above zero, so a smaller sink lets a
     * greeting for a surrendered outlaw win on a villager who never was one.
     */
    static final int SINK_WEIGHT = -1_000_000;

    private static final Set<Object> EXTENDED_ANSWERS = Collections.synchronizedSet(
            Collections.newSetFromMap(new WeakHashMap<>()));

    private static final List<MobCompatSubRole> FEATURED_SUBROLES = List.of(
            MobCompatSubRole.PILLAGER,
            MobCompatSubRole.ILLAGER_CONJURER,
            MobCompatSubRole.DWARF_KING,
            MobCompatSubRole.GOBLIN_DRUNK,
            MobCompatSubRole.RIBBIT_GUARD,
            MobCompatSubRole.KOBOLD_PIRATE,
            MobCompatSubRole.WANDERING_WINEMAKER,
            MobCompatSubRole.RECRUIT_NOBLE,
            MobCompatSubRole.WORKER_COOK,
            MobCompatSubRole.FACTION_KNIGHT_LEADER,
            MobCompatSubRole.MILLAGER_LANCER,
            MobCompatSubRole.MILLAGER_DOCTOR);

    private MobCompatRootDialogue() {
    }

    /**
     * Injects species &amp; role root greeting results into MCA's loaded {@code root} question map.
     * Safe no-op if optional MCA {@code Result.fromJson} handles are unavailable or {@code root} is immutable.
     */
    public static int installInto(Map<String, Object> questions) {
        if (questions == null || !McaHandles.supportsRootResultInjection()) {
            return 0;
        }
        Object rootQuestion = questions.get(ROOT_QUESTION);
        if (rootQuestion == null) {
            return 0;
        }
        try {
            List<Object> answers = McaHandles.questionAnswers(rootQuestion);
            if (answers.isEmpty()) {
                return 0;
            }
            Object rootAnswer = answers.get(0);
            if (EXTENDED_ANSWERS.contains(rootAnswer)) {
                return 0;
            }
            List<Object> targetResults = McaHandles.answerResults(rootAnswer);
            if (targetResults == null) {
                return 0;
            }
            List<JsonObject> specs = buildRootResultJsons();
            List<Object> built = new ArrayList<>(specs.size());
            for (JsonObject spec : specs) {
                Object result = McaHandles.resultFromJson(spec);
                if (result != null) {
                    built.add(result);
                }
            }
            if (built.isEmpty()) {
                return 0;
            }
            targetResults.addAll(built);
            EXTENDED_ANSWERS.add(rootAnswer);
            return built.size();
        } catch (UnsupportedOperationException immutable) {
            McaConversations.LOGGER.debug("MCA root dialogue results list is unmodifiable; skipping MobCompat root injection");
            return 0;
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("Failed to install MobCompat root greetings", t);
            return 0;
        }
    }

    /** Pure JSON spec builder so structure and gates can be verified in JUnit without MCA classes. */
    public static List<JsonObject> buildRootResultJsons() {
        List<JsonObject> out = new ArrayList<>();
        out.add(surrenderRootJson("betrayed", SURRENDER_BETRAYED_WEIGHT, true));
        out.add(surrenderRootJson("calm", SURRENDER_WEIGHT, false));
        out.add(redeemedRootJson("betrayed", REDEEMED_BETRAYED_WEIGHT, false, true));
        out.add(redeemedRootJson("warm", REDEEMED_WARM_WEIGHT, true, false));
        out.add(redeemedRootJson("default", REDEEMED_WEIGHT, false, false));
        for (MobCompatSubRole role : FEATURED_SUBROLES) {
            out.add(subRoleResultJson(role));
        }
        for (MobCompatSpecies species : MobCompatSpecies.values()) {
            out.add(speciesResultJson(species, false));
            if (!species.defaultHostile()) {
                out.add(speciesResultJson(species, true));
            }
        }
        return List.copyOf(out);
    }

    private static JsonObject surrenderRootJson(String variant, int weight, boolean requireBetrayed) {
        JsonObject root = new JsonObject();
        root.addProperty("baseChance", 0);

        JsonArray conditions = new JsonArray();
        conditions.add(featureCond("conversations_enabled", "mobcompat_root", weight));
        conditions.add(featureCond("conversations_disabled", "mobcompat_root", SINK_WEIGHT));
        conditions.add(featureCond("conversations_enabled", "mobcompat_surrender", 0));
        conditions.add(featureCond("conversations_disabled", "mobcompat_surrender", SINK_WEIGHT));

        JsonObject match = new JsonObject();
        match.addProperty("chance", 0);
        JsonObject query = new JsonObject();
        query.addProperty("surrender_stage", "surrendered");
        if (requireBetrayed) {
            query.addProperty("min_betrayals", 1);
        }
        match.add("conversations_mobcompat", query);
        conditions.add(match);

        JsonObject miss = new JsonObject();
        miss.addProperty("chance", SINK_WEIGHT);
        JsonObject notQuery = new JsonObject();
        notQuery.addProperty("surrender_stage", "surrendered");
        if (requireBetrayed) {
            notQuery.addProperty("min_betrayals", 1);
        }
        notQuery.addProperty("not", true);
        miss.add("conversations_mobcompat", notQuery);
        conditions.add(miss);

        root.add("conditions", conditions);
        root.add("actions", sayAndMain("conversations.mobcompat.root.surrendered." + variant));
        return root;
    }

    private static JsonObject redeemedRootJson(String variant, int weight, boolean warm, boolean requireBetrayed) {
        JsonObject root = new JsonObject();
        root.addProperty("baseChance", 0);

        JsonArray conditions = new JsonArray();
        conditions.add(featureCond("conversations_enabled", "mobcompat_root", weight));
        conditions.add(featureCond("conversations_disabled", "mobcompat_root", SINK_WEIGHT));
        conditions.add(featureCond("conversations_enabled", "mobcompat_surrender", 0));
        conditions.add(featureCond("conversations_disabled", "mobcompat_surrender", SINK_WEIGHT));

        JsonObject match = new JsonObject();
        match.addProperty("chance", 0);
        JsonObject query = new JsonObject();
        query.addProperty("redeemed", true);
        if (requireBetrayed) {
            query.addProperty("min_betrayals", 1);
        }
        match.add("conversations_mobcompat", query);
        conditions.add(match);

        JsonObject miss = new JsonObject();
        miss.addProperty("chance", SINK_WEIGHT);
        JsonObject notQuery = new JsonObject();
        notQuery.addProperty("redeemed", true);
        if (requireBetrayed) {
            notQuery.addProperty("min_betrayals", 1);
        }
        notQuery.addProperty("not", true);
        miss.add("conversations_mobcompat", notQuery);
        conditions.add(miss);

        if (warm) {
            JsonObject hearts = new JsonObject();
            hearts.addProperty("chance", 0);
            hearts.addProperty("hearts_min", 25);
            conditions.add(hearts);
            JsonObject heartsMiss = new JsonObject();
            heartsMiss.addProperty("chance", SINK_WEIGHT);
            heartsMiss.addProperty("hearts_max", 24);
            conditions.add(heartsMiss);
        } else if (!requireBetrayed) {
            JsonObject heartsMax = new JsonObject();
            heartsMax.addProperty("chance", 0);
            heartsMax.addProperty("hearts_max", 24);
            conditions.add(heartsMax);
            JsonObject heartsOverflow = new JsonObject();
            heartsOverflow.addProperty("chance", SINK_WEIGHT);
            heartsOverflow.addProperty("hearts_min", 25);
            conditions.add(heartsOverflow);
        }

        root.add("conditions", conditions);
        root.add("actions", sayAndMain("conversations.mobcompat.root.redeemed." + variant));
        return root;
    }

    private static JsonObject speciesResultJson(MobCompatSpecies species, boolean warm) {
        JsonObject root = new JsonObject();
        root.addProperty("baseChance", 0);

        JsonArray conditions = new JsonArray();
        conditions.add(featureCond("conversations_enabled", "mobcompat_root", warm ? SPECIES_WEIGHT + 2 : SPECIES_WEIGHT));
        conditions.add(featureCond("conversations_disabled", "mobcompat_root", SINK_WEIGHT));

        JsonObject match = new JsonObject();
        match.addProperty("chance", 0);
        JsonObject query = new JsonObject();
        query.addProperty("species", species.id());
        match.add("conversations_mobcompat", query);
        conditions.add(match);

        JsonObject miss = new JsonObject();
        miss.addProperty("chance", SINK_WEIGHT);
        JsonObject notQuery = new JsonObject();
        notQuery.addProperty("species", species.id());
        notQuery.addProperty("not", true);
        miss.add("conversations_mobcompat", notQuery);
        conditions.add(miss);
        addSurrenderAndRedeemedSinks(conditions);

        if (warm) {
            JsonObject hearts = new JsonObject();
            hearts.addProperty("chance", 0);
            hearts.addProperty("hearts_min", 25);
            conditions.add(hearts);
            JsonObject heartsMiss = new JsonObject();
            heartsMiss.addProperty("chance", SINK_WEIGHT);
            heartsMiss.addProperty("hearts_max", 24);
            conditions.add(heartsMiss);
        }

        root.add("conditions", conditions);

        String suffix = warm ? species.id() + ".warm" : species.id();
        root.add("actions", sayAndMain("conversations.mobcompat.root." + suffix));
        return root;
    }

    private static JsonObject subRoleResultJson(MobCompatSubRole role) {
        JsonObject root = new JsonObject();
        root.addProperty("baseChance", 0);

        JsonArray conditions = new JsonArray();
        conditions.add(featureCond("conversations_enabled", "mobcompat_root", SUBROLE_WEIGHT));
        conditions.add(featureCond("conversations_disabled", "mobcompat_root", SINK_WEIGHT));

        JsonObject match = new JsonObject();
        match.addProperty("chance", 0);
        JsonObject query = new JsonObject();
        query.addProperty("subrole", role.id());
        match.add("conversations_mobcompat", query);
        conditions.add(match);

        JsonObject miss = new JsonObject();
        miss.addProperty("chance", SINK_WEIGHT);
        JsonObject notQuery = new JsonObject();
        notQuery.addProperty("subrole", role.id());
        notQuery.addProperty("not", true);
        miss.add("conversations_mobcompat", notQuery);
        conditions.add(miss);
        addSurrenderAndRedeemedSinks(conditions);

        root.add("conditions", conditions);
        root.add("actions", sayAndMain("conversations.mobcompat.root.role." + role.id()));
        return root;
    }

    private static void addSurrenderAndRedeemedSinks(JsonArray conditions) {
        JsonObject surrenderedSink = new JsonObject();
        surrenderedSink.addProperty("chance", SINK_WEIGHT);
        JsonObject surrenderedQuery = new JsonObject();
        surrenderedQuery.addProperty("surrender_stage", "surrendered");
        surrenderedSink.add("conversations_mobcompat", surrenderedQuery);
        conditions.add(surrenderedSink);

        JsonObject redeemedSink = new JsonObject();
        redeemedSink.addProperty("chance", SINK_WEIGHT);
        JsonObject redeemedQuery = new JsonObject();
        redeemedQuery.addProperty("redeemed", true);
        redeemedSink.add("conversations_mobcompat", redeemedQuery);
        conditions.add(redeemedSink);
    }

    private static JsonObject featureCond(String key, String featureId, int chance) {
        JsonObject obj = new JsonObject();
        obj.addProperty("chance", chance);
        obj.addProperty(key, featureId);
        return obj;
    }

    private static JsonObject sayAndMain(String phrase) {
        JsonObject actions = new JsonObject();
        JsonObject say = new JsonObject();
        say.addProperty("phrase", phrase);
        actions.add("conversations_say", say);
        actions.addProperty("next", "main");
        return actions;
    }
}
