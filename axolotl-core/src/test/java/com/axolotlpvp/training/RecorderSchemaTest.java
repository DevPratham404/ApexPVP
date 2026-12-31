package com.axolotlpvp.training;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Locks the on-disk CSV contract. The Python training pipeline depends on the
 * header order, so an accidental column change must fail the build.
 */
class RecorderSchemaTest {

    @Test
    void headerHasExpectedColumnCount() {
        assertEquals(86, RecorderSchema.COLUMNS.length);
        assertEquals(RecorderSchema.COLUMNS.length, RecorderSchema.HEADER.split(",", -1).length);
    }

    @Test
    void columnNamesAreUnique() {
        Set<String> seen = new HashSet<>();
        for (String column : RecorderSchema.COLUMNS) {
            assertTrue(seen.add(column), "duplicate column: " + column);
        }
    }

    @Test
    void metaHeaderHasExpectedColumnCount() {
        assertEquals(21, RecorderSchema.META_HEADER.split(",", -1).length);
    }
}
