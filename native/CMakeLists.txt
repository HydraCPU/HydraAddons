cmake_minimum_required(VERSION 3.20)
project(hydraaddons_native LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

if(NOT DEFINED ENV{VULKAN_SDK} AND DEFINED VULKAN_SDK)
	set(ENV{VULKAN_SDK} "${VULKAN_SDK}")
endif()

find_package(Vulkan REQUIRED)
find_package(JNI REQUIRED)

set(IMGUI_DIR "${CMAKE_CURRENT_SOURCE_DIR}/third_party/imgui")

add_library(hydraaddons_native SHARED
	src/jni_bridge.cpp
	src/renderer.cpp
	src/ui.cpp
	"${IMGUI_DIR}/imgui.cpp"
	"${IMGUI_DIR}/imgui_draw.cpp"
	"${IMGUI_DIR}/imgui_tables.cpp"
	"${IMGUI_DIR}/imgui_widgets.cpp"
	"${IMGUI_DIR}/backends/imgui_impl_vulkan.cpp"
	"${IMGUI_DIR}/backends/imgui_impl_opengl3.cpp"
)

target_compile_definitions(hydraaddons_native PRIVATE
	NOMINMAX
	WIN32_LEAN_AND_MEAN
	UNICODE
	_UNICODE
)

target_include_directories(hydraaddons_native PRIVATE
	"${CMAKE_CURRENT_SOURCE_DIR}/src"
	"${IMGUI_DIR}"
	"${IMGUI_DIR}/backends"
	"${CMAKE_CURRENT_SOURCE_DIR}/third_party/json"
	${JNI_INCLUDE_DIRS}
)

target_compile_options(hydraaddons_native PRIVATE
	$<$<CXX_COMPILER_ID:MSVC>:/utf-8 /W3 /permissive->
)

target_link_libraries(hydraaddons_native PRIVATE
	Vulkan::Vulkan
	opengl32
	${JNI_LIBRARIES}
)

set_target_properties(hydraaddons_native PROPERTIES
	RUNTIME_OUTPUT_DIRECTORY "${CMAKE_BINARY_DIR}/bin"
	RUNTIME_OUTPUT_DIRECTORY_DEBUG "${CMAKE_BINARY_DIR}/bin"
	RUNTIME_OUTPUT_DIRECTORY_RELEASE "${CMAKE_BINARY_DIR}/bin"
	PREFIX ""
)
