package javx.lang.management;

import android.os.Debug;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Minimal android stand-in for java.lang.management.ManagementFactory. Everything the compiler could want, mostly zeros. */
public final class ManagementFactory {
    private ManagementFactory() {}

    public static final String CLASS_LOADING_MXBEAN_NAME = "java.lang:type=ClassLoading";
    public static final String COMPILATION_MXBEAN_NAME = "java.lang:type=Compilation";
    public static final String MEMORY_MXBEAN_NAME = "java.lang:type=Memory";
    public static final String OPERATING_SYSTEM_MXBEAN_NAME = "java.lang:type=OperatingSystem";
    public static final String RUNTIME_MXBEAN_NAME = "java.lang:type=Runtime";
    public static final String THREAD_MXBEAN_NAME = "java.lang:type=Threading";
    public static final String GARBAGE_COLLECTOR_MXBEAN_DOMAIN_TYPE = "java.lang:type=GarbageCollector";

    private static final long START = System.currentTimeMillis();

    private static final ThreadMXBean THREADS = new ThreadMXBean() {
        public long getCurrentThreadCpuTime() { return Debug.threadCpuTimeNanos(); }
        public long getCurrentThreadUserTime() { return Debug.threadCpuTimeNanos(); }
        public boolean isCurrentThreadCpuTimeSupported() { return true; }
        public boolean isThreadCpuTimeSupported() { return true; }
        public boolean isThreadCpuTimeEnabled() { return true; }
        public void setThreadCpuTimeEnabled(boolean enable) {}
        public long getThreadCpuTime(long id) { return id == Thread.currentThread().getId() ? Debug.threadCpuTimeNanos() : -1L; }
        public long getThreadUserTime(long id) { return getThreadCpuTime(id); }
        public int getThreadCount() { return Thread.activeCount(); }
        public int getPeakThreadCount() { return Thread.activeCount(); }
        public int getDaemonThreadCount() { return 0; }
        public long getTotalStartedThreadCount() { return Thread.activeCount(); }
        public long[] getAllThreadIds() { return new long[] { Thread.currentThread().getId() }; }
    };

    private static final CompilationMXBean COMPILATION = new CompilationMXBean() {
        public String getName() { return "art"; }
        public boolean isCompilationTimeMonitoringSupported() { return false; }
        public long getTotalCompilationTime() { return 0L; }
    };

    private static final ClassLoadingMXBean CLASSES = new ClassLoadingMXBean() {
        public long getTotalLoadedClassCount() { return 0L; }
        public int getLoadedClassCount() { return 0; }
        public long getUnloadedClassCount() { return 0L; }
        public boolean isVerbose() { return false; }
        public void setVerbose(boolean value) {}
    };

    private static final OperatingSystemMXBean OS = new OperatingSystemMXBean() {
        public String getName() { return "Linux"; }
        public String getArch() { return String.valueOf(System.getProperty("os.arch")); }
        public String getVersion() { return String.valueOf(System.getProperty("os.version")); }
        public int getAvailableProcessors() { return Runtime.getRuntime().availableProcessors(); }
        public double getSystemLoadAverage() { return -1.0; }
    };

    private static final RuntimeMXBean RUNTIME = new RuntimeMXBean() {
        public String getName() { return android.os.Process.myPid() + "@android"; }
        public String getVmName() { return "ART"; }
        public String getVmVendor() { return "Google"; }
        public String getVmVersion() { return String.valueOf(System.getProperty("java.vm.version")); }
        public String getSpecVersion() { return "17"; }
        public long getStartTime() { return START; }
        public long getUptime() { return System.currentTimeMillis() - START; }
        public long getPid() { return android.os.Process.myPid(); }
        public List<String> getInputArguments() { return Collections.emptyList(); }
        public Map<String, String> getSystemProperties() {
            Map<String, String> m = new HashMap<>();
            for (String k : System.getProperties().stringPropertyNames()) m.put(k, System.getProperty(k));
            return m;
        }
    };

    private static final MemoryMXBean MEMORY = new MemoryMXBean() {
        public MemoryUsage getHeapMemoryUsage() {
            Runtime r = Runtime.getRuntime();
            return new MemoryUsage(0L, r.totalMemory() - r.freeMemory(), r.totalMemory(), r.maxMemory());
        }
        public MemoryUsage getNonHeapMemoryUsage() { return new MemoryUsage(0L, 0L, 0L, -1L); }
        public void gc() { System.gc(); }
    };

    public static ThreadMXBean getThreadMXBean() { return THREADS; }
    public static CompilationMXBean getCompilationMXBean() { return COMPILATION; }
    public static ClassLoadingMXBean getClassLoadingMXBean() { return CLASSES; }
    public static OperatingSystemMXBean getOperatingSystemMXBean() { return OS; }
    public static RuntimeMXBean getRuntimeMXBean() { return RUNTIME; }
    public static MemoryMXBean getMemoryMXBean() { return MEMORY; }
    public static List<GarbageCollectorMXBean> getGarbageCollectorMXBeans() { return new ArrayList<>(); }
    public static List<MemoryPoolMXBean> getMemoryPoolMXBeans() { return new ArrayList<>(); }
}
