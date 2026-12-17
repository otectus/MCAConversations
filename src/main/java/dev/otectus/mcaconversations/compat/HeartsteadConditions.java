package dev.otectus.mcaconversations.compat;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.otectus.mcaconversations.McaConversationsConfig;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Locale;

/**
 * Pure-Minecraft dialogue condition parser and evaluator for Heartstead ({@code pueblovivo}),
 * scoring {@code 0.0f} whenever Heartstead or its relevant capability toggle is disabled/absent.
 */
public final class HeartsteadConditions {

    public static final String NEED = "conversations_heartstead_need";
    public static final String MOOD = "conversations_heartstead_mood";
    public static final String ACTIVITY = "conversations_heartstead_activity";
    public static final String SOCIAL = "conversations_heartstead_social";
    public static final String BUSINESS = "conversations_heartstead_business";
    public static final String PET_ZOO = "conversations_heartstead_pet_zoo";
    public static final String SETTLEMENT = "conversations_heartstead_settlement";
    public static final String QUEST = "conversations_heartstead_quest";
    public static final String RPG = "conversations_heartstead_rpg";
    public static final String CAPABILITY = "conversations_heartstead_capability";

    public static final List<String> TYPES = List.of(
            NEED, MOOD, ACTIVITY, SOCIAL, BUSINESS, PET_ZOO, SETTLEMENT, QUEST, RPG, CAPABILITY);

    public sealed interface Query permits NeedQuery, MoodQuery, ActivityQuery, SocialQuery,
            BusinessQuery, PetZooQuery, SettlementQuery, QuestQuery, RpgQuery, CapabilityQuery {
    }

    public record NeedQuery(String need, float min, float max, String band) implements Query {
    }

    public record MoodQuery(String mood, @Nullable Boolean positive, String hasMoodlet, int minScore,
                            int maxScore) implements Query {
    }

    public record ActivityQuery(String activity, String slot, @Nullable Boolean urgent,
                                @Nullable Boolean busy) implements Query {
    }

    public record SocialQuery(@Nullable Boolean hasFriend, @Nullable Boolean hasRival,
                              int minBonds, @Nullable Boolean hasGossip) implements Query {
    }

    public record BusinessQuery(@Nullable Boolean isChef, @Nullable Boolean hasVenue,
                                String venueType) implements Query {
    }

    public record PetZooQuery(@Nullable Boolean hasPet, @Nullable Boolean hasZoo,
                              int minAnimals) implements Query {
    }

    public record SettlementQuery(int minRank, int minProsperity, int minBuildings) implements Query {
    }

    public record QuestQuery(String state, @Nullable Boolean available, @Nullable Boolean active,
                             @Nullable Boolean turnin, boolean avoidMcaQuestsOverlap) implements Query {
    }

    public record RpgQuery(@Nullable Boolean combatant, int minLevel, String classId,
                           @Nullable Boolean hasOrder) implements Query {
    }

    public record CapabilityQuery(HeartsteadCapability capability) implements Query {
    }

    private HeartsteadConditions() {
    }

    public static Query parse(String type, JsonElement json) {
        if (json == null || !json.isJsonObject()) {
            throw new IllegalArgumentException(type + " requires a JSON object");
        }
        JsonObject obj = json.getAsJsonObject();
        return switch (type) {
            case NEED -> new NeedQuery(
                    str(obj, "need", "lowest"),
                    flt(obj, "min", Float.NEGATIVE_INFINITY),
                    flt(obj, "max", Float.POSITIVE_INFINITY),
                    str(obj, "band", ""));
            case MOOD -> new MoodQuery(
                    str(obj, "mood", ""),
                    optBool(obj, "positive"),
                    str(obj, "has_moodlet", ""),
                    integer(obj, "min_score", Integer.MIN_VALUE),
                    integer(obj, "max_score", Integer.MAX_VALUE));
            case ACTIVITY -> new ActivityQuery(
                    str(obj, "activity", ""),
                    str(obj, "slot", ""),
                    optBool(obj, "urgent"),
                    optBool(obj, "busy"));
            case SOCIAL -> new SocialQuery(
                    optBool(obj, "has_friend"),
                    optBool(obj, "has_rival"),
                    integer(obj, "min_bonds", 0),
                    optBool(obj, "has_gossip"));
            case BUSINESS -> new BusinessQuery(
                    optBool(obj, "is_chef"),
                    optBool(obj, "has_venue"),
                    str(obj, "venue_type", ""));
            case PET_ZOO -> new PetZooQuery(
                    optBool(obj, "has_pet"),
                    optBool(obj, "has_zoo"),
                    integer(obj, "min_animals", 0));
            case SETTLEMENT -> new SettlementQuery(
                    integer(obj, "min_rank", 0),
                    integer(obj, "min_prosperity", 0),
                    integer(obj, "min_buildings", 0));
            case QUEST -> new QuestQuery(
                    str(obj, "state", ""),
                    optBool(obj, "available"),
                    optBool(obj, "active"),
                    optBool(obj, "turnin"),
                    bool(obj, "avoid_mca_quests_overlap", false));
            case RPG -> new RpgQuery(
                    optBool(obj, "combatant"),
                    integer(obj, "min_level", 0),
                    str(obj, "class_id", ""),
                    optBool(obj, "has_order"));
            case CAPABILITY -> {
                String cap = str(obj, "capability", "").toUpperCase(Locale.ROOT);
                yield new CapabilityQuery(HeartsteadCapability.valueOf(cap));
            }
            default -> throw new IllegalArgumentException("Unknown Heartstead condition: " + type);
        };
    }

