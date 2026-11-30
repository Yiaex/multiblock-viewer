package io.github.yiaex.multiblockviewer.adapters.ae2;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/** Tracks the undelivered portion of exactly one accepted AE2 push. */
final class DeliveryBatch<K> {
    private final Map<K, Long> remaining = new LinkedHashMap<>();

    DeliveryBatch(Map<K, Long> materials) {
        materials.forEach((key, amount) -> {
            if (amount <= 0) {
                throw new IllegalArgumentException("A pending amount must be positive");
            }
            remaining.put(Objects.requireNonNull(key), amount);
        });
    }

    Map<K, Long> snapshot() {
        return new LinkedHashMap<>(remaining);
    }

    void delivered(K key, long amount) {
        long owed = remaining.getOrDefault(key, 0L);
        if (amount < 0 || amount > owed) {
            throw new IllegalArgumentException("Invalid delivery amount");
        }
        if (amount > 0) {
            if (owed == amount) {
                remaining.remove(key);
            } else {
                remaining.put(key, owed - amount);
            }
        }
    }

    boolean canReturnReceipt() {
        return remaining.isEmpty();
    }
}
