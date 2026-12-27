#include "hud_panel.h"
#include "ui_layout.h"
#include <algorithm>
#include <cmath>

namespace hydra {

static float textWidth(ImFont* font, float size, const std::string& text) {
	return font->CalcTextSizeA(size, FLT_MAX, 0, text.c_str()).x;
}

static void drawCard(const HudPanel& panel, ImDrawList* draw, ImVec2 pos, ImVec2 size, float s,
					 ImFont* regular, ImFont* bold, bool editing) {
	const ImVec2 end(pos.x + size.x, pos.y + size.y);
	const float left = pos.x + 13 * s;
	const float right = end.x - 13 * s;
	const float title = std::max(1.0f, std::round(13 * s));
	const float label = std::max(1.0f, std::round(12 * s));
	const float small = std::max(1.0f, std::round(10 * s));
	const float mid = pos.y + 17 * s;
	const auto white = IM_COL32(247, 248, 251, 255);
	if (panel.background || editing) {
		roundedGradient(draw, pos, end, IM_COL32(26, 27, 31, 235), IM_COL32(15, 16, 20, 230), 10 * s);
		draw->AddRect(pos, end, IM_COL32(255, 255, 255, editing ? 190 : 40), 10 * s);
	}
	drawCenteredText(draw, bold, title, {left, mid}, white, panel.title.c_str());
	const float statusX = right - textWidth(regular, small, panel.status);
	draw->AddCircleFilled({statusX - 7 * s, mid}, 2.4f * s, IM_COL32(255, 255, 255, panel.status == "Idle" ? 100 : 240));
	drawCenteredText(draw, regular, small, {statusX, mid}, IM_COL32(210, 212, 219, 255), panel.status.c_str());
	draw->AddLine({left, pos.y + 33 * s}, {right, pos.y + 33 * s}, IM_COL32(255, 255, 255, 35));
	float y = pos.y + 49 * s;
	for (const auto& row : panel.rows) {
		const float x = right - textWidth(bold, label, row.value);
		if (!panel.background && !editing) {
			drawCenteredText(draw, regular, label, {left + s, y + s}, IM_COL32_BLACK, row.label.c_str());
			drawCenteredText(draw, bold, label, {x + s, y + s}, IM_COL32_BLACK, row.value.c_str());
		}
		drawCenteredText(draw, regular, label, {left, y}, IM_COL32(194, 197, 205, 255), row.label.c_str());
		drawCenteredText(draw, bold, label, {x, y}, white, row.value.c_str());
		y += 21 * s;
	}
}

static void editPosition(MenuState& state, HudPanel& target, ImVec2& pos, ImVec2 size, ImVec2 limits) {
	auto& editor = state.editor;
	const auto& io = ImGui::GetIO();
	if (io.MouseClicked[0] && inRect(io.MousePos, pos, {pos.x + size.x, pos.y + size.y})) {
		editor.offset = {io.MousePos.x - pos.x, io.MousePos.y - pos.y};
		editor.dragging = true;
	}
	if (!editor.dragging) return;
	if (!ImGui::IsMousePosValid()) {
		if (io.MouseReleased[0] || !io.MouseDown[0]) editor = {};
		return;
	}
	pos.x = std::clamp(io.MousePos.x - editor.offset.x, 0.f, limits.x);
	pos.y = std::clamp(io.MousePos.y - editor.offset.y, 0.f, limits.y);
	if (!io.MouseReleased[0] && io.MouseDown[0]) return;
	auto& anchor = target.anchor;
	if (limits.x > 0) anchor.x = pos.x / limits.x;
	if (limits.y > 0) anchor.y = pos.y / limits.y;
	const auto encode = [](float n) { return std::to_string(std::lround(n * 10000)); };
	state.events.push_back({"position", editor.module, editor.setting, encode(anchor.x), encode(anchor.y)});
	editor = {};
}

static void drawEditOverlay(ImDrawList* draw, ImVec2 screen, ImVec2 pos, float s, ImFont* regular) {
	draw->AddRectFilled({0, 0}, screen, IM_COL32(5, 6, 9, 125));
	const char* hint = "Drag to move   /   Release to save   /   Esc to cancel";
	const float font = std::max(1.0f, std::round(12 * s));
	const float hintWidth = regular->CalcTextSizeA(font, FLT_MAX, 0, hint).x;
	const float pad = 13 * s;
	const float boxLeft = std::max(0.f, (screen.x - hintWidth) * 0.5f - pad);
	const float boxRight = std::min(screen.x, screen.x - boxLeft);
	const float y = pos.y < 55 * s ? screen.y - 30 * s : 30 * s;
	draw->AddRectFilled({boxLeft, y - 15 * s}, {boxRight, y + 15 * s}, IM_COL32(15, 16, 20, 230), 8 * s);
	draw->PushClipRect({boxLeft + 4 * s, y - 15 * s}, {boxRight - 4 * s, y + 15 * s}, true);
	drawCenteredText(draw, regular, font, {std::max(boxLeft + pad, (screen.x - hintWidth) * 0.5f), y}, IM_COL32_WHITE, hint);
	draw->PopClipRect();
}

static void drawCompact(const HudPanel& panel, const std::vector<std::string>& lines, ImDrawList* draw,
						ImVec2 pos, ImVec2 size, float s, ImFont* bold, bool editing) {
	const ImVec2 end(pos.x + size.x, pos.y + size.y);
	if (panel.background || editing) {
		roundedGradient(draw, pos, end, IM_COL32(26, 27, 31, 210), IM_COL32(15, 16, 20, 205), 8 * s);
		draw->AddRect(pos, end, IM_COL32(255, 255, 255, editing ? 190 : 40), 8 * s);
	}
	const float primaryFont = std::max(1.0f, std::round(18 * s));
	const float secondaryFont = std::max(1.0f, std::round(14 * s));
	float y = pos.y + 8 * s;
	for (std::size_t i = 0; i < lines.size(); ++i) {
		const bool isLaser = lines[i].rfind("Laser:", 0) == 0;
		const float font = i == 0 ? primaryFont : secondaryFont;
		const float lineH = i == 0 ? 22 * s : 18 * s;
		const float w = textWidth(bold, font, lines[i]);
		const float x = pos.x + (size.x - w) * 0.5f;
		const float cy = y + lineH * 0.5f;
		const auto color = isLaser ? IM_COL32(255, 196, 112, 255) : IM_COL32(247, 248, 251, 255);
		if (!panel.background && !editing) {
			drawCenteredText(draw, bold, font, {x + s, cy + s}, IM_COL32_BLACK, lines[i].c_str());
		}
		drawCenteredText(draw, bold, font, {x, cy}, color, lines[i].c_str());
		y += lineH + 2 * s;
	}
}

static void drawSinglePanel(MenuState& state, HudPanel& panel, ImDrawList* draw, ImVec2 screen,
							float scale, ImFont* regular, ImFont* bold, bool editing) {
	if (!editing && !panel.visible) return;
	if (panel.style == "dungeon_map") {
		const ImVec2 logical = dungeonMapLogicalSize(panel.dungeon);
		const float s = std::min({scale, screen.x / std::max(1.0f, logical.x), screen.y / std::max(1.0f, logical.y)});
		const ImVec2 size(std::min(screen.x, std::round(logical.x * s)), std::min(screen.y, std::round(logical.y * s)));
		const ImVec2 limits(std::max(0.f, screen.x - size.x), std::max(0.f, screen.y - size.y));
		const float anchorX = std::isfinite(panel.anchor.x) ? std::clamp(panel.anchor.x, 0.f, 1.f) : 0.022f;
		const float anchorY = std::isfinite(panel.anchor.y) ? std::clamp(panel.anchor.y, 0.f, 1.f) : 0.024f;
		ImVec2 pos(std::round(limits.x * anchorX), std::round(limits.y * anchorY));
		if (editing) {
			editPosition(state, panel, pos, size, limits);
			drawEditOverlay(draw, screen, pos, s, regular);
		}
		drawDungeonMap(panel.dungeon, panel.background, draw, pos, size, s, regular, bold, editing);
		return;
	}
	if (panel.style == "compact") {
		static const std::vector<std::string> preview{"140M/210M❤", "Laser: 5.2s"};
		const auto& lines = editing && panel.lines.empty() ? preview : panel.lines;
		if (lines.empty()) return;
		const float primaryFont = std::max(1.0f, std::round(18 * scale));
		const float secondaryFont = std::max(1.0f, std::round(14 * scale));
		float maxW = 60.0f;
		for (std::size_t i = 0; i < lines.size(); ++i) {
			const float font = i == 0 ? primaryFont : secondaryFont;
			maxW = std::max(maxW, textWidth(bold, font, lines[i]) / std::max(0.01f, scale));
		}
		const float width = maxW + 24.0f;
		const float height = 16.0f + 22.0f + (lines.size() > 1 ? (lines.size() - 1) * 20.0f : 0.0f);
		const float s = std::min({scale, screen.x / width, screen.y / height});
		const ImVec2 size(std::min(screen.x, std::round(width * s)), std::min(screen.y, std::round(height * s)));
		const ImVec2 limits(std::max(0.f, screen.x - size.x), std::max(0.f, screen.y - size.y));
		const float anchorX = std::isfinite(panel.anchor.x) ? std::clamp(panel.anchor.x, 0.f, 1.f) : 0.5f;
		const float anchorY = std::isfinite(panel.anchor.y) ? std::clamp(panel.anchor.y, 0.f, 1.f) : 0.35f;
		ImVec2 pos(std::round(limits.x * anchorX), std::round(limits.y * anchorY));
		if (editing) {
			editPosition(state, panel, pos, size, limits);
			drawEditOverlay(draw, screen, pos, s, regular);
		}
		drawCompact(panel, lines, draw, pos, size, s, bold, editing);
		return;
	}
	float width = 196;
	const float titleSize = std::max(1.0f, std::round(13 * scale));
	const float smallSize = std::max(1.0f, std::round(10 * scale));
	width = std::max(width, 46 + (textWidth(bold, titleSize, panel.title) + textWidth(regular, smallSize, panel.status)) / std::max(0.01f, scale));
	for (const auto& row : panel.rows) {
		const float size = std::max(1.0f, std::round(12 * scale));
		width = std::max(width, 46 + (textWidth(regular, size, row.label) + textWidth(bold, size, row.value)) / std::max(0.01f, scale));
	}
	const float height = 45 + 21.f * panel.rows.size();
	const float s = std::min({scale, screen.x / width, screen.y / height});
	const ImVec2 size(std::min(screen.x, std::round(width * s)), std::min(screen.y, std::round(height * s)));
	const ImVec2 limits(std::max(0.f, screen.x - size.x), std::max(0.f, screen.y - size.y));
	const float anchorX = std::isfinite(panel.anchor.x) ? std::clamp(panel.anchor.x, 0.f, 1.f) : 0.f;
	const float anchorY = std::isfinite(panel.anchor.y) ? std::clamp(panel.anchor.y, 0.f, 1.f) : 0.f;
	ImVec2 pos(std::round(limits.x * anchorX), std::round(limits.y * anchorY));
	if (editing) {
		editPosition(state, panel, pos, size, limits);
		drawEditOverlay(draw, screen, pos, s, regular);
	}
	drawCard(panel, draw, pos, size, s, regular, bold, editing);
}

void drawHudPanel(MenuState& state, ImDrawList* draw, ImVec2 screen, float scale, ImFont* regular, ImFont* bold) {
	if (state.editor.active()) {
		HudPanel* target = state.panel.id == state.editor.module ? &state.panel : nullptr;
		if (!target) {
			for (auto& extra : state.extraPanels) {
				if (extra.id == state.editor.module) {
					target = &extra;
					break;
				}
			}
		}
		if (!target) return;
		drawSinglePanel(state, *target, draw, screen, scale, regular, bold, true);
		return;
	}
	drawSinglePanel(state, state.panel, draw, screen, scale, regular, bold, false);
	for (auto& extra : state.extraPanels) {
		drawSinglePanel(state, extra, draw, screen, scale, regular, bold, false);
	}
}

}