    public static boolean test(Query query, @Nullable Entity villager, @Nullable ServerPlayer viewer) {
        if (query == null || villager == null || !Heartstead.active()) {
            return false;
        }
        return testSnapshot(query, Heartstead.snapshot(villager, viewer), villager, viewer);
    }

    /** Pure evaluation seam against a supplied snapshot (used by unit tests and runtime). */
    public static boolean testSnapshot(
            Query query,
            HeartsteadSnapshot s,
            @Nullable Entity villager,
            @Nullable ServerPlayer viewer) {
        if (query == null || s == null || !s.known()) {
            return false;
        }
        if (query instanceof CapabilityQuery c) {
            return Heartstead.has(c.capability());
        }
        if (query instanceof NeedQuery q) {
            if (!McaConversationsConfig.heartsteadNeedsSync() || !s.needs().known()) {
                return false;
            }
            HeartsteadNeedsView n = s.needs();
            HeartsteadProviderPolicy.NeedsAuthority auth = Heartstead.active()
                    ? Heartstead.needsAuthority()
                    : HeartsteadProviderPolicy.resolveNeedsAuthority(
                            McaConversationsConfig.heartsteadTownsteadPolicy(),
                            n.townsteadNeedsActive(),
                            true,
                            n.townsteadNeedsActive());
            if ("hunger".equals(q.need()) || "energy".equals(q.need())) {
                if (!HeartsteadProviderPolicy.heartsteadOwnsHungerAndEnergy(auth) || n.townsteadNeedsActive()) {
                    return false;
                }
            } else if ("social".equals(q.need()) || "fun".equals(q.need()) || "comfort".equals(q.need())) {
                if (!HeartsteadProviderPolicy.heartsteadOwnsSocialFunComfort(auth)) {
                    return false;
                }
            }
            float val = "lowest".equals(q.need()) ? n.lowestValue() : n.valueOf(q.need());
            if (!q.band().isEmpty() && !q.band().equals(HeartsteadNeedsView.bandFor(val))) {
                return false;
            }
            return val >= q.min() && val <= q.max();
        }
        if (query instanceof MoodQuery q) {
            if (!McaConversationsConfig.heartsteadNeedsSync() || !s.needs().known()) {
                return false;
            }
            HeartsteadNeedsView n = s.needs();
            if (!q.mood().isEmpty() && !q.mood().equals(n.emotion())) {
                return false;
            }
            if (q.positive() != null && q.positive().booleanValue() != n.emotionPositive()) {
                return false;
            }
            if (!q.hasMoodlet().isEmpty()
                    && n.moodlets().stream().noneMatch(m -> q.hasMoodlet().equalsIgnoreCase(m.id()))) {
                return false;
            }
            return n.humor() >= q.minScore() && n.humor() <= q.maxScore();
        }
        if (query instanceof ActivityQuery q) {
            if (!McaConversationsConfig.heartsteadScheduleAwareness() || !s.schedule().known()) {
                return false;
            }
            HeartsteadScheduleView sch = s.schedule();
            if (!q.activity().isEmpty() && !q.activity().equals(sch.activeActivityKey())) {
                return false;
            }
            if (!q.slot().isEmpty() && !q.slot().equals(sch.currentSlot())) {
                return false;
            }
            boolean isUrgent = s.needs().hasCrisis() || !sch.activityInterruptible();
            if (q.urgent() != null && q.urgent().booleanValue() != isUrgent) {
                return false;
            }
            if (q.busy() != null && q.busy().booleanValue() != sch.inActivity()) {
                return false;
            }
            return true;
        }
        if (query instanceof SocialQuery q) {
            if (!McaConversationsConfig.heartsteadRelationshipSync() || !s.social().known()) {
                return false;
            }
            HeartsteadSocialView soc = s.social();
            if (q.hasFriend() != null && q.hasFriend().booleanValue() == soc.bestFriendName().isEmpty()) {
                return false;
            }
            if (q.hasRival() != null && q.hasRival().booleanValue() == (!soc.hasRival() && soc.rivalName().isEmpty())) {
                return false;
            }
            if (soc.notableTies().size() < q.minBonds()) {
                return false;
            }
            if (q.hasGossip() != null && q.hasGossip().booleanValue() == soc.memories().isEmpty()) {
                return false;
            }
            return true;
        }
        if (query instanceof BusinessQuery q) {
            if (!McaConversationsConfig.heartsteadBusinessesEnabled() || !s.business().known()) {
                return false;
            }
            HeartsteadBusinessView b = s.business();
            if (q.isChef() != null && q.isChef().booleanValue() != b.isChef()) {
                return false;
            }
            boolean hasAny = b.isChef() || b.hasNearbyVenue() || b.totalVenuesInDimension() > 0;
            if (q.hasVenue() != null && q.hasVenue().booleanValue() != hasAny) {
                return false;
            }
            if (!q.venueType().isEmpty()
                    && !q.venueType().equals(b.chefVenueType())
                    && !q.venueType().equals(b.nearestVenueType())) {
                return false;
            }
            return true;
        }
        if (query instanceof PetZooQuery q) {
            if (!McaConversationsConfig.heartsteadPetsZooEnabled() || !s.petZoo().known()) {
                return false;
            }
            HeartsteadPetZooView p = s.petZoo();
            if (q.hasPet() != null && q.hasPet().booleanValue() != p.hasPet()) {
                return false;
            }
            if (q.hasZoo() != null && q.hasZoo().booleanValue() != p.zooPresent()) {
                return false;
            }
            return p.zooPanels() >= q.minAnimals();
        }
        if (query instanceof SettlementQuery q) {
            if (!McaConversationsConfig.heartsteadSettlementsEnabled() || !s.settlement().known()) {
                return false;
            }
            HeartsteadSettlementView st = s.settlement();
            return rankOrdinal(st.nationTierId()) >= q.minRank()
                    && st.nationStars() >= q.minProsperity()
                    && st.homeLevel() >= q.minBuildings();
        }
        if (query instanceof QuestQuery q) {
            if (!McaConversationsConfig.heartsteadQuestsEnabled() || !s.quest().known()) {
                return false;
            }
            HeartsteadQuestView qv = s.quest();
            if (q.avoidMcaQuestsOverlap() && villager != null && viewer != null) {
                var questsApi = QuestsBridge.queries();
                if (questsApi != null && (questsApi.hasEligibleOffer(viewer, villager)
                        || questsApi.hasReadyTurnIn(viewer, villager, true))) {
                    return false;
                }
            }
            if (!q.state().isEmpty() && !q.state().equals(qv.state())) {
                return false;
            }
            if (q.available() != null && q.available().booleanValue() != qv.hasOffer()) {
                return false;
            }
            if (q.active() != null && q.active().booleanValue() != qv.isActive()) {
                return false;
            }
            if (q.turnin() != null && q.turnin().booleanValue() != qv.isReady()) {
                return false;
            }
            return true;
        }
        if (query instanceof RpgQuery q) {
            if (!McaConversationsConfig.heartsteadRpgEnabled() || !s.rpg().known()) {
                return false;
            }
            HeartsteadRpgView rpg = s.rpg();
            if (q.combatant() != null && q.combatant().booleanValue() != rpg.isCombatant()) {
                return false;
            }
            if (rpg.level() < q.minLevel()) {
                return false;
            }
            if (!q.classId().isEmpty() && !q.classId().equals(rpg.rpgClass())) {
                return false;
            }
            if (q.hasOrder() != null && q.hasOrder().booleanValue() != rpg.hasOrder()) {
                return false;
            }
            return true;
        }
        return false;
    }

