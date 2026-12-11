cmake_minimum_required(VERSION 3.22.1)

project("neuroshield_ai" LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

add_library(neuroshield_ai SHARED
    neuroshield_ai_jni.cpp
    neuroshield_ai_jni.h
)

if(${ANDROID_ABI} STREQUAL "armeabi-v7a")
    target_compile_options(neuroshield_ai PRIVATE -mfpu=neon)
endif()


target_compile_options(neuroshield_ai PRIVATE
    -O3
    -flto
    -fstack-protector-strong
    -D_FORTIFY_SOURCE=2
    -Wformat
    -Wformat-security
    -fvisibility=hidden
    -fno-exceptions
    -fno-rtti
    -Wall
    -Wextra
)

target_link_options(neuroshield_ai PRIVATE
    -Wl,-z,relro,-z,now
    -flto
)

find_library(log-lib log)
find_library(jnigraphics-lib jnigraphics)
find_library(android-lib android)

target_link_libraries(neuroshield_ai
    ${log-lib}
    ${jnigraphics-lib}
    ${android-lib}
)
