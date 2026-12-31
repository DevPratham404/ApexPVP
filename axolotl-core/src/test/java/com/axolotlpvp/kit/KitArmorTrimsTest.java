package com.axolotlpvp.kit;

import com.axolotlpvp.profile.PlayerProfile;
import com.axolotlpvp.profile.Rank;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class KitArmorTrimsTest {

    @Test
    @DisplayName("Per-piece trim selections round-trip through profile serialization")
    void perPieceRoundTrip() {
        KitArmorTrims trims = KitArmorTrims.empty()
                .with(KitArmorTrims.ArmorPiece.HELMET, new ArmorTrimSelection("gold", "vex"))
                .with(KitArmorTrims.ArmorPiece.BOOTS, new ArmorTrimSelection("iron", "ward"));

        String serialized = trims.serialize();
        assertEquals("helmet=gold:vex;boots=iron:ward", serialized);

        KitArmorTrims decoded = KitArmorTrims.deserialize(serialized);
        assertEquals(2, decoded.size());
        assertEquals("gold:vex", decoded.get(KitArmorTrims.ArmorPiece.HELMET).serialize());
        assertEquals("iron:ward", decoded.get(KitArmorTrims.ArmorPiece.BOOTS).serialize());
        assertNull(decoded.get(KitArmorTrims.ArmorPiece.CHESTPLATE));
    }

    @Test
    @DisplayName("Legacy single-trim values apply to every armor piece")
    void legacySingleTrim() {
        KitArmorTrims decoded = KitArmorTrims.deserialize("gold:vex");
        assertEquals(4, decoded.size());
        for (KitArmorTrims.ArmorPiece piece : KitArmorTrims.ArmorPiece.values()) {
            assertEquals("gold:vex", decoded.get(piece).serialize());
        }
    }

    @Test
    @DisplayName("Empty/null/invalid input decodes cleanly and with/without are immutable")
    void emptyAndImmutability() {
        assertTrue(KitArmorTrims.deserialize(null).isEmpty());
        assertTrue(KitArmorTrims.deserialize("  ").isEmpty());
        assertTrue(KitArmorTrims.deserialize("garbage").isEmpty());
        assertTrue(KitArmorTrims.deserialize("helmet=bad").isEmpty());

        KitArmorTrims original = KitArmorTrims.empty()
                .with(KitArmorTrims.ArmorPiece.CHESTPLATE, new ArmorTrimSelection("gold", "vex"));
        KitArmorTrims removed = original.without(KitArmorTrims.ArmorPiece.CHESTPLATE);
        assertEquals(1, original.size());
        assertTrue(removed.isEmpty());
        assertEquals("", removed.serialize());
    }

    @Test
    @DisplayName("Armor piece parsing accepts friendly aliases and rejects junk")
    void pieceParsing() {
        assertEquals(KitArmorTrims.ArmorPiece.HELMET, KitArmorTrims.ArmorPiece.parse("helm"));
        assertEquals(KitArmorTrims.ArmorPiece.HELMET, KitArmorTrims.ArmorPiece.parse("HELMET"));
        assertEquals(KitArmorTrims.ArmorPiece.CHESTPLATE, KitArmorTrims.ArmorPiece.parse("chest"));
        assertEquals(KitArmorTrims.ArmorPiece.LEGGINGS, KitArmorTrims.ArmorPiece.parse("legs"));
        assertEquals(KitArmorTrims.ArmorPiece.BOOTS, KitArmorTrims.ArmorPiece.parse("boots"));
        assertNull(KitArmorTrims.ArmorPiece.parse("sword"));
        assertNull(KitArmorTrims.ArmorPiece.parse(null));
    }

    @Test
    @DisplayName("forProfile enforces rank gate and returns null for no trims")
    void forProfileGate() {
        PlayerProfile profile = new PlayerProfile(UUID.randomUUID(), "Tester", Rank.COPPER_1, 800, 0.0);
        profile.setArmorTrim("nodebuff", "helmet=gold:vex");
        assertNull(KitArmorTrims.forProfile(profile, "nodebuff"));

        profile.setRank(Rank.IRON_1);
        KitArmorTrims resolved = KitArmorTrims.forProfile(profile, "nodebuff");
        assertNotNull(resolved);
        assertEquals("gold:vex", resolved.get(KitArmorTrims.ArmorPiece.HELMET).serialize());
        assertNull(KitArmorTrims.forProfile(profile, "crystal"));
        assertNull(KitArmorTrims.forProfile(null, "nodebuff"));
    }
}
