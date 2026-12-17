package dev.otectus.mcaconversations.compat.heartstead;

import dev.otectus.mcaconversations.compat.HeartsteadBusinessView;
import dev.otectus.mcaconversations.compat.HeartsteadCapability;
import dev.otectus.mcaconversations.compat.HeartsteadPetZooView;
import dev.otectus.mcaconversations.compat.HeartsteadSettlementView;
import dev.otectus.mcaconversations.compat.McaCompat;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;

/**
 * Modular reader for Heartstead businesses/restaurants (`Locales`), pets & zoos (`Home`/`Pets`/`Zoo`),
 * living houses (`HouseInfo`/`Perks`), village tiers (`Nation`), and clans (`Clan`).
 */
final class HeartsteadWorldReader {

    private static final String[] FALLBACK_TYPES = {"restaurante", "cafe", "panaderia", "taberna", "sushi"};

    private HeartsteadWorldReader() {
    }

    static HeartsteadBusinessView readBusiness(Entity villager) {
        if (!HeartsteadHandles.has(HeartsteadCapability.READ_BUSINESSES)
                || !(villager != null && villager.level() instanceof ServerLevel level)
                || !McaCompat.isMcaVillager(villager)) {
            return HeartsteadBusinessView.EMPTY;
        }
        try {
            Object saved = HeartsteadHandles.H_LOCALES_SAVED.invoke(level);
            if (saved == null) {
                return HeartsteadBusinessView.EMPTY;
            }
            Object tiposRaw = HeartsteadHandles.H_LOCALES_TIPOS.invoke();
            String[] tipos = tiposRaw instanceof String[] arr ? arr : FALLBACK_TYPES;

            Object chefLocal = HeartsteadHandles.H_LOCALES_DE_CHEF.invoke(level, villager.getUUID());
            boolean isChef = chefLocal != null;
            String chefName = "";
            String chefType = "";
            int chefStars = 0;
            boolean chefOpen = false;
            if (chefLocal != null) {
                long cPosLong = (long) HeartsteadHandles.H_LOCAL_POS.invoke(chefLocal);
                BlockPos cPos = BlockPos.of(cPosLong);
                int cTipo = (int) HeartsteadHandles.H_LOCAL_TIPO.invoke(chefLocal);
                chefName = nonEmpty(asString(HeartsteadHandles.H_LOCAL_NOMBRE.invoke(chefLocal)), tipoName(tipos, cTipo));
                chefType = tipoKey(cTipo);
                chefStars = measureStars(level, cPos);
                chefOpen = (boolean) HeartsteadHandles.H_LOCALES_EN_HORA.invoke(level, cTipo, 0);
            }

            Object localesObj = HeartsteadHandles.H_LSAVED_LOCALES.invoke(saved);
            Object memoriaObj = HeartsteadHandles.H_LSAVED_MEMORIA.invoke(saved);
            Map<?, ?> memoria = memoriaObj instanceof Map<?, ?> m ? m : Map.of();

            int totalVenues = 0;
            Object nearest = null;
            BlockPos nearestPos = null;
            double nearestDist = Double.MAX_VALUE;
            if (localesObj instanceof Map<?, ?> map) {
                totalVenues = map.size();
                for (Object local : map.values()) {
                    if (local == null) {
                        continue;
                    }
                    long pLong = (long) HeartsteadHandles.H_LOCAL_POS.invoke(local);
                    BlockPos pos = BlockPos.of(pLong);
                    double dist = pos.distToCenterSqr(villager.getX(), villager.getY(), villager.getZ());
                    if (dist < nearestDist && dist <= 256.0D * 256.0D) {
                        nearestDist = dist;
                        nearest = local;
                        nearestPos = pos;
                    }
                }
            }

            boolean hasNearest = nearest != null && nearestPos != null;
            String nearName = "";
            String nearType = "";
            int nearStars = 0;
            boolean nearOpen = false;
            int nearRating = 0;
            List<String> reviews = new ArrayList<>();
            if (hasNearest) {
                int nTipo = (int) HeartsteadHandles.H_LOCAL_TIPO.invoke(nearest);
                nearName = nonEmpty(asString(HeartsteadHandles.H_LOCAL_NOMBRE.invoke(nearest)), tipoName(tipos, nTipo));
                nearType = tipoKey(nTipo);
                nearStars = measureStars(level, nearestPos);
                nearOpen = (boolean) HeartsteadHandles.H_LOCALES_EN_HORA.invoke(level, nTipo, 0);
                Object memVal = memoria.get(villager.getUUID() + "@" + nearestPos.asLong());
                if (memVal instanceof Integer r) {
                    nearRating = r;
                }
                if (HeartsteadHandles.H_LOCAL_RESENAS.invoke(nearest) instanceof Collection<?> res) {
                    for (Object item : res) {
                        if (item instanceof String s && !s.isBlank()) {
                            String[] parts = s.split("\\|", 3);
                            if (parts.length == 3) {
                                reviews.add(parts[0] + " (" + parts[1] + "/5): " + HeartsteadHandles.decode(parts[2]));
                            } else {
                                reviews.add(HeartsteadHandles.decode(s));
                            }
                        }
                    }
                }
            }

            return new HeartsteadBusinessView(
                    isChef, chefName, chefType, chefStars, chefOpen,
                    hasNearest, nearName, nearType, nearStars, nearOpen,
                    hasNearest ? nearestPos.getX() : 0,
                    hasNearest ? nearestPos.getY() : 0,
                    hasNearest ? nearestPos.getZ() : 0,
                    nearRating, totalVenues, reviews, true);
        } catch (Throwable t) {
            HeartsteadHandles.reportOnce("business", t);
            return HeartsteadBusinessView.EMPTY;
        }
    }

