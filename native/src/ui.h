#pragma once

#include <optional>
#include <string>
#include <vector>
#include <unordered_map>
#include "imgui.h"
#include "hud_panel.h"

namespace hydra {

struct ColorPicker {
	int rgb = -1;
	float hue = 0;
	float saturation = 0;
	float brightness = 0;
	bool dragHue = false;

	void select(int color);
	void updateRgb();
};

struct SettingUi {
	std::string id;
	std::string label;
	std::string type;
	std::string unit;
	bool toggle = false;
	double value = 0.0;
	double upper = 0.0;
	bool quadratic = false;
	float expansion = 0.0f;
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
	std::string section;
	bool settingsOnly = false;
	std::string menuKey;
	std::string bindConflict;
	bool canBind() const { return !settingsOnly || !menuKey.empty(); }
	int bindKey = 0;
	bool supportsHoldBind = false;
	bool holdBind = false;
	bool enabled = false;
	std::vector<SettingUi> settings;
};

struct SectionUi {
	std::string id;
	std::string name;
};

struct CategoryUi {
	std::string id;
	std::string name;
	std::string icon;
	std::vector<SectionUi> sections;
};

struct UiEvent {
	std::string type;
	std::string moduleId;
	std::string settingId;
	std::string value;
	std::optional<std::string> extraValue = std::nullopt;
};

struct ModuleSearch {
	char text[128]{};
	std::string query;
	bool focused = false;
	unsigned revision = 0;

	void setQuery(const std::string& value);
	void reset();
	bool filtering() const { return !query.empty(); }
	bool matches(const ModuleUi& module) const;
	bool matchesConfig(const std::string& name) const;
	bool exactMatch(const std::string& value) const;
};

struct MenuState {
	ModuleSearch search;
	HudPanel panel;
	std::vector<HudPanel> extraPanels;
	HudEditor editor;
	bool anyHudVisible() const {
		if (panel.visible) return true;
		for (const auto& extra : extraPanels) {
			if (extra.visible) return true;
		}
		return false;
	}
	void toggle(ModuleUi& module);
	void loadSchema(const std::string& text);
	std::string collectEvents();
	bool onRawKey(int glfwKey, int action, bool searchShortcut = false);
	void clearCapturePending();
	void applyBinding(int key);
	void setModuleBinding(ModuleUi& module, int key, bool hold);
	void cancelInput();
	void requestOpen(bool value);

	std::vector<CategoryUi> categories;
	std::vector<ModuleUi> modules;
	std::vector<std::string> configs;
	std::string activeConfig;
	bool creatingConfig = false;
	bool configPickMode = false;
	char configNameBuf[128]{};
	bool configCopyCurrent = true;
	bool focusConfigInput = false;
	std::string renamingConfig;
	char renameBuf[128]{};
	bool focusRenameInput = false;
	std::string confirmDeleteConfig;
	std::string configError;
	std::string copiedConfig;
	float copiedTimer = 0.0f;
	std::string configNotice;
	bool configNoticeError = false;
	int configNoticeSeq = 0;
	float configNoticeTimer = 0.0f;
	std::vector<UiEvent> events;
	std::unordered_map<std::string, float> anims;

	std::unordered_map<std::string, std::string> lastSections;
	std::string activeCategory;
	std::string activeSection;
	std::string openModule;
	std::string displayedModule;
	float panelPhase = 0.0f;
	std::string openDropdown;
	std::string captureModule;
	std::string captureSetting;
	std::string bindVisual;
	float bindPhase = 0.0f;
	int pendingAlt = 0;
	bool openRequested = false;

	float panelScroll = 0.0f;
	float panelScrollTarget = 0.0f;
	float modulesScroll = 0.0f;
	float modulesScrollTarget = 0.0f;
	std::unordered_map<std::string, ColorPicker> pickers;
	bool draggingSlider = false;
	bool dragUpper = false;
	bool chooseThumb = false;
	std::string dragModule;
	std::string dragSetting;
	void setPanel(const std::string& id);
	void selectCategory(const CategoryUi& category);
	void clearConfigUi();
	bool editingConfigInput() const { return creatingConfig || !renamingConfig.empty(); }
	bool matchesSection(const ModuleUi& module) const;
	const SectionUi* currentSection(const CategoryUi& category) const;

	ModuleUi* findModule(const std::string& id);
	SettingUi* findSetting(const std::string& moduleId, const std::string& settingId);
	CategoryUi* findCategory(const std::string& id);
	float anim(const std::string& key, float target, float speed, float deltaTime);
};

class AppUi {
  public:
	MenuState& menu() { return state; }
	void loadSchema(const std::string& text) { state.loadSchema(text); }
	std::string collectEvents() { return state.collectEvents(); }
	void frame(ImDrawList* drawList, ImVec2 origin, ImVec2 size, float deltaTime, float openAlpha, float scale,
			   ImFont* regular, ImFont* semibold);
	bool onRawKey(int key, int action, bool searchShortcut = false) { return state.onRawKey(key, action, searchShortcut); }
	bool isOpenRequested() const { return state.openRequested; }
	bool isCapturingBinding() const { return !state.captureModule.empty(); }
	void requestOpen(bool value) { state.requestOpen(value); }
	void cancelInput() { state.cancelInput(); }

  private:
	MenuState state;
};

std::string glfwKeyName(int key);

}
