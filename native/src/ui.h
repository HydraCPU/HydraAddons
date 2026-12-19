#pragma once

#include <string>
#include <vector>
#include <unordered_map>
#include "imgui.h"

namespace hydra {

struct SettingUi {
	std::string id;
	std::string label;
	std::string type;
	std::string unit;
	bool toggle = false;
	double value = 0.0;
	double min = 0.0;
	double max = 0.0;
	double step = 0.0;
	std::vector<std::string> options;
	int key = 0;
};

struct ModuleUi {
	std::string id;
	std::string name;
	std::string description;
	std::string category;
	bool enabled = false;
	std::vector<SettingUi> settings;
};

struct CategoryUi {
	std::string id;
	std::string name;
	std::string icon;
};

struct UiEvent {
	std::string type;
	std::string moduleId;
	std::string settingId;
	std::string value;
};

class AppUi {
public:
	void loadSchema(const std::string& json);
	std::string collectEvents();
	void frame(ImDrawList* dl, ImVec2 origin, ImVec2 size, float dt, float openAlpha, float scale, ImFont* regular, ImFont* semibold);
	bool onRawKey(int glfwKey, int action);
	void resetCapture();
	void clearCapturePending();
	bool isOpenRequested() const { return openRequested; }
	void requestOpen(bool value);
	bool wantsFrame() const { return openRequested || openAnim > 0.002f; }
	void setTotalHeightHint(float h) { heightHint = h; }

private:
	std::vector<CategoryUi> categories;
	std::vector<ModuleUi> modules;
	std::vector<UiEvent> events;
	std::unordered_map<std::string, float> anims;

	std::string activeCategory;
	std::string openModule;
	std::string openDropdown;
	std::string captureModule;
	std::string captureSetting;
	bool captured = false;
	int capturedKey = 0;
	bool openRequested = false;
	float openAnim = 0.0f;
	float heightHint = 900.0f;

	float panelScroll = 0.0f;
	float panelScrollTarget = 0.0f;
	bool draggingSlider = false;
	std::string dragModule;
	std::string dragSetting;
	bool clickConsumed = false;

	ModuleUi* findModule(const std::string& id);
	SettingUi* findSetting(const std::string& moduleId, const std::string& settingId);
	CategoryUi* findCategory(const std::string& id);
	float anim(const std::string& key, float target, float speed, float dt);
};

std::string glfwKeyName(int key);

}
