package com.gogo.service;

import static org.junit.jupiter.api.Assertions.*;

import com.gogo.config.ApiException;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

class SlotMachineTest {
    @Test void lockedReelStaysAndImpossiblePairsNeverLand() {
        for (int i = 0; i < 400; i++) {
            var spin = SlotMachine.spin(Map.of("trip", "NEAR"), false, new Random(i));
            assertEquals("NEAR", spin.outcome().trip().id());
            assertNotEquals("50", spin.outcome().region().id());
            assertFalse(spin.outcome().wildcard());
            assertLegal(spin.outcome());
        }
        for (int i = 0; i < 200; i++) {
            var spin = SlotMachine.spin(Map.of("region", "50"), false, new Random(i));
            assertFalse(Set.of("NEAR", "KTX").contains(spin.outcome().trip().id()));
        }
        for (int i = 0; i < 200; i++) {
            var spin = SlotMachine.spin(Map.of("trip", "FLIGHT"), false, new Random(i));
            assertFalse(Set.of("11", "41").contains(spin.outcome().region().id()));
        }
        for (int i = 0; i < 200; i++) {
            var spin = SlotMachine.spin(Map.of("mood", "RUSH"), false, new Random(i));
            assertNotEquals("STAY", spin.outcome().trip().id());
        }
    }

    @Test void clashingLocksAndAFullBoardAreRejected() {
        assertThrows(ApiException.class, () -> SlotMachine.spin(Map.of("trip", "NEAR", "region", "50"), false, new Random(1)));
        assertThrows(ApiException.class, () -> SlotMachine.spin(Map.of("trip", "KTX", "region", "50"), true, new Random(1)));
        assertThrows(ApiException.class, () -> SlotMachine.spin(Map.of("trip", "FLIGHT", "region", "11"), false, new Random(1)));
        assertThrows(ApiException.class, () -> SlotMachine.spin(Map.of("trip", "STAY", "mood", "RUSH"), false, new Random(1)));
        assertThrows(ApiException.class, () -> SlotMachine.spin(Map.of("trip", "NOPE"), false, new Random(1)));
        assertThrows(ApiException.class, () -> SlotMachine.spin(
                Map.of("trip", "NEAR", "party", "SOLO", "mood", "FOOD", "region", "26"), true, new Random(1)));
    }

    @Test void wildcardAppearsOnlyWhenEveryReelStopsTogether() {
        int wild = 0;
        Random random = new Random(1);
        for (int i = 0; i < 800; i++) {
            var outcome = SlotMachine.spin(Map.of(), true, random).outcome();
            assertLegal(outcome);
            if (!outcome.wildcard()) continue;
            wild++;
            int jokers = 0;
            if (outcome.trip().wild()) jokers++;
            if (outcome.party().wild()) jokers++;
            if (outcome.mood().wild()) jokers++;
            if (outcome.region().wild()) jokers++;
            assertEquals(1, jokers);
            assertFalse(outcome.jackpot());
        }
        assertTrue(wild > 15 && wild < 130, "조커는 낮게만 나와야 한다: " + wild);
        for (int i = 0; i < 300; i++) assertFalse(SlotMachine.spin(Map.of(), false, new Random(i)).outcome().wildcard());
    }

    @Test void bestMatchesAreJackpotsAndAHeldJokerSkipsThatConstraint() {
        var food = SlotMachine.spin(Map.of("trip", "KTX", "party", "SOLO", "mood", "FOOD"), false, new Random(4)).outcome();
        assertTrue(food.jackpot());
        assertTrue(food.blurb().contains("노포"));
        assertEquals(java.util.List.of("FOOD"), food.themes());

        var held = SlotMachine.spin(Map.of("mood", "WILD_GO"), false, new Random(3)).outcome();
        assertEquals("무조건 떠나!", held.mood().label());
        assertTrue(held.themes().isEmpty());
        assertTrue(held.wildcard());
        assertFalse(held.jackpot());

        var flight = SlotMachine.spin(Map.of("trip", "FLIGHT", "region", "WILD_CHEF"), false, new Random(2)).outcome();
        assertNull(flight.provinceCode());
        var near = SlotMachine.spin(Map.of("trip", "NEAR", "region", "WILD_GO"), false, new Random(2)).outcome();
        assertNull(near.provinceCode());
        assertEquals(java.util.List.of("NATURE", "RELAX"),
                SlotMachine.spin(Map.of("mood", "CHILL"), false, new Random(1)).outcome().themes());
    }

    private static void assertLegal(SlotMachine.Outcome outcome) {
        if (outcome.trip().wild() || outcome.region().wild() || outcome.mood().wild()) return;
        String trip = outcome.trip().id();
        String region = outcome.region().id();
        String mood = outcome.mood().id();
        if (trip.equals("NEAR") || trip.equals("KTX")) assertNotEquals("50", region);
        if (trip.equals("FLIGHT")) assertFalse(Set.of("11", "41").contains(region));
        if (trip.equals("STAY")) assertNotEquals("RUSH", mood);
    }
}
