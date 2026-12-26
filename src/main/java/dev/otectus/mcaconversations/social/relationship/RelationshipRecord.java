package dev.otectus.mcaconversations.social.relationship;

import dev.otectus.mcaconversations.api.v1.model.RelationshipView;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/**
 * Mutable per-pair social relationship ledger tracking 10 dimensions, coexisting roles, anti-grind
 * variety state, and courtship progression.
 */
public final class RelationshipRecord {

    public static final int MAX_RECIPE_NOTES = 16;
    public static final int MAX_PLAY_HABITS = 8;

    private final EnumMap<RelationshipDimension, Float> dimensions = new EnumMap<>(RelationshipDimension.class);
    private final EnumSet<RelationshipRole> roles = EnumSet.noneOf(RelationshipRole.class);
    private CourtshipStage courtshipStage = CourtshipStage.NONE;
    private int interactionCount;
    private long lastInteractionDay;
    private long dailyWindowDay;
    private int gainsToday;
    private int varietyMask;
    private long lastGainTick;
    private String lastCategoryTag = "";
    private final FavorLedger favorLedger = new FavorLedger();
    private final java.util.List<dev.otectus.mcaconversations.social.activity.RecipeNote> recipeNotes = new java.util.ArrayList<>();
    private final java.util.List<dev.otectus.mcaconversations.social.activity.PlayHabitTag> playHabits = new java.util.ArrayList<>();

    public RelationshipRecord() {
        for (RelationshipDimension dim : RelationshipDimension.values()) {
            dimensions.put(dim, 0.0F);
        }
        roles.add(RelationshipRole.STRANGER);
    }

    public float get(RelationshipDimension dimension) {
        return dimension == null ? 0.0F : dimensions.getOrDefault(dimension, 0.0F);
    }

    public void set(RelationshipDimension dimension, float value) {
        if (dimension != null) {
            dimensions.put(dimension, dimension.clamp(value));
        }
    }

    public float add(RelationshipDimension dimension, float delta) {
        if (dimension == null || delta == 0.0F) {
            return get(dimension);
        }
        float next = dimension.clamp(get(dimension) + delta);
        dimensions.put(dimension, next);
        return next;
    }

    public Set<RelationshipRole> roles() {
        return Collections.unmodifiableSet(EnumSet.copyOf(roles));
    }

    public boolean hasRole(RelationshipRole role) {
        return role != null && roles.contains(role);
    }

    public boolean addRole(RelationshipRole role) {
        if (role == null) {
            return false;
        }
        if (role != RelationshipRole.STRANGER) {
            roles.remove(RelationshipRole.STRANGER);
        }
        return roles.add(role);
    }

    public boolean removeRole(RelationshipRole role) {
        return role != null && roles.remove(role);
    }

    public CourtshipStage courtshipStage() {
        return courtshipStage;
    }

    public void setCourtshipStage(CourtshipStage stage) {
        if (stage != null) {
            this.courtshipStage = stage;
        }
    }

    public int interactionCount() {
        return interactionCount;
    }

    public long lastInteractionDay() {
        return lastInteractionDay;
    }

    public int gainsToday(long today) {
        return today == dailyWindowDay ? gainsToday : 0;
    }

    public int varietyMask() {
        return varietyMask;
    }

    public long lastGainTick() {
        return lastGainTick;
    }

    public String lastCategoryTag() {
        return lastCategoryTag;
    }

    public FavorLedger favorLedger() {
        return favorLedger;
    }

    public java.util.List<dev.otectus.mcaconversations.social.activity.RecipeNote> recipeNotes() {
        return java.util.List.copyOf(recipeNotes);
    }

    public void addRecipeNote(dev.otectus.mcaconversations.social.activity.RecipeNote note) {
        if (note == null || note.recipeId().isBlank()) {
            return;
        }
        recipeNotes.removeIf(r -> r.recipeId().equalsIgnoreCase(note.recipeId()));
        if (recipeNotes.size() >= MAX_RECIPE_NOTES) {
            recipeNotes.remove(0);
        }
        recipeNotes.add(note);
    }

    public java.util.List<dev.otectus.mcaconversations.social.activity.PlayHabitTag> playHabits() {
        return java.util.List.copyOf(playHabits);
    }

