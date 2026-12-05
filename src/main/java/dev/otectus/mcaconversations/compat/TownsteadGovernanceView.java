package dev.otectus.mcaconversations.compat;

/**
 * Who governs a settlement, from Townstead's {@code PoliticsApi} (plan "Culture and political
 * identity").
 *
 * <p>{@link #provider()} names another mod that governs in Townstead's place (for example
 * {@code mcacapitals}); when it is set, that mod's authority applies and Conversations takes no
 * political fact from Townstead for the settlement. A view that is not {@link #known()} means
 * unknown, never "this village has no government".
 *
 * @param form            the faction kind, such as {@code townstead:village_council}
 * @param legitimacyBand  {@code resented}, {@code uneasy}, {@code tolerated}, {@code accepted},
 *                        {@code beloved}, or empty for a form without governance data
 */
public record TownsteadGovernanceView(boolean known, String faction, String factionName, String form,
                                      String provider, String legitimacyBand) {

    public static final TownsteadGovernanceView EMPTY = new TownsteadGovernanceView(false, "", "", "", "", "");

    public TownsteadGovernanceView {
        faction = faction == null ? "" : faction;
        factionName = factionName == null ? "" : factionName;
        form = form == null ? "" : form;
        provider = provider == null ? "" : provider;
        legitimacyBand = legitimacyBand == null ? "" : legitimacyBand;
    }

    /** True when Townstead itself governs and so may be quoted. */
    public boolean townsteadGoverns() {
        return known && provider.isEmpty() && !faction.isEmpty();
    }
}
