package dev.otectus.mcaconversations.compat;

/**
 * A village as Townstead's API v1 identifies it: by dimension <em>and</em> MCA village id, because MCA
 * allocates village ids per dimension and village 3 of the Nether is not village 3 of the overworld.
 *
 * <p>{@link #culture()} is the settlement's civic culture as Townstead records it, kept only when the
 * id is one Townstead's culture registry knows ({@link #cultureRegistered()}); it is the settlement's
 * culture, not a villager's upbringing, Root, heritage or personality, and the v1 snapshot has no
 * per-villager affiliation, so nothing personal is ever claimed from it.
 *
 * @param resident true when this is the villager's own home village rather than the nearest one
 */
public record TownsteadVillageView(boolean known, String dimension, int villageId, String name, String culture,
                                   boolean cultureRegistered, boolean playerFounded, boolean resident) {

    public static final TownsteadVillageView EMPTY =
            new TownsteadVillageView(false, "", -1, "", "", false, false, false);

    public TownsteadVillageView {
        dimension = dimension == null ? "" : dimension;
        name = name == null ? "" : name;
        culture = culture == null ? "" : culture;
    }

    /** {@code dimension/id}, the same key Townstead, MCA: Reputation and MCA: Crime use. */
    public String key() {
        return dimension + "/" + villageId;
    }

    /** The registered culture id, or empty when unknown, unset or unregistered. */
    public String knownCulture() {
        return known && cultureRegistered ? culture : "";
    }
}
