package dev.otectus.mcaconversations.compat.ecosystem;

import dev.otectus.mcaconversations.api.v1.model.ItemProvenanceRecord;
import dev.otectus.mcaconversations.api.v1.spi.CraftProvenanceSpi;
import dev.otectus.mcaconversations.api.v1.spi.SocialExtensionRegistry;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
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
    private static volatile java.util.Map<String, Class<?>> boundCraftApis = java.util.Map.of();

    private ImmersiveCraftingBridge() {
    }

    public static List<IntegrationRegistry.Entry> probeAll() {
        List<IntegrationRegistry.Entry> out = new ArrayList<>();
        java.util.Map<String, Class<?>> apis = new java.util.LinkedHashMap<>();
        out.add(probeCraftMod(apis, "immersive_smithing", "immersive_smithing", "Immersive Smithing",
                "com.otectus.immersivesmithing.api.ImmersiveSmithingAPI",
                "com.otectus.immersivesmithing.quality.QualityData"));
        out.add(probeCraftMod(apis, "immersive_tanning", "immersive_tanning", "Immersive Tanning",
                "com.otectus.immersivetanning.api.ImmersiveTanningAPI",
                "com.otectus.immersivetanning.leather.LeatherworkData"));
        out.add(probeCraftMod(apis, "immersive_jewelry", "immersive_jewelry", "Immersive Jewelry",
                "com.otectus.immersivejewelry.api.ImmersiveJewelryAPI",
                "com.otectus.immersivejewelry.api.jewelry.JewelryData"));
        out.add(probeCraftMod(apis, "immersive_enchanting", "immersive_enchanting", "Immersive Enchanting",
                "com.otectus.immersiveenchanting.api.ImmersiveEnchantingApi"));
        out.add(probeCraftMod(apis, "immersive_brewing", "immersive_brewing", "Immersive Brewing",
                "com.otectus.immersivebrewing.api.ImmersiveBrewingAPI",
                "com.otectus.immersivebrewing.api.BrewingMetadataView"));
        out.add(probeCraftMod(apis, "immersive_wool", "immersive_wool", "Immersive Wool",
                "com.otectus.immersivewool.api.ImmersiveWoolAPI",
                "com.otectus.immersivewool.api.WoolSpunEvent"));
        boolean foundAny = false;
        for (IntegrationRegistry.Entry entry : out) {
            if (entry.status() != IntegrationStatus.ABSENT) {
                foundAny = true;
                break;
            }
        }
        boundCraftApis = java.util.Map.copyOf(apis);
        anyCraftModLoaded = foundAny;
        return List.copyOf(out);
    }

    private static IntegrationRegistry.Entry probeCraftMod(
            java.util.Map<String, Class<?>> apis,
            String id, String modId, String displayName, String... candidates) {
        if (!IntegrationRegistry.isModLoaded(modId)) {
            return new IntegrationRegistry.Entry(id, modId, displayName,
                    IntegrationStatus.ABSENT, "Mod not installed.");
        }
        Optional<Class<?>> api = IntegrationRegistry.findClass(candidates);
        api.ifPresent(c -> apis.put(modId, c));
        return api.map(c -> new IntegrationRegistry.Entry(id, modId, displayName,
                        IntegrationStatus.ACTIVE, "Bound craftsmanship API " + c.getSimpleName() + "."))
                .orElseGet(() -> new IntegrationRegistry.Entry(id, modId, displayName,
                        IntegrationStatus.ACTIVE, "Mod present; inspecting authentic item provenance NBT tags."));
    }

    public record CraftProvenance(String qualityTier, Optional<String> makerName) {
    }

    /**
     * Resolves rich item provenance via {@link CraftProvenanceSpi} first, then inspects all six
     * Immersive Crafting Series mods plus Lorecraft tags using NeoForge {@code CUSTOM_DATA}
     * while separating maker/courier/installer credits and rejecting reproductions.
     */
    public static Optional<ItemProvenanceRecord> inspectRichProvenance(ServerLevel level, ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return Optional.empty();
        }
        for (CraftProvenanceSpi spi : SocialExtensionRegistry.instance().craftProvenanceProviders()) {
            try {
                Optional<ItemProvenanceRecord> provided = spi.inspectItem(level, stack);
                if (provided.isPresent()) {
                    return provided;
                }
            } catch (Throwable ignored) {
            }
        }
        Optional<ItemProvenanceRecord> reflective = inspectReflectiveCraftApis(stack);
        if (reflective.isPresent()) {
            return reflective;
        }
        net.minecraft.world.item.component.CustomData customData =
                stack.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA);
        return (customData == null || customData.isEmpty())
                ? Optional.empty()
                : inspectTagRich(customData.copyTag());
    }

    /** Attempts reflective data-component API queries on bound Immersive Crafting mods before CUSTOM_DATA fallback. */
    private static Optional<ItemProvenanceRecord> inspectReflectiveCraftApis(ItemStack stack) {
        java.util.Map<String, Class<?>> apis = boundCraftApis;
        if (apis.isEmpty()) {
            return Optional.empty();
        }
        for (java.util.Map.Entry<String, Class<?>> entry : apis.entrySet()) {
            try {
                Class<?> api = entry.getValue();
                Optional<java.lang.reflect.Method> qualityMethod =
                        IntegrationRegistry.findStaticMethodByNameAndArity(api, "getQualityName", 1)
                                .or(() -> IntegrationRegistry.findStaticMethodByNameAndArity(api, "getQualityTier", 1));
                Optional<java.lang.reflect.Method> makerMethod =
                        IntegrationRegistry.findStaticMethodByNameAndArity(api, "getMakerName", 1)
                                .or(() -> IntegrationRegistry.findStaticMethodByNameAndArity(api, "getCrafterName", 1));
                String quality = "";
                Optional<String> maker = Optional.empty();
                if (qualityMethod.isPresent()) {
                    Object qVal = qualityMethod.get().invoke(null, stack);
                    if (qVal instanceof Optional<?> opt) qVal = opt.orElse(null);
                    if (qVal != null && !qVal.toString().isBlank()) quality = qVal.toString().trim();
                }
                if (makerMethod.isPresent()) {
                    Object mVal = makerMethod.get().invoke(null, stack);
                    if (mVal instanceof Optional<?> opt) mVal = opt.orElse(null);
                    if (mVal != null && !mVal.toString().isBlank()) maker = Optional.of(mVal.toString().trim());
                }
                if (!quality.isBlank() || maker.isPresent()) {
                    boolean repro = "reproduction".equalsIgnoreCase(quality);
                    return Optional.of(new ItemProvenanceRecord(
                            ResourceLocation.fromNamespaceAndPath(entry.getKey(), "craft"),
                            maker, Optional.empty(), Optional.empty(), Optional.empty(),
                            repro ? "reproduction" : (quality.isBlank() ? "crafted" : quality),
                            repro, Optional.empty()));
                }
            } catch (Throwable ignored) {
            }
        }
        return Optional.empty();
    }

    /** Pure NBT inspector covering all 6 Immersive mods + Lorecraft + reproduction detection. */
    public static Optional<ItemProvenanceRecord> inspectTagRich(CompoundTag tag) {
        if (tag == null) {
            return Optional.empty();
        }
        boolean reproduction = tag.getBoolean("Reproduction")
                || tag.getBoolean("IsReproduction")
                || "reproduction".equalsIgnoreCase(tag.getString("CraftQuality"))
                || "reproduction".equalsIgnoreCase(tag.getString("Quality"));
        Optional<String> courier = nonBlank(firstNonEmpty(tag, "CourierName", "DeliveredBy"));
        Optional<String> installer = nonBlank(firstNonEmpty(tag, "InstallerName", "InstalledBy"));
        Optional<String> workshop = nonBlank(firstNonEmpty(tag, "Workshop", "ForgeName"));
        Optional<String> lore = Optional.empty();
        if (tag.contains("rpglore", Tag.TAG_COMPOUND)) {
            CompoundTag sub = tag.getCompound("rpglore");
            lore = nonBlank(firstNonEmpty(sub, "LoreTitle", "Inscription", "CodexEntry"));
            reproduction |= sub.getBoolean("Reproduction");
        } else if (tag.contains("Lorecraft", Tag.TAG_COMPOUND)) {
            CompoundTag sub = tag.getCompound("Lorecraft");
            lore = nonBlank(firstNonEmpty(sub, "Title", "Inscription"));
            reproduction |= sub.getBoolean("Reproduction");
        } else {
            lore = nonBlank(firstNonEmpty(tag, "LoreInscription", "LoreTitle"));
        }

        if (tag.contains("immersive_smithing", Tag.TAG_COMPOUND)) {
            CompoundTag sub = tag.getCompound("immersive_smithing");
            reproduction |= sub.getBoolean("Reproduction");
            String quality = firstNonEmpty(sub, "Quality", "Tier");
            Optional<String> maker = nonBlank(firstNonEmpty(sub, "SmithName", "Maker"));
            if (!quality.isBlank() || maker.isPresent()) {
                return Optional.of(new ItemProvenanceRecord(
                        ResourceLocation.tryBuild("immersive_smithing", "craft"),
                        maker, courier, installer, workshop,
                        reproduction ? "reproduction" : (quality.isBlank() ? "crafted" : quality),
                        reproduction, lore));
            }
        }
        if (tag.contains("immersive_tanning", Tag.TAG_COMPOUND)) {
            CompoundTag sub = tag.getCompound("immersive_tanning");
            reproduction |= sub.getBoolean("Reproduction");
            String quality = sub.contains("Workmanship", Tag.TAG_ANY_NUMERIC) ? tierForScore(sub.getInt("Workmanship")) : "";
            Optional<String> maker = nonBlank(firstNonEmpty(sub, "Crafter", "Tanner"));
            if (!quality.isBlank() || maker.isPresent()) {
                return Optional.of(new ItemProvenanceRecord(
                        ResourceLocation.tryBuild("immersive_tanning", "craft"),
                        maker, courier, installer, workshop,
                        reproduction ? "reproduction" : (quality.isBlank() ? "crafted" : quality),
                        reproduction, lore));
            }
        }
        if (tag.contains("immersive_jewelry", Tag.TAG_COMPOUND)) {
            CompoundTag sub = tag.getCompound("immersive_jewelry");
            reproduction |= sub.getBoolean("Reproduction");
            String quality = sub.contains("Workmanship", Tag.TAG_ANY_NUMERIC) ? tierForScore(sub.getInt("Workmanship")) : "";
            Optional<String> maker = nonBlank(firstNonEmpty(sub, "Maker", "Jeweler"));
            if (!quality.isBlank() || maker.isPresent()) {
                return Optional.of(new ItemProvenanceRecord(
                        ResourceLocation.tryBuild("immersive_jewelry", "craft"),
                        maker, courier, installer, workshop,
                        reproduction ? "reproduction" : (quality.isBlank() ? "crafted" : quality),
                        reproduction, lore));
            }
        }
        if (tag.contains("immersive_enchanting", Tag.TAG_COMPOUND)) {
            CompoundTag sub = tag.getCompound("immersive_enchanting");
            reproduction |= sub.getBoolean("Reproduction");
            String quality = firstNonEmpty(sub, "Attunement", "Quality");
            Optional<String> maker = nonBlank(firstNonEmpty(sub, "Enchanter", "Inscriber"));
            if (!quality.isBlank() || maker.isPresent()) {
                return Optional.of(new ItemProvenanceRecord(
                        ResourceLocation.tryBuild("immersive_enchanting", "craft"),
                        maker, courier, installer, workshop,
                        reproduction ? "reproduction" : (quality.isBlank() ? "crafted" : quality),
                        reproduction, lore));
            }
        }
        if (tag.contains("immersive_brewing", Tag.TAG_COMPOUND)) {
            CompoundTag sub = tag.getCompound("immersive_brewing");
            reproduction |= sub.getBoolean("Reproduction");
            String quality = sub.contains("Q", Tag.TAG_ANY_NUMERIC) ? tierForScore(sub.getInt("Q")) : "";
            Optional<String> maker = nonBlank(firstNonEmpty(sub, "brewerName", "Brewer"));
            if (!quality.isBlank() || maker.isPresent()) {
                return Optional.of(new ItemProvenanceRecord(
                        ResourceLocation.tryBuild("immersive_brewing", "craft"),
                        maker, courier, installer, workshop,
                        reproduction ? "reproduction" : (quality.isBlank() ? "crafted" : quality),
                        reproduction, lore));
            }
        }
        if (tag.contains("immersive_wool", Tag.TAG_COMPOUND)) {
            CompoundTag sub = tag.getCompound("immersive_wool");
            reproduction |= sub.getBoolean("Reproduction");
            String quality = sub.contains("Weave", Tag.TAG_ANY_NUMERIC) ? tierForScore(sub.getInt("Weave")) : firstNonEmpty(sub, "Grade", "Quality");
            Optional<String> maker = nonBlank(firstNonEmpty(sub, "Weaver", "Spinner"));
            if (!quality.isBlank() || maker.isPresent()) {
                return Optional.of(new ItemProvenanceRecord(
                        ResourceLocation.tryBuild("immersive_wool", "craft"),
                        maker, courier, installer, workshop,
                        reproduction ? "reproduction" : (quality.isBlank() ? "crafted" : quality),
                        reproduction, lore));
            }
        }
        Optional<CraftProvenance> basic = inspectTag(tag);
        if (basic.isPresent() || lore.isPresent() || reproduction) {
            return Optional.of(new ItemProvenanceRecord(
                    ResourceLocation.tryBuild(lore.isPresent() && basic.isEmpty() ? "rpg_lore" : "mcaconversations", "craft"),
                    basic.flatMap(CraftProvenance::makerName),
                    courier, installer, workshop,
                    reproduction ? "reproduction" : basic.map(CraftProvenance::qualityTier).orElse("inscribed"),
                    reproduction, lore));
        }
        return Optional.empty();
    }

    private static String firstNonEmpty(CompoundTag tag, String... keys) {
        if (tag == null) {
            return "";
        }
        for (String key : keys) {
            if (tag.contains(key, Tag.TAG_STRING)) {
                String v = tag.getString(key);
                if (!v.isBlank()) {
                    return v.trim();
                }
            }
        }
        return "";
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
