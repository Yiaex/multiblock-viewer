package io.github.yiaex.multiblockviewer.adapters.ae2;

import java.util.Map;

public final class DeliveryBatchTest {
    public static void main(String[] args) {
        var batch = new DeliveryBatch<>(Map.of("casing", 130L, "water", 2_000L));
        expect(!batch.canReturnReceipt(), "new order is waiting");
        batch.delivered("casing", 64);
        batch.delivered("water", 0);
        expect(batch.snapshot().equals(Map.of("casing", 66L, "water", 2_000L)), "only accepted counts are subtracted");
        try {
            batch.delivered("casing", 67);
            throw new AssertionError("over-delivery was accepted");
        } catch (IllegalArgumentException expected) {
            expect(batch.snapshot().get("casing") == 66, "invalid delivery did not change counts");
        }

        var resumed = new DeliveryBatch<>(batch.snapshot());
        resumed.delivered("casing", 66);
        resumed.delivered("water", 1_000);
        expect(!resumed.canReturnReceipt(), "no receipt with fluid pending");
        resumed.delivered("water", 1_000);
        expect(resumed.canReturnReceipt(), "all materials were delivered");
        expect(new DeliveryBatch<>(resumed.snapshot()).canReturnReceipt(), "completed batch can still return its pending receipt");
        expect(!batch.canReturnReceipt(), "separate batches do not share state");
    }

    private static void expect(boolean condition, String reason) {
        if (!condition) {
            throw new AssertionError(reason);
        }
    }
}
