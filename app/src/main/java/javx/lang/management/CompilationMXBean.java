package javx.lang.management;

public interface CompilationMXBean {
    String getName();
    boolean isCompilationTimeMonitoringSupported();
    long getTotalCompilationTime();
}
