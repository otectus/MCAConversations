package dev.otectus.mcaconversations.compat;

import java.util.Locale;

/**
 * Normalised Heartstead villager pet ownership and nearby village zoo habitat status.
 */
public record HeartsteadPetZooView(
        boolean hasPet,
        String petName,
        String petKind,
        String petTrait,
        int petLove,
        String petTopTrick,
        int petTopTrickLevel,
        boolean zooPresent,
        int zooPanels,
        int zooBestStars,
        int zooDonationsToday,
        int zooBestX,
        int zooBestY,
        int zooBestZ,
        boolean known) {

    public static final HeartsteadPetZooView EMPTY = new HeartsteadPetZooView(
            false, "", "", "", 0, "", 0,
            false, 0, 0, 0, 0, 0, 0, false);

    public HeartsteadPetZooView {
        petName = petName == null ? "" : petName;
        petKind = petKind == null ? "" : petKind.toLowerCase(Locale.ROOT);
        petTrait = petTrait == null ? "" : petTrait.toLowerCase(Locale.ROOT);
        petTopTrick = petTopTrick == null ? "" : petTopTrick;
    }
}
