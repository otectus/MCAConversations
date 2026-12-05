package dev.otectus.mcaconversations.network;

/**
 * Where decoded presentation packets go once they have crossed the wire — the expression and
 * attention counterpart of {@link ChoicePacketSink}, for the same reason: the packet classes stay free
 * of client imports, a dedicated server keeps {@link #NONE}, and the physical client installs its own
 * during client setup.
 */
public interface PresentationPacketSink {

    PresentationPacketSink NONE = new PresentationPacketSink() {
    };

    default void expressionStart(ExpressionStartS2C message) {
    }

    default void expressionStop(ExpressionStopS2C message) {
    }

    default void attentionSnapshot(AttentionSnapshotS2C message) {
    }

    default void attentionDelta(AttentionDeltaS2C message) {
    }
}
