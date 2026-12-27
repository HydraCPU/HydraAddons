#pragma once

#include "ui.h"
#include <cmath>

namespace hydra {
constexpr float kColorRow = 32.f;
constexpr float kColorExpanded = 228.f;
constexpr float kAnimFast = 18.0f;
constexpr float kAnimMedium = 12.0f;
ImU32 rgba(int r, int g, int b, float a);
ImU32 mixColor(ImU32 from, ImU32 to, float t);
void roundedGradient(ImDrawList* drawList, ImVec2 min, ImVec2 max, ImU32 top, ImU32 bottom, float radius, bool horizontal = false);
void centerTextBlock(ImDrawList* drawList, int first, float centerY);
void drawCenteredText(ImDrawList* drawList, ImFont* font, float size, ImVec2 leftCenter, ImU32 color, const char* text);
float easeOutCubic(float t);
bool inRect(ImVec2 p, ImVec2 min, ImVec2 max);
void drawIcon(ImDrawList* drawList, const std::string& name, ImVec2 c, float s, ImU32 col, float toggleHeight);
void drawToggle(ImDrawList* drawList, ImVec2 min, float scale, float progress, float hover, float alpha);
int decimalPlaces(double step);

struct MenuFrame {
	MenuState& state;
	ImDrawList* drawList;
	ImFont* regular;
	ImFont* semibold;
	float scale;
	float deltaTime;
	float alpha;
	ImGuiIO& io = ImGui::GetIO();
	const ImVec2 mouse = io.MousePos;
	const bool clickedLeft = io.MouseClicked[0];
	const bool clickedRight = io.MouseClicked[1];
	const bool clickedMiddle = io.MouseClicked[2];
	const bool mouseDown = io.MouseDown[0];
	const bool mouseReleased = io.MouseReleased[0];
	bool clickConsumed = false;

	ImVec2 winMin;
	ImVec2 winMax;
	const float radius = 14.0f * scale;
	const ImU32 textWhite = rgba(246, 247, 250, 255 * alpha);
	const ImU32 textMuted = rgba(255, 255, 255, 140 * alpha);
	const ImU32 textDim = rgba(255, 255, 255, 96 * alpha);
	const ImU32 borderSoft = rgba(255, 255, 255, 18 * alpha);
	const ImU32 borderStrong = rgba(255, 255, 255, 44 * alpha);
	const float labelSize = std::round(11.5f * scale);
	const float sidebarWidth = 150.0f * scale;
	const float headerCenter = winMin.y + 32.0f * scale;
	const float headerBase = winMin.y + 38.0f * scale;
	const float subBase = winMin.y + 51.0f * scale;
	const float dividerY = winMin.y + 60.0f * scale;

	MenuFrame(MenuState& menu, ImDrawList* draw, ImFont* normal, ImFont* bold, float uiScale, float elapsed,
			  float opacity, ImVec2 min, ImVec2 max)
		: state(menu), drawList(draw), regular(normal), semibold(bold), scale(uiScale), deltaTime(elapsed),
		  alpha(opacity), winMin(min), winMax(max) {}
};

struct PanelLayout {
	float width;
	float progress;
	float revealed;
	ImVec2 min;
	ImVec2 max;
	float padding;
	float contentX;
	float contentWidth;
	float listTop;
	float listBottom;

	explicit PanelLayout(MenuFrame& frame);
};

void drawSidebar(MenuFrame& frame);
float drawSearch(MenuFrame& frame, float right, float width);
std::string normalizeSearchText(const std::string& value);
void drawModules(MenuFrame& frame, const PanelLayout& panel);
void drawConfigs(MenuFrame& frame);
bool drawConfigSearchRow(MenuFrame& frame, const std::string& name, ImVec2 cardMin, float cardW, float cardH, bool inList);
std::string validateConfigName(const MenuState& state, const std::string& raw, const std::string& ignoreExisting = "");
void drawPanel(MenuFrame& frame, const PanelLayout& panel);
void drawColorPicker(MenuFrame& frame, const PanelLayout& panel, ModuleUi& module, SettingUi& setting, float rowY);
void drawSetting(MenuFrame& frame, const PanelLayout& panel, ModuleUi& module, SettingUi& setting, float rowY);
float rowHeight(const MenuFrame& frame, const SettingUi& setting);

}
