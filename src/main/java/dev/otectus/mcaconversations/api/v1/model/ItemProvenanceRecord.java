package dev.otectus.mcaconversations.api.v1.model;

import net.minecraft.resources.ResourceLocation;

import java.util.Optional;

/**
 * Verified crafting provenance spanning Immersive Crafting Series mods and Lorecraft while
 * separating maker/courier/installer credits and flagging copied reproductions honestly.
 */
public record ItemProvenanceRecord(
        ResourceLocation sourceMod,
        Optional<String> makerName,
        Optional<String> courierName,
        Optional<String> installerName,
        Optional<String> workshopName,
        String qualityTier,
        boolean reproduction,
        Optional<String> loreInscription) {

    public ItemProvenanceRecord {
        makerName = makerName == null ? Optional.empty() : makerName;
        courierName = courierName == null ? Optional.empty() : courierName;
        installerName = installerName == null ? Optional.empty() : installerName;
        workshopName = workshopName == null ? Optional.empty() : workshopName;
        qualityTier = qualityTier == null || qualityTier.isBlank() ? "standard" : qualityTier.trim();
        loreInscription = loreInscription == null ? Optional.empty() : loreInscription;
    }

    public boolean isAuthenticMasterwork() {
        return !reproduction
                && (makerName.isPresent() || !"standard".equalsIgnoreCase(qualityTier));
    }
}
