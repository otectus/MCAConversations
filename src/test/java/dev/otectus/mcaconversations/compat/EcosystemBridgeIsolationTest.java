package dev.otectus.mcaconversations.compat;

import dev.otectus.mcaconversations.api.v1.spi.CommerceSocialProvider;
import dev.otectus.mcaconversations.api.v1.spi.SocialExtensionRegistry;
import dev.otectus.mcaconversations.compat.ecosystem.ImmersiveCraftingBridge;
import dev.otectus.mcaconversations.compat.ecosystem.IntegrationRegistry;
import dev.otectus.mcaconversations.compat.ecosystem.IntegrationStatus;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EcosystemBridgeIsolationTest {

    @AfterEach
    void cleanup() {
        SocialExtensionRegistry.instance().clearAllForTesting();
        IntegrationRegistry.refresh();
    }

    @Test
    void absentOptionalModsAndFutureContractsReportHonestlyWithoutCrashing() {
        IntegrationRegistry.bootstrap();
        Map<String, IntegrationRegistry.Entry> all = IntegrationRegistry.all();

        assertTrue(all.containsKey("mca_quests"));
        assertTrue(all.containsKey("mca_kingdoms"));
        assertTrue(all.containsKey("mca_reputation"));
        assertTrue(all.containsKey("mca_crime"));
        assertTrue(all.containsKey("townstead"));
        assertTrue(all.containsKey("mca_mob_compat"));
        assertTrue(all.containsKey("runic_skills"));
        assertTrue(all.containsKey("runic_classes"));
        assertTrue(all.containsKey("runic_races"));
        assertTrue(all.containsKey("runic_gods"));
        assertTrue(all.containsKey("rpg_lore"));
        assertTrue(all.containsKey("immersive_smithing"));
        assertTrue(all.containsKey("immersive_wool"));
        assertTrue(all.containsKey("effective_instruments"));

        assertEquals(IntegrationStatus.CONTRACT_ONLY, all.get("mca_activities").status());
        assertEquals(IntegrationStatus.CONTRACT_ONLY, all.get("mca_commerce").status());
        assertEquals(IntegrationStatus.CONTRACT_ONLY, all.get("mca_guilds").status());
        assertEquals(IntegrationStatus.CONTRACT_ONLY, all.get("mca_traditions").status());
        assertEquals(IntegrationStatus.CONTRACT_ONLY, all.get("runic_chronicles").status());
        assertEquals(IntegrationStatus.CONTRACT_ONLY, all.get("runecraft_core").status());

        assertTrue(ImmersiveCraftingBridge.inspectProvenance(null).isEmpty());
        CompoundTag craftTag = new CompoundTag();
        craftTag.putString("CraftQuality", "masterwork");
        craftTag.putString("MakersMark", "Alden");
        var parsed = ImmersiveCraftingBridge.inspectTag(craftTag);
        assertTrue(parsed.isPresent());
        assertEquals("masterwork", parsed.get().qualityTier());
        assertEquals(Optional.of("Alden"), parsed.get().makerName());

        CompoundTag smithTag = new CompoundTag();
        CompoundTag smithSub = new CompoundTag();
        smithSub.putString("Quality", "masterwork");
        smithSub.putString("SmithName", "Bram");
        smithTag.put("immersive_smithing", smithSub);
        var smithParsed = ImmersiveCraftingBridge.inspectTag(smithTag);
        assertTrue(smithParsed.isPresent());
        assertEquals("masterwork", smithParsed.get().qualityTier());
        assertEquals(Optional.of("Bram"), smithParsed.get().makerName());

        CompoundTag tanTag = new CompoundTag();
        CompoundTag tanSub = new CompoundTag();
        tanSub.putInt("Workmanship", 72);
        tanSub.putString("Crafter", "Cora");
        tanTag.put("immersive_tanning", tanSub);
        var tanParsed = ImmersiveCraftingBridge.inspectTag(tanTag);
        assertTrue(tanParsed.isPresent());
        assertEquals("fine", tanParsed.get().qualityTier());
        assertEquals(Optional.of("Cora"), tanParsed.get().makerName());

        CompoundTag brewTag = new CompoundTag();
        CompoundTag brewSub = new CompoundTag();
        brewSub.putInt("Q", 88);
        brewSub.putString("brewerName", "Dorian");
        brewTag.put("immersive_brewing", brewSub);
        var brewParsed = ImmersiveCraftingBridge.inspectTag(brewTag);
        assertTrue(brewParsed.isPresent());
        assertEquals("masterwork", brewParsed.get().qualityTier());
        assertEquals(Optional.of("Dorian"), brewParsed.get().makerName());

        CompoundTag jewelTag = new CompoundTag();
        CompoundTag jewelSub = new CompoundTag();
        jewelSub.putInt("Workmanship", 52);
        jewelSub.putString("Maker", "Elena");
        jewelTag.put("immersive_jewelry", jewelSub);
        var jewelParsed = ImmersiveCraftingBridge.inspectTag(jewelTag);
        assertTrue(jewelParsed.isPresent());
        assertEquals("standard", jewelParsed.get().qualityTier());
        assertEquals(Optional.of("Elena"), jewelParsed.get().makerName());
    }

    @Test
    void registeringExternalCommerceProviderPromotesContractFromContractOnlyToActive() {
        IntegrationRegistry.refresh();
        assertEquals(IntegrationStatus.CONTRACT_ONLY,
                IntegrationRegistry.get("mca_commerce").orElseThrow().status());

        SocialExtensionRegistry.instance().registerCommerceProvider(new CommerceSocialProvider() {
            @Override
            public ResourceLocation id() {
                return ResourceLocation.tryBuild("testmod", "commerce");
            }

            @Override
            public Optional<CommerceContext> inspectCommerce(ServerLevel level, UUID villagerId, UUID playerId) {
                return Optional.of(new CommerceContext(true, true, 5, 0.85F, false, List.of("ledger_partner")));
            }
        });

        IntegrationRegistry.refresh();
        IntegrationRegistry.Entry updated = IntegrationRegistry.get("mca_commerce").orElseThrow();
        assertNotNull(updated);
        assertEquals(IntegrationStatus.ACTIVE, updated.status());
    }
}
