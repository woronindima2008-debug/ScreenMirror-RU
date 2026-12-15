// FreezeRacers — Need for Speed: Most Wanted (2005), retail 1.3, x86
// Press X to freeze AI race opponents; press X again to release them.
// Traffic, cops and the player's Human vehicle are deliberately excluded.
// Build as a 32-bit ASI with the nfsmw-2005-sdk.

#include <cstdint>
#include <atomic>

#include <nfsmw_sdk/nfsmw_sdk.h>
#include <nfsmw_sdk/hotkeys.h>
#include <nfsmw_sdk/input.h>

namespace {
constexpr std::uintptr_t kVehicleListData  = 0x0092CD1Cu;
constexpr std::uintptr_t kVehicleListCount = 0x0092CD24u;
constexpr std::size_t kGetDriverClassSlot = 22;
constexpr std::size_t kForceStopOnSlot    = 27;
constexpr std::size_t kForceStopOffSlot   = 28;
constexpr std::size_t kGetForceStopSlot   = 29;
constexpr std::uint32_t kDriverClassRacer = 3;
constexpr std::uint8_t kForceStopFlag = 1u << 0;
constexpr std::uint32_t kMaxVehicles = 256;

std::atomic<unsigned> g_pendingToggles{0};
bool g_frozen = false;

using GetDriverClassFn = std::uint32_t (NFSMW_THISCALL *)(void*);
using ForceStopFn = void (NFSMW_THISCALL *)(void*, std::uint8_t);
using GetForceStopFn = std::uint8_t (NFSMW_THISCALL *)(void*);

void SetRacersFrozen(bool freeze) noexcept {
    const auto count = *reinterpret_cast<volatile const std::uint32_t*>(kVehicleListCount);
    if (count == 0 || count > kMaxVehicles) return;
    void** vehicles = *reinterpret_cast<void***>(kVehicleListData);
    if (!vehicles) return;

    for (std::uint32_t i = 0; i < count; ++i) {
        void* vehicle = vehicles[i];
        if (!vehicle) continue;
        void** vtable = *reinterpret_cast<void***>(vehicle);
        if (!vtable) continue;

        const auto getDriverClass = reinterpret_cast<GetDriverClassFn>(vtable[kGetDriverClassSlot]);
        if (!getDriverClass || getDriverClass(vehicle) != kDriverClassRacer)
            continue;

        const auto getForceStop = reinterpret_cast<GetForceStopFn>(vtable[kGetForceStopSlot]);
        const auto forceStopOn = reinterpret_cast<ForceStopFn>(vtable[kForceStopOnSlot]);
        const auto forceStopOff = reinterpret_cast<ForceStopFn>(vtable[kForceStopOffSlot]);
        if (!getForceStop || !forceStopOn || !forceStopOff) continue;

        const bool stopped = (getForceStop(vehicle) & kForceStopFlag) != 0;
        if (freeze && !stopped) forceStopOn(vehicle, kForceStopFlag);
        else if (!freeze && stopped) forceStopOff(vehicle, kForceStopFlag);
    }
}

void OnGameFrame() noexcept {
    const unsigned toggles = g_pendingToggles.exchange(0, std::memory_order_acq_rel);
    if (toggles & 1u) g_frozen = !g_frozen;
    SetRacersFrozen(g_frozen);
}
}

NFSMW_PLUGIN_DECLARE("Freeze Racers X", "1.0.0", "local")

NFSMW_PLUGIN_MAIN() {
    nfsmw_hotkey_register(VK_X, [](void*) {
        g_pendingToggles.fetch_add(1, std::memory_order_release);
    }, nullptr);
    nfsmw_hotkeys_start();

    if (!nfsmw::input::on_poll(&OnGameFrame))
        return NFSMW_FAIL;

    OutputDebugStringA("[FreezeRacers] Loaded. Press X to freeze/release AI racers.\\n");
    return NFSMW_OK;
}
