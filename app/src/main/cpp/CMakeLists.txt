# Biblioteca nativa de PintaCast: núcleo compartido (transmisor) + puente JNI.
cmake_minimum_required(VERSION 3.22.1)
project(pintacast CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
add_compile_options(-Wall -Wextra)

if(NOT VTV_CORE_DIR OR NOT EXISTS "${VTV_CORE_DIR}/CMakeLists.txt")
    message(FATAL_ERROR "No se encuentra el núcleo en '${VTV_CORE_DIR}'. Revise vtvCoreDir en gradle.properties.")
endif()

add_subdirectory(${VTV_CORE_DIR} ${CMAKE_CURRENT_BINARY_DIR}/vtvcore)

add_library(pintacast SHARED jni_sender.cpp)
target_link_libraries(pintacast PRIVATE vtvsender vtvcore android log)