    private static int rankOrdinal(String tierId) {
        if (tierId == null || tierId.isBlank()) {
            return 0;
        }
        return switch (tierId.toLowerCase(Locale.ROOT)) {
            case "campamento", "camp" -> 1;
            case "aldea", "hamlet", "village" -> 2;
            case "pueblo", "town" -> 3;
            case "ciudad", "city" -> 4;
            case "reino", "kingdom", "capital" -> 5;
            default -> 1;
        };
    }

    private static String str(JsonObject obj, String key, String def) {
        return obj.has(key) && obj.get(key).isJsonPrimitive()
                ? obj.get(key).getAsString().trim().toLowerCase(Locale.ROOT) : def;
    }

    private static float flt(JsonObject obj, String key, float def) {
        return obj.has(key) && obj.get(key).isJsonPrimitive() ? obj.get(key).getAsFloat() : def;
    }

    private static int integer(JsonObject obj, String key, int def) {
        return obj.has(key) && obj.get(key).isJsonPrimitive() ? obj.get(key).getAsInt() : def;
    }

    private static boolean bool(JsonObject obj, String key, boolean def) {
        return obj.has(key) && obj.get(key).isJsonPrimitive() ? obj.get(key).getAsBoolean() : def;
    }

    @Nullable
    private static Boolean optBool(JsonObject obj, String key) {
        return obj.has(key) && obj.get(key).isJsonPrimitive() ? obj.get(key).getAsBoolean() : null;
    }
}
