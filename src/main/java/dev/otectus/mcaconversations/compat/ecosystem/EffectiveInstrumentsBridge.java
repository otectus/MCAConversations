package dev.otectus.mcaconversations.compat.ecosystem;

import dev.otectus.mcaconversations.api.v1.model.MemoryArchetype;
import dev.otectus.mcaconversations.api.v1.model.MemoryCategory;
import dev.otectus.mcaconversations.api.v1.model.MemoryTier;
import dev.otectus.mcaconversations.api.v1.model.VisibilityScope;
import dev.otectus.mcaconversations.social.memory.SocialMemoryRecord;
import dev.otectus.mcaconversations.social.memory.SocialMemorySavedData;
import dev.otectus.mcaconversations.McaConversations;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.CampfireBlock;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.WrongMethodTypeException;
import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Reflection-only ecosystem facade for Effective Instruments musical performance reactions and
 * favorite-tune social memory recognition.
 */
public final class EffectiveInstrumentsBridge {

    record BoundHandles(Class<?> apiClass, MethodHandle getMobileState, MethodHandle instrumentId) {
    }

    private static final ResourceLocation SOURCE = ResourceLocation.tryBuild("mcaconversations", "music");
    private static volatile Optional<BoundHandles> handles = Optional.empty();

    private EffectiveInstrumentsBridge() {
    }

    public static IntegrationRegistry.Entry probe() {
        if (!IntegrationRegistry.isModLoaded("effectiveinstruments")) {
            handles = Optional.empty();
            return new IntegrationRegistry.Entry("effective_instruments", "effectiveinstruments",
                    "Effective Instruments", IntegrationStatus.ABSENT, "Mod not installed.");
        }
        Optional<Class<?>> found = IntegrationRegistry.findClass(
                "com.crims.effectiveinstruments.api.EffectiveInstrumentsAPI");
        if (found.isEmpty()) {
            handles = Optional.empty();
            return new IntegrationRegistry.Entry("effective_instruments", "effectiveinstruments",
                    "Effective Instruments", IntegrationStatus.DEGRADED,
                    "Mod present; EffectiveInstrumentsAPI class not located.");
        }
        handles = bindHandles(found.get(), ServerPlayer.class);
        return handles.map(b -> new IntegrationRegistry.Entry("effective_instruments", "effectiveinstruments",
                        "Effective Instruments", IntegrationStatus.ACTIVE,
                        "Reflectively bound " + b.apiClass().getSimpleName() + "."))
                .orElseGet(() -> new IntegrationRegistry.Entry("effective_instruments", "effectiveinstruments",
                        "Effective Instruments", IntegrationStatus.DEGRADED,
                        "Mod present; EffectiveInstrumentsAPI mobile state methods not located."));
    }

    static Optional<BoundHandles> bindHandles(Class<?> apiClass, Class<?> playerParamType) {
        if (apiClass == null || playerParamType == null) {
            return Optional.empty();
        }
        try {
            Method getMobileState = apiClass.getMethod("getMobileState", playerParamType);
            Method instrumentId = getMobileState.getReturnType().getMethod("instrumentId");
            MethodHandles.Lookup lookup = MethodHandles.publicLookup();
            return Optional.of(new BoundHandles(
                    apiClass,
                    lookup.unreflect(getMobileState),
                    lookup.unreflect(instrumentId)));
        } catch (ReflectiveOperationException | SecurityException | LinkageError ignored) {
            return Optional.empty();
        }
    }

    public static boolean isAvailable() {
        return handles.isPresent();
    }

    /** How often a performer is looked at, and how long until the same performer can be heard again. */
    public static final long SAMPLE_INTERVAL_TICKS = 100L;
    public static final long PERFORMANCE_COOLDOWN_TICKS = 6_000L;

    private record Heard(String instrument, boolean credited, long creditedAt) {
    }

    private static final Map<UUID, Heard> PERFORMERS = new ConcurrentHashMap<>();
    private static volatile boolean pollFailed;

