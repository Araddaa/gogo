package com.gogo.controller;

import java.util.ArrayList;
import java.util.List;

/**
 * 관리자 콘솔의 막대 차트 한 개(시리즈 하나). 축 최댓값은 짝수로 올려 가운데 눈금이 정수가 되게 하고,
 * 숫자는 가장 높은 막대와 강조한 막대(오늘·지금)에만 붙인다. 화면은 admin/_chart.jspf가 그린다.
 */
public record AdminChart(List<Bar> bars, long max, long mid, long total, long peak) {
    public record Bar(String label, String tip, long value, double height, boolean highlight, boolean showValue, boolean minor) {}
    /** One input value. An empty label leaves that bar unlabelled on the axis. */
    public record Point(String label, String tip, long value, boolean highlight, boolean minor) {}

    public static AdminChart of(List<Point> points) {
        long peak = 0, total = 0;
        int lastPeak = -1;
        for (int i = 0; i < points.size(); i++) {
            long v = points.get(i).value();
            total += v;
            if (v > 0 && v >= peak) { peak = v; lastPeak = i; }
        }
        long axis = niceMax(peak);
        var bars = new ArrayList<Bar>();
        for (int i = 0; i < points.size(); i++) {
            var p = points.get(i);
            boolean showValue = p.value() > 0 && (i == lastPeak || p.highlight());
            bars.add(new Bar(p.label(), p.tip(), p.value(), p.value() * 100.0 / axis, p.highlight(), showValue, p.minor()));
        }
        return new AdminChart(List.copyOf(bars), axis, axis / 2, total, peak);
    }

    /** Rounded-up, always even axis maximum (4, 6, 8, 10, 20, 40, 60 …) so the middle gridline is a whole number. */
    static long niceMax(long max) {
        if (max <= 4) return 4;
        for (long step = 1; ; step *= 10)
            for (long m : new long[]{2, 4, 6, 8, 10}) if (m * step >= max) return m * step;
    }
}
