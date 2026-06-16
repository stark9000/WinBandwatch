package com.monitor;

/**
 * JNI bridge to bandwidth.dll (Windows / MinGW build).
 *
 * Native methods implemented in native/NativeBridge.c
 * using GetIfTable2() from iphlpapi.dll.
 *
 * Load order:
 *   java -Djava.library.path=lib -cp bin com.monitor.Main
 */
public class NativeBridge {

    static {
        System.loadLibrary("bandwidth");   // loads lib/bandwidth.dll
    }

    // ---------------------------------------------------------------
    // Adapter enumeration
    // ---------------------------------------------------------------

    /**
     * Returns all network adapters found on this machine.
     * Each element is a String[4]: { name, description, macAddress, typeInt }
     *
     * @return array of string arrays, one per adapter
     */
    public native String[][] getAdapters();

    // ---------------------------------------------------------------
    // Per-adapter byte counters (cumulative since boot)
    // ---------------------------------------------------------------

    /**
     * Returns { bytesReceived, bytesSent } for the named adapter.
     * Values are cumulative octets from MIB_IF_ROW2.
     *
     * @param adapterName  the internal adapter GUID name (e.g. \DEVICE\TCPIP_{...})
     * @return long[2] { InOctets, OutOctets }, or null if adapter not found
     */
    public native long[] getAdapterStats(String adapterName);
}
