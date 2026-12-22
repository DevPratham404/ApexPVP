package com.apexpvp.ui.gui;

import com.apexpvp.kit.Kit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("KitMenuLayout category pagination")
class KitMenuLayoutTest {

    private static Kit kit(String id) {
        Kit kit = mock(Kit.class);
        when(kit.getId()).thenReturn(id);
        return kit;
    }

    @Test
    @DisplayName("Categories are grouped on separate pages with canonical ordering")
    void testCategoryGrouping() {
        List<Kit> kits = List.of(
                kit("sumo"), kit("boxing"), kit("bow"), kit("crystal"),
                kit("elytra-mace"), kit("spear-mace"), kit("spear"), kit("mace"),
                kit("cart"), kit("smp"), kit("classic"), kit("nodebuff"));

        List<KitMenuLayout.Page> pages = KitMenuLayout.buildPages(kits);
        assertEquals(4, pages.size());

        assertEquals(KitMenuLayout.Category.CLASSIC, pages.get(0).getCategory());
        assertEquals(List.of("nodebuff", "classic", "boxing", "sumo"),
                pages.get(0).getKits().stream().map(Kit::getId).toList());

        assertEquals(KitMenuLayout.Category.SMP_UHC, pages.get(1).getCategory());
        assertEquals(List.of("smp", "cart"),
                pages.get(1).getKits().stream().map(Kit::getId).toList());

        assertEquals(KitMenuLayout.Category.MACE_SPEAR, pages.get(2).getCategory());
        assertEquals(List.of("mace", "spear", "spear-mace", "elytra-mace"),
                pages.get(2).getKits().stream().map(Kit::getId).toList());

        assertEquals(KitMenuLayout.Category.CRYSTAL_ARCHERY, pages.get(3).getCategory());
        assertEquals(List.of("crystal", "bow"),
                pages.get(3).getKits().stream().map(Kit::getId).toList());
    }

    @Test
    @DisplayName("A category larger than 28 kits grows with dynamic extra pages")
    void testDynamicCategoryPagination() {
        List<Kit> kits = new ArrayList<>();
        // 60 classic-priority ids (not all canonical, but all classify as CLASSIC via canonical names then OTHER)
        // Use repeated unique nodebuff-like custom ids mapped to OTHER to prove pagination works for any category.
        for (int i = 0; i < 60; i++) {
            kits.add(kit("custom-" + i));
        }
        List<KitMenuLayout.Page> pages = KitMenuLayout.buildPages(kits);
        assertEquals(3, pages.size());
        for (KitMenuLayout.Page page : pages) {
            assertEquals(KitMenuLayout.Category.OTHER, page.getCategory());
            assertEquals(3, page.getCategoryPages());
            assertEquals(60, page.getTotalInCategory());
        }
        assertEquals(28, pages.get(0).getKits().size());
        assertEquals(28, pages.get(1).getKits().size());
        assertEquals(4, pages.get(2).getKits().size());
        assertEquals(56, pages.get(2).getCategoryStartIndex());
    }

    @Test
    @DisplayName("Unknown kits fall into OTHER and empty roster still yields one page")
    void testUnknownAndEmpty() {
        assertEquals(KitMenuLayout.Category.OTHER, KitMenuLayout.categorize("my-custom-kit"));
        List<KitMenuLayout.Page> empty = KitMenuLayout.buildPages(List.of());
        assertEquals(1, empty.size());
        assertNull(empty.get(0).getCategory());
        assertTrue(empty.get(0).getKits().isEmpty());
        assertEquals(0, KitMenuLayout.clampPage(-5, empty));
        assertEquals(0, KitMenuLayout.clampPage(99, empty));
    }

    @Test
    @DisplayName("Clamp keeps navigation inside the dynamically generated page book")
    void testClampPage() {
        List<Kit> kits = new ArrayList<>();
        for (int i = 0; i < 60; i++) {
            kits.add(kit("custom-" + i));
        }
        List<KitMenuLayout.Page> pages = KitMenuLayout.buildPages(kits);
        assertEquals(0, KitMenuLayout.clampPage(-1, pages));
        assertEquals(2, KitMenuLayout.clampPage(2, pages));
        assertEquals(2, KitMenuLayout.clampPage(999, pages));
    }
}
