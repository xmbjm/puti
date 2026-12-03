package com.fongmi.android.tv.radio;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class RadioQueueNavigationTest {

    @Test
    public void nextAndPreviousWrapAroundQueueEnds() {
        assertEquals(0, RadioQueueNavigation.nextIndex(2, 3));
        assertEquals(2, RadioQueueNavigation.previousIndex(0, 3));
    }

    @Test
    public void switchingWithoutCurrentStationStartsAtFirstItem() {
        assertEquals(0, RadioQueueNavigation.nextIndex(-1, 3));
        assertEquals(0, RadioQueueNavigation.previousIndex(-1, 3));
    }

    @Test
    public void normalizeSupportsNegativeAndOversizedPositions() {
        assertEquals(2, RadioQueueNavigation.normalizeIndex(-1, 3));
        assertEquals(1, RadioQueueNavigation.normalizeIndex(7, 3));
    }

    @Test
    public void emptyQueueHasNoNavigableIndex() {
        assertEquals(-1, RadioQueueNavigation.normalizeIndex(0, 0));
        assertEquals(-1, RadioQueueNavigation.nextIndex(-1, 0));
        assertEquals(-1, RadioQueueNavigation.previousIndex(-1, 0));
    }
}
