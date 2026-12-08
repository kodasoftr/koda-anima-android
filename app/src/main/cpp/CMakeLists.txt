cmake_minimum_required(VERSION 3.22.1)
project("kodanima_cpp_video" LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_CXX_EXTENSIONS OFF)

add_library(
    kodanima_cpp_video
    SHARED
    cpp_media_video.cpp
    cpp_media_video_jni.cpp
)

target_compile_options(
    kodanima_cpp_video
    PRIVATE
    -O3
    -fno-exceptions
    -fno-rtti
    -Wall
    -Wextra
    -Werror=return-type
)

find_library(log-lib log)

target_link_libraries(
    kodanima_cpp_video
    ${log-lib}
)
