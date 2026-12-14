package javx.lang.management;

public interface GarbageCollectorMXBean {
    String getName();
    long getCollectionCount();
    long getCollectionTime();
    boolean isValid();
    String[] getMemoryPoolNames();
}
