// FreezeRacers diagnostic build — NFS Most Wanted 2005 v1.3 x86
// X toggles AI race-opponent freezing. Writes FreezeRacers.log beside speed.exe.

#include <windows.h>
#include <cstdint>
#include <atomic>
#include <array>
#include <cstdio>
#include <cstdarg>
#include <cstring>
#include <nfsmw_sdk/nfsmw_sdk.h>
#include <nfsmw_sdk/hotkeys.h>
#include <nfsmw_sdk/input.h>

namespace {
constexpr std::uintptr_t kVehicleListData  = 0x0092CD1Cu;
constexpr std::uintptr_t kVehicleListCount = 0x0092CD24u;
constexpr std::size_t kGetDriverClassSlot = 22;
constexpr std::size_t kForceStopOnSlot = 27;
constexpr std::size_t kForceStopOffSlot = 28;
constexpr std::size_t kGetForceStopSlot = 29;
constexpr std::uint32_t kDriverClassRacer = 3;
constexpr std::uint8_t kForceStopMask = 3u; // ForceStop | InstantStop
constexpr std::uint32_t kMaxVehicles = 256;

using GetDriverClassFn = std::uint32_t (NFSMW_THISCALL *)(void*);
using ForceStopFn = void (NFSMW_THISCALL *)(void*, char);
using GetForceStopFn = char (NFSMW_THISCALL *)(void*);

std::atomic<unsigned> g_pendingToggles{0};
bool g_frozen = false;
struct ChangedVehicle { void* pointer = nullptr; std::uint8_t ownedBits = 0; };
std::array<ChangedVehicle, kMaxVehicles> g_changedVehicles{};
std::uint32_t g_changedCount = 0;
std::uint32_t g_frameCount = 0;
std::uint32_t g_lastRacerCount = 0;
bool g_loggedFirstFrame = false;
char g_logPath[MAX_PATH]{};

void Log(const char* fmt, ...) noexcept {
    char message[512]{};
    va_list args;
    va_start(args, fmt);
    _vsnprintf_s(message, sizeof(message), _TRUNCATE, fmt, args);
    va_end(args);
    OutputDebugStringA(message);
    OutputDebugStringA("\n");
    if (g_logPath[0]) {
        FILE* f = nullptr;
        if (fopen_s(&f, g_logPath, "a") == 0 && f) {
            std::fprintf(f, "%s\n", message);
            std::fclose(f);
        }
    }
}

void InitLogPath() noexcept {
    char exe[MAX_PATH]{};
    GetModuleFileNameA(nullptr, exe, MAX_PATH);
    char* slash = std::strrchr(exe, '\\');
    if (!slash) slash = std::strrchr(exe, '/');
    if (slash) *(slash + 1) = '\0';
    strcpy_s(g_logPath, exe);
    strcat_s(g_logPath, "FreezeRacers.log");
    Log("================================================");
    Log("[FreezeRacers] Diagnostic plugin starting");
    Log("[FreezeRacers] Executable: %s", exe);
    Log("[FreezeRacers] Log file: %s", g_logPath);
}

bool Readable(const void* p, std::size_t size) noexcept {
    MEMORY_BASIC_INFORMATION mbi{};
    if (!p || !VirtualQuery(p, &mbi, sizeof(mbi))) return false;
    if (mbi.State != MEM_COMMIT || (mbi.Protect & (PAGE_NOACCESS | PAGE_GUARD))) return false;
    const auto begin = reinterpret_cast<std::uintptr_t>(p);
    const auto end = begin + size;
    const auto regionEnd = reinterpret_cast<std::uintptr_t>(mbi.BaseAddress) + mbi.RegionSize;
    return end >= begin && end <= regionEnd;
}

bool GetVehicleList(void*** outVehicles, std::uint32_t* outCount) noexcept {
    auto countPtr = reinterpret_cast<const std::uint32_t*>(kVehicleListCount);
    auto listPtr = reinterpret_cast<void***>(kVehicleListData);
    if (!Readable(countPtr, sizeof(*countPtr)) || !Readable(listPtr, sizeof(*listPtr))) {
        Log("[FreezeRacers] Vehicle globals are not readable at expected addresses");
        return false;
    }
    const auto count = *countPtr;
    auto vehicles = *listPtr;
    if (!count || count > kMaxVehicles || !vehicles ||
        !Readable(vehicles, sizeof(void*) * count)) {
        Log("[FreezeRacers] Vehicle list invalid: count=%u list=%p", count, vehicles);
        return false;
    }
    *outVehicles = vehicles;
    *outCount = count;
    return true;
}

bool IsListed(void* target, void** vehicles, std::uint32_t count) noexcept {
    for (std::uint32_t i = 0; i < count; ++i)
        if (vehicles[i] == target) return true;
    return false;
}

void FreezeRacers() noexcept {
    void** vehicles = nullptr;
    std::uint32_t count = 0;
    if (!GetVehicleList(&vehicles, &count)) return;

    std::uint32_t racerCount = 0;
    std::uint32_t stoppedNow = 0;
    for (std::uint32_t i = 0; i < count; ++i) {
        void* car = vehicles[i];
        if (!car || !Readable(car, sizeof(void*))) continue;
        void** vt = *reinterpret_cast<void***>(car);
        if (!Readable(vt, sizeof(void*) * (kGetForceStopSlot + 1))) continue;

        auto driverClass = reinterpret_cast<GetDriverClassFn>(vt[kGetDriverClassSlot]);
        auto getStop = reinterpret_cast<GetForceStopFn>(vt[kGetForceStopSlot]);
        auto stopOn = reinterpret_cast<ForceStopFn>(vt[kForceStopOnSlot]);
        if (!driverClass || !getStop || !stopOn) continue;
        const auto cls = driverClass(car);
        if (cls != kDriverClassRacer) continue;
        ++racerCount;

        bool tracked = false;
        for (std::uint32_t j = 0; j < g_changedCount; ++j)
            if (g_changedVehicles[j].pointer == car) { tracked = true; break; }
        if (tracked) continue;

        const auto currentBits = static_cast<std::uint8_t>(getStop(car));
        const auto missingBits = static_cast<std::uint8_t>(kForceStopMask & ~currentBits);
        if (!missingBits) continue;

        stopOn(car, static_cast<char>(missingBits));
        if (g_changedCount < kMaxVehicles) {
            g_changedVehicles[g_changedCount++] = {car, missingBits};
            ++stoppedNow;
        }
    }
    if (racerCount != g_lastRacerCount || stoppedNow) {
        Log("[FreezeRacers] Frame scan: vehicles=%u racers=%u newly_frozen=%u tracked=%u",
            count, racerCount, stoppedNow, g_changedCount);
        g_lastRacerCount = racerCount;
    }
}

void ReleaseRacers() noexcept {
    void** vehicles = nullptr;
    std::uint32_t count = 0;
    const bool listOk = GetVehicleList(&vehicles, &count);
    std::uint32_t released = 0;
    for (std::uint32_t i = 0; i < g_changedCount; ++i) {
        void* car = g_changedVehicles[i].pointer;
        const auto ownedBits = g_changedVehicles[i].ownedBits;
        if (!car || !ownedBits || !listOk || !IsListed(car, vehicles, count) ||
            !Readable(car, sizeof(void*))) continue;
        void** vt = *reinterpret_cast<void***>(car);
        if (!Readable(vt, sizeof(void*) * (kGetForceStopSlot + 1))) continue;
        auto getStop = reinterpret_cast<GetForceStopFn>(vt[kGetForceStopSlot]);
        auto stopOff = reinterpret_cast<ForceStopFn>(vt[kForceStopOffSlot]);
        if (getStop && stopOff) {
            const auto stillOwned = static_cast<std::uint8_t>(getStop(car)) & ownedBits;
            if (stillOwned) stopOff(car, static_cast<char>(stillOwned));
            ++released;
        }
    }
    g_changedVehicles.fill({});
    g_changedCount = 0;
    Log("[FreezeRacers] Release pass: released=%u", released);
}

void OnGameFrame() noexcept {
    ++g_frameCount;
    if (!g_loggedFirstFrame) {
        g_loggedFirstFrame = true;
        Log("[FreezeRacers] Game-frame callback is running");
    }
    const unsigned toggles = g_pendingToggles.exchange(0, std::memory_order_acq_rel);
    if (toggles & 1u) {
        g_frozen = !g_frozen;
        Log("[FreezeRacers] X received by frame callback; freeze=%s",
            g_frozen ? "ON" : "OFF");
        if (g_frozen) {
            g_changedCount = 0;
            g_lastRacerCount = 0;
        } else {
            ReleaseRacers();
        }
    }
    if (g_frozen) FreezeRacers();
    if ((g_frameCount % 900u) == 0u)
        Log("[FreezeRacers] Heartbeat: frames=%u frozen=%s", g_frameCount, g_frozen ? "yes" : "no");
}
} // namespace

NFSMW_PLUGIN_DECLARE("Freeze Racers X Diagnostic", "1.2.0", "local")

NFSMW_PLUGIN_MAIN() {
    InitLogPath();
    if (!nfsmw_hotkey_register('X', [](void*) {
        Log("[FreezeRacers] X key event detected by hotkey handler");
        g_pendingToggles.fetch_add(1, std::memory_order_release);
    }, nullptr)) {
        Log("[FreezeRacers] ERROR: hotkey registration failed");
        return NFSMW_FAIL;
    }
    nfsmw_hotkeys_start();
    Log("[FreezeRacers] Hotkey registered; registering frame callback");
    if (!nfsmw::input::on_poll(&OnGameFrame)) {
        Log("[FreezeRacers] ERROR: frame callback registration failed");
        return NFSMW_FAIL;
    }
    Log("[FreezeRacers] INIT OK. Press X during a race. Stop mask=0x%02X (ForceStop|InstantStop)", kForceStopMask);
    return NFSMW_OK;
}
