cmake_minimum_required(VERSION 3.22)
project(artlame C)
include(FetchContent)
FetchContent_Declare(lame
    URL https://downloads.sourceforge.net/project/lame/lame/3.100/lame-3.100.tar.gz
    URL_HASH SHA256=ddfe36cab873794038ae2c1210557ad34857a4b6bdc515785d1da9e175b1da1e)
FetchContent_MakeAvailable(lame)
file(GLOB LAME_SOURCES ${lame_SOURCE_DIR}/libmp3lame/*.c)
add_library(artlame SHARED lame_jni.c ${LAME_SOURCES})
target_include_directories(artlame PRIVATE ${lame_SOURCE_DIR}/include ${lame_SOURCE_DIR}/libmp3lame)
target_compile_definitions(artlame PRIVATE STDC_HEADERS HAVE_STDINT_H ieee754_float32_t=float)
target_compile_options(artlame PRIVATE -O2 -w)
