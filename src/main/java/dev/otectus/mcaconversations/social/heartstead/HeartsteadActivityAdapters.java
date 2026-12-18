package dev.otectus.mcaconversations.social.heartstead;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.api.v1.event.SocialEventType;
import dev.otectus.mcaconversations.api.v1.event.SocialEventVisibility;
import dev.otectus.mcaconversations.api.v1.model.ActivitySessionView;
import dev.otectus.mcaconversations.api.v1.model.MemoryCategory;
import dev.otectus.mcaconversations.api.v1.spi.SocialActivityAdapter;
import dev.otectus.mcaconversations.api.v1.spi.SocialExtensionRegistry;
import dev.otectus.mcaconversations.compat.Heartstead;
import dev.otectus.mcaconversations.compat.HeartsteadBusinessView;
import dev.otectus.mcaconversations.compat.HeartsteadPetZooView;
import dev.otectus.mcaconversations.compat.HeartsteadRpgView;
import dev.otectus.mcaconversations.compat.HeartsteadScheduleView;
import dev.otectus.mcaconversations.compat.McaCompat;
import dev.otectus.mcaconversations.scene.BusyState;
import dev.otectus.mcaconversations.social.event.SocialEventBus;
import dev.otectus.mcaconversations.social.memory.SocialMemoryService;
import dev.otectus.mcaconversations.util.WorldClock;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Registers Heartstead-backed shared activities ({@link SocialActivityAdapter}) into
 * {@link SocialExtensionRegistry}, delegating physical simulation to Heartstead while yielding to
 * {@code mcaactivities} when it already owns an instance and strictly enforcing MCA romance rules.
 */
public final class HeartsteadActivityAdapters {

    public static final ResourceLocation ID_DINE_OUT = id("heartstead_dine_out");
    public static final ResourceLocation ID_FISHING = id("heartstead_fishing_outing");
    public static final ResourceLocation ID_STROLL = id("heartstead_stroll");
    public static final ResourceLocation ID_PETS_ZOO = id("heartstead_visit_pets_zoo");
    public static final ResourceLocation ID_HOBBY = id("heartstead_hobby_session");
    public static final ResourceLocation ID_DATE = id("heartstead_romantic_date");

    private static final ResourceLocation SOURCE = id("heartstead_activities");

    private HeartsteadActivityAdapters() {
    }

    public static void register() {
        SocialExtensionRegistry registry = SocialExtensionRegistry.instance();
        for (OutingKind kind : OutingKind.values()) {
            registry.registerActivityAdapter(new HeartsteadOutingAdapter(kind));
        }
    }

    public enum OutingKind {
        DINE_OUT(ID_DINE_OUT, "activity.mcaconversations.heartstead.dine_out", 3, true),
        FISHING(ID_FISHING, "activity.mcaconversations.heartstead.fishing", 3, false),
        STROLL(ID_STROLL, "activity.mcaconversations.heartstead.stroll", 2, false),
        PETS_ZOO(ID_PETS_ZOO, "activity.mcaconversations.heartstead.pets_zoo", 2, false),
        HOBBY(ID_HOBBY, "activity.mcaconversations.heartstead.hobby", 2, false),
        ROMANTIC_DATE(ID_DATE, "activity.mcaconversations.heartstead.romantic_date", 3, true);

        final ResourceLocation id;
        final String titleKey;
        final int steps;
        final boolean requiresLocation;

        OutingKind(ResourceLocation id, String titleKey, int steps, boolean requiresLocation) {
            this.id = id;
            this.titleKey = titleKey;
            this.steps = steps;
            this.requiresLocation = requiresLocation;
        }
    }

    /** Pure validation helper testable without live MC entities. */
    public static boolean isOutingEligible(
            OutingKind kind,
            boolean heartsteadActive,
            boolean outingsEnabled,
            boolean externalActivityActive,
            boolean isAdult,
            boolean romanceEligible,
            boolean scheduleBusyOrCombat,
            HeartsteadBusinessView business,
            HeartsteadPetZooView petZoo) {
        if (!heartsteadActive || !outingsEnabled || externalActivityActive || !isAdult || scheduleBusyOrCombat) {
            return false;
        }
        return switch (kind) {
            case DINE_OUT -> McaConversationsConfig.heartsteadBusinessesEnabled()
                    && business != null && (business.hasNearbyVenue() || business.totalVenuesInDimension() > 0);
            case PETS_ZOO -> McaConversationsConfig.heartsteadPetsZooEnabled()
                    && petZoo != null && (petZoo.hasPet() || petZoo.zooPresent());
            case ROMANTIC_DATE -> romanceEligible;
            case FISHING, STROLL, HOBBY -> true;
        };
    }

