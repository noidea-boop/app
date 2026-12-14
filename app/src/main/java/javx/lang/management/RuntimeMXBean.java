package javx.lang.management;

import java.util.List;
import java.util.Map;

public interface RuntimeMXBean {
    String getName();
    String getVmName();
    String getVmVendor();
    String getVmVersion();
    String getSpecVersion();
    long getStartTime();
    long getUptime();
    long getPid();
    List<String> getInputArguments();
    Map<String, String> getSystemProperties();
}
