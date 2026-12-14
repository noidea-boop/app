package javx.lang.management;

public interface MemoryPoolMXBean {
    String getName();
    MemoryUsage getUsage();
    MemoryUsage getPeakUsage();
}
