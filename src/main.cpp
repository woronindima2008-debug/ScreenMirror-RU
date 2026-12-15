// FreezeRacers — Need for Speed: Most Wanted (2005), retail 1.3, x86
// X toggles AI race-opponent freezing. Player, traffic and police are excluded.
// Build with https://github.com/s-b-repo/nfsmw-2005-sdk

#include <cstdint>
#include <atomic>
#include <array>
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
constexpr std::uint8_t kForceStopFlag = 1u;
constexpr std::uint32_t kMaxVehicles = 256;

using GetDriverClassFn = std::uint32_t (NFSMW_THISCALL *)(void*);
using ForceStopFn = void (NFSMW_THISCALL *)(void*, std::uint8_t);
using GetForceStopFn = std::uint8_t (NFSMW_THISCALL *)(void*);

std::atomic<unsigned> g_pendingToggles{0};
bool g_frozen = false;
std::array<void*, kMaxVehicles> g_changedVehicles{};
std::uint32_t g_changedCount = 0;

bool GetVehicleList(void*** outVehicles, std::uint32_t* outCount) noexcept {
    const auto count = *reinterpret_cast<volatile const std::uint32_t*>(kVehicleListCount);
    if (!count || count > kMaxVehicles) return false;
    auto vehicles = *reinterpret_cast<void***>(kVehicleListData);
    if (!vehicles) return false;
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

    for (std::uint32_t i = 0; i < count; ++i) {
        void* car = vehicles[i];
        if (!car) continue;
        void** vt = *reinterpret_cast<void***>(car);
        if (!vt) continue;

        auto driverClass = reinterpret_cast<GetDriverClassFn>(vt[kGetDriverClassSlot]);
        auto getStop = reinterpret_cast<GetForceStopFn>(vt[kGetForceStopSlot]);
        auto stopOn = reinterpret_cast<ForceStopFn>(vt[kForceStopOnSlot]);
        if (!driverClass || !getStop || !stopOn) continue;
        if (driverClass(car) != kDriverClassRacer) continue;

        bool tracked = false;
        for (std::uint32_t j = 0; j < g_changedCount; ++j)
            if (g_changedVehicles[j] == car) { tracked = true; break; }
        if (tracked || (getStop(car) & kForceStopFlag)) continue;

        stopOn(car, kForceStopFlag);
        if (g_changedCount < kMaxVehicles)
            g_changedVehicles[g_changedCount++] = car;
    }
}

void ReleaseRacers() noexcept {
    void** vehicles = nullptr;
    std::uint32_t count = 0;
    const bool listOk = GetVehicleList(&vehicles, &count);

    for (std::uint32_t i = 0; i < g_changedCount; ++i) {
        void* car = g_changedVehicles[i];
        if (!car || !listOk || !IsListed(car, vehicles, count)) continue;
        void** vt = *reinterpret_cast<void***>(car);
        if (!vt) continue;
        auto getStop = reinterpret_cast<GetForceStopFn>(vt[kGetForceStopSlot]);
        auto stopOff = reinterpret_cast<ForceStopFn>(vt[kForceStopOffSlot]);
        if (getStop && stopOff && (getStop(car) & kForceStopFlag))
            stopOff(car, kForceStopFlag);
    }
    g_changedVehicles.fill(nullptr);
    g_changedCount = 0;
}

void OnGameFrame() noexcept {
    const unsigned toggles = g_pendingToggles.exchange(0, std::memory_order_acq_rel);
    if (toggles & 1u) {
        g_frozen = !g_frozen;
        if (g_frozen) {
            g_changedCount = 0;
            OutputDebugStringA("[FreezeRacers] Freeze enabled\\n");
        } else {
            ReleaseRacers();
            OutputDebugStringA("[FreezeRacers] Freeze disabled\\n");
        }
    }
    if (g_frozen) FreezeRacers();
}
} // namespace

NFSMW_PLUGIN_DECLARE("Freeze Racers X", "1.1.0", "local")

NFSMW_PLUGIN_MAIN() {
    // Character code is the correct Win32 virtual-key value for X; VK_X is undefined.
    if (!nfsmw_hotkey_register('X', [](void*) {
        g_pendingToggles.fetch_add(1, std::memory_order_release);
    }, nullptr)) {
        OutputDebugStringA("[FreezeRacers] Hotkey registration failed\\n");
        return NFSMW_FAIL;
    }
    nfsmw_hotkeys_start();

    if (!nfsmw::input::on_poll(&OnGameFrame)) {
        OutputDebugStringA("[FreezeRacers] Frame hook installation failed\\n");
        return NFSMW_FAIL;
    }
    OutputDebugStringA("[FreezeRacers] Loaded; press X to toggle\\n");
    return NFSMW_OK;
}
