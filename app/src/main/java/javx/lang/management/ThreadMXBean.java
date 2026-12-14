package javx.lang.management;

public interface ThreadMXBean {
    long getCurrentThreadCpuTime();
    long getCurrentThreadUserTime();
    boolean isCurrentThreadCpuTimeSupported();
    boolean isThreadCpuTimeSupported();
    boolean isThreadCpuTimeEnabled();
    void setThreadCpuTimeEnabled(boolean enable);
    long getThreadCpuTime(long id);
    long getThreadUserTime(long id);
    int getThreadCount();
    int getPeakThreadCount();
    int getDaemonThreadCount();
    long getTotalStartedThreadCount();
    long[] getAllThreadIds();
}
