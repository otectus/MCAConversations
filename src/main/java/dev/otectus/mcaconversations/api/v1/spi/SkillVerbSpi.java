package dev.otectus.mcaconversations.api.v1.spi;

import dev.otectus.mcaconversations.api.v1.model.SkillVerbDiscipline;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.OptionalInt;

/**
 * SPI allowing skill mods to expose practical discipline ranks and unlocked conversational verbs
 * without restricting NPC rapport to a starting class.
 */
public interface SkillVerbSpi {

    ResourceLocation id();

    OptionalInt queryDisciplineLevel(ServerPlayer player, SkillVerbDiscipline discipline);

    default List<String> unlockedVerbTags(ServerPlayer player, SkillVerbDiscipline discipline) {
        return List.of();
    }
}