    /**
     * Notices players giving a performance and lets nearby villagers remember it.
     *
     * <p>Effective Instruments publishes no event. What its API does answer is whether a player's
     * mobile (Immersive Melodies) performance is running now, so that is what is polled; playing a
     * placed instrument is not visible through it and goes unremembered.
     */
    public static void tick(MinecraftServer server, long gameTime) {
        BoundHandles bound = handles.orElse(null);
        if (bound == null || pollFailed || server == null) {
            return;
        }
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            Optional<String> instrument = pollWithHandles(bound, player);
            if (observe(player.getUUID(), instrument, gameTime)) {
                boolean campfire = campfireNear(player);
                int heard = onPerformanceHeard(
                        player.serverLevel(), player, instrument.orElseThrow(), player.blockPosition(), campfire);
                if (heard > 0) {
                    player.displayClientMessage(Component.translatable("mcaconversations.performance.reaction."
                            + (campfire ? "campfire_warm" : "appreciated")), true);
                }
            }
        }
    }

    /**
     * Folds one look at a player into their running performance; true when it now counts as heard. That
     * takes two looks in a row, happens once per performance, and not again within the cooldown.
     */
    static boolean observe(UUID player, Optional<String> instrument, long now) {
        Heard last = PERFORMERS.get(player);
        long creditedAt = last == null ? Long.MIN_VALUE : last.creditedAt();
        boolean cooled = creditedAt == Long.MIN_VALUE || now < creditedAt || now - creditedAt >= PERFORMANCE_COOLDOWN_TICKS;
        if (instrument.isEmpty()) {
            if (cooled) {
                PERFORMERS.remove(player);
            } else {
                PERFORMERS.put(player, new Heard("", false, creditedAt));
            }
            return false;
        }
        boolean continued = last != null && last.instrument().equals(instrument.get());
        boolean credit = continued && !last.credited() && cooled;
        PERFORMERS.put(player, new Heard(instrument.get(), credit || continued && last.credited(),
                credit ? now : creditedAt));
        return credit;
    }

    public static void clearPlayer(UUID player) {
        PERFORMERS.remove(player);
    }

    public static void reset() {
        PERFORMERS.clear();
        pollFailed = false;
    }

    static Optional<String> pollWithHandles(BoundHandles bound, Object player) {
        if (bound == null || player == null || pollFailed) {
            return Optional.empty();
        }
        try {
            Object state = bound.getMobileState().invoke(player);
            if (state == null) {
                return Optional.empty();
            }
            Object id = bound.instrumentId().invoke(state);
            return Optional.of(id == null ? "effectiveinstruments:instrument" : id.toString());
        } catch (WrongMethodTypeException | ClassCastException | LinkageError e) {
            pollFailed = true;
            McaConversations.LOGGER.warn("Effective Instruments signature mismatch; performances will not be remembered", e);
            return Optional.empty();
        } catch (Throwable t) {
            McaConversations.LOGGER.debug("Effective Instruments mobile state poll threw transiently; skipping sample", t);
            return Optional.empty();
        }
    }

    private static boolean campfireNear(ServerPlayer player) {
        return player.serverLevel().getBlockStates(player.getBoundingBox().inflate(5.0D))
                .anyMatch(CampfireBlock::isLitCampfire);
    }

    /**
     * Records a live musical performance heard by nearby loaded MCA villagers (within 16 blocks,
     * zero chunk loading) through {@link dev.otectus.mcaconversations.social.progression.PerformanceAttributionService}.
     */
    public static int onPerformanceHeard(
            net.minecraft.server.level.ServerLevel level,
            net.minecraft.server.level.ServerPlayer performer,
            String tuneId,
            net.minecraft.core.BlockPos origin,
            boolean sharedCampfire) {
        if (level == null || level.getServer() == null || origin == null || tuneId == null || tuneId.isBlank()) {
            return 0;
        }
        var box = new net.minecraft.world.phys.AABB(origin).inflate(16.0D);
        var memories = SocialMemorySavedData.get(level.getServer());
        long businessDay = dev.otectus.mcaconversations.social.clock.SocialClockGovernor.businessDay(level.getServer());
        Optional<UUID> performerId = performer == null ? Optional.empty() : Optional.of(performer.getUUID());
        String performerName = performer == null ? "Musician" : performer.getGameProfile().getName();
        int heard = 0;
        for (net.minecraft.world.entity.Entity e : level.getEntities((net.minecraft.world.entity.Entity) null, box,
                dev.otectus.mcaconversations.compat.McaCompat::isMcaVillager)) {
            if (!e.isAlive() || e.isRemoved()) {
                continue;
            }
            if (dev.otectus.mcaconversations.social.progression.PerformanceAttributionService
                    .recordAudiencePerformancePure(memories, e.getUUID(), performerId, performerName,
                            Optional.empty(), tuneId, sharedCampfire, businessDay).isPresent()) {
                heard++;
                if (heard >= 12) {
                    break;
                }
            }
        }
        return heard;
    }

    /**
     * Records a heard or campfire-shared musical performance on {@code villagerId} so the NPC
     * remembers favorite tunes and shared instrument sessions without static mod linkage.
     */
    public static Optional<SocialMemoryRecord> recordPerformanceMemoryPure(
            SocialMemorySavedData memories,
            UUID villagerId,
            Optional<UUID> performerPlayerId,
            String tuneId,
            long businessDay,
            boolean sharedCampfire) {
        if (memories == null || villagerId == null || tuneId == null || tuneId.isBlank()) {
            return Optional.empty();
        }
        String normTune = tuneId.trim().toLowerCase(Locale.ROOT);
        String prefix = sharedCampfire ? "campfire_tune:" : "heard_tune:";
        SocialMemoryRecord rec = new SocialMemoryRecord(
                UUID.randomUUID(),
                villagerId,
                performerPlayerId == null ? Optional.empty() : performerPlayerId,
                Optional.empty(),
                Optional.empty(),
                businessDay,
                MemoryCategory.SHARED_ACTIVITY,
                sharedCampfire ? MemoryTier.LONG_TERM : MemoryTier.SHORT_TERM,
                sharedCampfire ? 0.55F : 0.30F,
                sharedCampfire ? 0.50F : 0.25F,
                "tune:" + normTune,
                SOURCE,
                prefix + normTune,
                1,
                false,
                Optional.empty(),
                SocialMemoryRecord.SCHEMA_VERSION,
                sharedCampfire ? MemoryArchetype.TURNING_POINT : MemoryArchetype.IMPRESSION,
                VisibilityScope.PUBLIC_SUMMARY,
                businessDay,
                Optional.empty(),
                Optional.of(villagerId),
                Optional.empty(),
                0,
                0.95F,
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty(),
                1.0F);
        memories.putOrConsolidate(rec);
        return Optional.of(rec);
    }

    public static boolean isTuneRecognized(SocialMemorySavedData memories, UUID villagerId, String tuneId) {
        if (memories == null || villagerId == null || tuneId == null || tuneId.isBlank()) {
            return false;
        }
        String normTune = tuneId.trim().toLowerCase(Locale.ROOT);
        for (SocialMemoryRecord rec : memories.rawMemories(villagerId)) {
            if (("tune:" + normTune).equalsIgnoreCase(rec.provenance())
                    || rec.topicOrTag().equalsIgnoreCase("campfire_tune:" + normTune)
                    || rec.topicOrTag().equalsIgnoreCase("heard_tune:" + normTune)) {
                return true;
            }
        }
        return false;
    }

    public static Optional<String> favoriteTuneForVillager(SocialMemorySavedData memories, UUID villagerId) {
        if (memories == null || villagerId == null) {
            return Optional.empty();
        }
        Map<String, Float> scores = new LinkedHashMap<>();
        for (SocialMemoryRecord rec : memories.rawMemories(villagerId)) {
            if (rec.provenance().startsWith("tune:")) {
                String tuneId = rec.provenance().substring("tune:".length());
                if (!tuneId.isBlank()) {
                    float score = rec.emotionalSignificance() * Math.max(1, rec.recurrenceCount());
                    scores.merge(tuneId, score, Float::sum);
                }
            }
        }
        return scores.entrySet().stream()
                .max(Map.Entry.comparingByValue())
                .map(Map.Entry::getKey);
    }
}