    static final class HeartsteadOutingAdapter implements SocialActivityAdapter {

        private final OutingKind kind;
        private final ActivitySpec spec;

        HeartsteadOutingAdapter(OutingKind kind) {
            this.kind = kind;
            this.spec = new ActivitySpec(
                    kind.id,
                    Component.translatable(kind.titleKey),
                    2,
                    4,
                    kind.steps,
                    kind.requiresLocation);
        }

        @Override
        public ResourceLocation activityId() {
            return kind.id;
        }

        @Override
        public ActivitySpec spec() {
            return spec;
        }

        @Override
        public boolean canStart(
                ServerLevel level,
                UUID hostVillagerId,
                Set<UUID> participants,
                Optional<BlockPos> location) {
            if (level == null || hostVillagerId == null || !Heartstead.active()
                    || !McaConversationsConfig.heartsteadActivitiesAndInvitations()) {
                return false;
            }
            Entity host = level.getEntity(hostVillagerId);
            if (host == null || !McaCompat.isMcaVillager(host) || !Heartstead.bridge().isTalkableVillager(host)) {
                return false;
            }
            if (BusyState.isInExternalMcaActivity(host)) {
                return false;
            }
            HeartsteadScheduleView sched = Heartstead.schedule(host);
            HeartsteadRpgView rpg = Heartstead.rpg(host);
            boolean busyOrCombat = !sched.activityInterruptible()
                    || (rpg.hasOrder() && (rpg.order().contains("atac") || rpg.order().contains("defend")));
            boolean isAdult = dev.otectus.mcaconversations.conversation.AgeGroup.ADULT
                    == McaCompat.ageGroup(host);

            boolean romanceEligible = kind == OutingKind.ROMANTIC_DATE;
            if (kind == OutingKind.ROMANTIC_DATE) {
                boolean anyPlayer = false;
                for (UUID pid : participants) {
                    ServerPlayer player = level.getServer() == null ? null
                            : level.getServer().getPlayerList().getPlayer(pid);
                    if (player != null) {
                        anyPlayer = true;
                        if (!McaCompat.isRomanceEligible(host, player)) {
                            romanceEligible = false;
                            break;
                        }
                    } else if (McaCompat.isFamilyNodePlayer(level, pid)) {
                        anyPlayer = true;
                        if (!McaCompat.isAdult(host)
                                || (McaCompat.isMarried(host) && !McaCompat.isMarriedToPlayer(host, pid))) {
                            romanceEligible = false;
                            break;
                        }
                    }
                }
                if (!anyPlayer) {
                    romanceEligible = false;
                }
            }

            HeartsteadBusinessView business = Heartstead.business(host);
            HeartsteadPetZooView petZoo = Heartstead.petZoo(host);
            if (!isOutingEligible(
                    kind,
                    true,
                    true,
                    false,
                    isAdult,
                    romanceEligible,
                    busyOrCombat,
                    business,
                    petZoo)) {
                return false;
            }

            triggerPhysicalStart(host, location, business, petZoo);
            return true;
        }

        @Override
        public boolean onStep(ServerLevel level, ActivitySessionView session, ServerPlayer actor) {
            if (level == null || session == null || !Heartstead.active()) {
                return false;
            }
            Entity host = level.getEntity(session.hostVillagerId());
            if (host == null || !host.isAlive() || BusyState.isInExternalMcaActivity(host)) {
                return false;
            }
            String gesture = switch (kind) {
                case DINE_OUT -> "EAT";
                case FISHING -> "FISH";
                case PETS_ZOO -> "PET_LOW";
                case HOBBY -> "CLAP";
                case ROMANTIC_DATE -> "BASHFUL";
                case STROLL -> "WAVE";
            };
            Heartstead.bridge().triggerEmoteAndGesture(host, "HAPPY", 40, gesture, actor);
            return true;
        }

