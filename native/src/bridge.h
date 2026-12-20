#pragma once

#include <string>

namespace hydra {

void initRenderer(long long instance, long long physicalDevice, long long device, int queueFamily, long long queue, const std::string& fontDir);
void initOpenGl(const std::string& fontDir);
void shutdownRenderer();
void setSchema(const std::string& json);
std::string renderFrame(long long image, int width, int height, int format, float mouseX, float mouseY, long long& wait);
std::string renderOpenGlFrame(int width, int height, float mouseX, float mouseY);
void setOpen(bool open);
void cancelInput();
void onMouseButton(int button, bool pressed, float relativeX, float relativeY);
void onScroll(float delta);
void onKey(int key, int action);
void onChar(int codePoint);
void invalidateSwapchain();

}
