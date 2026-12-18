cmake_minimum_required(VERSION 3.22.1)
project(slayt CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# llama.cpp: yalnız çekirdek kütüphane. Araç, sunucu, örnek, test yok.
# Sadece CPU arka ucu derlenir (Adım 0-1).
set(LLAMA_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TOOLS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_SERVER OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_APP OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_COMMON OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_UI OFF CACHE BOOL "" FORCE)
set(LLAMA_OPENSSL OFF CACHE BOOL "" FORCE)
set(LLAMA_SUBPROCESS OFF CACHE BOOL "" FORCE)
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)

set(GGML_NATIVE OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP OFF CACHE BOOL "" FORCE)
set(GGML_LLAMAFILE OFF CACHE BOOL "" FORCE)
set(GGML_BACKEND_DL OFF CACHE BOOL "" FORCE)

# Yerel kopya ile çevrimdışı derleme: LLAMA_CPP_SOURCE_DIR ortam değişkeni.
# Yoksa llama.cpp v1.2.0 GitHub'dan indirilir.
if(DEFINED ENV{LLAMA_CPP_SOURCE_DIR} AND NOT "$ENV{LLAMA_CPP_SOURCE_DIR}" STREQUAL "")
    message(STATUS "llama.cpp yerel kaynaktan: $ENV{LLAMA_CPP_SOURCE_DIR}")
    add_subdirectory("$ENV{LLAMA_CPP_SOURCE_DIR}" "${CMAKE_BINARY_DIR}/llama.cpp" EXCLUDE_FROM_ALL)
    set(LLAMA_SRC "$ENV{LLAMA_CPP_SOURCE_DIR}")
else()
    include(FetchContent)
    FetchContent_Declare(llama_cpp
        GIT_REPOSITORY https://github.com/ggml-org/llama.cpp.git
        GIT_TAG v1.2.0
        GIT_SHALLOW TRUE)
    FetchContent_MakeAvailable(llama_cpp)
    set(LLAMA_SRC "${llama_cpp_SOURCE_DIR}")
endif()

# Adım 1: llama.cpp'nin JSON şema -> GBNF dönüştürücüsü kullanılır.
# Tüm "common" kütüphanesini derlemek yerine yalnız gerekli üç kaynak eklenir.
add_library(slayt SHARED
    slayt_jni.cpp
    common_glue.cpp
    "${LLAMA_SRC}/common/json.cpp"
    "${LLAMA_SRC}/common/json-schema.cpp"
    "${LLAMA_SRC}/common/json-schema-to-grammar.cpp"
    "${LLAMA_SRC}/common/trie.cpp"
    "${LLAMA_SRC}/common/unicode.cpp")
target_include_directories(slayt PRIVATE
    "${LLAMA_SRC}/common"
    "${LLAMA_SRC}/vendor"
    "${LLAMA_SRC}/include"
    "${LLAMA_SRC}/ggml/include")
target_link_libraries(slayt PRIVATE llama android log)
