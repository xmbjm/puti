package com.fongmi.android.tv.radio;

/** Small, deterministic index policy shared by radio queue controls and unit tests. */
public final class RadioQueueNavigation {

    private RadioQueueNavigation() {
    }

    public static int normalizeIndex(int requested, int size) {
        if (size <= 0) return -1;
        return ((requested % size) + size) % size;
    }

    public static int nextIndex(int current, int size) {
        if (size <= 0) return -1;
        if (current < 0) return 0;
        int normalized = normalizeIndex(current, size);
        return (normalized + 1) % size;
    }

    public static int previousIndex(int current, int size) {
        if (size <= 0) return -1;
        if (current < 0) return 0;
        int normalized = normalizeIndex(current, size);
        return normalized == 0 ? size - 1 : normalized - 1;
    }
}
