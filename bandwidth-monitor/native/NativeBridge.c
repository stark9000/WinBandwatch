/**
 * NativeBridge.c
 *
 * JNI implementation for Windows bandwidth monitoring.
 * Uses GetIfTable2() from iphlpapi.dll, loaded at runtime so the
 * code compiles cleanly even with older MinGW distributions that
 * ship an iphlpapi.h lacking Vista+ declarations.
 *
 * Compile with MinGW-w64:
 *   gcc -shared -o ../lib/bandwidth.dll NativeBridge.c \
 *       -I "%JAVA_HOME%/include" \
 *       -I "%JAVA_HOME%/include/win32" \
 *       -liphlpapi -lws2_32 \
 *       -Wl,--kill-at \
 *       -static-libgcc
 */

#define _WIN32_WINNT 0x0600
#define WINVER       0x0600

#include <winsock2.h>
#include <windows.h>
#include <iphlpapi.h>   /* for older types: MIB_IFTABLE, NET_IFINDEX, IFTYPE, etc. */
#include <wchar.h>
#include <stdio.h>
#include <stdlib.h>

#include "jni.h"

/* =======================================================================
 * Vista+ structs/functions missing from older MinGW iphlpapi.h.
 * We declare them manually and load via GetProcAddress at runtime.
 * The struct layout matches the Windows SDK / MSDN specification exactly.
 * ======================================================================= */

#define IF_MAX_STRING_SIZE          256
#define IF_MAX_PHYS_ADDRESS_LENGTH   32

/* 64-bit LUID used to identify an interface */
typedef union _MY_NET_LUID {
    ULONG64 Value;
    struct {
        ULONG64 Reserved  : 24;
        ULONG64 NetLuidIndex : 24;
        ULONG64 IfType    : 16;
    } Info;
} MY_NET_LUID;

/* Tunnel sub-type enum (we don't use values, just need the type for the struct) */
typedef UINT32 MY_TUNNEL_TYPE;
typedef UINT32 MY_NDIS_MEDIUM;
typedef UINT32 MY_NDIS_PHYSICAL_MEDIUM;
typedef UINT32 MY_NET_IF_OPER_STATUS;
typedef UINT32 MY_NET_IF_ADMIN_STATUS;
typedef UINT32 MY_NET_IF_MEDIA_CONNECT_STATE;
typedef UINT32 MY_NET_IF_DIRECTION_TYPE;
typedef UINT32 MY_NET_IF_CONNECTION_TYPE;

/* Complete MIB_IF_ROW2 layout as documented in the Windows SDK.
   Fields are in SDK order; we only read a subset but the full layout
   is required so that Table[i] arithmetic in MIB_IF_TABLE2 is correct. */
