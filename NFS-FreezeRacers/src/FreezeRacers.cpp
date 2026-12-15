#define WIN32_LEAN_AND_MEAN
#include <windows.h>
#include <cstdint>
#include <cstddef>

#include <nfsmw_sdk/nfsmw_sdk.h>
#include <nfsmw_sdk/input.h>

#include <NFSPluginSDK/Game.MW05/MW05.h>
#include <NFSPluginSDK/Game.MW05/Extensions.h>

using namespace NFSPluginSDK::MW05;

namespace {
constexpr std::uint8_t kFreezeFlags =
    static_cast<std::uint8_t>(IVehicle::ForceStopType::ForceStop) |
    static_cast<std::uint8_t>(IVehicle::ForceStopType::InstantStop);
constexpr std::size_t kMaxTracked = 128;

struct TrackedRacer {
    PVehicle* vehicle = nullptr;
    IVehicleAI* ai = nullptr;
    std::uint32_t vehicleKey = 0;
    std::uint8_t flagsAddedByUs = 0;
};

TrackedRacer g_tracked[kMaxTracked]{};
std::size_t g_trackedCount = 0;
bool g_frozen = false;
bool g_xWasDown = false;

TrackedRacer* FindTracked(PVehicle* vehicle, IVehicleAI* ai, std::uint32_t key) {
    for (std::size_t i = 0; i < g_trackedCount; ++i) {
        auto& item = g_tracked[i];
        if (item.vehicle == vehicle) {
            if (item.ai == ai && item.vehicleKey == key)
                return &item;
            item = {};
            item.vehicle = vehicle;
            item.ai = ai;
            item.vehicleKey = key;
            return &item;
        }
    }
    if (g_trackedCount >= kMaxTracked)
        return nullptr;
    auto& item = g_tracked[g_trackedCount++];
    item.vehicle = vehicle;
    item.ai = ai;
    item.vehicleKey = key;
    return &item;
}

bool IsRivalRacer(PVehicle* vehicle, PVehicle* player, IVehicleAI*& aiOut) {
    if (!vehicle || vehicle == player)
        return false;
    aiOut = vehicle->GetAIVehiclePtr();
    if (!aiOut)
        return false;
    return (aiOut | AIVehicleEx::AsAIVehicleRacecar) != nullptr;
}

void ApplyFreezeToRacers() {
    PVehicle* player = PVehicleEx::GetPlayerInstance();
    PVehicleEx::ForEachInstance([&](PVehicle* vehicle) {
        IVehicleAI* ai = nullptr;
        if (!IsRivalRacer(vehicle, player, ai))
            return;
        TrackedRacer* record = FindTracked(vehicle, ai, vehicle->GetVehicleKey());
        if (!record)
            return;
        const auto current = static_cast<std::uint8_t>(vehicle->GetForceStop());
        const std::uint8_t missing = static_cast<std::uint8_t>(kFreezeFlags & ~current);
        if (missing) {
            vehicle->ForceStopOn(static_cast<IVehicle::ForceStopType>(missing));
            record->flagsAddedByUs |= missing;
        }
    });
}

void RestoreRacers() {
    PVehicle* player = PVehicleEx::GetPlayerInstance();
    PVehicleEx::ForEachInstance([&](PVehicle* vehicle) {
        IVehicleAI* ai = nullptr;
        if (!IsRivalRacer(vehicle, player, ai))
            return;
        TrackedRacer* record = FindTracked(vehicle, ai, vehicle->GetVehicleKey());
        if (record && record->flagsAddedByUs) {
            vehicle->ForceStopOff(static_cast<IVehicle::ForceStopType>(record->flagsAddedByUs));
            record->flagsAddedByUs = 0;
        }
    });
    g_trackedCount = 0;
    for (auto& item : g_tracked)
        item = {};
}

void OnGameInputPoll() {
    const bool xDown = (GetAsyncKeyState('X') & 0x8000) != 0;
    if (xDown && !g_xWasDown) {
        g_frozen = !g_frozen;
        if (!g_frozen)
            RestoreRacers();
    }
    g_xWasDown = xDown;
    if (g_frozen)
        ApplyFreezeToRacers();
}
} // namespace

NFSMW_PLUGIN_DECLARE("FreezeRacers", "1.0.0", "Dmitry");

NFSMW_PLUGIN_MAIN() {
    if (!nfsmw::input::on_poll(&OnGameInputPoll))
        return NFSMW_FAIL;
    return NFSMW_OK;
}
