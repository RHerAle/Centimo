cmake_minimum_required(VERSION 3.22)
project(centimo_native LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

if(NOT DEFINED LLAMA_SRC_DIR)
    set(LLAMA_SRC_DIR "/home/bcn/AppFactura/llama.cpp-src")
endif()

# Configurar llama.cpp como librería estática liviana con ARM KleidiAI + Repack + OpenMP off (usa threads ggml)
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_COMMON OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TOOLS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_SERVER OFF CACHE BOOL "" FORCE)
set(LLAMA_CURL OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP OFF CACHE BOOL "" FORCE)
set(GGML_NATIVE OFF CACHE BOOL "" FORCE)
set(GGML_CPU_KLEIDIAI ON CACHE BOOL "" FORCE)
set(GGML_CPU_REPACK ON CACHE BOOL "" FORCE)
set(GGML_LLAMAFILE OFF CACHE BOOL "" FORCE)
option(CENTIMO_ENABLE_VULKAN "Enable llama.cpp Vulkan GPU backend" ON)
set(GGML_VULKAN ${CENTIMO_ENABLE_VULKAN} CACHE BOOL "" FORCE)
set(GGML_BACKEND_DL OFF CACHE BOOL "" FORCE)

add_subdirectory("${LLAMA_SRC_DIR}" "${CMAKE_BINARY_DIR}/llama_build" EXCLUDE_FROM_ALL)

add_library(centimo_native SHARED
    centimo_llama_jni.cpp
    paddle_native_jni.cpp
)

target_include_directories(centimo_native PRIVATE
    "${LLAMA_SRC_DIR}/include"
    "${LLAMA_SRC_DIR}/ggml/include"
)

target_compile_definitions(centimo_native PRIVATE
    $<$<BOOL:${GGML_CPU_KLEIDIAI}>:GGML_USE_CPU_KLEIDIAI>
    $<$<BOOL:${GGML_CPU_REPACK}>:GGML_USE_CPU_REPACK>
    $<$<BOOL:${GGML_VULKAN}>:GGML_USE_VULKAN>
)

target_compile_options(centimo_native PRIVATE
    -O3
    -fno-exceptions
    -fno-rtti
    -fvisibility=hidden
    -Wno-deprecated-declarations
)

target_link_libraries(centimo_native PRIVATE
    llama
    ggml
    ggml-cpu
    ggml-base
    $<$<BOOL:${GGML_VULKAN}>:ggml-vulkan>
    log
    android
)
