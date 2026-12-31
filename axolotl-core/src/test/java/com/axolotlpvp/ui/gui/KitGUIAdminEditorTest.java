package com.axolotlpvp.ui.gui;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Admin kit editor dynamic pagination")
class KitGUIAdminEditorTest {

    @Test
    @DisplayName("Page count grows dynamically with the kit roster")
    void testDynamicPageCount() {
        int pageSize = KitGUI.pageSize();
        assertEquals(28, pageSize);
        assertEquals(1, KitGUI.totalPagesFor(0));
        assertEquals(1, KitGUI.totalPagesFor(1));
        assertEquals(1, KitGUI.totalPagesFor(pageSize));
        assertEquals(2, KitGUI.totalPagesFor(pageSize + 1));
        assertEquals(2, KitGUI.totalPagesFor(pageSize * 2));
        assertEquals(3, KitGUI.totalPagesFor(pageSize * 2 + 1));
        // Full roster (28 flat slots) fits on one page; anything larger grows dynamically.
        assertEquals(1, KitGUI.totalPagesFor(16));
        assertEquals(1, KitGUI.totalPagesFor(28));
        assertEquals(2, KitGUI.totalPagesFor(29));
        assertEquals(3, KitGUI.totalPagesFor(60));
    }

    @Test
    @DisplayName("Holder tracks page, total pages and action mode")
    void testHolderState() {
        KitGUI.KitGUIHolder holder = new KitGUI.KitGUIHolder(true, false, 1, 2, KitGUI.EditorMode.TOGGLE);
        assertTrue(holder.isEditorMode());
        assertFalse(holder.isPersonalLayoutMode());
        assertEquals(1, holder.getPage());
        assertEquals(2, holder.getTotalPages());
        assertEquals(KitGUI.EditorMode.TOGGLE, holder.getActionMode());

        KitGUI.KitGUIHolder personal = new KitGUI.KitGUIHolder(true, true);
        assertTrue(personal.isPersonalLayoutMode());
        assertEquals(KitGUI.EditorMode.NORMAL, personal.getActionMode());
    }
}
