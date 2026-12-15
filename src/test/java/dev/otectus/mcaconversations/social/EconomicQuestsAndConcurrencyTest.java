package dev.otectus.mcaconversations.social;

import dev.otectus.mcaconversations.api.v1.model.ContractFailureKind;
import dev.otectus.mcaconversations.api.v1.model.ContractOfferCard;
import dev.otectus.mcaconversations.api.v1.model.CouncilDebateView;
import dev.otectus.mcaconversations.api.v1.model.DeliverySettledReceipt;
import dev.otectus.mcaconversations.api.v1.model.MarketPriceState;
import dev.otectus.mcaconversations.api.v1.model.MarketQuantitySnapshot;
import dev.otectus.mcaconversations.api.v1.model.WarfareStatusView;
import dev.otectus.mcaconversations.api.v1.spi.CivicCouncilDebateSpi;
import dev.otectus.mcaconversations.api.v1.spi.EconomicReceiptSpi;
import dev.otectus.mcaconversations.api.v1.spi.MarketExplanationSpi;
import dev.otectus.mcaconversations.api.v1.spi.SocialExtensionRegistry;
import dev.otectus.mcaconversations.api.v1.spi.WarfareStatusSpi;
import dev.otectus.mcaconversations.compat.ecosystem.KingdomsSocialBridge;
import dev.otectus.mcaconversations.compat.ecosystem.QuestsNarrativeBridge;
import dev.otectus.mcaconversations.debug.PerfCounters;
import dev.otectus.mcaconversations.social.economy.MarketExplanationService;
import dev.otectus.mcaconversations.social.economy.ShareReservationCoordinator;
import dev.otectus.mcaconversations.social.economy.ThreeVoiceAttributionResolver;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

final class EconomicQuestsAndConcurrencyTest {

    private static final ResourceLocation MOD = ResourceLocation.tryBuild("mcacommerce", "test");

    @BeforeEach
    @AfterEach
    void cleanup() {
        SocialExtensionRegistry.instance().clearAllForTesting();
        ShareReservationCoordinator.reset();
    }

    @Test
    void concurrentShareReservationAndDuplicateSettlementAreBlockedAtomic() {
        UUID playerA = UUID.randomUUID();
        UUID playerB = UUID.randomUUID();
        long beforeBlocked = PerfCounters.SERVER.count(PerfCounters.Count.DUPLICATE_SETTLEMENT_BLOCKED);

        assertEquals(ShareReservationCoordinator.ReservationOutcome.RESERVED,
                ShareReservationCoordinator.tryReserveShare("contract-01", "share-flour", playerA, 100L));
        assertEquals(ShareReservationCoordinator.ReservationOutcome.BLOCKED_ALREADY_RESERVED,
                ShareReservationCoordinator.tryReserveShare("contract-01", "share-flour", playerB, 105L));

        assertEquals(ShareReservationCoordinator.ReservationOutcome.BLOCKED_ALREADY_RESERVED,
                ShareReservationCoordinator.trySettleShare("contract-01", "share-flour", playerB, "rcpt-B"));

        assertEquals(ShareReservationCoordinator.ReservationOutcome.SETTLED,
                ShareReservationCoordinator.trySettleShare("contract-01", "share-flour", playerA, "rcpt-A"));
        assertEquals(ShareReservationCoordinator.ReservationOutcome.BLOCKED_DUPLICATE_TOKEN,
                ShareReservationCoordinator.trySettleShare("contract-01", "share-flour", playerA, "rcpt-A"));
        assertEquals(ShareReservationCoordinator.ReservationOutcome.BLOCKED_ALREADY_SETTLED,
                ShareReservationCoordinator.trySettleShare("contract-01", "share-flour", playerA, "rcpt-A-2"));

        assertTrue(PerfCounters.SERVER.count(PerfCounters.Count.DUPLICATE_SETTLEMENT_BLOCKED) >= beforeBlocked + 3);
    }

    @Test
    void threeVoiceAttributionSeparatesMakerCourierAndInstaller() {
        UUID oren = UUID.randomUUID();
        UUID ivo = UUID.randomUUID();
        UUID maren = UUID.randomUUID();
        DeliverySettledReceipt receipt = new DeliverySettledReceipt(
                "order-0038", "delivery-0142", Optional.of("evt-38"),
                Optional.of(oren), Optional.of(ivo), Optional.of(maren),
                6, 2, "hearth_hinges_hung", 18L);

        var voices = ThreeVoiceAttributionResolver.resolveFromReceipt(receipt);
        assertEquals(3, voices.size());
        assertEquals("maker", voices.get(0).voiceRole());
        assertEquals(Optional.of(oren), voices.get(0).actorId());
        assertEquals("courier", voices.get(1).voiceRole());
        assertEquals(Optional.of(ivo), voices.get(1).actorId());
        assertEquals("installer", voices.get(2).voiceRole());
        assertEquals(Optional.of(maren), voices.get(2).actorId());
    }

