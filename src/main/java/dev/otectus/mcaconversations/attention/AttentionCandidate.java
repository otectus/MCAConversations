package dev.otectus.mcaconversations.attention;

/**
 * One opportunity a provider found for one villager and one player, before any rule, novelty or
 * route check (handoff §5.3). Every field is a fact the provider read from a record that already
 * exists; nothing here is fabricated by configuration.
 *
 * @param provider          which provider found it
 * @param opportunity       what a rule may filter on: an arc id, a need kind, a hub domain
 * @param source            the stable source identity, as the ledger keys it ({@code thread:...},
 *                          {@code episode:...}, {@code arc:...}, {@code promise:...}, {@code need:...});
 *                          never localized text, a variant number, an entity id or a timestamp
 * @param revision          the semantic revision that makes it new again when it changes
 * @param newWithoutRecord  whether it counts as new for a player the ledger has no record for: true
 *                          only for sources that provably arose after tracking began
 * @param routeTopic        the catalog topic whose real entry opens it
 * @param maxDisclosure     the most its preview may reveal; a rule can only narrow this
 * @param ageDay            when the opportunity arose, for fair ordering within a class
 * @param salience          the source's own salience, 0–100, for ordering within a class
 */
public record AttentionCandidate(AttentionRule.Provider provider, String opportunity, String source, long revision,
                                 boolean newWithoutRecord, String routeTopic, PreviewDisclosure maxDisclosure,
                                 long ageDay, int salience) {
}
