#include "vulkan_loader.h"

#include <cstdio>

#ifdef _WIN32
#include <windows.h>
#else
#include <dlfcn.h>
#endif

namespace hydra {

VulkanLoader::~VulkanLoader() {
	if (!library) return;
#ifdef _WIN32
	FreeLibrary(static_cast<HMODULE>(library));
#else
	dlclose(library);
#endif
}

bool VulkanLoader::load(VkInstance activeInstance, VkDevice activeDevice) {
	if (!activeInstance || !activeDevice) return false;
	if (!library) {
#ifdef _WIN32
		library = LoadLibraryExW(L"vulkan-1.dll", nullptr, LOAD_LIBRARY_SEARCH_SYSTEM32);
#else
		library = dlopen("libvulkan.so.1", RTLD_LOCAL | RTLD_NOW);
#endif
	}
	if (!library) {
		std::fprintf(stderr, "[hydra] Vulkan loader unavailable\n");
		return false;
	}
#ifdef _WIN32
	getInstanceProcAddr = reinterpret_cast<PFN_vkGetInstanceProcAddr>(
		GetProcAddress(static_cast<HMODULE>(library), "vkGetInstanceProcAddr"));
#else
	getInstanceProcAddr = reinterpret_cast<PFN_vkGetInstanceProcAddr>(dlsym(library, "vkGetInstanceProcAddr"));
#endif
	if (!getInstanceProcAddr) return false;
	instance = activeInstance;
	device = activeDevice;
	getDeviceProcAddr = reinterpret_cast<PFN_vkGetDeviceProcAddr>(
		getInstanceProcAddr(instance, "vkGetDeviceProcAddr"));
	if (!getDeviceProcAddr) return false;

#define HYDRA_LOAD(name) \
	name = reinterpret_cast<PFN_##name>(getDeviceProcAddr(device, #name)); \
	if (!name) { \
		std::fprintf(stderr, "[hydra] Missing Vulkan command %s\n", #name); \
		return false; \
	}
	HYDRA_VULKAN_COMMANDS(HYDRA_LOAD)
#undef HYDRA_LOAD
	return true;
}

PFN_vkVoidFunction VulkanLoader::resolve(const char* name) const {
	if (auto command = getDeviceProcAddr(device, name)) return command;
	return getInstanceProcAddr(instance, name);
}

}