        @Override
        public void onComplete(ServerLevel level, ActivitySessionView session, boolean completedNormally) {
            if (!completedNormally || level == null || session == null || !Heartstead.active()) {
                return;
            }
            Entity host = level.getEntity(session.hostVillagerId());
            if (host == null) {
                return;
            }
            String moodId = "mcaconversations_outing_" + kind.name().toLowerCase(java.util.Locale.ROOT);
            String label = switch (kind) {
                case DINE_OUT -> "Shared a great meal";
                case FISHING -> "Went fishing together";
                case STROLL -> "Took a relaxing walk";
                case PETS_ZOO -> "Visited the animals";
                case HOBBY -> "Shared a pastime";
                case ROMANTIC_DATE -> "Wonderful date together";
            };
            Heartstead.tryApplyBoundedMoodlet(host, moodId, kind == OutingKind.ROMANTIC_DATE ? 2 : 1,
                    3.0F, "sunflower", label);

            long today = WorldClock.gameDay(level.getServer());
            long nowTick = WorldClock.gameTime(level.getServer());
            UUID partnerPlayer = session.participantIds().stream()
                    .filter(id -> level.getServer().getPlayerList().getPlayer(id) != null)
                    .findFirst().orElse(null);

            SocialMemoryService.recordVerified(
                    level,
                    host.getUUID(),
                    Optional.ofNullable(partnerPlayer),
                    Optional.of(host.blockPosition()),
                    MemoryCategory.SHARED_ACTIVITY,
                    kind == OutingKind.ROMANTIC_DATE ? 0.75F : 0.55F,
                    0.60F,
                    "heartstead:outing:" + session.sessionId(),
                    SOURCE,
                    kind.id.getPath(),
                    kind == OutingKind.ROMANTIC_DATE,
                    Optional.of(kind.id));
            Heartstead.recordIngestedMemory();

            SocialEventBus.emit(
                    SocialEventType.SHARED_ACTIVITY_COMPLETED,
                    SOURCE,
                    Optional.of(host.getUUID()),
                    Optional.ofNullable(partnerPlayer),
                    session.participantIds(),
                    Optional.empty(),
                    today,
                    nowTick,
                    kind == OutingKind.ROMANTIC_DATE
                            ? SocialEventVisibility.PARTICIPANTS_ONLY
                            : SocialEventVisibility.LOCAL_SETTLEMENT,
                    Map.of("activity", kind.id.toString()));
        }

        private void triggerPhysicalStart(
                Entity host,
                Optional<BlockPos> explicitLoc,
                HeartsteadBusinessView business,
                HeartsteadPetZooView petZoo) {
            BlockPos walkTarget = explicitLoc.orElse(null);
            switch (kind) {
                case DINE_OUT, ROMANTIC_DATE -> {
                    Heartstead.bridge().startDineOutActivity(host, null);
                    if (walkTarget == null && business.hasNearbyVenue() && business.nearestVenueY() > -64) {
                        walkTarget = new BlockPos(business.nearestVenueX(), business.nearestVenueY(),
                                business.nearestVenueZ());
                    }
                }
                case FISHING -> Heartstead.bridge().startFishingActivity(host);
                case STROLL -> Heartstead.bridge().startStrollActivity(host);
                case PETS_ZOO -> {
                    if (petZoo.zooPresent()) {
                        Heartstead.bridge().startZooVisitActivity(host);
                        if (walkTarget == null && petZoo.zooBestY() > -64) {
                            walkTarget = new BlockPos(petZoo.zooBestX(), petZoo.zooBestY(), petZoo.zooBestZ());
                        }
                    } else {
                        Heartstead.bridge().startPetCareOrPlayActivity(host);
                    }
                }
                case HOBBY -> Heartstead.bridge().triggerEmoteAndGesture(host, "JOY", 50, "PLAY", null);
            }
            if (walkTarget != null) {
                Heartstead.tryWalkTo(host, walkTarget, 400);
            }
        }
    }

    public static List<ResourceLocation> allActivityIds() {
        return List.of(ID_DINE_OUT, ID_FISHING, ID_STROLL, ID_PETS_ZOO, ID_HOBBY, ID_DATE);
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.tryBuild(McaConversations.MOD_ID, path);
    }
}
