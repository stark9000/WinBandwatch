package com.monitor;

/**
 * Holds metadata about a network adapter returned from JNI.
 */
public class AdapterInfo {

    private final String name;         // internal adapter name (e.g. {GUID})
    private final String description;  // human-readable (e.g. "Intel(R) Wi-Fi 6")
    private final String macAddress;
    private final int    adapterType;  // MIB_IF_TYPE_* constants

    public AdapterInfo(String name, String description, String macAddress, int adapterType) {
        this.name        = name;
        this.description = description;
        this.macAddress  = macAddress;
        this.adapterType = adapterType;
    }

    public String getName()        { return name; }
    public String getDescription() { return description; }
    public String getMacAddress()  { return macAddress; }
    public int    getAdapterType() { return adapterType; }

    /** Returns a friendly type label. */
    public String getTypeLabel() {
        switch (adapterType) {
            case 6:   return "Ethernet";
            case 71:  return "Wi-Fi";
            case 24:  return "Loopback";
            case 131: return "Tunnel";
            default:  return "Other(" + adapterType + ")";
        }
    }

    @Override
    public String toString() {
        return description + " [" + getTypeLabel() + "]";
    }
}
