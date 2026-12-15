package dev.otectus.mcaconversations.social.budget;

import dev.otectus.mcaconversations.McaConversationsConfig;
import dev.otectus.mcaconversations.social.ambition.AmbitionSavedData;
import dev.otectus.mcaconversations.social.clock.SocialClockSavedData;
import dev.otectus.mcaconversations.social.emotion.EmotionSavedData;
import dev.otectus.mcaconversations.social.institution.SiteInstitutionSavedData;
import dev.otectus.mcaconversations.social.journal.SocialLifeSavedData;
import dev.otectus.mcaconversations.social.memory.SocialMemorySavedData;
import dev.otectus.mcaconversations.social.network.SocialNetworkSavedData;
import dev.otectus.mcaconversations.social.relationship.RelationshipSavedData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.MinecraftServer;

import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Centralized scalability budgets and live counters for MCA: Conversations 2.0.
 */
public final class SocialBudgets {

    public static final int MAX_EVENT_QUEUE_CAPACITY = 512;
    public static final int EVENT_DEDUPE_WINDOW = 1024;
    public static final int MAX_EVENT_DRAIN_PER_TICK = 32;
    public static final int MAX_EVENT_RECURSION_DEPTH = 4;
    public static final int MAX_CROSS_MOD_HOPS = 12;

    public static final int MAX_NPC_NETWORK_EDGES_SOFT = 12;
    public static final int MAX_NPC_NETWORK_EDGES_HARD = 24;

    public static final int MAX_SHORT_TERM_MEMORIES_PER_PAIR = 16;
    public static final int MAX_RECURRING_MEMORIES_PER_PAIR = 24;
    public static final int MAX_LONG_TERM_MEMORIES_PER_VILLAGER = 64;
    public static final int MAX_TURNING_POINTS_PER_PAIR = 16;
    public static final int MAX_SECONDHAND_BUFFER_PER_NPC = 24;

    public static final int SOCIAL_PULSE_NPCS_PER_BATCH = 8;
    public static final int RUMOR_PROPAGATION_PER_SWEEP = 8;
    public static final int CORRESPONDENCE_PER_PLAYER_DAY_CAP = 2;

    public static final int GROUP_MAX_NPCS = 4;
    public static final int GROUP_MAX_PLAYERS = 4;

    /**
     * Two-stage backpressure shedding policy (Runecraft Ch. 17):
     * interactive actions and economic transfers always execute; ambient sweeps defer first, then
     * decorative NPC social pulses shed under heavy pass latency or queue depth.
     */
    public enum BackpressureStage {
        NORMAL,
        DEFER_AMBIENT,
        SHED_DECORATIVE
    }

    private static final AtomicLong EVENTS_PUBLISHED = new AtomicLong();
    private static final AtomicLong EVENTS_DRAINED = new AtomicLong();
    private static final AtomicLong EVENTS_DEDUPED = new AtomicLong();
    private static final AtomicLong EVENTS_OVERFLOWED = new AtomicLong();
    private static final AtomicLong EVENTS_HOP_TRUNCATED = new AtomicLong();
    private static final AtomicLong EVENTS_RECURSION_GUARDED = new AtomicLong();
    private static final AtomicLong LISTENER_ERRORS = new AtomicLong();
    private static final AtomicLong PULSE_BATCHES = new AtomicLong();

    private SocialBudgets() {
    }

    public static void recordEventPublished() {
        EVENTS_PUBLISHED.incrementAndGet();
    }

    public static void recordEventsDrained(int count) {
        if (count > 0) {
            EVENTS_DRAINED.addAndGet(count);
        }
    }

    public static void recordEventDeduped() {
        EVENTS_DEDUPED.incrementAndGet();
    }

    public static void recordEventOverflowed() {
        EVENTS_OVERFLOWED.incrementAndGet();
    }

    public static void recordEventHopTruncated() {
        EVENTS_HOP_TRUNCATED.incrementAndGet();
    }

    public static void recordEventRecursionGuarded() {
        EVENTS_RECURSION_GUARDED.incrementAndGet();
    }

    public static void recordListenerError() {
        LISTENER_ERRORS.incrementAndGet();
    }

