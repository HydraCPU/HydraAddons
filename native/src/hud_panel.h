#pragma once

#include "imgui.h"
#include "hud_dungeon_map.h"
#include <string>
#include <vector>

namespace hydra {

struct HudRow {
	std::string label;
	std::string value;
};

struct HudPanel {
	std::string id = "slayer_info";
	std::string style = "card";
	std::string title = "Slayer Info";
	std::string status = "Idle";
	std::vector<HudRow> rows;
	std::vector<std::string> lines;
	DungeonMapData dungeon;
	ImVec2 anchor{};
	bool visible = false;
	bool background = true;

	void load(const std::string& json);
	static void loadPanels(const std::string& json, std::vector<HudPanel>& out);
};

struct HudEditor {
	std::string module;
	std::string setting;
	ImVec2 offset{};
	bool dragging = false;

	bool active() const { return !module.empty(); }
};

struct MenuState;
void drawHudPanel(MenuState& state, ImDrawList* draw, ImVec2 screen, float scale, ImFont* regular, ImFont* bold);

}
