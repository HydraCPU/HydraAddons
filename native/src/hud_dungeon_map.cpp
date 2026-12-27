#include "hud_dungeon_map.h"
#include "ui_layout.h"
#include <algorithm>
#include <cmath>
#include <cstdio>
#include <numbers>
#include <unordered_map>

namespace hydra {

namespace {

constexpr float kCellPx = 32.0f;
constexpr float kGapPx = 5.0f;
constexpr float kStepPx = kCellPx + kGapPx;

enum RoomTypeCode {
	kRoomEmpty = 0,
	kRoomUnknown = 1,
	kRoomNormal = 2,
	kRoomEntrance = 3,
	kRoomBlood = 4,
	kRoomFairy = 5,
	kRoomPuzzle = 6,
	kRoomTrap = 7,
	kRoomYellow = 8,
};

enum CheckmarkCode {
	kCheckNone = 0,
	kCheckUnopened = 1,
	kCheckOpened = 2,
	kCheckWhite = 3,
	kCheckGreen = 4,
	kCheckFailed = 5,
};

enum DoorTypeCode {
	kDoorNone = 0,
	kDoorNormal = 1,
	kDoorWither = 2,
	kDoorBlood = 3,
	kDoorEntrance = 4,
	kDoorMerged = 5,
};

ImU32 rgbCol(int rgb, int alpha = 255) {
	return IM_COL32((rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF, std::clamp(alpha, 0, 255));
}

ImU32 shiftBrightness(ImU32 col, float factor) {
	const int r = static_cast<int>(((col >> IM_COL32_R_SHIFT) & 0xFF) * factor);
	const int g = static_cast<int>(((col >> IM_COL32_G_SHIFT) & 0xFF) * factor);
	const int b = static_cast<int>(((col >> IM_COL32_B_SHIFT) & 0xFF) * factor);
	const int a = (col >> IM_COL32_A_SHIFT) & 0xFF;
	return IM_COL32(std::clamp(r, 0, 255), std::clamp(g, 0, 255), std::clamp(b, 0, 255), a);
}

ImU32 roomBaseColor(int type, int design) {
	const bool clean = design == 0;
	switch (type) {
	case kRoomEntrance:
		return clean ? IM_COL32(52, 168, 83, 255) : IM_COL32(46, 158, 82, 255);
	case kRoomNormal:
		return clean ? IM_COL32(104, 54, 16, 255) : IM_COL32(120, 70, 38, 255);
	case kRoomTrap:
		return clean ? IM_COL32(236, 132, 48, 255) : IM_COL32(230, 126, 40, 255);
	case kRoomPuzzle:
		return clean ? IM_COL32(124, 24, 188, 255) : IM_COL32(132, 68, 224, 255);
	case kRoomYellow:
		return clean ? IM_COL32(210, 190, 28, 255) : IM_COL32(226, 192, 44, 255);
	case kRoomFairy:
		return clean ? IM_COL32(196, 36, 206, 255) : IM_COL32(218, 78, 188, 255);
	case kRoomBlood:
		return clean ? IM_COL32(188, 22, 24, 255) : IM_COL32(208, 42, 50, 255);
	case kRoomUnknown:
		return clean ? IM_COL32(54, 58, 68, 255) : IM_COL32(48, 52, 64, 255);
	default:
		return IM_COL32(0, 0, 0, 0);
	}
}

ImU32 effectiveRoomColor(const DungeonCellUi& cell, const DungeonMapData& map) {
	ImU32 base = roomBaseColor(cell.type, map.design);
	if (!cell.explored && cell.type != kRoomUnknown) {
		float darken = std::clamp(map.darkenUnopened, 0, 80) / 100.0f;
		if (cell.type == kRoomTrap || cell.type == kRoomYellow || cell.type == kRoomPuzzle ||
			cell.type == kRoomFairy || cell.type == kRoomBlood || cell.type == kRoomEntrance) {
			darken *= 0.50f;
		}
		base = mixColor(base, IM_COL32(14, 15, 20, 255), darken);
	}
	return base;
}

ImU32 classColor(int dungeonClass, bool self, bool dead) {
	if (dead) return IM_COL32(132, 138, 152, 235);
	if (self) return IM_COL32(74, 218, 126, 255);
	switch (dungeonClass) {
	case 1: return IM_COL32(255, 138, 66, 255);
	case 2: return IM_COL32(255, 82, 98, 255);
	case 3: return IM_COL32(64, 196, 255, 255);
	case 4: return IM_COL32(78, 212, 136, 255);
	case 5: return IM_COL32(244, 118, 188, 255);
	default: return IM_COL32(236, 240, 248, 255);
	}
}

ImU32 scoreColor(int score) {
	if (score >= 300) return IM_COL32(114, 191, 133, 255);
	if (score >= 270) return IM_COL32(250, 204, 68, 255);
	return IM_COL32(248, 86, 86, 255);
}

ImU32 roomNameColor(int check, bool explored, bool textColorMode) {
	if (!textColorMode) return explored ? IM_COL32(248, 250, 255, 255) : IM_COL32(198, 204, 216, 240);
	switch (check) {
	case kCheckGreen: return IM_COL32(114, 191, 133, 255);
	case kCheckWhite: return IM_COL32(255, 255, 255, 255);
	case kCheckFailed: return IM_COL32(255, 85, 85, 255);
	default: return IM_COL32(192, 198, 210, 245);
	}
}

bool isSpecialRoom(int type) {
	return type == kRoomEntrance || type == kRoomBlood || type == kRoomFairy ||
		   type == kRoomPuzzle || type == kRoomTrap || type == kRoomYellow;
}

bool isPureColorRoom(int type) {
	return type == kRoomEntrance || type == kRoomBlood || type == kRoomFairy;
}

float textW(ImFont* font, float size, const std::string& text) {
	return font->CalcTextSizeA(size, FLT_MAX, 0.0f, text.c_str()).x;
}

void drawOutlinedText(ImDrawList* draw, ImFont* font, float size, ImVec2 centerPos, ImU32 color, const std::string& text, float u) {
	const float snappedSize = std::max(1.0f, std::round(size));
	const float w = textW(font, snappedSize, text);
	const float x = std::round(centerPos.x - w * 0.5f);
	const float cy = std::round(centerPos.y);
	const float baseY = std::round(cy - snappedSize * 0.5f);
	const float d = std::max(1.0f, std::round(0.85f * u));
	const ImU32 outline = IM_COL32(0, 0, 0, 215);
	const ImU32 diag = IM_COL32(0, 0, 0, 145);

	const int groupFirst = draw->VtxBuffer.Size;
	draw->AddText(font, snappedSize, {x - d, baseY}, outline, text.c_str());
	draw->AddText(font, snappedSize, {x + d, baseY}, outline, text.c_str());
	draw->AddText(font, snappedSize, {x, baseY - d}, outline, text.c_str());
	draw->AddText(font, snappedSize, {x, baseY + d}, outline, text.c_str());
	draw->AddText(font, snappedSize, {x + d, baseY + d}, diag, text.c_str());
	const int fgFirst = draw->VtxBuffer.Size;
	draw->AddText(font, snappedSize, {x, baseY}, color, text.c_str());

	if (fgFirst < draw->VtxBuffer.Size) {
		float top = draw->VtxBuffer[fgFirst].pos.y;
		float bottom = top;
		for (int i = fgFirst + 1; i < draw->VtxBuffer.Size; ++i) {
			const float vy = draw->VtxBuffer[i].pos.y;
			top = std::min(top, vy);
			bottom = std::max(bottom, vy);
		}
		const float shift = std::round(cy - (top + bottom) * 0.5f);
		if (shift != 0.0f) {
			for (int i = groupFirst; i < draw->VtxBuffer.Size; ++i) {
				draw->VtxBuffer[i].pos.y += shift;
			}
		}
	}
}

void drawOutlinedLeft(ImDrawList* draw, ImFont* font, float size, ImVec2 leftCenter, ImU32 color, const char* text, float u) {
	const float snappedSize = std::max(1.0f, std::round(size));
	const float x = std::round(leftCenter.x);
	const float cy = std::round(leftCenter.y);
	const float baseY = std::round(cy - snappedSize * 0.5f);
	const float d = std::max(1.0f, std::round(0.85f * u));
	const ImU32 shadow = IM_COL32(0, 0, 0, 215);

	const int groupFirst = draw->VtxBuffer.Size;
	draw->AddText(font, snappedSize, {x + d, baseY + d}, shadow, text);
	const int fgFirst = draw->VtxBuffer.Size;
	draw->AddText(font, snappedSize, {x, baseY}, color, text);

	if (fgFirst < draw->VtxBuffer.Size) {
		float top = draw->VtxBuffer[fgFirst].pos.y;
		float bottom = top;
		for (int i = fgFirst + 1; i < draw->VtxBuffer.Size; ++i) {
			const float vy = draw->VtxBuffer[i].pos.y;
			top = std::min(top, vy);
			bottom = std::max(bottom, vy);
		}
		const float shift = std::round(cy - (top + bottom) * 0.5f);
		if (shift != 0.0f) {
			for (int i = groupFirst; i < draw->VtxBuffer.Size; ++i) {
				draw->VtxBuffer[i].pos.y += shift;
			}
		}
	}
}

std::vector<std::string> wrapRoomName(const std::string& name, int spanCols) {
	std::vector<std::string> words;
	std::size_t start = 0;
	while (start < name.size()) {
		while (start < name.size() && name[start] == ' ') start++;
		if (start >= name.size()) break;
		std::size_t end = name.find(' ', start);
		if (end == std::string::npos) end = name.size();
		words.push_back(name.substr(start, end - start));
		start = end + 1;
	}
	if (words.empty()) return {};
	if (spanCols >= 2 && name.size() <= 14) return {name};
	if (words.size() <= 3) return words;
	std::vector<std::string> out;
	out.push_back(words[0] + " " + words[1]);
	std::string rest = words[2];
	for (std::size_t i = 3; i < words.size(); ++i) rest += " " + words[i];
	out.push_back(rest);
	return out;
}

void drawVectorCheck(ImDrawList* draw, ImVec2 center, float r, ImU32 color, float thickness, bool shadow) {
	const ImVec2 p0(center.x - r * 0.72f, center.y + r * 0.04f);
	const ImVec2 p1(center.x - r * 0.16f, center.y + r * 0.62f);
	const ImVec2 p2(center.x + r * 0.82f, center.y - r * 0.58f);
	if (shadow) {
		const float sh = std::max(1.0f, thickness * 0.45f);
		const ImU32 dark = IM_COL32(0, 0, 0, 200);
		draw->AddLine({p0.x + sh, p0.y + sh}, {p1.x + sh, p1.y + sh}, dark, thickness + 1.0f);
		draw->AddLine({p1.x + sh, p1.y + sh}, {p2.x + sh, p2.y + sh}, dark, thickness + 1.0f);
	}
	draw->AddLine(p0, p1, color, thickness);
	draw->AddLine(p1, p2, color, thickness);
}

void drawVectorCross(ImDrawList* draw, ImVec2 center, float r, ImU32 color, float thickness, bool shadow) {
	const float d = r * 0.62f;
	if (shadow) {
		const float sh = std::max(1.0f, thickness * 0.45f);
		const ImU32 dark = IM_COL32(0, 0, 0, 200);
		draw->AddLine({center.x - d + sh, center.y - d + sh}, {center.x + d + sh, center.y + d + sh}, dark, thickness + 1.0f);
		draw->AddLine({center.x + d + sh, center.y - d + sh}, {center.x - d + sh, center.y + d + sh}, dark, thickness + 1.0f);
	}
	draw->AddLine({center.x - d, center.y - d}, {center.x + d, center.y + d}, color, thickness);
	draw->AddLine({center.x + d, center.y - d}, {center.x - d, center.y + d}, color, thickness);
}

void drawCheckmarkBadge(ImDrawList* draw, ImVec2 center, int check, int mode, float s, ImFont* bold) {
	if (mode == 0 || mode == 3 || check == kCheckNone || check == kCheckOpened) return;
	const bool modern = mode == 1;
	if (check == kCheckUnopened) {
		const float qSize = std::max(1.0f, std::round(13.5f * s));
		drawOutlinedText(draw, bold, qSize, center, IM_COL32(215, 220, 232, 235), "?", s);
		return;
	}
	if (modern) {
		const float badgeR = 7.4f * s;
		draw->AddCircleFilled(center, badgeR, IM_COL32(10, 12, 16, 175), 20);
		const ImU32 rim = check == kCheckGreen ? IM_COL32(72, 240, 134, 155)
						: check == kCheckFailed ? IM_COL32(255, 86, 86, 170)
												: IM_COL32(255, 255, 255, 115);
		draw->AddCircle(center, badgeR, rim, 20, std::max(1.0f, 1.1f * s));
	}
	const float r = (modern ? 4.6f : 6.2f) * s;
	const float thick = std::max(1.4f, (modern ? 1.85f : 2.35f) * s);
	if (check == kCheckGreen) {
		drawVectorCheck(draw, center, r, IM_COL32(114, 191, 133, 255), thick, !modern);
	} else if (check == kCheckWhite) {
		drawVectorCheck(draw, center, r, IM_COL32(248, 250, 255, 255), thick, !modern);
	} else if (check == kCheckFailed) {
		drawVectorCross(draw, center, r, IM_COL32(255, 84, 84, 255), thick, !modern);
	}
}

void drawTacticalCorners(ImDrawList* draw, ImVec2 min, ImVec2 max, ImU32 col, float s) {
	const float len = 10.0f * s;
	const float t = std::max(1.2f, 1.6f * s);
	draw->AddLine(min, {min.x + len, min.y}, col, t);
	draw->AddLine(min, {min.x, min.y + len}, col, t);
	draw->AddLine({max.x, min.y}, {max.x - len, min.y}, col, t);
	draw->AddLine({max.x, min.y}, {max.x, min.y + len}, col, t);
	draw->AddLine({min.x, max.y}, {min.x + len, max.y}, col, t);
	draw->AddLine({min.x, max.y}, {min.x, max.y - len}, col, t);
	draw->AddLine(max, {max.x - len, max.y}, col, t);
	draw->AddLine(max, {max.x, max.y - len}, col, t);
}

float drawSelfArrow(ImDrawList* draw, ImVec2 center, float yaw, ImU32 color, float s) {
	const float angle = yaw * (std::numbers::pi_v<float> / 180.0f);
	const float dx = -std::sin(angle) * s;
	const float dy = std::cos(angle) * s;
	const auto point = [&](float forward, float side) {
		return ImVec2(center.x + dx * forward - dy * side, center.y + dy * forward + dx * side);
	};
	const ImVec2 points[] = {point(8.0f, 0), point(-5.5f, 5.0f), point(-2.2f, 0), point(-5.5f, -5.0f)};
	draw->AddConcavePolyFilled(points, 4, color);
	draw->AddPolyline(points, 4, IM_COL32(8, 10, 14, 255), ImDrawFlags_Closed, std::max(1.25f, 1.55f * s));
	return center.y + 9.0f * s;
}

float drawPlayerHead(ImDrawList* draw, ImVec2 center, const DungeonPlayerUi& p, ImU32 border, float s) {
	const float size = std::max(8.0f, std::round(13.0f * s));
	const float half = size * 0.5f;
	const float px = size / 8.0f;
	const float x0 = center.x - half;
	const float y0 = center.y - half;
	const float bw = std::max(1.0f, std::round(1.4f * s));
	const int first = draw->VtxBuffer.Size;
	draw->AddRectFilled({x0 - bw, y0 - bw}, {x0 + size + bw, y0 + size + bw}, border);
	for (int y = 0; y < 8; ++y) {
		for (int x = 0; x < 8; ++x) {
			const unsigned int rgb = p.head[static_cast<size_t>(y * 8 + x)];
			const ImU32 col = IM_COL32((rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF, 255);
			const ImVec2 a(x0 + x * px, y0 + y * px);
			const ImVec2 b(x0 + (x + 1) * px, y0 + (y + 1) * px);
			draw->AddRectFilled(a, b, col);
		}
	}
	if (p.dead) draw->AddRectFilled({x0, y0}, {x0 + size, y0 + size}, IM_COL32(20, 22, 28, 150));
	const float angle = (p.yaw - 180.0f) * (std::numbers::pi_v<float> / 180.0f);
	const float cs = std::cos(angle);
	const float sn = std::sin(angle);
	for (int i = first; i < draw->VtxBuffer.Size; ++i) {
		auto& pos = draw->VtxBuffer[i].pos;
		const float x = pos.x - center.x;
		const float y = pos.y - center.y;
		pos = {center.x + x * cs - y * sn, center.y + x * sn + y * cs};
	}
	return center.y + (half + bw) * std::numbers::sqrt2_v<float>;
}

float scoreLogicalHeight(const DungeonMapData& map) {
	if (!map.showScore) return 0.0f;
	return map.design == 0 ? 38.0f : 44.0f;
}

struct FooterSeg {
	std::string text;
	ImU32 color;
	bool bold;
};

void drawCenteredSegments(ImDrawList* draw, ImFont* regular, ImFont* bold, float fontSize, float centerX, float y,
						  const std::vector<FooterSeg>& segs, float u) {
	float totalW = 0.0f;
	for (const auto& seg : segs) totalW += textW(seg.bold ? bold : regular, fontSize, seg.text);
	float x = std::round(centerX - totalW * 0.5f);
	for (const auto& seg : segs) {
		ImFont* f = seg.bold ? bold : regular;
		drawOutlinedLeft(draw, f, fontSize, {x, y}, seg.color, seg.text.c_str(), u);
		x += textW(f, fontSize, seg.text);
	}
}

}

ImVec2 dungeonMapLogicalSize(const DungeonMapData& map) {
	const int cols = std::clamp(map.gridCols, 4, 6);
	const int rows = std::clamp(map.gridRows, 4, 6);
	const float pad = map.design == 0 ? 10.0f : 12.0f;
	const float gridW = cols * kCellPx + (cols - 1) * kGapPx;
	const float gridH = rows * kCellPx + (rows - 1) * kGapPx;
	const float width = std::max(212.0f, gridW + pad * 2.0f);
	const float height = pad * 2.0f + gridH + scoreLogicalHeight(map);
	const float mScale = std::isfinite(map.mapScale) ? std::clamp(map.mapScale, 0.5f, 2.0f) : 1.0f;
	return {width * mScale, height * mScale};
}

void drawDungeonMap(const DungeonMapData& map, bool background, ImDrawList* draw, ImVec2 pos, ImVec2 size, float s,
					ImFont* regular, ImFont* bold, bool editing) {
	const int cols = std::clamp(map.gridCols, 4, 6);
	const int rows = std::clamp(map.gridRows, 4, 6);
	const float mScale = std::isfinite(map.mapScale) ? std::clamp(map.mapScale, 0.5f, 2.0f) : 1.0f;
	const float u = s * mScale;
	const bool clean = map.design == 0;
	const bool glass = map.design == 1;
	const bool tactical = map.design == 2;
	const float pad = (clean ? 10.0f : 12.0f) * u;
	const float scoreH = scoreLogicalHeight(map) * u;
	const ImVec2 end(pos.x + size.x, pos.y + size.y);
	const float radius = clean ? 8.0f * u : (tactical ? 5.0f * u : 10.0f * u);
	const int bgAlpha = static_cast<int>(std::clamp(map.bgOpacity, 0, 100) * 2.55f);
	const ImU32 accent = rgbCol(map.accentColor, 255);
	const ImU32 accentSoft = rgbCol(map.accentColor, 115);

	if (background || editing) {
		const int alpha = editing ? std::max(bgAlpha, 200) : bgAlpha;
		if (clean) {
			draw->AddRectFilled(pos, end, IM_COL32(8, 9, 12, alpha), radius);
			draw->AddRect(pos, end, IM_COL32(255, 255, 255, editing ? 190 : 22), radius);
		} else if (tactical) {
			roundedGradient(draw, pos, end, IM_COL32(14, 17, 23, alpha), IM_COL32(8, 10, 15, alpha), radius);
			draw->AddRect(pos, end, editing ? IM_COL32(255, 255, 255, 190) : rgbCol(map.accentColor, 85), radius);
			drawTacticalCorners(draw, pos, end, accent, u);
		} else {
			draw->AddRectFilled({pos.x + 2.0f * u, pos.y + 3.0f * u}, {end.x + 2.0f * u, end.y + 3.0f * u},
								IM_COL32(0, 0, 0, alpha / 3), radius + 1.0f * u);
			roundedGradient(draw, pos, end, IM_COL32(24, 26, 33, alpha), IM_COL32(13, 15, 20, alpha), radius);
			draw->AddRect(pos, end, editing ? IM_COL32(255, 255, 255, 195) : IM_COL32(255, 255, 255, 38), radius);
			draw->AddLine({pos.x + radius, pos.y + 1.0f}, {end.x - radius, pos.y + 1.0f}, accentSoft, std::max(1.0f, 1.5f * u));
		}
	}

	const float cellPx = kCellPx * u;
	const float gapPx = kGapPx * u;
	const float stepPx = kStepPx * u;
	const float gridW = cols * cellPx + (cols - 1) * gapPx;
	const float gridH = rows * cellPx + (rows - 1) * gapPx;
	const float gridX = std::round(pos.x + (size.x - gridW) * 0.5f);
	const float gridY = std::round(pos.y + pad);

	if (glass && (background || editing)) {
		const ImVec2 wellMin(gridX - 4.0f * u, gridY - 4.0f * u);
		const ImVec2 wellMax(gridX + gridW + 4.0f * u, gridY + gridH + 4.0f * u);
		draw->AddRectFilled(wellMin, wellMax, IM_COL32(6, 7, 11, std::min(140, bgAlpha)), 6.0f * u);
	}

	std::unordered_map<int, const DungeonCellUi*> cellMap;
	cellMap.reserve(map.cells.size() * 2 + 1);
	for (const auto& cell : map.cells) {
		if (cell.col >= 0 && cell.col < cols && cell.row >= 0 && cell.row < rows) {
			cellMap[cell.row * cols + cell.col] = &cell;
		}
	}

	std::unordered_map<int, std::pair<float, float>> groupYBounds;
	std::unordered_map<int, int> groupColSpan;
	std::unordered_map<int, std::pair<int, int>> groupMinMaxCol;
	for (const auto& cell : map.cells) {
		if (cell.col < 0 || cell.col >= cols || cell.row < 0 || cell.row >= rows || cell.type == kRoomEmpty) continue;
		const int gid = cell.groupId;
		if (gid <= 0) continue;
		const float y0 = gridY + cell.row * stepPx;
		const float y1 = y0 + cellPx;
		auto it = groupYBounds.find(gid);
		if (it == groupYBounds.end()) groupYBounds[gid] = {y0, y1};
		else {
			it->second.first = std::min(it->second.first, y0);
			it->second.second = std::max(it->second.second, y1);
		}
		auto cit = groupMinMaxCol.find(gid);
		if (cit == groupMinMaxCol.end()) groupMinMaxCol[gid] = {cell.col, cell.col};
		else {
			cit->second.first = std::min(cit->second.first, cell.col);
			cit->second.second = std::max(cit->second.second, cell.col);
		}
	}
	for (const auto& [gid, mm] : groupMinMaxCol) groupColSpan[gid] = mm.second - mm.first + 1;

	const auto fillGroupShape = [&](ImVec2 rMin, ImVec2 rMax, ImU32 base, int gid, float rCorner) {
		if (clean) {
			draw->AddRectFilled(rMin, rMax, base, rCorner);
			return;
		}
		float gMinY = rMin.y;
		float gMaxY = rMax.y;
		if (gid > 0) {
			if (auto it = groupYBounds.find(gid); it != groupYBounds.end()) {
				gMinY = it->second.first;
				gMaxY = it->second.second;
			}
		}
		const float span = std::max(1.0f, gMaxY - gMinY);
		const float tTop = std::clamp((rMin.y - gMinY) / span, 0.0f, 1.0f);
		const float tBot = std::clamp((rMax.y - gMinY) / span, 0.0f, 1.0f);
		const ImU32 cTop = mixColor(shiftBrightness(base, 1.10f), shiftBrightness(base, 0.90f), tTop);
		const ImU32 cBot = mixColor(shiftBrightness(base, 1.10f), shiftBrightness(base, 0.90f), tBot);
		roundedGradient(draw, rMin, rMax, cTop, cBot, rCorner);
	};

	const float roomRadius = clean ? 3.2f * u : (tactical ? 2.5f * u : 4.0f * u);
	const auto cellMin = [&](int c, int r) -> ImVec2 { return {gridX + c * stepPx, gridY + r * stepPx}; };
	const auto cellMax = [&](int c, int r) -> ImVec2 { return {gridX + c * stepPx + cellPx, gridY + r * stepPx + cellPx}; };

	for (const auto& cell : map.cells) {
		if (cell.col < 0 || cell.col >= cols || cell.row < 0 || cell.row >= rows || cell.type == kRoomEmpty) continue;
		const ImVec2 cMin = cellMin(cell.col, cell.row);
		const ImVec2 cMax = cellMax(cell.col, cell.row);
		const ImU32 base = effectiveRoomColor(cell, map);
		fillGroupShape(cMin, cMax, base, cell.groupId, roomRadius);
	}

	for (const auto& door : map.doors) {
		if (door.type != kDoorMerged) continue;
		const auto itA = cellMap.find(door.row * cols + door.col);
		const int bCol = door.horizontal ? door.col + 1 : door.col;
		const int bRow = door.horizontal ? door.row : door.row + 1;
		const auto itB = cellMap.find(bRow * cols + bCol);
		if (itA == cellMap.end() || itB == cellMap.end()) continue;
		const ImU32 base = effectiveRoomColor(*itA->second, map);
		const float overlap = roomRadius;
		if (door.horizontal) {
			const ImVec2 bMin(gridX + door.col * stepPx + cellPx - overlap, gridY + door.row * stepPx);
			const ImVec2 bMax(gridX + (door.col + 1) * stepPx + overlap, gridY + door.row * stepPx + cellPx);
			fillGroupShape(bMin, bMax, base, itA->second->groupId, 0.0f);
		} else {
			const ImVec2 bMin(gridX + door.col * stepPx, gridY + door.row * stepPx + cellPx - overlap);
			const ImVec2 bMax(gridX + door.col * stepPx + cellPx, gridY + (door.row + 1) * stepPx + overlap);
			fillGroupShape(bMin, bMax, base, itA->second->groupId, 0.0f);
		}
	}

	for (int r = 0; r + 1 < rows; ++r) {
		for (int c = 0; c + 1 < cols; ++c) {
			const auto a = cellMap.find(r * cols + c);
			const auto b = cellMap.find(r * cols + c + 1);
			const auto d = cellMap.find((r + 1) * cols + c);
			const auto e = cellMap.find((r + 1) * cols + c + 1);
			if (a == cellMap.end() || b == cellMap.end() || d == cellMap.end() || e == cellMap.end()) continue;
			const int g = a->second->groupId;
			if (g <= 0 || b->second->groupId != g || d->second->groupId != g || e->second->groupId != g) continue;
			const ImU32 base = effectiveRoomColor(*a->second, map);
			const ImVec2 qMin(gridX + c * stepPx + cellPx - roomRadius, gridY + r * stepPx + cellPx - roomRadius);
			const ImVec2 qMax(gridX + (c + 1) * stepPx + roomRadius, gridY + (r + 1) * stepPx + roomRadius);
			fillGroupShape(qMin, qMax, base, g, 0.0f);
		}
	}

	if (map.currentRoom && map.currentCell >= 0 && map.currentCell < cols * rows) {
		const auto curIt = cellMap.find(map.currentCell);
		if (curIt != cellMap.end()) {
			const int curGroup = curIt->second->groupId;
			const ImU32 hl = clean ? IM_COL32(255, 255, 255, 255) : (mixColor(accent, IM_COL32_WHITE, 0.55f) | IM_COL32_A_MASK);
			const float hlThick = std::max(1.5f, std::round(1.6f * u));
			const float half = hlThick * 0.5f;
			const auto sameGroup = [&](int c, int r) {
				if (c < 0 || c >= cols || r < 0 || r >= rows) return false;
				const auto it = cellMap.find(r * cols + c);
				return it != cellMap.end() && it->second->groupId == curGroup && curGroup > 0;
			};
			for (const auto& cell : map.cells) {
				const bool match = curGroup > 0 ? (cell.groupId == curGroup) : (cell.row * cols + cell.col == map.currentCell);
				if (!match) continue;
				const ImVec2 mn = cellMin(cell.col, cell.row);
				const ImVec2 mx = cellMax(cell.col, cell.row);
				const bool hasLeft = sameGroup(cell.col - 1, cell.row);
				const bool hasRight = sameGroup(cell.col + 1, cell.row);
				const bool hasUp = sameGroup(cell.col, cell.row - 1);
				const bool hasDown = sameGroup(cell.col, cell.row + 1);
				if (!hasUp) {
					const float startX = (hasLeft && sameGroup(cell.col - 1, cell.row - 1)) ? (mn.x - gapPx) : mn.x;
					const float endX = hasRight ? (mx.x + gapPx) : mx.x;
					draw->AddRectFilled({startX - half, mn.y - half}, {endX + half, mn.y + half}, hl);
				}
				if (!hasDown) {
					const float startX = (hasLeft && sameGroup(cell.col - 1, cell.row + 1)) ? (mn.x - gapPx) : mn.x;
					const float endX = hasRight ? (mx.x + gapPx) : mx.x;
					draw->AddRectFilled({startX - half, mx.y - half}, {endX + half, mx.y + half}, hl);
				}
				if (!hasLeft) {
					const float startY = (hasUp && sameGroup(cell.col - 1, cell.row - 1)) ? (mn.y - gapPx) : mn.y;
					const float endY = hasDown ? (mx.y + gapPx) : mx.y;
					draw->AddRectFilled({mn.x - half, startY - half}, {mn.x + half, endY + half}, hl);
				}
				if (!hasRight) {
					const float startY = (hasUp && sameGroup(cell.col + 1, cell.row - 1)) ? (mn.y - gapPx) : mn.y;
					const float endY = hasDown ? (mx.y + gapPx) : mx.y;
					draw->AddRectFilled({mx.x - half, startY - half}, {mx.x + half, endY + half}, hl);
				}
			}
		}
	}

	for (const auto& door : map.doors) {
		if (door.type == kDoorNone || door.type == kDoorMerged) continue;
		ImVec2 dMin, dMax;
		const float doorSpan = cellPx * 0.28f;
		const float doorPad = (cellPx - doorSpan) * 0.5f;
		if (door.horizontal) {
			dMin = {gridX + door.col * stepPx + cellPx, gridY + door.row * stepPx + doorPad};
			dMax = {gridX + (door.col + 1) * stepPx, gridY + door.row * stepPx + cellPx - doorPad};
		} else {
			dMin = {gridX + door.col * stepPx + doorPad, gridY + door.row * stepPx + cellPx};
			dMax = {gridX + door.col * stepPx + cellPx - doorPad, gridY + (door.row + 1) * stepPx};
		}
		ImU32 fill = clean ? IM_COL32(238, 126, 16, 255) : IM_COL32(138, 82, 42, 255);
		bool drawRim = false;
		ImU32 rimCol = IM_COL32(0, 0, 0, 160);
		if (door.type == kDoorWither) {
			if (!door.opened) {
				fill = IM_COL32(46, 184, 88, 255);
				drawRim = true;
				rimCol = map.witherGlow ? IM_COL32(210, 255, 224, 220) : IM_COL32(20, 74, 36, 190);
				if (map.witherGlow) {
					draw->AddRectFilled({dMin.x - 1.5f * u, dMin.y - 1.5f * u}, {dMax.x + 1.5f * u, dMax.y + 1.5f * u},
										IM_COL32(52, 204, 102, 78), 2.0f * u);
				}
			}
		} else if (door.type == kDoorBlood) {
			fill = IM_COL32(188, 14, 18, 255);
			if (!door.opened && map.witherGlow) {
				draw->AddRectFilled({dMin.x - 1.5f * u, dMin.y - 1.5f * u}, {dMax.x + 1.5f * u, dMax.y + 1.5f * u},
									IM_COL32(255, 48, 56, 80), 2.0f * u);
			}
		} else if (door.type == kDoorEntrance) {
			fill = clean ? IM_COL32(238, 126, 16, 255) : IM_COL32(31, 178, 86, 255);
		} else if (!door.opened) {
			fill = mixColor(fill, IM_COL32(20, 18, 16, 255), 0.35f);
		}
		draw->AddRectFilled(dMin, dMax, fill, 0.8f * u);
		if (drawRim) draw->AddRect(dMin, dMax, rimCol, 0.8f * u, 0, std::max(1.0f, 1.0f * u));
	}

	std::unordered_map<int, std::vector<const DungeonCellUi*>> groups;
	int syntheticGroup = -1;
	for (const auto& cell : map.cells) {
		if (cell.col < 0 || cell.col >= cols || cell.row < 0 || cell.row >= rows || cell.type == kRoomEmpty) continue;
		const int gid = cell.groupId > 0 ? cell.groupId : syntheticGroup--;
		groups[gid].push_back(&cell);
	}

	const bool textColorMode = map.checkmarks == 0;
	const bool iconCheckMode = map.checkmarks == 1 || map.checkmarks == 2;

	for (const auto& [gid, members] : groups) {
		const DungeonCellUi& rep = *members.front();
		ImVec2 center{0.0f, 0.0f};
		if (members.size() == 3) {
			const DungeonCellUi* elbow = members.front();
			for (const auto* m : members) {
				int adj = 0;
				for (const auto* other : members) {
					if (std::abs(m->col - other->col) + std::abs(m->row - other->row) == 1) adj++;
				}
				if (adj == 2) {
					elbow = m;
					break;
				}
			}
			const DungeonCellUi* horizMate = nullptr;
			int horizCount = 0;
			for (const auto* other : members) {
				if (other != elbow && other->row == elbow->row && std::abs(other->col - elbow->col) == 1) {
					horizMate = other;
					horizCount++;
				}
			}
			if (horizCount == 1 && horizMate) {
				const float xA = gridX + elbow->col * stepPx + cellPx * 0.5f;
				const float xB = gridX + horizMate->col * stepPx + cellPx * 0.5f;
				center = {(xA + xB) * 0.5f, gridY + elbow->row * stepPx + cellPx * 0.5f};
			} else {
				center = {gridX + elbow->col * stepPx + cellPx * 0.5f, gridY + elbow->row * stepPx + cellPx * 0.5f};
			}
		} else {
			float sx = 0.0f;
			float sy = 0.0f;
			for (const auto* m : members) {
				sx += gridX + m->col * stepPx + cellPx * 0.5f;
				sy += gridY + m->row * stepPx + cellPx * 0.5f;
			}
			center = {sx / members.size(), sy / members.size()};
		}

		if (rep.hasMimic) {
			const DungeonCellUi* topRight = members.front();
			for (const auto* m : members) {
				if (m->row < topRight->row || (m->row == topRight->row && m->col > topRight->col)) topRight = m;
			}
			const ImVec2 corner(gridX + topRight->col * stepPx + cellPx - 4.5f * u, gridY + topRight->row * stepPx + 4.5f * u);
			const float mr = 3.1f * u;
			const ImVec2 diamond[4] = {
				{corner.x, corner.y - mr},
				{corner.x + mr, corner.y},
				{corner.x, corner.y + mr},
				{corner.x - mr, corner.y},
			};
			draw->AddConvexPolyFilled(diamond, 4, IM_COL32(255, 208, 48, 255));
			draw->AddPolyline(diamond, 4, IM_COL32(20, 14, 0, 235), ImDrawFlags_Closed, std::max(1.0f, 1.0f * u));
		}

		if (rep.type == kRoomUnknown) {
			const float qSize = std::max(1.0f, std::round(13.0f * u));
			drawOutlinedText(draw, bold, qSize, center, IM_COL32(215, 220, 232, 235), "?", u);
			continue;
		}

		const bool skipPureName = clean && isPureColorRoom(rep.type);
		const bool wantName = !rep.name.empty() && !skipPureName &&
							  (map.roomNames == 0 || (map.roomNames == 1 && isSpecialRoom(rep.type)));
		const bool wantSecrets = map.roomSecrets && rep.secretsTotal > 0 && rep.type != kRoomPuzzle;
		const bool drawCheckIcon = iconCheckMode && rep.checkmark != kCheckNone && rep.checkmark != kCheckOpened;

		std::string secLabel;
		if (wantSecrets) {
			char sb[32];
			const int sf = rep.secretsFound >= 0 ? rep.secretsFound : 0;
			std::snprintf(sb, sizeof(sb), "%d/%d", sf, rep.secretsTotal);
			secLabel = sb;
		}

		if (drawCheckIcon) {
			const bool hasBottom = wantName || !secLabel.empty();
			const ImVec2 checkPos = hasBottom ? ImVec2(center.x, center.y - 5.2f * u) : center;
			drawCheckmarkBadge(draw, checkPos, rep.checkmark, map.checkmarks, u, bold);
			if (hasBottom) {
				const int spanCols = (gid > 0 && groupColSpan.count(gid)) ? groupColSpan[gid] : 1;
				const float maxW = std::max(cellPx - 3.0f * u, spanCols * cellPx + (spanCols - 1) * gapPx - 4.0f * u);
				const std::string& bottom = wantName ? rep.name : secLabel;
				const float baseF = std::max(1.0f, std::round(8.2f * u));
				const float rw = textW(bold, baseF, bottom);
				const float f = rw > maxW && rw > 0.1f ? std::max(1.0f, std::floor(baseF * (maxW / rw))) : baseF;
				const ImU32 col = (!wantName && rep.secretsFound >= rep.secretsTotal)
									  ? IM_COL32(114, 191, 133, 255)
									  : IM_COL32(248, 250, 255, 255);
				drawOutlinedText(draw, bold, f, {center.x, center.y + 8.0f * u}, col, bottom, u);
			}
			continue;
		}

		const int spanCols = (gid > 0 && groupColSpan.count(gid)) ? groupColSpan[gid] : 1;
		const float maxW = std::max(cellPx - 2.0f * u, spanCols * cellPx + (spanCols - 1) * gapPx - 2.5f * u);
		std::vector<std::string> lines = wantName ? wrapRoomName(rep.name, spanCols) : std::vector<std::string>{};
		const bool hasSecLine = !secLabel.empty();
		const int totalLines = static_cast<int>(lines.size()) + (hasSecLine ? 1 : 0);
		if (totalLines == 0) continue;

		const float baseNameFont = std::max(8.0f, std::round((totalLines >= 4 ? 7.6f : (totalLines == 3 ? 8.2f : 8.8f)) * u));
		const float minNameFont = std::max(8.0f, std::round(7.0f * u));
		float nameFont = baseNameFont;
		for (const auto& line : lines) {
			float candidate = nameFont;
			while (candidate > minNameFont && textW(bold, candidate, line) > maxW) {
				candidate -= 1.0f;
			}
			nameFont = std::min(nameFont, candidate);
		}
		const float secFont = std::max(8.0f, std::round((totalLines >= 4 ? 7.4f : 8.0f) * u));
		const float lineStep = std::max(7.0f, std::round(totalLines >= 4 ? nameFont * 0.96f : nameFont * 1.06f));
		const float blockH = (totalLines - 1) * lineStep;
		float curY = std::round(center.y - blockH * 0.5f);

		const ImU32 nameCol = roomNameColor(rep.checkmark, rep.explored, textColorMode);
		for (const auto& line : lines) {
			drawOutlinedText(draw, bold, nameFont, {center.x, curY}, nameCol, line, u);
			curY += lineStep;
		}
		if (hasSecLine) {
			const int sf = rep.secretsFound >= 0 ? rep.secretsFound : 0;
			const bool done = sf >= rep.secretsTotal || rep.checkmark == kCheckGreen;
			const ImU32 secCol = done ? IM_COL32(114, 191, 133, 255) : IM_COL32(255, 255, 255, 255);
			drawOutlinedText(draw, bold, secFont, {center.x, curY}, secCol, secLabel, u);
		}
	}

	for (const auto& p : map.players) {
		const float clampedX = std::clamp(p.x, 0.0f, static_cast<float>(cols));
		const float clampedZ = std::clamp(p.z, 0.0f, static_cast<float>(rows));
		const int cIdx = std::min(cols - 1, static_cast<int>(std::floor(clampedX)));
		const int rIdx = std::min(rows - 1, static_cast<int>(std::floor(clampedZ)));
		const float fx = clampedX - static_cast<float>(cIdx);
		const float fz = clampedZ - static_cast<float>(rIdx);
		const ImVec2 pt(gridX + cIdx * stepPx + fx * cellPx, gridY + rIdx * stepPx + fz * cellPx);
		const ImU32 col = classColor(p.dungeonClass, p.self, p.dead);
		const float markerBottom = p.self
			? drawSelfArrow(draw, pt, p.yaw, col, u)
			: drawPlayerHead(draw, pt, p, col, u);

		const bool showName = !p.name.empty() && (map.playerNames == 1 || (map.playerNames == 0 && !p.self));
		if (showName) {
			const float nf = std::max(1.0f, std::round(8.2f * u));
			const float nw = textW(regular, nf, p.name);
			const float ny = markerBottom + 6.0f * u;
			const ImVec2 tagMin(pt.x - nw * 0.5f - 3.5f * u, ny - 5.2f * u);
			const ImVec2 tagMax(pt.x + nw * 0.5f + 3.5f * u, ny + 5.2f * u);
			draw->AddRectFilled(tagMin, tagMax, IM_COL32(8, 10, 14, 205), 3.0f * u);
			drawCenteredText(draw, regular, nf, {pt.x - nw * 0.5f, ny}, IM_COL32(244, 246, 252, 255), p.name.c_str());
		}
	}

	if (scoreH > 0.0f) {
		const float topY = gridY + gridH + (clean ? 5.0f : 7.0f) * u;
		const float leftX = pos.x + pad;
		const float rightX = end.x - pad;
		const ImU32 sCol = scoreColor(map.score);
		const ImU32 goldCol = IM_COL32(255, 178, 24, 255);
		const ImU32 yellowCol = IM_COL32(255, 255, 85, 255);
		const ImU32 aquaCol = IM_COL32(85, 245, 255, 255);
		const ImU32 greenCol = IM_COL32(114, 191, 133, 255);
		const ImU32 redCol = IM_COL32(255, 85, 85, 255);
		const ImU32 sepCol = IM_COL32(150, 156, 170, 235);
		const ImU32 white = IM_COL32(246, 248, 252, 255);
		const ImU32 muted = IM_COL32(180, 186, 200, 245);

		if (clean) {
			const float sf = std::max(1.0f, std::round(11.5f * u));
			const float cx = pos.x + size.x * 0.5f;
			const float y1 = topY + 9.0f * u;
			const float y2 = topY + 24.5f * u;

			char foundBuf[16], needBuf[16], totBuf[16], cryBuf[16], unkBuf[16];
			std::snprintf(foundBuf, sizeof(foundBuf), "%d", map.secretsFound);
			std::snprintf(needBuf, sizeof(needBuf), "%d", map.secretsNeeded > 0 ? map.secretsNeeded : map.secretsTotal);
			std::snprintf(totBuf, sizeof(totBuf), "%d", map.secretsTotal);
			std::snprintf(cryBuf, sizeof(cryBuf), "C%d", map.crypts);
			std::snprintf(unkBuf, sizeof(unkBuf), "U%d", map.unknownRooms);

			const ImU32 secFoundCol = (map.secretsTotal > 0 && map.secretsMissing == 0) ? greenCol : aquaCol;
			const ImU32 cryCol = map.crypts >= 5 ? greenCol : (map.crypts > 0 ? yellowCol : redCol);

			std::vector<FooterSeg> line1 = {
				{"Secrets: ", goldCol, true},
				{foundBuf, secFoundCol, true},
				{"/", white, true},
				{needBuf, aquaCol, true},
				{"/", white, true},
				{totBuf, yellowCol, true},
				{"   ", white, false},
				{cryBuf, cryCol, true},
				{" | ", sepCol, false},
				{unkBuf, map.unknownRooms == 0 ? greenCol : aquaCol, true},
			};
			drawCenteredSegments(draw, regular, bold, sf, cx, y1, line1, u);

			char scoreBuf[16], deathBuf[16];
			std::snprintf(scoreBuf, sizeof(scoreBuf), "%d", map.score);
			std::snprintf(deathBuf, sizeof(deathBuf), "%d", map.deaths);

			std::vector<FooterSeg> line2 = {
				{"Score: ", goldCol, true},
				{scoreBuf, sCol, true},
				{"   ", white, false},
				{"Deaths: ", redCol, true},
				{deathBuf, map.deaths == 0 ? greenCol : redCol, true},
				{"   ", white, false},
				{"M", map.mimic ? greenCol : redCol, true},
				{" | ", sepCol, false},
				{"P", map.prince ? greenCol : redCol, true},
			};
			drawCenteredSegments(draw, regular, bold, sf, cx, y2, line2, u);
		} else {
			draw->AddLine({leftX, topY}, {rightX, topY}, IM_COL32(255, 255, 255, 24), 1.0f);
			const float f1 = std::max(1.0f, std::round(10.5f * u));
			const float f2 = std::max(1.0f, std::round(9.5f * u));
			const float y1 = topY + 11.5f * u;

			char secBuf[48];
			if (map.secretsTotal > 0) std::snprintf(secBuf, sizeof(secBuf), "%d/%d", map.secretsFound, map.secretsTotal);
			else std::snprintf(secBuf, sizeof(secBuf), "%d", map.secretsFound);
			drawCenteredText(draw, regular, f1, {leftX, y1}, muted, "Secrets");
			const float secValX = leftX + textW(regular, f1, "Secrets ") + 1.0f * u;
			const ImU32 secCol = map.secretsMissing == 0 && map.secretsTotal > 0 ? greenCol : white;
			drawCenteredText(draw, bold, f1, {secValX, y1}, secCol, secBuf);
			if (map.secretsMissing > 0) {
				char missBuf[20];
				std::snprintf(missBuf, sizeof(missBuf), " (-%d)", map.secretsMissing);
				drawCenteredText(draw, regular, f2, {secValX + textW(bold, f1, secBuf), y1}, yellowCol, missBuf);
			}

			const float gradeW = textW(bold, f2, map.grade) + 10.0f * u;
			const ImVec2 gMin(rightX - gradeW, y1 - 7.0f * u);
			const ImVec2 gMax(rightX, y1 + 7.0f * u);
			draw->AddRectFilled(gMin, gMax, (sCol & ~IM_COL32_A_MASK) | (48u << IM_COL32_A_SHIFT), 3.5f * u);
			draw->AddRect(gMin, gMax, (sCol & ~IM_COL32_A_MASK) | (165u << IM_COL32_A_SHIFT), 3.5f * u);
			drawCenteredText(draw, bold, f2, {gMin.x + 5.0f * u, y1}, sCol, map.grade.c_str());

			char scoreBuf[16];
			std::snprintf(scoreBuf, sizeof(scoreBuf), "%d", map.score);
			const float scW = textW(bold, f1, scoreBuf);
			drawCenteredText(draw, bold, f1, {gMin.x - scW - 5.0f * u, y1}, sCol, scoreBuf);

			const float y2 = topY + 25.5f * u;
			char unkBuf[24];
			std::snprintf(unkBuf, sizeof(unkBuf), "Unk %d", map.unknownRooms);
			drawCenteredText(draw, regular, f2, {leftX, y2}, muted, unkBuf);

			float cx = leftX + textW(regular, f2, unkBuf) + 9.0f * u;
			drawCenteredText(draw, regular, f2, {cx, y2}, muted, "M");
			cx += textW(regular, f2, "M") + 5.5f * u;
			if (map.mimic) drawVectorCheck(draw, {cx, y2}, 3.4f * u, greenCol, std::max(1.3f, 1.55f * u), false);
			else drawVectorCross(draw, {cx, y2}, 3.2f * u, redCol, std::max(1.3f, 1.55f * u), false);

			cx += 9.5f * u;
			drawCenteredText(draw, regular, f2, {cx, y2}, muted, "P");
			cx += textW(regular, f2, "P") + 5.5f * u;
			if (map.prince) drawVectorCheck(draw, {cx, y2}, 3.4f * u, greenCol, std::max(1.3f, 1.55f * u), false);
			else drawVectorCross(draw, {cx, y2}, 3.2f * u, redCol, std::max(1.3f, 1.55f * u), false);

			char cryptBuf[28];
			if (map.deaths > 0) std::snprintf(cryptBuf, sizeof(cryptBuf), "D:%d  C:%d/5", map.deaths, map.crypts);
			else std::snprintf(cryptBuf, sizeof(cryptBuf), "Crypts %d/5", map.crypts);
			const float crW = textW(bold, f2, cryptBuf);
			drawCenteredText(draw, bold, f2, {rightX - crW, y2}, map.crypts >= 5 ? greenCol : (map.crypts > 0 ? yellowCol : redCol), cryptBuf);

			const float barY = topY + 35.5f * u;
			const float barH = std::max(2.2f, 3.0f * u);
			const float barW = rightX - leftX;
			draw->AddRectFilled({leftX, barY}, {rightX, barY + barH}, IM_COL32(255, 255, 255, 22), barH * 0.5f);
			const float fillRatio = std::clamp(map.score / 307.0f, 0.0f, 1.0f);
			if (fillRatio > 0.01f) {
				draw->AddRectFilled({leftX, barY}, {leftX + barW * fillRatio, barY + barH}, sCol, barH * 0.5f);
			}
			const float sTickX = leftX + barW * (270.0f / 307.0f);
			const float spTickX = leftX + barW * (300.0f / 307.0f);
			draw->AddLine({sTickX, barY - 1.0f * u}, {sTickX, barY + barH + 1.0f * u}, IM_COL32(255, 255, 255, 110), 1.0f);
			draw->AddLine({spTickX, barY - 1.0f * u}, {spTickX, barY + barH + 1.0f * u}, IM_COL32(255, 255, 255, 155), 1.0f);
		}
	}
}

}
