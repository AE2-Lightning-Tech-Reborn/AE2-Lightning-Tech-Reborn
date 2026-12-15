package com.moakiee.ae2lt.integration.recipeviewer;

import java.util.Arrays;

/** Publishes a complete catalog generation after all of its parts arrive. */
final class CatalogAssembly {
    private long current = Long.MIN_VALUE;
    private long completed = Long.MIN_VALUE;
    private byte[][] chunks;
    private int received;
    private int bytes;

    byte[] accept(long revision, int part, int parts, byte[] data) {
        if (parts < 1 || parts > LargeFactoryCatalogCodec.MAX_PARTS || part < 0 || part >= parts
                || data.length > LargeFactoryCatalogCodec.PART_BYTES)
            throw new IllegalArgumentException("Invalid factory catalog part");
        if (revision <= completed || revision < current) return null;
        if (chunks == null || revision > current) {
            current = revision;
            chunks = new byte[parts][];
            received = bytes = 0;
        }
        if (chunks.length != parts) throw new IllegalArgumentException("Factory catalog part count changed");
        if (chunks[part] != null) {
            if (!Arrays.equals(chunks[part], data)) throw new IllegalArgumentException("Factory catalog part changed");
            return null;
        }
        bytes = Math.addExact(bytes, data.length);
        if (bytes > LargeFactoryCatalogCodec.MAX_BYTES) throw new IllegalArgumentException("Factory catalog is too large");
        chunks[part] = data.clone();
        if (++received != parts) return null;
        byte[] catalog = new byte[bytes];
        int at = 0;
        for (var chunk : chunks) {
            System.arraycopy(chunk, 0, catalog, at, chunk.length);
            at += chunk.length;
        }
        completed = revision;
        chunks = null;
        return catalog;
    }

    void clear() {
        current = completed = Long.MIN_VALUE;
        chunks = null;
        received = bytes = 0;
    }
}
