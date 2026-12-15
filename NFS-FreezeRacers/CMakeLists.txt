cmake_minimum_required(VERSION 3.16)
project(FreezeRacers LANGUAGES C CXX)

include(FetchContent)

set(NFSMW_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(NFSMW_HOOKS_BACKEND "minhook" CACHE STRING "" FORCE)

FetchContent_Declare(
    nfsmw_sdk
    GIT_REPOSITORY https://github.com/s-b-repo/nfsmw-2005-sdk.git
    GIT_TAG main
)
FetchContent_MakeAvailable(nfsmw_sdk)

FetchContent_Declare(
    nfspluginsdk
    GIT_REPOSITORY https://github.com/berkayylmao/NFSPluginSDK.git
    GIT_TAG master
)
FetchContent_GetProperties(nfspluginsdk)
if(NOT nfspluginsdk_POPULATED)
    FetchContent_Populate(nfspluginsdk)
endif()

# Explicit paths are needed because the helper is invoked from this project.
set(NFSMW_SDK_INCLUDE_DIR "${nfsmw_sdk_SOURCE_DIR}/include")
set(NFSMW_SDK_ENTRY_SOURCE "${nfsmw_sdk_SOURCE_DIR}/src/entry.c")
set(NFSMW_SDK_MINHOOK_DIR "${nfsmw_sdk_SOURCE_DIR}/extern/minhook")

nfsmw_add_plugin(FreezeRacers SOURCES src/FreezeRacers.cpp)
target_include_directories(FreezeRacers PRIVATE
    "${nfspluginsdk_SOURCE_DIR}"
    "${NFSMW_SDK_MINHOOK_DIR}/include"
)
# The SDK helper's MinHook source list is scoped to its own CMake directory
# when called through FetchContent. Add the vendored x86 backend explicitly.
target_sources(FreezeRacers PRIVATE
    "${NFSMW_SDK_MINHOOK_DIR}/src/buffer.c"
    "${NFSMW_SDK_MINHOOK_DIR}/src/hook.c"
    "${NFSMW_SDK_MINHOOK_DIR}/src/trampoline.c"
    "${NFSMW_SDK_MINHOOK_DIR}/src/hde/hde32.c"
)
target_link_libraries(FreezeRacers PRIVATE nfsmw_sdk user32)
set_target_properties(FreezeRacers PROPERTIES
    CXX_STANDARD 20
    CXX_STANDARD_REQUIRED ON
)
