package com.ayush.monitoring.agent;

import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryUsage;

/** Memory, CPU, threads and garbage collection, read from the JVM's MXBeans. */
class JvmMetrics {

    private long lastGcCount;
    private long lastGcMillis;
    private boolean cpuReady;

    /**
     * @param heapMax    the limit, or the currently reserved size if there is none
     * @param gcCount    collections since the previous sample
     * @param gcMillis   time the app was paused by them
     * @param cpuPercent share of all CPUs used by this process, or null if unknown
     */
    record Sample(long heapUsed, long heapMax, long nonHeapUsed, int threads,
                  long gcCount, long gcMillis, Double cpuPercent) {}

    Sample sample() {
        MemoryUsage heap = ManagementFactory.getMemoryMXBean().getHeapMemoryUsage();
        long nonHeap = ManagementFactory.getMemoryMXBean().getNonHeapMemoryUsage().getUsed();
        int threads = ManagementFactory.getThreadMXBean().getThreadCount();

        long gcCount = 0;
        long gcMillis = 0;
        for (GarbageCollectorMXBean gc : ManagementFactory.getGarbageCollectorMXBeans()) {
            // These run alongside the app (G1, ZGC, Shenandoah), so their time isn't a pause.
            if (gc.getName().endsWith("Cycles") || gc.getName().contains("Concurrent")) {
                continue;
            }
            gcCount += Math.max(0, gc.getCollectionCount());
            gcMillis += Math.max(0, gc.getCollectionTime());
        }

        Sample sample = new Sample(heap.getUsed(), heap.getMax() > 0 ? heap.getMax() : heap.getCommitted(),
                nonHeap, threads, gcCount - lastGcCount, gcMillis - lastGcMillis, cpuPercent());
        lastGcCount = gcCount;
        lastGcMillis = gcMillis;
        return sample;
    }

    private Double cpuPercent() {
        if (ManagementFactory.getOperatingSystemMXBean() instanceof com.sun.management.OperatingSystemMXBean os) {
            double load = os.getProcessCpuLoad();
            // The load is measured since the previous call, so the first one means nothing.
            Double percent = cpuReady && load >= 0 && load <= 1 ? load * 100 : null;
            cpuReady = true;
            return percent;
        }
        return null;
    }
}
