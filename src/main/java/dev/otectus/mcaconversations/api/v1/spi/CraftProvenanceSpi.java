package dev.otectus.mcaconversations.api.v1.spi;

import dev.otectus.mcaconversations.api.v1.model.ItemProvenanceRecord;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

import java.util.Optional;

/**
 * SPI enabling crafting or lore mods to supply verified maker, courier, installer, and
 * authenticity provenance for held or delivered items.
 */
public interface CraftProvenanceSpi {

    ResourceLocation id();

    Optional<ItemProvenanceRecord> inspectItem(ServerLevel level, ItemStack stack);
}
