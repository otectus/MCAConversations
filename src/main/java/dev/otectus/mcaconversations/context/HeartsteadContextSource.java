package dev.otectus.mcaconversations.context;

import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.compat.Heartstead;
import dev.otectus.mcaconversations.compat.HeartsteadNeedsView;
import dev.otectus.mcaconversations.compat.HeartsteadProviderPolicy;
import dev.otectus.mcaconversations.compat.HeartsteadSnapshot;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.Locale;

/**
 * Exposes Heartstead ({@code pueblovivo}) simulation facts as typed context fields while
 * respecting configured capability toggles and Townstead single-authority deferral.
 */
public final class HeartsteadContextSource implements ConversationContextSource {

    public static final String ID = "heartstead";

    private static final List<ContextKey<?>> DECLARES = List.of(
            ContextKeys.HEARTSTEAD_PRESENT,
            ContextKeys.HEARTSTEAD_NEEDS_OWNER,
            ContextKeys.HEARTSTEAD_SCHEDULE_OWNER,
            ContextKeys.HEARTSTEAD_HUNGER,
            ContextKeys.HEARTSTEAD_ENERGY,
            ContextKeys.HEARTSTEAD_SOCIAL,
            ContextKeys.HEARTSTEAD_FUN,
            ContextKeys.HEARTSTEAD_COMFORT,
            ContextKeys.HEARTSTEAD_LOWEST_NEED,
            ContextKeys.HEARTSTEAD_MOOD,
            ContextKeys.HEARTSTEAD_TOP_MOODLET,
            ContextKeys.HEARTSTEAD_ACTIVITY,
            ContextKeys.HEARTSTEAD_ROUTINE_SLOT,
            ContextKeys.HEARTSTEAD_URGENT,
            ContextKeys.HEARTSTEAD_TEMPERAMENT,
            ContextKeys.HEARTSTEAD_HOBBY,
            ContextKeys.HEARTSTEAD_FAVORITE_FOOD,
            ContextKeys.HEARTSTEAD_TOP_SKILL,
            ContextKeys.HEARTSTEAD_BEST_FRIEND,
            ContextKeys.HEARTSTEAD_RIVAL,
            ContextKeys.HEARTSTEAD_BOND_COUNT,
            ContextKeys.HEARTSTEAD_RECENT_GOSSIP,
            ContextKeys.HEARTSTEAD_IS_CHEF,
            ContextKeys.HEARTSTEAD_VENUE_NAME,
            ContextKeys.HEARTSTEAD_VENUE_TYPE,
            ContextKeys.HEARTSTEAD_VENUE_COUNT,
            ContextKeys.HEARTSTEAD_HAS_PET,
            ContextKeys.HEARTSTEAD_PET_NAME,
            ContextKeys.HEARTSTEAD_ZOO_COUNT,
            ContextKeys.HEARTSTEAD_FAVORITE_ANIMAL,
            ContextKeys.HEARTSTEAD_VILLAGE_RANK,
            ContextKeys.HEARTSTEAD_PROSPERITY,
            ContextKeys.HEARTSTEAD_HOUSE_QUALITY,
            ContextKeys.HEARTSTEAD_BUILDING_COUNT,
            ContextKeys.HEARTSTEAD_HAS_QUEST,
            ContextKeys.HEARTSTEAD_QUEST_STATE,
            ContextKeys.HEARTSTEAD_QUEST_TITLE,
            ContextKeys.HEARTSTEAD_IS_COMBATANT,
            ContextKeys.HEARTSTEAD_RPG_CLASS,
            ContextKeys.HEARTSTEAD_RPG_LEVEL,
            ContextKeys.HEARTSTEAD_TROOP_ORDER);

    @Override
    public String id() {
        return ID;
    }

    @Override
    public List<ContextKey<?>> declares() {
        return DECLARES;
    }

    @Override
    public boolean isAvailable(ContextRequest request) {
        return request.villager() != null && Heartstead.active();
    }

    @Override
    public boolean hasVolatileFields() {
        return true;
    }

