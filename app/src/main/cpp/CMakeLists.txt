cmake_minimum_required(VERSION 3.22.1)
project(rainmusic_audio)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# Oboe 由 AAR 内的 prefab 提供（com.google.oboe:oboe），
# 它同时封装 AAudio 与 OpenSL ES 两套 NDK 音频后端。
find_package(oboe REQUIRED CONFIG)

add_library(rainmusic_audio SHARED
        oboe_sink.cpp)

target_link_libraries(rainmusic_audio
        oboe::oboe
        android
        log)
