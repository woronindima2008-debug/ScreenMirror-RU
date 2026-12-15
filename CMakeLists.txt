cmake_minimum_required(VERSION 3.16)
project(FreezeRacers LANGUAGES C CXX)

set(NFSMW_SDK_INCLUDE_DIR "${CMAKE_CURRENT_SOURCE_DIR}/sdk/include")
set(NFSMW_SDK_ENTRY_SOURCE "${CMAKE_CURRENT_SOURCE_DIR}/sdk/src/entry.c")
set(NFSMW_SDK_MINHOOK_DIR "${CMAKE_CURRENT_SOURCE_DIR}/sdk/extern/minhook")
set(NFSMW_HOOKS_BACKEND "minhook")

include("${CMAKE_CURRENT_SOURCE_DIR}/sdk/cmake/nfsmw_sdkHelpers.cmake")
nfsmw_add_plugin(FreezeRacers SOURCES FreezeRacers.cpp)
