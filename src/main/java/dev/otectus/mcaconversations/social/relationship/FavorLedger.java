package dev.otectus.mcaconversations.social.relationship;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

import java.util.Optional;

/**
 * Bounded non-monetary reciprocity-in-kind favor ledger ({@code -3..+3}) embedded on
 * {@link RelationshipRecord} (Runecraft Ch. 06: covering a shift, bench due waiver, or
 * co-signing as guarantor without spare coins).
 */
public final class FavorLedger {

    public static final int MIN_BALANCE = -3;
    public static final int MAX_BALANCE = 3;

    private int favorBalance;
    private Optional<String> lastFavorContextKey = Optional.empty();
    private long lastFavorDay;

    public int favorBalance() {
        return favorBalance;
    }

    public Optional<String> lastFavorContextKey() {
        return lastFavorContextKey;
    }

    public long lastFavorDay() {
        return lastFavorDay;
    }

    /** Records a player doing a favor for the NPC (+1..+3), increasing reciprocity owed. */
    public int recordFavorEarned(String contextKey, int delta, long businessDay) {
        int safeDelta = Math.max(1, delta);
        this.favorBalance = clamp(this.favorBalance + safeDelta);
        if (contextKey != null && !contextKey.isBlank()) {
            this.lastFavorContextKey = Optional.of(contextKey.trim());
        }
        this.lastFavorDay = Math.max(this.lastFavorDay, businessDay);
        return this.favorBalance;
    }

    /** Records an NPC doing a favor for or reciprocating with the player (-1..-3). */
    public boolean redeemOrReciprocate(String contextKey, int cost, long businessDay) {
        int safeCost = Math.max(1, cost);
        if (this.favorBalance < safeCost && this.favorBalance - safeCost < MIN_BALANCE) {
            return false;
        }
        this.favorBalance = clamp(this.favorBalance - safeCost);
        if (contextKey != null && !contextKey.isBlank()) {
            this.lastFavorContextKey = Optional.of(contextKey.trim());
        }
        this.lastFavorDay = Math.max(this.lastFavorDay, businessDay);
        return true;
    }

    public boolean canRedeemForGuarantorOrService() {
        return favorBalance >= 1;
    }

    public void saveInto(CompoundTag tag) {
        if (tag == null) {
            return;
        }
        if (favorBalance != 0) {
            tag.putInt("favor_bal", favorBalance);
        }
        lastFavorContextKey.ifPresent(ctx -> tag.putString("favor_ctx", ctx));
        if (lastFavorDay > 0L) {
            tag.putLong("favor_day", lastFavorDay);
        }
    }

    public void loadFrom(CompoundTag tag) {
        if (tag == null) {
            return;
        }
        this.favorBalance = clamp(tag.getInt("favor_bal"));
        this.lastFavorContextKey = tag.contains("favor_ctx", Tag.TAG_STRING)
                ? Optional.of(tag.getString("favor_ctx"))
                : Optional.empty();
        this.lastFavorDay = Math.max(0L, tag.getLong("favor_day"));
    }

    private static int clamp(int val) {
        return Math.max(MIN_BALANCE, Math.min(MAX_BALANCE, val));
    }
}