    public void recordPlayHabit(String gameId, String habitKey, java.util.Optional<String> partnerName, long day) {
        if (gameId == null || gameId.isBlank() || habitKey == null || habitKey.isBlank()) {
            return;
        }
        String normGame = gameId.trim().toLowerCase(java.util.Locale.ROOT);
        String normHabit = habitKey.trim().toLowerCase(java.util.Locale.ROOT);
        for (int i = 0; i < playHabits.size(); i++) {
            dev.otectus.mcaconversations.social.activity.PlayHabitTag existing = playHabits.get(i);
            if (existing.gameId().equalsIgnoreCase(normGame) && existing.habitKey().equalsIgnoreCase(normHabit)) {
                playHabits.set(i, existing.increment(day));
                return;
            }
        }
        if (playHabits.size() >= MAX_PLAY_HABITS) {
            playHabits.remove(0);
        }
        playHabits.add(new dev.otectus.mcaconversations.social.activity.PlayHabitTag(
                normGame, normHabit, partnerName, 1, day));
    }

    /**
     * Computes the anti-grind scaling multiplier for a category tag on {@code today}.
     * Pure relative to future state until {@link #recordGain} commits it.
     */
    public float computeGainMultiplier(String categoryTag, long today) {
        int todayCount = gainsToday(today);
        float base;
        if (todayCount < 3) {
            base = 1.0F;
        } else if (todayCount < 6) {
            base = 0.50F;
        } else {
            base = 0.15F;
        }
        if (categoryTag != null && !categoryTag.isBlank()) {
            String norm = categoryTag.trim().toLowerCase(java.util.Locale.ROOT);
            int bit = 1 << Math.floorMod(norm.hashCode(), 24);
            if (norm.equals(lastCategoryTag) && today == dailyWindowDay) {
                return base * 0.35F;
            }
            if (today != dailyWindowDay || (varietyMask & bit) == 0) {
                return Math.min(1.20F, base * 1.15F);
            }
        }
        return base;
    }

    public void recordInteractionMetadata(String categoryTag, long today, long nowTick, boolean gained) {
        this.interactionCount++;
        this.lastInteractionDay = Math.max(this.lastInteractionDay, today);
        if (gained) {
            if (today != this.dailyWindowDay) {
                this.dailyWindowDay = today;
                this.gainsToday = 0;
                this.varietyMask = 0;
            }
            this.gainsToday++;
            this.lastGainTick = nowTick;
            if (categoryTag != null && !categoryTag.isBlank()) {
                String norm = categoryTag.trim().toLowerCase(java.util.Locale.ROOT);
                this.lastCategoryTag = norm;
                this.varietyMask |= (1 << Math.floorMod(norm.hashCode(), 24));
            }
        }
    }

    public RelationshipView toApiView(UUID villagerId, UUID playerId, int mcaHearts, String relationshipState) {
        Set<String> roleKeys = new LinkedHashSet<>();
        for (RelationshipRole r : roles) {
            roleKeys.add(r.key());
        }
        return new RelationshipView(
                villagerId,
                playerId,
                mcaHearts,
                relationshipState == null ? "single" : relationshipState,
                get(RelationshipDimension.FAMILIARITY),
                get(RelationshipDimension.TRUST),
                get(RelationshipDimension.RESPECT),
                get(RelationshipDimension.AFFECTION),
                get(RelationshipDimension.PROFESSIONAL_CONFIDENCE),
                get(RelationshipDimension.GRATITUDE),
                get(RelationshipDimension.RESENTMENT),
                get(RelationshipDimension.RIVALRY),
                get(RelationshipDimension.ROMANTIC_INTEREST),
                get(RelationshipDimension.RELIABILITY),
                roleKeys,
                courtshipStage.key(),
                lastInteractionDay,
                interactionCount);
    }

    // Absolute business days use the same clock as the relationship's anti-grind ledger.
    private final Map<String, Long> dialogueUntil = new java.util.HashMap<>();

    boolean expireDialogue(long today) {
        return dialogueUntil.values().removeIf(until -> until <= today);
    }

    Set<String> recentDialogue() {
        return Set.copyOf(dialogueUntil.keySet());
    }

