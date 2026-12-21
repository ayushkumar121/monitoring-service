package com.ayush.monitoring.server.apm;

import com.ayush.monitoring.server.support.SummaryCard;
import com.ayush.monitoring.server.web.TimeRange;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.stream.IntStream;

/** The cards at the top of the service details page. */
@Service
@RequiredArgsConstructor
public class SummaryService {

    private final EndpointRepository metrics;
    private final ErrorRepository errors;

    /** Each compares the range with the period of the same length just before it. */
    public List<SummaryCard> findCards(long serviceId, TimeRange range) {
        TimeRange before = range.previous();
        LatencyTotals now = metrics.findTotals(serviceId, range);
        LatencyTotals previous = metrics.findTotals(serviceId, before);
        long errorsNow = errors.count(serviceId, range);
        long errorsBefore = errors.count(serviceId, before);

        // Without any data from before, the service probably wasn't monitored yet.
        boolean comparable = previous.requests() > 0 || errorsBefore > 0;
        return List.of(
                SummaryCard.p95(now.p95Ms(), previous.p95Ms()),
                SummaryCard.throughput(now.requests() / range.totalMinutes(),
                        comparable ? previous.requests() / before.totalMinutes() : null),
                SummaryCard.errorRate(now.errorPercent(), previous.errorPercent()),
                SummaryCard.errors(errorsNow, comparable ? (double) errorsBefore : null));
    }

    public List<SummaryPoint> findPoints(long serviceId, TimeRange range) {
        List<LatencyPoint> requests = metrics.findPoints(serviceId, range);
        List<ErrorPoint> exceptions = errors.findServicePoints(serviceId, range);
        return IntStream.range(0, requests.size())
                .mapToObj(i -> new SummaryPoint(
                        requests.get(i).startMs(),
                        requests.get(i).p95Ms(),
                        requests.get(i).perMinute(),
                        requests.get(i).errorPercent(),
                        exceptions.get(i).occurrences()))
                .toList();
    }
}
