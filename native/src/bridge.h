#pragma once

#include <string>
#include <vector>

namespace hydra {

struct HudAlert {
	std::string text;
	float alpha = 0;
};

void initRenderer(long long instance, long long physicalDevice, long long device, int queueFamily, long long queue, const std::string& fontDir);
void initOpenGl(const std::string& fontDir);
void shutdownRenderer();
void setSchema(const std::string& json);
void setPanelData(const std::string& json);
std::vector<int> extractDungeonMap(const std::string& json, int width, int height, bool needAtlas);
std::string renderFrame(long long image, int width, int height, int format, float mouseX, float mouseY, long long& wait, const HudAlert& alert = {});
std::string renderOpenGlFrame(int width, int height, float mouseX, float mouseY, const HudAlert& alert = {});
void setOpen(bool open);
void cancelInput();
void onMouseButton(int button, bool pressed, float relativeX, float relativeY);
void onScroll(float delta);
void onKey(int key, int action);
void onChar(int codePoint);
void invalidateSwapchain();

}
