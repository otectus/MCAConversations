package dev.otectus.mcaconversations.compat;

import dev.otectus.mcaconversations.McaConversations;
import dev.otectus.mcaconversations.network.ConversationsNetwork;
import net.minecraftforge.fml.ModList;

/** The versions a report needs first: this mod, its protocol, MCA, and the mod that shares MCA's window. */
public final class InstalledVersions {

    private static final String[] OTHERS = {"mca", "townstead", "mcamobcompat"};

    private InstalledVersions() {
    }

    public static String describe() {
        StringBuilder out = new StringBuilder(McaConversations.MOD_ID).append('=')
                .append(of(McaConversations.MOD_ID)).append(" protocol=").append(ConversationsNetwork.PROTOCOL);
        for (String id : OTHERS) {
            out.append(' ').append(id).append('=').append(of(id));
        }
        return out.toString();
    }

    private static String of(String modId) {
        return ModList.get().getModContainerById(modId)
                .map(container -> container.getModInfo().getVersion().toString()).orElse("absent");
    }
}