typedef struct _MY_MIB_IF_ROW2 {
    /* Key */
    MY_NET_LUID  InterfaceLuid;
    NET_IFINDEX  InterfaceIndex;

    /* Identity */
    GUID         InterfaceGuid;
    WCHAR        Alias[IF_MAX_STRING_SIZE + 1];
    WCHAR        Description[IF_MAX_STRING_SIZE + 1];
    ULONG        PhysicalAddressLength;
    BYTE         PhysicalAddress[IF_MAX_PHYS_ADDRESS_LENGTH];
    BYTE         PermanentPhysicalAddress[IF_MAX_PHYS_ADDRESS_LENGTH];

    /* Characteristics */
    ULONG        Mtu;
    IFTYPE       Type;
    MY_TUNNEL_TYPE TunnelType;
    MY_NDIS_MEDIUM MediaType;
    MY_NDIS_PHYSICAL_MEDIUM PhysicalMediumType;
    UINT32       AccessType;
    MY_NET_IF_DIRECTION_TYPE DirectionType;
    struct {
        BOOLEAN HardwareInterface  : 1;
        BOOLEAN FilterInterface    : 1;
        BOOLEAN ConnectorPresent   : 1;
        BOOLEAN NotAuthenticated   : 1;
        BOOLEAN NotMediaConnected  : 1;
        BOOLEAN Paused             : 1;
        BOOLEAN LowPower           : 1;
        BOOLEAN EndPointInterface  : 1;
    } InterfaceAndOperStatusFlags;

    MY_NET_IF_OPER_STATUS OperStatus;
    MY_NET_IF_ADMIN_STATUS AdminStatus;
    MY_NET_IF_MEDIA_CONNECT_STATE MediaConnectState;
    GUID         NetworkGuid;
    MY_NET_IF_CONNECTION_TYPE ConnectionType;

    /* Statistics (64-bit counters) */
    ULONG64      TransmitLinkSpeed;
    ULONG64      ReceiveLinkSpeed;
    ULONG64      InOctets;
    ULONG64      InUcastPkts;
    ULONG64      InNUcastPkts;
    ULONG64      InDiscards;
    ULONG64      InErrors;
    ULONG64      InUnknownProtos;
    ULONG64      InUcastOctets;
    ULONG64      InMulticastOctets;
    ULONG64      InBroadcastOctets;
    ULONG64      OutOctets;
    ULONG64      OutUcastPkts;
    ULONG64      OutNUcastPkts;
    ULONG64      OutDiscards;
    ULONG64      OutErrors;
    ULONG64      OutUcastOctets;
    ULONG64      OutMulticastOctets;
    ULONG64      OutBroadcastOctets;
    ULONG64      OutQLen;
} MY_MIB_IF_ROW2;

typedef struct _MY_MIB_IF_TABLE2 {
    ULONG            NumEntries;
    MY_MIB_IF_ROW2   Table[1];
} MY_MIB_IF_TABLE2;

/* Runtime-loaded function pointers */
typedef DWORD (WINAPI *PFN_GetIfTable2)(MY_MIB_IF_TABLE2 **);
typedef DWORD (WINAPI *PFN_GetIfEntry2)(MY_MIB_IF_ROW2 *);
typedef VOID  (WINAPI *PFN_FreeMibTable)(PVOID);

static PFN_GetIfTable2  g_GetIfTable2  = NULL;
static PFN_GetIfEntry2  g_GetIfEntry2  = NULL;
static PFN_FreeMibTable g_FreeMibTable = NULL;

static int loadVistaApis(void) {
    if (g_GetIfTable2) return 1;
    HMODULE h = GetModuleHandleA("iphlpapi.dll");
    if (!h) h = LoadLibraryA("iphlpapi.dll");
    if (!h) return 0;
    g_GetIfTable2  = (PFN_GetIfTable2)  GetProcAddress(h, "GetIfTable2");
    g_GetIfEntry2  = (PFN_GetIfEntry2)  GetProcAddress(h, "GetIfEntry2");
    g_FreeMibTable = (PFN_FreeMibTable) GetProcAddress(h, "FreeMibTable");
    return (g_GetIfTable2 != NULL && g_FreeMibTable != NULL);
}

/* =======================================================================
 * Utilities
 * ======================================================================= */

static jstring wcharToJString(JNIEnv *env, const wchar_t *wstr) {
    if (!wstr) return (*env)->NewStringUTF(env, "");
    return (*env)->NewString(env, (const jchar *) wstr, (jsize) wcslen(wstr));
}

static wchar_t *jstringToWchar(JNIEnv *env, jstring jstr) {
    if (!jstr) return NULL;
    const jchar *chars = (*env)->GetStringChars(env, jstr, NULL);
    jsize        len   = (*env)->GetStringLength(env, jstr);
    wchar_t     *buf   = (wchar_t *) malloc((len + 1) * sizeof(wchar_t));
    if (buf) {
        memcpy(buf, chars, len * sizeof(jchar));
        buf[len] = L'\0';
    }
    (*env)->ReleaseStringChars(env, jstr, chars);
    return buf;
}

