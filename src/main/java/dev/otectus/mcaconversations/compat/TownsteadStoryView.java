package dev.otectus.mcaconversations.compat;

/**
 * One story a villager has heard, from Townstead's belief-side {@code KnownStoryView} (plan
 * "Separate fact from belief").
 *
 * <p>This is a reference to an account and how faithfully it arrived, not the account itself: the v1
 * API does not render a distorted retelling, so Conversations never fetches the truth record and
 * presents it as the rumour. Narrative only; nothing mechanical may be decided from it.
 *
 * @param fidelity 1 for first-hand knowledge, falling with each retelling
 * @param channel  {@code witness}, {@code gossip}, {@code village_digest}, {@code player_word}, …
 * @param reach    {@code none}, {@code witnesses}, {@code village} or {@code world}
 */
public record TownsteadStoryView(long eventId, long accountId, float fidelity, long learnedDay, String channel,
                                 String templateId, long eventDay, int villageId, float magnitude, String reach) {

    public TownsteadStoryView {
        channel = channel == null ? "" : channel;
        templateId = templateId == null ? "" : templateId;
        reach = reach == null ? "" : reach;
    }

    /** True when the story may circulate at all; {@code none} is private to its participants. */
    public boolean circulates() {
        return !"none".equals(reach) && !reach.isEmpty();
    }
}
