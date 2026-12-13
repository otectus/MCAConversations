package dev.otectus.mcaconversations.compat.ecosystem;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Reflection-only ecosystem facade spanning all six Immersive Crafting Series mods ({@code smithing},
 * {@code tanning}, {@code jewelry}, {@code enchanting}, {@code brewing}, and {@code wool}),
 * including item-provenance inspection without static bytecode links.
 */
public final class ImmersiveCraftingBridge {

    private static volatile boolean anyCraftModLoaded = false;

    private ImmersiveCraftingBridge() {
    }

    public static List<IntegrationRegistry.Entry> probeAll() {
        List<IntegrationRegistry.Entry> out = new ArrayList<>();
        anyCraftModLoaded = false;
        out.add(probeCraftMod("immersive_smithing", "immersive_smithing", "Immersive Smithing",
                "com.otectus.immersivesmithing.api.ImmersiveSmithingAPI",
                "com.otectus.immersivesmithing.quality.QualityData"));
        out.add(probeCraftMod("immersive_tanning", "immersive_tanning", "Immersive Tanning",
                "com.otectus.immersivetanning.api.ImmersiveTanningAPI",
                "com.otectus.immersivetanning.leather.LeatherworkData"));
        out.add(probeCraftMod("immersive_jewelry", "immersive_jewelry", "Immersive Jewelry",
                "com.otectus.immersivejewelry.api.ImmersiveJewelryAPI",
                "com.otectus.immersivejewelry.api.jewelry.JewelryData"));
        out.add(probeCraftMod("immersive_enchanting", "immersive_enchanting", "Immersive Enchanting",
                "com.otectus.immersiveenchanting.api.ImmersiveEnchantingApi"));
        out.add(probeCraftMod("immersive_brewing", "immersive_brewing", "Immersive Brewing",
                "com.otectus.immersivebrewing.api.ImmersiveBrewingAPI",
                "com.otectus.immersivebrewing.api.BrewingMetadataView"));
        out.add(probeCraftMod("immersive_wool", "immersive_wool", "Immersive Wool",
                "com.otectus.immersivewool.api.ImmersiveWoolAPI",
                "com.otectus.immersivewool.api.WoolSpunEvent"));
        return List.copyOf(out);
    }

    private static IntegrationRegistry.Entry probeCraftMod(
            String id, String modId, String displayName, String... candidates) {
        if (!IntegrationRegistry.isModLoaded(modId)) {
            return new IntegrationRegistry.Entry(id, modId, displayName,
                    IntegrationStatus.ABSENT, "Mod not installed.");
        }
        anyCraftModLoaded = true;
        Optional<Class<?>> api = IntegrationRegistry.findClass(candidates);
        return api.map(c -> new IntegrationRegistry.Entry(id, modId, displayName,
                        IntegrationStatus.ACTIVE, "Bound craftsmanship API " + c.getSimpleName() + "."))
                .orElseGet(() -> new IntegrationRegistry.Entry(id, modId, displayName,
                        IntegrationStatus.ACTIVE, "Mod present; inspecting authentic item provenance NBT tags."));
    }

    public record CraftProvenance(String qualityTier, Optional<String> makerName) {
    }

    /** Inspects an item stack's genuine maker's mark / craft quality data without inventing provenance. */
    public static Optional<CraftProvenance> inspectProvenance(ItemStack stack) {
        if (stack == null || stack.isEmpty() || !anyCraftModLoaded) {
            return Optional.empty();
        }
        net.minecraft.world.item.component.CustomData customData =
                stack.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA);
        if (customData == null || customData.isEmpty()) {
            return Optional.empty();
        }
        return inspectTag(customData.copyTag());
    }

    /** Pure NBT extractor for craft provenance tags. */
    public static Optional<CraftProvenance> inspectTag(CompoundTag tag) {
        if (tag == null) {
            return Optional.empty();
        }
        if (tag.contains("immersive_smithing", Tag.TAG_COMPOUND)) {
            CompoundTag sub = tag.getCompound("immersive_smithing");
            String quality = sub.getString("Quality");
            Optional<String> maker = nonBlank(sub.getString("SmithName"));
            if (!quality.isBlank() || maker.isPresent()) {
                return Optional.of(new CraftProvenance(quality.isBlank() ? "crafted" : quality, maker));
            }
        }
        if (tag.contains("immersive_tanning", Tag.TAG_COMPOUND)) {
            CompoundTag sub = tag.getCompound("immersive_tanning");
            String quality = sub.contains("Workmanship", Tag.TAG_ANY_NUMERIC) ? tierForScore(sub.getInt("Workmanship")) : "";
            Optional<String> maker = nonBlank(sub.getString("Crafter"));
            if (!quality.isBlank() || maker.isPresent()) {
                return Optional.of(new CraftProvenance(quality.isBlank() ? "crafted" : quality, maker));
            }
        }
        if (tag.contains("immersive_jewelry", Tag.TAG_COMPOUND)) {
            CompoundTag sub = tag.getCompound("immersive_jewelry");
            String quality = sub.contains("Workmanship", Tag.TAG_ANY_NUMERIC) ? tierForScore(sub.getInt("Workmanship")) : "";
            Optional<String> maker = nonBlank(sub.getString("Maker"));
            if (!quality.isBlank() || maker.isPresent()) {
                return Optional.of(new CraftProvenance(quality.isBlank() ? "crafted" : quality, maker));
            }
        }
        if (tag.contains("immersive_brewing", Tag.TAG_COMPOUND)) {
            CompoundTag sub = tag.getCompound("immersive_brewing");
            String quality = sub.contains("Q", Tag.TAG_ANY_NUMERIC) ? tierForScore(sub.getInt("Q")) : "";
            Optional<String> maker = nonBlank(sub.getString("brewerName"));
            if (!quality.isBlank() || maker.isPresent()) {
                return Optional.of(new CraftProvenance(quality.isBlank() ? "crafted" : quality, maker));
            }
        }
        String quality = "";
        if (tag.contains("CraftQuality")) {
            quality = tag.getString("CraftQuality");
        } else if (tag.contains("Quality")) {
            quality = tag.getString("Quality");
        } else if (tag.contains("ImmersiveQuality")) {
            quality = tag.getString("ImmersiveQuality");
        }
        Optional<String> maker = Optional.empty();
        if (tag.contains("MakersMark")) {
            maker = nonBlank(tag.getString("MakersMark"));
        } else if (tag.contains("CrafterName")) {
            maker = nonBlank(tag.getString("CrafterName"));
        }
        if (quality.isBlank() && maker.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new CraftProvenance(quality.isBlank() ? "crafted" : quality, maker));
    }

    private static Optional<String> nonBlank(String value) {
        return value == null || value.isBlank() ? Optional.empty() : Optional.of(value);
    }

    private static String tierForScore(int score) {
        if (score >= 85) return "masterwork";
        if (score >= 65) return "fine";
        if (score >= 40) return "standard";
        return "rough";
    }
}
