# Windows JNI Bandwidth Monitor

A real-time network bandwidth monitor built from scratch in **Java 8 + JNI + MinGW**.  
No third-party libraries — raw Windows API (`iphlpapi.dll`) called directly from C.

---

## Architecture

```
Main.java (Swing UI)
    └── BandwidthMonitor.java   (sampling loop, circular buffer)
            └── NativeBridge.java   (native method declarations)
                    └── bandwidth.dll   (MinGW C — calls GetIfTable2)
                            └── iphlpapi.dll   (Windows OS)
```

---

## Requirements

| Tool | Version | Notes |
|------|---------|-------|
| JDK  | 8 (64-bit) | `javac`, `javah`, `java` must be on PATH |
| MinGW-w64 | gcc 8+ | x86_64 build (matches 64-bit JVM) |
| Windows | 7 / 10 / 11 | iphlpapi.dll ships with Windows |

### Installing MinGW-w64 (via MSYS2)

1. Download MSYS2 from https://www.msys2.org
2. Open MSYS2 terminal and run:
   ```
   pacman -S mingw-w64-x86_64-gcc
   ```
3. Add to Windows PATH:
   ```
   C:\msys64\mingw64\bin
   ```
4. Verify:
   ```
   gcc --version
   # should say: x86_64-w64-mingw32
   ```

---

## Build

```bat
build.bat
```

What it does (step by step):

1. `javac` — compiles all `.java` sources into `bin/`
2. `javah` — generates `native/com_monitor_NativeBridge.h` from compiled class
3. `gcc`   — compiles `native/NativeBridge.c` + links `iphlpapi` → `lib/bandwidth.dll`
4. `objdump` — verifies exported function names (checks `--kill-at` worked)

---

## Run

```bat
run.bat
```

Or manually:
```bat
java -Djava.library.path=lib -cp bin com.monitor.Main
```

---

## How it works

### Measurement

Windows maintains **cumulative byte counters** per adapter since boot.  
The C code reads `MIB_IF_ROW2.InOctets` and `OutOctets` via `GetIfTable2()`.

Every second Java reads two snapshots and calculates:

```
deltaBytes = snapshot[t] - snapshot[t-1]
Mbps = (deltaBytes * 8) / 1_000_000 / elapsed_seconds
```

### JNI flow

```
Java: bridge.getAdapterStats("Wi-Fi")
  → JNI dispatch to: Java_com_monitor_NativeBridge_getAdapterStats()
  → C calls: GetIfTable2(&pTable)
  → Loops through pTable->Table[], matches InterfaceAlias
  → Returns: jlong[2] { InOctets, OutOctets }
  → Java calculates Mbps
```

### Key Windows API types

| Type | Description |
|------|------------|
| `MIB_IF_TABLE2` | Table of all interfaces |
| `MIB_IF_ROW2`   | Single interface row |
| `row->InOctets`  | Total bytes received (since boot) |
| `row->OutOctets` | Total bytes sent (since boot) |
| `row->InterfaceAlias` | Human name: "Wi-Fi", "Ethernet" |
| `row->Description` | Adapter model: "Intel(R) Wi-Fi 6 AX201" |

---

## Troubleshooting

| Problem | Fix |
|---------|-----|
| `UnsatisfiedLinkError: Can't find library` | Run with `-Djava.library.path=lib` |
| `UnsatisfiedLinkError` on method call | Check `objdump` output — ensure no `@N` suffixes on exports |
| Wrong bitness | Use 64-bit MinGW with 64-bit JDK, or 32-bit with 32-bit JDK |
| `jni.h not found` | Verify `JAVA_HOME` is set correctly |
| All speeds show 0 | Try a different adapter; loopback shows 0 normally |
| Missing `libgcc` DLL | Rebuild with `-static-libgcc` flag |

---

## Project structure

```
bandwidth-monitor/
├── build.bat                      ← build everything
├── run.bat                        ← launch the app
├── README.md
├── src/com/monitor/
│   ├── Main.java                  ← Swing UI, entry point
│   ├── BandwidthMonitor.java      ← sampling engine, circular buffer
│   ├── BandwidthSample.java       ← data snapshot + speed calculation
│   ├── AdapterInfo.java           ← adapter metadata POJO
│   ├── ChartPanel.java            ← custom rolling line chart
│   └── NativeBridge.java          ← native method declarations
├── native/
│   └── NativeBridge.c             ← JNI C implementation (iphlpapi)
├── bin/                           ← compiled .class files (generated)
└── lib/
    └── bandwidth.dll              ← compiled native DLL (generated)
```
