package com.ayush.monitoring.demo.server.traffic;

import com.ayush.monitoring.demo.server.metrics.SummaryCard;
import com.ayush.monitoring.demo.server.metrics.TimeRange;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.stream.IntStream;

/** The cards and the chart at the top of the traffic page. */
@Service
@RequiredArgsConstructor
public class TrafficSummaryService {

    private final TrafficRepository traffic;

    /** Each compares the range with the period of the same length just before it. */
    public List<SummaryCard> findCards(long serviceId, TimeRange range) {
        TrafficTotals now = traffic.findTotals(serviceId, range);
        TrafficTotals before = traffic.findTotals(serviceId, range.previous());

        // Without any data from before, the service probably wasn't monitored yet.
        boolean comparable = before.requests() > 0;
        return List.of(
                SummaryCard.requests(now.requests(), comparable ? (double) before.requests() : null),
                SummaryCard.uniqueIps(now.uniqueIps(), comparable ? (double) before.uniqueIps() : null),
                SummaryCard.botTraffic(now.botPercent(), before.botPercent()),
                SummaryCard.countries(now.countries(), comparable ? (double) before.countries() : null));
    }

    public List<TrafficSummaryPoint> findPoints(long serviceId, TimeRange range) {
        List<TrafficTotals> totals = traffic.findTotalsByStep(serviceId, range);
        return IntStream.range(0, totals.size()).mapToObj(i -> {
            TrafficTotals t = totals.get(i);
            double minutes = range.minutesInStep(i);
            return new TrafficSummaryPoint(range.from() + i * range.stepMs(),
                    (t.requests() - t.bots()) / minutes, t.bots() / minutes, t.requests() / minutes,
                    t.botPercent(), t.uniqueIps(), t.countries());
        }).toList();
    }
}
