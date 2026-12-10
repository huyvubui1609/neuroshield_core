cmake_minimum_required(VERSION 3.22.1)

project("neuroshield_security" LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

add_library(neuroshield_security SHARED
    neuroshield_security_jni.cpp
)

target_compile_options(neuroshield_security PRIVATE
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

target_link_options(neuroshield_security PRIVATE
    -Wl,-z,relro,-z,now
    -flto
)

find_library(log-lib log)

target_link_libraries(neuroshield_security
    ${log-lib}
    dl
)
