package com.gogo.service;

import com.gogo.model.*;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class RouteLabelTest {
    private static RouteStop stop(int order, String name, double x, double y) {
        return new RouteStop(order, order, name, "", "", List.of(), 35, 129, x, y, "10:00", "11:00", 0, 0, false, null);
    }

    @Test void overlappingLabelsKeepOnlyTheEarlierStopName() {
        var day = new RouteDay(1, List.of(stop(1, "보수동책방골목", 100, 100), stop(2, "40계단테마거리", 102, 101), stop(3, "황령산관광지", 300, 100)), null, List.of(), "#ff8164", 10, 30);
        var route = new TripRoute("부산", "1박 2일", "균형 있게", "대중교통", "traffic", List.of(day), List.of(), List.of(), 10, 30, 3, 3, 1);
        assertEquals(Set.of(1, 3), new RouteService(DartBoard.get()).labelled(route, 1));
        assertEquals(Set.of(1, 2, 3), new RouteService(DartBoard.get()).labelled(route, .01), "충분히 확대하면 모두 보인다");
    }
}