    boolean claimDialogue(String topic, long today, int days) {
        if (dialogueUntil.getOrDefault(topic, Long.MIN_VALUE) > today) return false;
        dialogueUntil.put(topic, Math.addExact(today, Math.max(1, days)));
        return true;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        CompoundTag dims = new CompoundTag();
        for (RelationshipDimension d : RelationshipDimension.values()) {
            float v = get(d);
            if (Math.abs(v) > 0.0001F) {
                dims.putFloat(d.key(), v);
            }
        }
        tag.put("dims", dims);
        ListTag roleList = new ListTag();
        TreeSet<String> sortedRoles = new TreeSet<>();
        for (RelationshipRole r : roles) {
            sortedRoles.add(r.key());
        }
        sortedRoles.forEach(k -> roleList.add(StringTag.valueOf(k)));
        tag.put("roles", roleList);
        tag.putString("courtship", courtshipStage.key());
        tag.putInt("interactions", interactionCount);
        tag.putLong("last_day", lastInteractionDay);
        tag.putLong("daily_day", dailyWindowDay);
        tag.putInt("gains_today", gainsToday);
        tag.putInt("variety_mask", varietyMask);
        tag.putLong("last_gain_tick", lastGainTick);
        if (!lastCategoryTag.isEmpty()) {
            tag.putString("last_cat", lastCategoryTag);
        }
        favorLedger.saveInto(tag);
        if (!recipeNotes.isEmpty()) {
            ListTag notes = new ListTag();
            for (var n : recipeNotes) {
                notes.add(n.save());
            }
            tag.put("recipe_notes", notes);
        }
        if (!playHabits.isEmpty()) {
            ListTag habits = new ListTag();
            for (var h : playHabits) {
                habits.add(h.save());
            }
            tag.put("play_habits", habits);
        }
        if (!dialogueUntil.isEmpty()) {
            CompoundTag cooldowns = new CompoundTag();
            dialogueUntil.forEach(cooldowns::putLong);
            tag.put("dialogue_until", cooldowns);
        }
        return tag;
    }

    public static RelationshipRecord load(CompoundTag tag) {
        RelationshipRecord rec = new RelationshipRecord();
        if (tag == null) {
            return rec;
        }
        if (tag.contains("dims", Tag.TAG_COMPOUND)) {
            CompoundTag dims = tag.getCompound("dims");
            for (String key : dims.getAllKeys()) {
                RelationshipDimension.byKey(key).ifPresent(d -> rec.set(d, dims.getFloat(key)));
            }
        }
        if (tag.contains("roles", Tag.TAG_LIST)) {
            rec.roles.clear();
            ListTag list = tag.getList("roles", Tag.TAG_STRING);
            for (int i = 0; i < list.size(); i++) {
                RelationshipRole.byKey(list.getString(i)).ifPresent(rec.roles::add);
            }
            if (rec.roles.isEmpty()) {
                rec.roles.add(RelationshipRole.STRANGER);
            }
        }
        CourtshipStage.byKey(tag.getString("courtship")).ifPresent(rec::setCourtshipStage);
        rec.interactionCount = Math.max(0, tag.getInt("interactions"));
        rec.lastInteractionDay = tag.getLong("last_day");
        rec.dailyWindowDay = tag.getLong("daily_day");
        rec.gainsToday = Math.max(0, tag.getInt("gains_today"));
        rec.varietyMask = tag.getInt("variety_mask");
        rec.lastGainTick = tag.getLong("last_gain_tick");
        rec.lastCategoryTag = tag.getString("last_cat");
        rec.favorLedger.loadFrom(tag);
        if (tag.contains("recipe_notes", Tag.TAG_LIST)) {
            ListTag list = tag.getList("recipe_notes", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                var note = dev.otectus.mcaconversations.social.activity.RecipeNote.load(list.getCompound(i));
                if (note != null) {
                    rec.addRecipeNote(note);
                }
            }
        }
        if (tag.contains("play_habits", Tag.TAG_LIST)) {
            ListTag list = tag.getList("play_habits", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size(); i++) {
                var habit = dev.otectus.mcaconversations.social.activity.PlayHabitTag.load(list.getCompound(i));
                if (habit != null) {
                    rec.playHabits.add(habit);
                }
            }
        }
        CompoundTag cooldowns = tag.getCompound("dialogue_until");
        for (String topic : cooldowns.getAllKeys()) rec.dialogueUntil.put(topic, cooldowns.getLong(topic));
        return rec;
    }
}