    @Test
    void marketExplanationsAndQuestKingdomSpisDegradeHonestlyWhenAbsent() {
        // Absent SPIs return empty cleanly instead of fabricating fake market telemetry
        assertTrue(MarketExplanationService.explainCommodity(null, "wheat", Optional.of("cinderbank")).isEmpty());
        assertTrue(QuestsNarrativeBridge.activeOffersForSettlement(null, Optional.of("cinderbank")).isEmpty());
        assertTrue(KingdomsSocialBridge.activeCouncilDebates(null, Optional.of("cinderbank")).isEmpty());
        assertTrue(KingdomsSocialBridge.currentWarfareStatus(null, Optional.of("cinderbank")).isEmpty());

        SocialExtensionRegistry reg = SocialExtensionRegistry.instance();
        reg.registerMarketExplanationProvider(new MarketExplanationSpi() {
            @Override
            public ResourceLocation id() {
                return MOD;
            }

            @Override
            public Optional<MarketPriceState> explainPrice(ServerLevel level, String itemId, Optional<String> settlement) {
                return Optional.of(new MarketPriceState(MOD, itemId, 28, 16, "road_disruption", true));
            }

            @Override
            public Optional<MarketQuantitySnapshot> inspectSupply(ServerLevel level, String itemId, Optional<String> settlement) {
                return Optional.of(new MarketQuantitySnapshot(MOD, itemId, 4, 24, 15L, true));
            }
        });

        reg.registerEconomicReceiptProvider(new EconomicReceiptSpi() {
            @Override
            public ResourceLocation id() {
                return MOD;
            }

            @Override
            public Optional<DeliverySettledReceipt> lookupReceipt(ServerLevel level, String id) {
                return Optional.empty();
            }

            @Override
            public List<ContractOfferCard> activeContractOffers(ServerLevel level, Optional<String> settlementId) {
                return List.of(new ContractOfferCard(
                        "c-90", Optional.of("share-1"), "contract.bridge_bolts", "iron_bolts", 12,
                        Optional.empty(), Optional.empty(), settlementId, 22L));
            }

            @Override
            public Optional<ContractFailureKind> classifyContractFailure(ServerLevel level, String contractId) {
                return Optional.of(ContractFailureKind.CARRIER_LOST);
            }
        });

        reg.registerCivicCouncilDebateProvider(new CivicCouncilDebateSpi() {
            @Override
            public ResourceLocation id() {
                return MOD;
            }

            @Override
            public List<CouncilDebateView> activeDebates(ServerLevel level, Optional<String> settlementId) {
                return List.of(new CouncilDebateView(
                        "deb-1", settlementId, ResourceLocation.tryBuild("mcaconversations", "road_tolls"),
                        "motion.east_bridge_repair", List.of("merchants", "millers"), 14L, true));
            }
        });

        reg.registerWarfareStatusProvider(new WarfareStatusSpi() {
            @Override
            public ResourceLocation id() {
                return MOD;
            }

            @Override
            public Optional<WarfareStatusView> inspectWarfareStatus(ServerLevel level, Optional<String> settlementId) {
                return Optional.of(new WarfareStatusView(settlementId, true, "skirmish_watch", List.of("east_pass"), 15L));
            }
        });

        var market = MarketExplanationService.explainCommodity(null, "wheat", Optional.of("cinderbank")).orElseThrow();
        assertEquals("mcaconversations.market.cause.road_disruption", market.causeTranslationKey());
        assertEquals(4, market.supplySnapshot().orElseThrow().availableUnits());

        assertEquals(1, QuestsNarrativeBridge.activeOffersForSettlement(null, Optional.of("cinderbank")).size());
        assertEquals("mcaconversations.quests.failure.carrier_lost",
                QuestsNarrativeBridge.narrateContractFailureKey(
                        QuestsNarrativeBridge.resolveFailureKind(null, "c-90").orElseThrow()));

        assertEquals(1, KingdomsSocialBridge.activeCouncilDebates(null, Optional.of("cinderbank")).size());
        assertTrue(KingdomsSocialBridge.currentWarfareStatus(null, Optional.of("cinderbank")).orElseThrow().activeHostilities());
    }
}
