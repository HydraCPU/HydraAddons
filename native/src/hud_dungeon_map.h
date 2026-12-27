#pragma once

#include "imgui.h"
#include <string>
#include <array>
#include <vector>

namespace hydra {

struct DungeonCellUi {
	int col = 0;
	int row = 0;
	int type = 0;
	int checkmark = 0;
	bool explored = false;
	int groupId = 0;
	std::string name;
	int secretsFound = -1;
	int secretsTotal = -1;
	bool hasMimic = false;
};

struct DungeonDoorUi {
	int col = 0;
	int row = 0;
	bool horizontal = true;
	int type = 0;
	bool opened = false;
};

struct DungeonPlayerUi {
	std::string name;
	int dungeonClass = 0;
	float x = 0.0f;
	float z = 0.0f;
	float yaw = 0.0f;
	bool self = false;
	bool dead = false;
	std::array<unsigned int, 64> head{};
};

struct DungeonMapData {
	int design = 0;
	float mapScale = 1.0f;
	int bgOpacity = 78;
	int accentColor = 0x7C5CFF;
	bool cheat = false;
	int darkenUnopened = 25;
	bool showScore = true;
	int checkmarks = 0;
	int roomNames = 0;
	bool roomSecrets = true;
	int playerNames = 0;
	bool currentRoom = true;
	bool witherGlow = true;
	int gridCols = 6;
	int gridRows = 6;
	std::string floor = "F7";
	int clearedPercent = 0;
	std::string timeText = "00:00";
	int score = 0;
	std::string grade = "D";
	int secretsFound = 0;
	int secretsMissing = 0;
	int secretsTotal = 0;
	int secretsNeeded = 0;
	int unknownRooms = 0;
	int crypts = 0;
	int deaths = 0;
	bool mimic = false;
	bool prince = false;
	int currentCell = -1;
	std::vector<DungeonCellUi> cells;
	std::vector<DungeonDoorUi> doors;
	std::vector<DungeonPlayerUi> players;
};

ImVec2 dungeonMapLogicalSize(const DungeonMapData& map);
void drawDungeonMap(const DungeonMapData& map, bool background, ImDrawList* draw, ImVec2 pos, ImVec2 size, float s,
					ImFont* regular, ImFont* bold, bool editing);

}