    public static void recordPulseBatch() {
        PULSE_BATCHES.incrementAndGet();
    }

    public static Snapshot snapshot() {
        return new Snapshot(
                EVENTS_PUBLISHED.get(),
                EVENTS_DRAINED.get(),
                EVENTS_DEDUPED.get(),
                EVENTS_OVERFLOWED.get(),
                EVENTS_HOP_TRUNCATED.get(),
                EVENTS_RECURSION_GUARDED.get(),
                LISTENER_ERRORS.get(),
                PULSE_BATCHES.get());
    }

    public static BackpressureStage evaluateBackpressure(long lastPassMicros, int queueDepth) {
        return evaluateBackpressure(
                lastPassMicros,
                queueDepth,
                McaConversationsConfig.backpressureDeferThresholdMicros(),
                McaConversationsConfig.backpressureShedThresholdMicros());
    }

    public static BackpressureStage evaluateBackpressure(
            long lastPassMicros,
            int queueDepth,
            int deferThresholdMicros,
            int shedThresholdMicros) {
        int safeDefer = Math.max(200, deferThresholdMicros);
        int safeShed = Math.max(safeDefer + 100, shedThresholdMicros);
        if (lastPassMicros >= safeShed || queueDepth >= (MAX_EVENT_QUEUE_CAPACITY * 3) / 4) {
            return BackpressureStage.SHED_DECORATIVE;
        }
        if (lastPassMicros >= safeDefer || queueDepth >= MAX_EVENT_QUEUE_CAPACITY / 2) {
            return BackpressureStage.DEFER_AMBIENT;
        }
        return BackpressureStage.NORMAL;
    }

    public static long measureTagBytes(CompoundTag tag) {
        if (tag == null) {
            return 0L;
        }
        CountingOutputStream counter = new CountingOutputStream();
        try (DataOutputStream dos = new DataOutputStream(counter)) {
            NbtIo.write(tag, dos);
        } catch (IOException ignored) {
            return 0L;
        }
        return counter.bytes;
    }

    public static Map<String, Long> estimateSocialSaveBytes(MinecraftServer server) {
        Map<String, Long> out = new LinkedHashMap<>();
        if (server == null || server.overworld() == null) {
            return out;
        }
        out.put("memories", measureTagBytes(SocialMemorySavedData.get(server).save(new CompoundTag())));
        out.put("relationships_v2", measureTagBytes(RelationshipSavedData.get(server).save(new CompoundTag())));
        out.put("social_life", measureTagBytes(SocialLifeSavedData.get(server).save(new CompoundTag())));
        out.put("social_network", measureTagBytes(SocialNetworkSavedData.get(server).save(new CompoundTag())));
        out.put("ambitions", measureTagBytes(AmbitionSavedData.get(server).save(new CompoundTag())));
        out.put("emotions", measureTagBytes(EmotionSavedData.get(server).save(new CompoundTag())));
        out.put("social_clock", measureTagBytes(SocialClockSavedData.get(server).save(new CompoundTag())));
        out.put("site_institutions", measureTagBytes(SiteInstitutionSavedData.get(server).save(new CompoundTag())));
        return out;
    }

    private static final class CountingOutputStream extends OutputStream {
        long bytes;

        @Override
        public void write(int b) {
            bytes++;
        }

        @Override
        public void write(byte[] b, int off, int len) {
            bytes += len;
        }
    }

    public static void resetCounters() {
        EVENTS_PUBLISHED.set(0L);
        EVENTS_DRAINED.set(0L);
        EVENTS_DEDUPED.set(0L);
        EVENTS_OVERFLOWED.set(0L);
        EVENTS_HOP_TRUNCATED.set(0L);
        EVENTS_RECURSION_GUARDED.set(0L);
        LISTENER_ERRORS.set(0L);
        PULSE_BATCHES.set(0L);
    }

    public record Snapshot(
            long eventsPublished,
            long eventsDrained,
            long eventsDeduped,
            long eventsOverflowed,
            long eventsHopTruncated,
            long eventsRecursionGuarded,
            long listenerErrors,
            long pulseBatches) {
    }
}
