package dev.otectus.mcaconversations.social.economy;

import dev.otectus.mcaconversations.api.v1.model.DeliverySettledReceipt;
import dev.otectus.mcaconversations.api.v1.model.ItemProvenanceRecord;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Separates maker, courier/carrier, and installer/steward voices so villagers attribute crafting,
 * haulage, and installation credit accurately without conflating distinct contributors (CONV-202).
 */
public final class ThreeVoiceAttributionResolver {

    public record VoiceAttribution(
            Optional<UUID> actorId,
            Optional<String> actorName,
            String voiceRole,
            String lineKey,
            Map<String, String> tokens) {
    }

    private ThreeVoiceAttributionResolver() {
    }

    public static List<VoiceAttribution> resolveFromReceipt(DeliverySettledReceipt receipt) {
        if (receipt == null) {
            return List.of();
        }
        List<VoiceAttribution> voices = new ArrayList<>(3);
        Map<String, String> baseTokens = Map.of(
                "contract", receipt.contractId(),
                "receipt", receipt.receiptId(),
                "quantity", Integer.toString(receipt.quantitySettled()),
                "service_state", receipt.serviceStateKey());

        receipt.makerId().ifPresent(id -> voices.add(new VoiceAttribution(
                Optional.of(id),
                Optional.empty(),
                "maker",
                "mcaconversations.voice.maker.crafted",
                baseTokens)));

        receipt.courierId().ifPresent(id -> voices.add(new VoiceAttribution(
                Optional.of(id),
                Optional.empty(),
                "courier",
                "mcaconversations.voice.courier.delivered",
                baseTokens)));

        receipt.installerId().ifPresent(id -> voices.add(new VoiceAttribution(
                Optional.of(id),
                Optional.empty(),
                "installer",
                "mcaconversations.voice.installer.fitted",
                baseTokens)));

        return List.copyOf(voices);
    }

    public static List<VoiceAttribution> resolveFromProvenance(ItemProvenanceRecord prov) {
        if (prov == null || prov.reproduction()) {
            return List.of();
        }
        List<VoiceAttribution> voices = new ArrayList<>(3);
        prov.makerName().ifPresent(name -> voices.add(new VoiceAttribution(
                Optional.empty(),
                Optional.of(name),
                "maker",
                "mcaconversations.voice.maker.crafted",
                Map.of("quality", prov.qualityTier(), "maker", name))));

        prov.courierName().ifPresent(name -> voices.add(new VoiceAttribution(
                Optional.empty(),
                Optional.of(name),
                "courier",
                "mcaconversations.voice.courier.delivered",
                Map.of("courier", name))));

        prov.installerName().ifPresent(name -> voices.add(new VoiceAttribution(
                Optional.empty(),
                Optional.of(name),
                "installer",
                "mcaconversations.voice.installer.fitted",
                Map.of("installer", name))));

        return List.copyOf(voices);
    }
}
