package dev.otectus.mcaconversations.network;

/**
 * Physical-client sink for dynamic conversational governance pages (protocol 11).
 * A dedicated server keeps {@link #NONE} so common code never touches client classes.
 */
public interface DynamicAudiencePacketSink {

    DynamicAudiencePacketSink NONE = new DynamicAudiencePacketSink() {
        @Override
        public void onPage(DynamicAudiencePageS2C packet) {
        }

        @Override
        public void onClear(DynamicAudienceClearS2C packet) {
        }
    };

    void onPage(DynamicAudiencePageS2C packet);

    void onClear(DynamicAudienceClearS2C packet);
}
