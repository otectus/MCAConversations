package dev.otectus.mcaconversations.social.emotion;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;

/**
 * Per-villager active emotion entries with pure lazy half-life decay. Reading never mutates.
 */
public final class EmotionRecord {

    public static final float PRUNE_EPSILON = 0.05F;
    public static final float MUNDANE_THRESHOLD = 0.15F;

    public record Entry(float peakIntensity, long updatedTick, EmotionCause cause) {

        public float decayedIntensity(EmotionalState state, long gameTime) {
            double decayScale = 1.0D;
            try {
                decayScale = Math.max(0.1D, dev.otectus.mcaconversations.McaConversationsConfig.emotionDecayMultiplier());
            } catch (Throwable ignored) {
            }
            return decayedIntensity(state, gameTime, decayScale);
        }

        public float decayedIntensity(EmotionalState state, long gameTime, double decayScale) {
            if (peakIntensity <= 0.0F) {
                return 0.0F;
            }
            long elapsed = Math.max(0L, gameTime - updatedTick);
            if (elapsed == 0L) {
                return Math.min(1.0F, peakIntensity);
            }
            double clampedScale = Math.max(0.1D, decayScale);
            double halfLifeTicks = Math.max(1200.0D, state.halfLifeTicks() / clampedScale);
            double decayed = peakIntensity * Math.pow(0.5D, elapsed / halfLifeTicks);
            return decayed < PRUNE_EPSILON ? 0.0F : (float) Math.min(1.0D, decayed);
        }

        public CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putFloat("peak", peakIntensity);
            tag.putLong("tick", updatedTick);
            if (cause != null) {
                tag.put("cause", cause.save());
            }
            return tag;
        }

        public static Entry load(CompoundTag tag) {
            if (tag == null) {
                return null;
            }
            EmotionCause cause = tag.contains("cause", Tag.TAG_COMPOUND)
                    ? EmotionCause.load(tag.getCompound("cause")) : null;
            return new Entry(tag.getFloat("peak"), tag.getLong("tick"), cause);
        }
    }

    private final EnumMap<EmotionalState, Entry> entries = new EnumMap<>(EmotionalState.class);

    public void record(EmotionalState state, float deltaIntensity, EmotionCause cause, long gameTime) {
        if (state == null || cause == null || !cause.isValid() || deltaIntensity <= 0.0F) {
            return;
        }
        Entry current = entries.get(state);
        float existingDecayed = current == null ? 0.0F : current.decayedIntensity(state, gameTime);
        float nextPeak = Math.max(0.0F, Math.min(1.0F, existingDecayed + deltaIntensity));
        if (nextPeak >= PRUNE_EPSILON) {
            entries.put(state, new Entry(nextPeak, gameTime, cause));
        }
    }

    /** Returns lazily evaluated intensities above epsilon at {@code gameTime}. Pure read. */
    public Map<EmotionalState, Float> evaluateAt(long gameTime) {
        EnumMap<EmotionalState, Float> out = new EnumMap<>(EmotionalState.class);
        for (Map.Entry<EmotionalState, Entry> e : entries.entrySet()) {
            float val = e.getValue().decayedIntensity(e.getKey(), gameTime);
            if (val >= PRUNE_EPSILON) {
                out.put(e.getKey(), val);
            }
        }
        return Collections.unmodifiableMap(out);
    }

    public EmotionalState dominantAt(long gameTime) {
        EmotionalState best = EmotionalState.CONTENTMENT;
        float bestVal = MUNDANE_THRESHOLD;
        for (Map.Entry<EmotionalState, Entry> e : entries.entrySet()) {
            float val = e.getValue().decayedIntensity(e.getKey(), gameTime);
            if (val > bestVal) {
                bestVal = val;
                best = e.getKey();
            }
        }
        return best;
    }

    public String dominantCauseKeyAt(long gameTime) {
        return causeKeyFor(dominantAt(gameTime), gameTime);
    }

    public String causeKeyFor(EmotionalState state, long gameTime) {
        if (state == null) {
            return "";
        }
        Entry entry = entries.get(state);
        if (entry == null || entry.decayedIntensity(state, gameTime) < MUNDANE_THRESHOLD || entry.cause() == null) {
            return "";
        }
        return entry.cause().causeId().toString();
    }

    public boolean pruneExpired(long gameTime) {
        boolean removed = entries.entrySet().removeIf(e -> e.getValue().decayedIntensity(e.getKey(), gameTime) < PRUNE_EPSILON);
        return removed;
    }

    public boolean isEmptyAt(long gameTime) {
        return evaluateAt(gameTime).isEmpty();
    }

    public CompoundTag save(long gameTime) {
        pruneExpired(gameTime);
        CompoundTag tag = new CompoundTag();
        for (Map.Entry<EmotionalState, Entry> e : entries.entrySet()) {
            tag.put(e.getKey().key(), e.getValue().save());
        }
        return tag;
    }

    public static EmotionRecord load(CompoundTag tag) {
        EmotionRecord rec = new EmotionRecord();
        if (tag == null) {
            return rec;
        }
        for (String key : tag.getAllKeys()) {
            EmotionalState.byKey(key).ifPresent(state -> {
                if (tag.contains(key, Tag.TAG_COMPOUND)) {
                    Entry loaded = Entry.load(tag.getCompound(key));
                    if (loaded != null && loaded.peakIntensity() >= PRUNE_EPSILON) {
                        rec.entries.put(state, loaded);
                    }
                }
            });
        }
        return rec;
    }
}
