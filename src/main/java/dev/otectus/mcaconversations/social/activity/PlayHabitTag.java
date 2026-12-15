package dev.otectus.mcaconversations.social.activity;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

import java.util.Optional;

/**
 * Playstyle observation earned during shared parlor games (e.g. cautious opening, bold gambit).
 */
public record PlayHabitTag(
        String gameId,
        String habitKey,
        Optional<String> counterpartName,
        int sessionsObserved,
        long updatedDay) {

    public PlayHabitTag {
        gameId = gameId == null ? "" : gameId.trim();
        habitKey = habitKey == null ? "" : habitKey.trim();
        counterpartName = counterpartName == null ? Optional.empty() : counterpartName;
        sessionsObserved = Math.max(1, sessionsObserved);
        updatedDay = Math.max(0L, updatedDay);
    }

    public PlayHabitTag increment(long day) {
        return new PlayHabitTag(gameId, habitKey, counterpartName, sessionsObserved + 1, Math.max(updatedDay, day));
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putString("game", gameId);
        tag.putString("habit", habitKey);
        counterpartName.ifPresent(p -> tag.putString("partner", p));
        tag.putInt("count", sessionsObserved);
        tag.putLong("day", updatedDay);
        return tag;
    }

    public static PlayHabitTag load(CompoundTag tag) {
        if (tag == null || tag.getString("game").isBlank() || tag.getString("habit").isBlank()) {
            return null;
        }
        Optional<String> partner = tag.contains("partner", Tag.TAG_STRING)
                ? Optional.of(tag.getString("partner")) : Optional.empty();
        return new PlayHabitTag(
                tag.getString("game"),
                tag.getString("habit"),
                partner,
                Math.max(1, tag.getInt("count")),
                tag.getLong("day"));
    }
}