static jstring macToJString(JNIEnv *env, const BYTE *mac, DWORD len) {
    char buf[32] = {0};
    if (len >= 6)
        snprintf(buf, sizeof(buf), "%02X:%02X:%02X:%02X:%02X:%02X",
                 mac[0], mac[1], mac[2], mac[3], mac[4], mac[5]);
    else
        snprintf(buf, sizeof(buf), "00:00:00:00:00:00");
    return (*env)->NewStringUTF(env, buf);
}

/* =======================================================================
 * getAdapters() — returns String[][] { alias, description, mac, type }
 * ======================================================================= */
JNIEXPORT jobjectArray JNICALL
Java_com_monitor_NativeBridge_getAdapters(JNIEnv *env, jobject obj)
{
    jclass emptyStr = (*env)->FindClass(env, "[Ljava/lang/String;");

    if (!loadVistaApis()) {
        return (*env)->NewObjectArray(env, 0, emptyStr, NULL);
    }

    MY_MIB_IF_TABLE2 *pTable = NULL;
    if (g_GetIfTable2(&pTable) != NO_ERROR || !pTable) {
        return (*env)->NewObjectArray(env, 0, emptyStr, NULL);
    }

    jclass   strClass  = (*env)->FindClass(env, "java/lang/String");
    jclass   arrClass  = (*env)->FindClass(env, "[Ljava/lang/String;");
    jsize    count     = (jsize) pTable->NumEntries;
    jobjectArray result = (*env)->NewObjectArray(env, count, arrClass, NULL);

    for (jsize i = 0; i < count; i++) {
        MY_MIB_IF_ROW2 *row = &pTable->Table[i];

        jobjectArray inner = (*env)->NewObjectArray(env, 4, strClass, NULL);

        jstring jname = wcharToJString(env, row->Alias);
        jstring jdesc = wcharToJString(env, row->Description);
        jstring jmac  = macToJString(env, row->PhysicalAddress,
                                     (DWORD) row->PhysicalAddressLength);
        char typeBuf[16];
        snprintf(typeBuf, sizeof(typeBuf), "%d", (int) row->Type);
        jstring jtype = (*env)->NewStringUTF(env, typeBuf);

        (*env)->SetObjectArrayElement(env, inner, 0, jname);
        (*env)->SetObjectArrayElement(env, inner, 1, jdesc);
        (*env)->SetObjectArrayElement(env, inner, 2, jmac);
        (*env)->SetObjectArrayElement(env, inner, 3, jtype);

        (*env)->SetObjectArrayElement(env, result, i, inner);

        (*env)->DeleteLocalRef(env, jname);
        (*env)->DeleteLocalRef(env, jdesc);
        (*env)->DeleteLocalRef(env, jmac);
        (*env)->DeleteLocalRef(env, jtype);
        (*env)->DeleteLocalRef(env, inner);
    }

    g_FreeMibTable(pTable);
    return result;
}

/* =======================================================================
 * getAdapterStats(String adapterName) — returns long[2] { in, out }
 * ======================================================================= */
JNIEXPORT jlongArray JNICALL
Java_com_monitor_NativeBridge_getAdapterStats(JNIEnv *env, jobject obj, jstring jadapterName)
{
    if (!loadVistaApis()) return NULL;

    wchar_t *targetAlias = jstringToWchar(env, jadapterName);
    if (!targetAlias) return NULL;

    MY_MIB_IF_TABLE2 *pTable = NULL;
    if (g_GetIfTable2(&pTable) != NO_ERROR || !pTable) {
        free(targetAlias);
        return NULL;
    }

    jlongArray result = NULL;

    for (ULONG i = 0; i < pTable->NumEntries; i++) {
        MY_MIB_IF_ROW2 *row = &pTable->Table[i];

        if (wcscmp(row->Alias, targetAlias) == 0) {
            jlong buf[2];
            buf[0] = (jlong) row->InOctets;
            buf[1] = (jlong) row->OutOctets;

            result = (*env)->NewLongArray(env, 2);
            if (result)
                (*env)->SetLongArrayRegion(env, result, 0, 2, buf);
            break;
        }
    }

    g_FreeMibTable(pTable);
    free(targetAlias);
    return result;
}