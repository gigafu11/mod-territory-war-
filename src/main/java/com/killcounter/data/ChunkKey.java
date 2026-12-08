package com.killcounter.data;

/** Упаковка координат сектора (чанка 16x16 блоков) в одно число. */
public final class ChunkKey {
    private ChunkKey() {
    }

    public static long of(int cx, int cz) {
        return ((long) cx << 32) | (cz & 0xFFFFFFFFL);
    }

    public static int x(long key) {
        return (int) (key >> 32);
    }

    public static int z(long key) {
        return (int) key;
    }
}