    static HeartsteadPetZooView readPetZoo(Entity villager) {
        if (!HeartsteadHandles.has(HeartsteadCapability.READ_PETS_ZOO)
                || !(villager != null && villager.level() instanceof ServerLevel level)
                || !McaCompat.isMcaVillager(villager)) {
            return HeartsteadPetZooView.EMPTY;
        }
        try {
            Object petObj = HeartsteadHandles.H_HOME_PET_OF.invoke(level, villager);
            boolean hasPet = petObj instanceof Entity;
            String petName = "";
            String petKind = "";
            String petTrait = "";
            int petLove = 0;
            String topTrick = "";
            int topTrickLv = 0;

            if (petObj instanceof Entity pet) {
                petName = pet.getName().getString();
                petKind = asString(HeartsteadHandles.H_PETS_KIND.invoke(pet));
                petTrait = asString(HeartsteadHandles.H_PETLIFE_TRAIT.invoke(pet));
                petLove = (int) HeartsteadHandles.H_PETLIFE_LOVE.invoke(pet);
                if (HeartsteadHandles.H_PETS_TRICKS.invoke(pet) instanceof List<?> tricks) {
                    for (Object tObj : tricks) {
                        if (!(tObj instanceof String trickId)) {
                            continue;
                        }
                        int lv = (int) HeartsteadHandles.H_PETS_PRACTICE.invoke(pet, trickId) / 20;
                        if (lv >= topTrickLv) {
                            topTrickLv = lv;
                            String label = asString(HeartsteadHandles.H_PETS_TRICK_LABEL.invoke(trickId));
                            topTrick = HeartsteadHandles.decode(label.isEmpty() ? trickId : label);
                        }
                    }
                }
            }

            Object zooSaved = HeartsteadHandles.H_ZOO_SAVED.invoke(level);
            int panels = 0;
            int bestStars = 0;
            int donationsToday = 0;
            BlockPos bestPos = null;
            if (zooSaved != null) {
                if (HeartsteadHandles.H_ZSAVED_PANELS.invoke(zooSaved) instanceof Collection<?> p) {
                    panels = p.size();
                }
                if (HeartsteadHandles.H_ZSAVED_MEJOR.invoke(zooSaved) instanceof Map<?, ?> mejor) {
                    for (Map.Entry<?, ?> entry : mejor.entrySet()) {
                        if (entry.getValue() instanceof Integer s && s > bestStars) {
                            bestStars = s;
                            if (entry.getKey() instanceof Long l) {
                                bestPos = BlockPos.of(l);
                            }
                        }
                    }
                }
                donationsToday = (int) HeartsteadHandles.H_ZSAVED_DONADO_HOY.invoke(zooSaved);
            }
            if (bestPos == null && HeartsteadHandles.H_ZOO_STATE.invoke() instanceof Map<?, ?> stateMap) {
                for (Map.Entry<?, ?> e : stateMap.entrySet()) {
                    if (e.getKey() instanceof Long l && e.getValue() != null) {
                        int sc = (int) HeartsteadHandles.H_ZRECINTO_SCORE.invoke(e.getValue());
                        int stars = sc >= 90 ? 5 : sc >= 75 ? 4 : sc >= 55 ? 3 : sc >= 35 ? 2 : 1;
                        if (stars >= bestStars) {
                            bestStars = stars;
                            bestPos = BlockPos.of(l);
                        }
                    }
                }
            }
            boolean zooPresent = panels > 0 || bestStars > 0;
            return new HeartsteadPetZooView(
                    hasPet, petName, petKind, petTrait, petLove, topTrick, topTrickLv,
                    zooPresent, panels, bestStars, donationsToday,
                    bestPos == null ? 0 : bestPos.getX(),
                    bestPos == null ? 0 : bestPos.getY(),
                    bestPos == null ? 0 : bestPos.getZ(),
                    true);
        } catch (Throwable t) {
            HeartsteadHandles.reportOnce("petZoo", t);
            return HeartsteadPetZooView.EMPTY;
        }
    }

