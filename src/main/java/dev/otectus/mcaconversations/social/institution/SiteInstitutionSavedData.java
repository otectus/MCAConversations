package dev.otectus.mcaconversations.social.institution;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

/**
 * Persistent storage for institutional sites ({@code data/mcaconversations_site_institutions.dat}).
 */
public final class SiteInstitutionSavedData extends SavedData {

    private static final String DATA_NAME = "mcaconversations_site_institutions";
    public static final int MAX_SITES = 512;

    private final Map<String, SiteInstitutionSocialRecord> sites = new LinkedHashMap<>();

    private SiteInstitutionSavedData() {
    }

    public static SiteInstitutionSavedData createEmptyForTest() {
        return new SiteInstitutionSavedData();
    }

    public static SiteInstitutionSavedData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(
                        SiteInstitutionSavedData::new,
                        (tag, registries) -> load(tag),
                        null),
                DATA_NAME);
    }

    public Optional<SiteInstitutionSocialRecord> getSite(String siteId) {
        return siteId == null || siteId.isBlank()
                ? Optional.empty()
                : Optional.ofNullable(sites.get(siteId.trim()));
    }

    public Collection<SiteInstitutionSocialRecord> allSites() {
        return List.copyOf(sites.values());
    }

    public void putSite(SiteInstitutionSocialRecord record) {
        if (record == null || record.siteId().isBlank()) {
            return;
        }
        if (!sites.containsKey(record.siteId()) && sites.size() >= MAX_SITES) {
            var it = sites.keySet().iterator();
            if (it.hasNext()) {
                it.next();
                it.remove();
            }
        }
        sites.put(record.siteId(), record);
        setDirty();
    }

    @Override
    public CompoundTag save(CompoundTag root, HolderLookup.Provider registries) {
        return save(root);
    }

    public CompoundTag save(CompoundTag root) {
        root.putInt("schema_version", SiteInstitutionSocialRecord.SCHEMA_VERSION);
        ListTag list = new ListTag();
        for (SiteInstitutionSocialRecord rec : new TreeMap<>(sites).values()) {
            list.add(rec.save());
        }
        root.put("sites", list);
        return root;
    }

    public static SiteInstitutionSavedData load(CompoundTag root) {
        SiteInstitutionSavedData data = new SiteInstitutionSavedData();
        if (root != null && root.contains("sites", Tag.TAG_LIST)) {
            ListTag list = root.getList("sites", Tag.TAG_COMPOUND);
            for (int i = 0; i < list.size() && data.sites.size() < MAX_SITES; i++) {
                SiteInstitutionSocialRecord rec = SiteInstitutionSocialRecord.load(list.getCompound(i));
                if (rec != null) {
                    data.sites.put(rec.siteId(), rec);
                }
            }
        }
        return data;
    }
}
