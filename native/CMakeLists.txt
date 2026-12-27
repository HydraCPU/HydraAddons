cmake_minimum_required(VERSION 3.20)
project(hydraaddons_native LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

if(NOT DEFINED ENV{VULKAN_SDK} AND DEFINED VULKAN_SDK)
	set(ENV{VULKAN_SDK} "${VULKAN_SDK}")
endif()

find_path(HYDRA_VULKAN_HEADERS vulkan/vulkan.h
	HINTS "$ENV{VULKAN_SDK}" PATH_SUFFIXES include Include REQUIRED)
find_package(JNI REQUIRED)
find_package(OpenGL REQUIRED)

set(IMGUI_DIR "${CMAKE_CURRENT_SOURCE_DIR}/third_party/imgui")

add_library(hydraaddons_native SHARED
	src/jni_bridge.cpp
	src/renderer.cpp
	src/gl_backend.cpp
	src/vulkan_backend.cpp
	src/vulkan_loader.cpp
	src/ui.cpp
	src/ui_schema.cpp
	src/hud_panel.cpp
	src/hud_dungeon_map.cpp
	src/ui_search.cpp
	src/ui_draw.cpp
	src/ui_modules.cpp
	src/ui_configs.cpp
	src/ui_panel.cpp
	src/ui_widgets.cpp
	src/ui_color.cpp
	"${IMGUI_DIR}/imgui.cpp"
	"${IMGUI_DIR}/imgui_draw.cpp"
	"${IMGUI_DIR}/imgui_tables.cpp"
	"${IMGUI_DIR}/imgui_widgets.cpp"
	"${IMGUI_DIR}/backends/imgui_impl_vulkan.cpp"
	"${IMGUI_DIR}/backends/imgui_impl_opengl3.cpp"
)

target_compile_definitions(hydraaddons_native PRIVATE VK_NO_PROTOTYPES)

if(WIN32)
	target_compile_definitions(hydraaddons_native PRIVATE NOMINMAX WIN32_LEAN_AND_MEAN UNICODE _UNICODE)
else()
	target_compile_definitions(hydraaddons_native PRIVATE GL_GLEXT_PROTOTYPES)
endif()

target_include_directories(hydraaddons_native PRIVATE
	"${CMAKE_CURRENT_SOURCE_DIR}/src"
	"${IMGUI_DIR}"
	"${IMGUI_DIR}/backends"
	"${CMAKE_CURRENT_SOURCE_DIR}/third_party/json"
	${JNI_INCLUDE_DIRS}
	${HYDRA_VULKAN_HEADERS}
)

target_compile_options(hydraaddons_native PRIVATE
	$<$<CXX_COMPILER_ID:MSVC>:/utf-8 /W3 /permissive->
	$<$<NOT:$<CXX_COMPILER_ID:MSVC>>:-Wall -Wextra>
)

target_link_libraries(hydraaddons_native PRIVATE
	OpenGL::GL
	${CMAKE_DL_LIBS}
)

if(NOT WIN32)
	target_link_options(hydraaddons_native PRIVATE -Wl,-z,relro -Wl,-z,now -Wl,--exclude-libs,ALL)
endif()

set_target_properties(hydraaddons_native PROPERTIES
	RUNTIME_OUTPUT_DIRECTORY "${CMAKE_BINARY_DIR}/bin"
	RUNTIME_OUTPUT_DIRECTORY_DEBUG "${CMAKE_BINARY_DIR}/bin"
	RUNTIME_OUTPUT_DIRECTORY_RELEASE "${CMAKE_BINARY_DIR}/bin"
	LIBRARY_OUTPUT_DIRECTORY "${CMAKE_BINARY_DIR}/bin"
	LIBRARY_OUTPUT_DIRECTORY_DEBUG "${CMAKE_BINARY_DIR}/bin"
	LIBRARY_OUTPUT_DIRECTORY_RELEASE "${CMAKE_BINARY_DIR}/bin"
	CXX_VISIBILITY_PRESET hidden
	VISIBILITY_INLINES_HIDDEN YES
)
