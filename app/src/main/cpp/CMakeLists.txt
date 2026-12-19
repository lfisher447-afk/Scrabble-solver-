cmake_minimum_required(VERSION 3.22.1)
project(tilefinder_scanner LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_CXX_EXTENSIONS OFF)

add_library(
    tilefinder_scanner
    SHARED
    native_board_scanner.cpp
    jni_bridge.cpp
)

target_compile_options(
    tilefinder_scanner
    PRIVATE
    -O3
    -Wall
    -Wextra
    -Wno-unused-parameter
    -fvisibility=hidden
)

find_library(log-lib log)
find_library(jnigraphics-lib jnigraphics)
find_library(android-lib android)

target_link_libraries(
    tilefinder_scanner
    ${log-lib}
    ${jnigraphics-lib}
    ${android-lib}
)