    @Override
    public void contribute(ContextSnapshotBuilder out, ContextRequest request) {
        ServerPlayer viewer = request.player();
        HeartsteadSnapshot s = Heartstead.snapshot(request.villager(), viewer);
        if (!s.known()) {
            out.allUnavailable(DECLARES);
            out.reportCapability(ContextCapabilities.Status.ABSENT, "not a tracked Heartstead villager");
            return;
        }
        out.put(ContextKeys.HEARTSTEAD_PRESENT, true);

        HeartsteadProviderPolicy.NeedsAuthority needsAuth = Heartstead.needsAuthority();
        HeartsteadProviderPolicy.ScheduleAuthority schedAuth = Heartstead.scheduleAuthority();
        out.put(ContextKeys.HEARTSTEAD_NEEDS_OWNER, needsAuth.name().toLowerCase(Locale.ROOT));
        out.put(ContextKeys.HEARTSTEAD_SCHEDULE_OWNER, schedAuth.name().toLowerCase(Locale.ROOT));

        if (McaConversationsConfig.heartsteadNeedsSync() && s.needs().known()) {
            HeartsteadNeedsView n = s.needs();
            if (HeartsteadProviderPolicy.heartsteadOwnsHungerAndEnergy(needsAuth) && !n.townsteadNeedsActive()) {
                out.put(ContextKeys.HEARTSTEAD_HUNGER, HeartsteadNeedsView.bandFor(n.hunger()));
                out.put(ContextKeys.HEARTSTEAD_ENERGY, HeartsteadNeedsView.bandFor(n.energy()));
            } else {
                out.unknown(ContextKeys.HEARTSTEAD_HUNGER);
                out.unknown(ContextKeys.HEARTSTEAD_ENERGY);
            }
            if (HeartsteadProviderPolicy.heartsteadOwnsSocialFunComfort(needsAuth)) {
                out.put(ContextKeys.HEARTSTEAD_SOCIAL, HeartsteadNeedsView.bandFor(n.social()));
                out.put(ContextKeys.HEARTSTEAD_FUN, HeartsteadNeedsView.bandFor(n.fun()));
                out.put(ContextKeys.HEARTSTEAD_COMFORT, HeartsteadNeedsView.bandFor(n.comfort()));
            } else {
                out.unknown(ContextKeys.HEARTSTEAD_SOCIAL);
                out.unknown(ContextKeys.HEARTSTEAD_FUN);
                out.unknown(ContextKeys.HEARTSTEAD_COMFORT);
            }
            out.put(ContextKeys.HEARTSTEAD_LOWEST_NEED, n.lowestNeed());
            out.put(ContextKeys.HEARTSTEAD_MOOD, n.emotion());
            if (!n.moodlets().isEmpty()) {
                out.put(ContextKeys.HEARTSTEAD_TOP_MOODLET, n.moodlets().get(0).text());
            } else {
                out.unknown(ContextKeys.HEARTSTEAD_TOP_MOODLET);
            }
        } else {
            out.unavailable(ContextKeys.HEARTSTEAD_HUNGER);
            out.unavailable(ContextKeys.HEARTSTEAD_ENERGY);
            out.unavailable(ContextKeys.HEARTSTEAD_SOCIAL);
            out.unavailable(ContextKeys.HEARTSTEAD_FUN);
            out.unavailable(ContextKeys.HEARTSTEAD_COMFORT);
            out.unavailable(ContextKeys.HEARTSTEAD_LOWEST_NEED);
            out.unavailable(ContextKeys.HEARTSTEAD_MOOD);
            out.unavailable(ContextKeys.HEARTSTEAD_TOP_MOODLET);
        }

        if (McaConversationsConfig.heartsteadScheduleAwareness() && s.schedule().known()) {
            out.put(ContextKeys.HEARTSTEAD_ACTIVITY, s.schedule().activeActivityKey());
            String slot = s.schedule().townsteadScheduleActive()
                    && schedAuth == HeartsteadProviderPolicy.ScheduleAuthority.TOWNSTEAD_SLOT_HEARTSTEAD_ACTIVITY
                    ? "townstead" : s.schedule().currentSlot();
            out.put(ContextKeys.HEARTSTEAD_ROUTINE_SLOT, slot);
            boolean urgent = s.needs().hasCrisis() || !s.schedule().activityInterruptible();
            out.put(ContextKeys.HEARTSTEAD_URGENT, urgent);
        } else {
            out.unavailable(ContextKeys.HEARTSTEAD_ACTIVITY);
            out.unavailable(ContextKeys.HEARTSTEAD_ROUTINE_SLOT);
            out.unavailable(ContextKeys.HEARTSTEAD_URGENT);
        }

        if (request.volatileOnly()) {
            out.reportCapability(ContextCapabilities.Status.READY, "volatile Heartstead update");
            return;
        }

        if (s.identity().known()) {
            out.put(ContextKeys.HEARTSTEAD_TEMPERAMENT, s.identity().chronotype());
            if (!s.identity().favTaste2().isEmpty()) {
                out.put(ContextKeys.HEARTSTEAD_HOBBY, s.identity().favTaste2());
            } else {
                out.unknown(ContextKeys.HEARTSTEAD_HOBBY);
            }
            if (!s.identity().favTaste1().isEmpty()) {
                out.put(ContextKeys.HEARTSTEAD_FAVORITE_FOOD, s.identity().favTaste1());
            } else {
                out.unknown(ContextKeys.HEARTSTEAD_FAVORITE_FOOD);
            }
            if (!s.identity().topSkillId().isEmpty()) {
                out.put(ContextKeys.HEARTSTEAD_TOP_SKILL, s.identity().topSkillId());
            } else {
                out.unknown(ContextKeys.HEARTSTEAD_TOP_SKILL);
            }
        } else {
            out.unavailable(ContextKeys.HEARTSTEAD_TEMPERAMENT);
            out.unavailable(ContextKeys.HEARTSTEAD_HOBBY);
            out.unavailable(ContextKeys.HEARTSTEAD_FAVORITE_FOOD);
            out.unavailable(ContextKeys.HEARTSTEAD_TOP_SKILL);
        }

        if (s.social().known()) {
            setOrUnknown(out, ContextKeys.HEARTSTEAD_BEST_FRIEND, s.social().bestFriendName());
            setOrUnknown(out, ContextKeys.HEARTSTEAD_RIVAL, s.social().rivalName());
            out.put(ContextKeys.HEARTSTEAD_BOND_COUNT, s.social().notableTies().size());
            String gossip = s.social().memories().isEmpty() ? "" : s.social().memories().get(0);
            setOrUnknown(out, ContextKeys.HEARTSTEAD_RECENT_GOSSIP, gossip);
        } else {
            out.unavailable(ContextKeys.HEARTSTEAD_BEST_FRIEND);
            out.unavailable(ContextKeys.HEARTSTEAD_RIVAL);
            out.unavailable(ContextKeys.HEARTSTEAD_BOND_COUNT);
            out.unavailable(ContextKeys.HEARTSTEAD_RECENT_GOSSIP);
        }

        if (McaConversationsConfig.heartsteadBusinessesEnabled() && s.business().known()) {
            out.put(ContextKeys.HEARTSTEAD_IS_CHEF, s.business().isChef());
            String vName = s.business().isChef() && !s.business().chefVenueName().isEmpty()
                    ? s.business().chefVenueName() : s.business().nearestVenueName();
            String vType = s.business().isChef() && !s.business().chefVenueType().isEmpty()
                    ? s.business().chefVenueType() : s.business().nearestVenueType();
            setOrUnknown(out, ContextKeys.HEARTSTEAD_VENUE_NAME, vName);
            setOrUnknown(out, ContextKeys.HEARTSTEAD_VENUE_TYPE, vType);
            out.put(ContextKeys.HEARTSTEAD_VENUE_COUNT, s.business().totalVenuesInDimension());
        } else {
            out.unavailable(ContextKeys.HEARTSTEAD_IS_CHEF);
            out.unavailable(ContextKeys.HEARTSTEAD_VENUE_NAME);
            out.unavailable(ContextKeys.HEARTSTEAD_VENUE_TYPE);
            out.unavailable(ContextKeys.HEARTSTEAD_VENUE_COUNT);
        }

        if (McaConversationsConfig.heartsteadPetsZooEnabled() && s.petZoo().known()) {
            out.put(ContextKeys.HEARTSTEAD_HAS_PET, s.petZoo().hasPet());
            setOrUnknown(out, ContextKeys.HEARTSTEAD_PET_NAME, s.petZoo().petName());
            out.put(ContextKeys.HEARTSTEAD_ZOO_COUNT, s.petZoo().zooPanels());
            setOrUnknown(out, ContextKeys.HEARTSTEAD_FAVORITE_ANIMAL, s.petZoo().petKind());
        } else {
            out.unavailable(ContextKeys.HEARTSTEAD_HAS_PET);
            out.unavailable(ContextKeys.HEARTSTEAD_PET_NAME);
            out.unavailable(ContextKeys.HEARTSTEAD_ZOO_COUNT);
            out.unavailable(ContextKeys.HEARTSTEAD_FAVORITE_ANIMAL);
        }

        if (McaConversationsConfig.heartsteadSettlementsEnabled() && s.settlement().known()) {
            setOrUnknown(out, ContextKeys.HEARTSTEAD_VILLAGE_RANK, s.settlement().nationTierId());
            out.put(ContextKeys.HEARTSTEAD_PROSPERITY, s.settlement().nationStars());
            setOrUnknown(out, ContextKeys.HEARTSTEAD_HOUSE_QUALITY, s.settlement().homeKind());
            out.put(ContextKeys.HEARTSTEAD_BUILDING_COUNT, s.settlement().homeLevel());
        } else {
            out.unavailable(ContextKeys.HEARTSTEAD_VILLAGE_RANK);
            out.unavailable(ContextKeys.HEARTSTEAD_PROSPERITY);
            out.unavailable(ContextKeys.HEARTSTEAD_HOUSE_QUALITY);
            out.unavailable(ContextKeys.HEARTSTEAD_BUILDING_COUNT);
        }

        if (McaConversationsConfig.heartsteadQuestsEnabled() && s.quest().known()) {
            boolean hasQuest = !"none".equals(s.quest().state());
            out.put(ContextKeys.HEARTSTEAD_HAS_QUEST, hasQuest);
            out.put(ContextKeys.HEARTSTEAD_QUEST_STATE, s.quest().state());
            setOrUnknown(out, ContextKeys.HEARTSTEAD_QUEST_TITLE, s.quest().title());
        } else {
            out.unavailable(ContextKeys.HEARTSTEAD_HAS_QUEST);
            out.unavailable(ContextKeys.HEARTSTEAD_QUEST_STATE);
            out.unavailable(ContextKeys.HEARTSTEAD_QUEST_TITLE);
        }

        if (McaConversationsConfig.heartsteadRpgEnabled() && s.rpg().known()) {
            out.put(ContextKeys.HEARTSTEAD_IS_COMBATANT, s.rpg().isCombatant());
            setOrUnknown(out, ContextKeys.HEARTSTEAD_RPG_CLASS, s.rpg().rpgClass());
            out.put(ContextKeys.HEARTSTEAD_RPG_LEVEL, s.rpg().level());
            setOrUnknown(out, ContextKeys.HEARTSTEAD_TROOP_ORDER, s.rpg().order());
        } else {
            out.unavailable(ContextKeys.HEARTSTEAD_IS_COMBATANT);
            out.unavailable(ContextKeys.HEARTSTEAD_RPG_CLASS);
            out.unavailable(ContextKeys.HEARTSTEAD_RPG_LEVEL);
            out.unavailable(ContextKeys.HEARTSTEAD_TROOP_ORDER);
        }

        out.reportCapability(ContextCapabilities.Status.READY, Heartstead.bridge().detectedVersion());
    }

    private static void setOrUnknown(ContextSnapshotBuilder out, ContextKey<String> key, String value) {
        if (value == null || value.isBlank()) {
            out.unknown(key);
        } else {
            out.put(key, value);
        }
    }
}