    static HeartsteadSettlementView readSettlement(Entity villager, @Nullable ServerPlayer viewer) {
        if (!HeartsteadHandles.has(HeartsteadCapability.READ_SETTLEMENTS)
                || !(villager != null && villager.level() instanceof ServerLevel level)
                || !McaCompat.isMcaVillager(villager)) {
            return HeartsteadSettlementView.EMPTY;
        }
        try {
            OptionalInt vidOpt = McaCompat.getHomeVillageId(villager);
            if (vidOpt.isEmpty()) {
                vidOpt = McaCompat.findNearestVillageId(level, villager.blockPosition(), 96);
            }
            if (vidOpt.isEmpty()) {
                return HeartsteadSettlementView.EMPTY;
            }
            int villageId = vidOpt.getAsInt();
            Object village = McaCompat.villageHandle(level, villageId).orElse(null);
            if (village == null) {
                return HeartsteadSettlementView.EMPTY;
            }

            boolean hasHomeStats = false;
            int homeLevel = 0;
            String homeKind = "";
            int homeHappy = 0;
            int homeFood = 0;
            int homeBeds = 0;
            String homeTip = "";
            String perkSummary = "";

            Object houseOpt = HeartsteadHandles.H_HOME_HOUSE.invoke(level, villager);
            if (houseOpt instanceof Optional<?> opt && opt.isPresent()) {
                Object building = opt.get();
                int bId = McaCompat.buildingId(building).orElse(-1);
                if (bId >= 0) {
                    Object stats = HeartsteadHandles.H_HOUSE_STATS.invoke(level, village, bId, building);
                    if (stats != null) {
                        hasHomeStats = true;
                        homeLevel = (int) HeartsteadHandles.H_HSTATS_LEVEL.invoke(stats);
                        homeHappy = (int) HeartsteadHandles.H_HSTATS_HAPPY.invoke(stats);
                        homeFood = (int) HeartsteadHandles.H_HSTATS_FOOD.invoke(stats);
                        homeBeds = (int) HeartsteadHandles.H_HSTATS_BEDS.invoke(stats);
                        homeKind = asString(HeartsteadHandles.H_HSTATS_KIND.invoke(stats));
                        homeTip = HeartsteadHandles.decode(asString(HeartsteadHandles.H_HSTATS_TIP.invoke(stats)));
                        perkSummary = HeartsteadHandles.decode(asString(
                                HeartsteadHandles.H_PERKS_DESCRIBE.invoke(homeKind, homeLevel)));
                    }
                }
            }

            Object tier = HeartsteadHandles.H_NATION_TIER.invoke(village);
            String tierId = tier instanceof Enum<?> e ? e.name().toLowerCase(Locale.ROOT) : "";
            String tierTitle = tier == null ? "" : asString(HeartsteadHandles.H_TIER_TITLE.invoke(tier));
            int stars = tier == null ? 0 : (int) HeartsteadHandles.H_TIER_STARS.invoke(tier);
            int pop = McaCompat.getVillagePopulation(level, villageId).orElse(0);
            int buildings = (int) HeartsteadHandles.H_NATION_BUILDINGS.invoke(village);
            int missingPop = 0;
            int missingBuildings = 0;
            if (tier != null && HeartsteadHandles.H_TIER_MISSING.invoke(tier, pop, buildings) instanceof int[] m && m.length >= 2) {
                missingPop = m[0];
                missingBuildings = m[1];
            }

            int clanVid = viewer == null ? -1 : (int) HeartsteadHandles.H_CLAN_MEMBER_OF.invoke(level, viewer.getUUID());
            boolean sameClan = clanVid >= 0 && clanVid == villageId;
            boolean hasClan = clanVid == villageId;
            return new HeartsteadSettlementView(
                    hasHomeStats, homeLevel, homeKind, homeHappy, homeFood, homeBeds, homeTip, perkSummary,
                    villageId, tierId, tierTitle, stars, missingPop, missingBuildings,
                    hasClan, sameClan, true);
        } catch (Throwable t) {
            HeartsteadHandles.reportOnce("settlement", t);
            return HeartsteadSettlementView.EMPTY;
        }
    }

    private static int measureStars(ServerLevel level, BlockPos signPos) {
        try {
            Object medida = HeartsteadHandles.H_LOCALES_MEDIR.invoke(level, signPos);
            if (medida != null) {
                return (int) HeartsteadBinding.class.getClassLoader()
                        .loadClass("com.delirium.pueblovivo.life.Locales$Medida")
                        .getMethod("estrellas").invoke(medida);
            }
        } catch (Throwable ignored) {
        }
        return 0;
    }

    private static String tipoKey(int tipo) {
        return switch (tipo) {
            case 0 -> "restaurant";
            case 1 -> "cafe";
            case 2 -> "bakery";
            case 3 -> "tavern";
            case 4 -> "sushi";
            default -> "venue";
        };
    }

    private static String tipoName(String[] tipos, int idx) {
        return idx >= 0 && idx < tipos.length ? tipos[idx] : "Local";
    }

    private static String nonEmpty(String s, String fallback) {
        return s == null || s.isBlank() ? fallback : s;
    }

    private static String asString(Object o) {
        return o instanceof String s ? s : "";
    }
}
