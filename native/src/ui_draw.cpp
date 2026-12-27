#include "glfw_keys.h"
#include "ui_layout.h"
#include <algorithm>
#include <cmath>
#include <cstdint>
#include <cstdio>

namespace hydra {

ImU32 rgba(int r, int g, int b, float a) {
	const float clamped = std::isfinite(a) ? std::clamp(a / 255.0f, 0.0f, 1.0f) : 0.0f;
	return IM_COL32(std::clamp(r, 0, 255), std::clamp(g, 0, 255), std::clamp(b, 0, 255),
					static_cast<int>(clamped * 255.0f + 0.5f));
}

ImU32 mixColor(ImU32 from, ImU32 to, float t) {
	const float scale = std::clamp(t, 0.0f, 1.0f);
	const int fr = (from >> IM_COL32_R_SHIFT) & 0xFF;
	const int fg = (from >> IM_COL32_G_SHIFT) & 0xFF;
	const int fb = (from >> IM_COL32_B_SHIFT) & 0xFF;
	const int fa = (from >> IM_COL32_A_SHIFT) & 0xFF;
	const int tr = (to >> IM_COL32_R_SHIFT) & 0xFF;
	const int tg = (to >> IM_COL32_G_SHIFT) & 0xFF;
	const int tb = (to >> IM_COL32_B_SHIFT) & 0xFF;
	const int ta = (to >> IM_COL32_A_SHIFT) & 0xFF;
	return IM_COL32(static_cast<int>(fr + (tr - fr) * scale), static_cast<int>(fg + (tg - fg) * scale),
					static_cast<int>(fb + (tb - fb) * scale), static_cast<int>(fa + (ta - fa) * scale));
}

void roundedGradient(ImDrawList* drawList, ImVec2 min, ImVec2 max, ImU32 top, ImU32 bottom, float radius, bool horizontal) {
	const int first = drawList->VtxBuffer.Size;
	drawList->AddRectFilled(min, max, IM_COL32_WHITE, radius);
	for (int i = first; i < drawList->VtxBuffer.Size; ++i) {
		auto& vertex = drawList->VtxBuffer[i];
		const float span = horizontal ? (max.x - min.x) : (max.y - min.y);
		const float t = span > 0.0f ? ((horizontal ? (vertex.pos.x - min.x) : (vertex.pos.y - min.y)) / span) : 0.0f;
		const ImU32 color = mixColor(top, bottom, t);
		const ImU32 coverage = (vertex.col & IM_COL32_A_MASK) >> IM_COL32_A_SHIFT;
		const ImU32 opacity = (color & IM_COL32_A_MASK) >> IM_COL32_A_SHIFT;
		vertex.col = (color & ~IM_COL32_A_MASK) | ((opacity * coverage / 255) << IM_COL32_A_SHIFT);
	}
}

void centerTextBlock(ImDrawList* drawList, int first, float centerY) {
	if (first == drawList->VtxBuffer.Size) return;

	float top = drawList->VtxBuffer[first].pos.y;
	float bottom = top;
	for (int i = first + 1; i < drawList->VtxBuffer.Size; ++i) {
		const float y = drawList->VtxBuffer[i].pos.y;
		top = std::min(top, y);
		bottom = std::max(bottom, y);
	}
	const float shift = std::floor(centerY - (top + bottom) * 0.5f + 0.5f);
	if (shift == 0.0f) return;
	for (int i = first; i < drawList->VtxBuffer.Size; ++i)
		drawList->VtxBuffer[i].pos.y += shift;
}

void drawCenteredText(ImDrawList* drawList, ImFont* font, float size, ImVec2 leftCenter, ImU32 color,
					  const char* text) {
	const int first = drawList->VtxBuffer.Size;
	drawList->AddText(font, size, ImVec2(leftCenter.x, leftCenter.y - size * 0.5f), color, text);
	centerTextBlock(drawList, first, leftCenter.y);
}

float easeOutCubic(float t) {
	const float c = 1.0f - std::clamp(t, 0.0f, 1.0f);
	return 1.0f - c * c * c;
}

bool inRect(ImVec2 p, ImVec2 min, ImVec2 max) {
	return p.x >= min.x && p.y >= min.y && p.x <= max.x && p.y <= max.y;
}

void drawIcon(ImDrawList* drawList, const std::string& name, ImVec2 c, float s, ImU32 col, float toggleHeight) {
	const float h = s * 0.5f;
	if (name == "swords") {
		drawList->AddLine(ImVec2(c.x - h, c.y + h), ImVec2(c.x + h, c.y - h), col, toggleHeight);
		drawList->AddLine(ImVec2(c.x + h, c.y + h), ImVec2(c.x - h, c.y - h), col, toggleHeight);
		drawList->AddLine(ImVec2(c.x - h * 0.85f, c.y - h * 0.35f), ImVec2(c.x - h * 0.35f, c.y - h * 0.85f), col,
						  toggleHeight);
		drawList->AddLine(ImVec2(c.x + h * 0.85f, c.y - h * 0.35f), ImVec2(c.x + h * 0.35f, c.y - h * 0.85f), col,
						  toggleHeight);
	} else if (name == "skull") {
		drawList->PathArcTo(ImVec2(c.x, c.y - h * 0.1f), h * 0.88f, 2.55f, 6.875f, 24);
		drawList->PathLineTo(ImVec2(c.x + h * 0.52f, c.y + h * 0.5f));
		drawList->PathLineTo(ImVec2(c.x + h * 0.52f, c.y + h));
		drawList->PathLineTo(ImVec2(c.x - h * 0.52f, c.y + h));
		drawList->PathLineTo(ImVec2(c.x - h * 0.52f, c.y + h * 0.5f));
		drawList->PathStroke(col, toggleHeight, ImDrawFlags_Closed);
		for (float side : {-1.0f, 1.0f}) {
			drawList->AddCircleFilled(ImVec2(c.x + side * h * 0.34f, c.y), h * 0.17f, col, 12);
		}
	} else if (name == "dungeon") {
		const float q = h * 0.44f;
		const float g = h * 0.2f;
		drawList->AddRect(ImVec2(c.x - h, c.y - h), ImVec2(c.x - g, c.y - g), col, 1.0f, 0, toggleHeight);
		drawList->AddRect(ImVec2(c.x + g, c.y - h), ImVec2(c.x + h, c.y - g), col, 1.0f, 0, toggleHeight);
		drawList->AddRect(ImVec2(c.x - h, c.y + g), ImVec2(c.x - g, c.y + h), col, 1.0f, 0, toggleHeight);
		drawList->AddRectFilled(ImVec2(c.x + g, c.y + g), ImVec2(c.x + h, c.y + h), col, 1.0f);
		drawList->AddLine(ImVec2(c.x - g, c.y - h + q), ImVec2(c.x + g, c.y - h + q), col, toggleHeight);
		drawList->AddLine(ImVec2(c.x - h + q, c.y - g), ImVec2(c.x - h + q, c.y + g), col, toggleHeight);
		drawList->AddLine(ImVec2(c.x - g, c.y + h - q), ImVec2(c.x + g, c.y + h - q), col, toggleHeight);
	} else if (name == "eye") {
		drawList->AddBezierQuadratic(ImVec2(c.x - h, c.y), ImVec2(c.x, c.y - h * 1.15f), ImVec2(c.x + h, c.y), col,
									 toggleHeight);
		drawList->AddBezierQuadratic(ImVec2(c.x - h, c.y), ImVec2(c.x, c.y + h * 1.15f), ImVec2(c.x + h, c.y), col,
									 toggleHeight);
		drawList->AddCircleFilled(c, s * 0.16f, col, 16);
	} else if (name == "grid") {
		const float g = h * 0.22f;
		drawList->AddRect(ImVec2(c.x - h, c.y - h), ImVec2(c.x - g, c.y - g), col, 1.5f, 0, toggleHeight);
		drawList->AddRect(ImVec2(c.x + g, c.y - h), ImVec2(c.x + h, c.y - g), col, 1.5f, 0, toggleHeight);
		drawList->AddRect(ImVec2(c.x - h, c.y + g), ImVec2(c.x - g, c.y + h), col, 1.5f, 0, toggleHeight);
		drawList->AddRect(ImVec2(c.x + g, c.y + g), ImVec2(c.x + h, c.y + h), col, 1.5f, 0, toggleHeight);
	} else if (name == "users") {
		drawList->AddCircle(ImVec2(c.x - h * 0.34f, c.y - h * 0.34f), s * 0.17f, col, 18, toggleHeight);
		drawList->AddBezierQuadratic(ImVec2(c.x - h * 0.92f, c.y + h * 0.72f), ImVec2(c.x - h * 0.34f, c.y - h * 0.02f),
									 ImVec2(c.x + h * 0.24f, c.y + h * 0.72f), col, toggleHeight);
		drawList->AddCircle(ImVec2(c.x + h * 0.38f, c.y - h * 0.24f), s * 0.14f, col, 16, toggleHeight);
		drawList->AddBezierQuadratic(ImVec2(c.x + h * 0.04f, c.y + h * 0.72f), ImVec2(c.x + h * 0.44f, c.y + h * 0.08f),
									 ImVec2(c.x + h * 0.94f, c.y + h * 0.72f), col, toggleHeight);
	} else if (name == "user") {
		drawList->AddCircle(ImVec2(c.x, c.y - h * 0.35f), s * 0.22f, col, 20, toggleHeight);
		drawList->AddBezierQuadratic(ImVec2(c.x - h * 0.7f, c.y + h * 0.72f), ImVec2(c.x, c.y - h * 0.05f),
									 ImVec2(c.x + h * 0.7f, c.y + h * 0.72f), col, toggleHeight);
	} else if (name == "folder") {
		const float left = c.x - h * 0.95f;
		const float right = c.x + h * 0.95f;
		const float top = c.y - h * 0.72f;
		const float midTop = c.y - h * 0.32f;
		const float bottom = c.y + h * 0.72f;
		drawList->PathLineTo(ImVec2(left, bottom));
		drawList->PathLineTo(ImVec2(left, top));
		drawList->PathLineTo(ImVec2(c.x - h * 0.18f, top));
		drawList->PathLineTo(ImVec2(c.x + h * 0.08f, midTop));
		drawList->PathLineTo(ImVec2(right, midTop));
		drawList->PathLineTo(ImVec2(right, bottom));
		drawList->PathStroke(col, toggleHeight, ImDrawFlags_Closed);
	} else {
		const float y1 = c.y - h * 0.45f;
		const float y2 = c.y;
		const float y3 = c.y + h * 0.45f;
		drawList->AddLine(ImVec2(c.x - h, y1), ImVec2(c.x + h, y1), col, toggleHeight);
		drawList->AddLine(ImVec2(c.x - h, y2), ImVec2(c.x + h, y2), col, toggleHeight);
		drawList->AddLine(ImVec2(c.x - h, y3), ImVec2(c.x + h, y3), col, toggleHeight);
		drawList->AddCircleFilled(ImVec2(c.x - h * 0.25f, y1), s * 0.13f, col, 12);
		drawList->AddCircleFilled(ImVec2(c.x + h * 0.3f, y2), s * 0.13f, col, 12);
		drawList->AddCircleFilled(ImVec2(c.x - h * 0.05f, y3), s * 0.13f, col, 12);
	}
}

void drawToggle(ImDrawList* drawList, ImVec2 min, float scale, float progress, float hover, float alpha) {
	const float w = 36.0f * scale;
	const float h = 20.0f * scale;
	const float radius = h * 0.5f;
	const ImVec2 max(min.x + w, min.y + h);
	const ImU32 track = mixColor(rgba(255, 255, 255, 40 * alpha), rgba(245, 247, 250, 245 * alpha), progress);
	const ImU32 border = rgba(255, 255, 255, (30.0f + 16.0f * hover) * alpha);
	drawList->AddRectFilled(min, max, track, radius);
	drawList->AddRect(min, max, border, radius, 1.0f, 0);
	const float pad = 2.5f * scale;
	const float knobR = radius - pad;
	const float knobX = min.x + pad + knobR + (w - pad * 2.0f - knobR * 2.0f) * progress;
	const ImVec2 knob(knobX, min.y + radius);
	drawList->AddCircleFilled(ImVec2(knob.x, knob.y + 1.0f * scale), knobR + 0.5f * scale, rgba(0, 0, 0, 60 * alpha),
							  24);
	drawList->AddCircleFilled(knob, knobR,
							  mixColor(rgba(236, 239, 243, 255 * alpha), rgba(14, 14, 17, 255 * alpha), progress), 24);
}

int decimalPlaces(double step) {
	if (step >= 1.0) return 0;
	if (step >= 0.1) return 1;
	return 2;
}

std::string glfwKeyName(int key) {
	if (key == keys::mouseKey(ImGuiMouseButton_Middle)) return "MMB";
	if (key > keys::mouseKey(ImGuiMouseButton_Middle) && key <= keys::mouseKey(keys::LAST_MOUSE_BUTTON))
		return "Mouse " + std::to_string(key - keys::FIRST_MOUSE_KEY + 1);
	switch (key) {
	case 0:
		return "None";
	case keys::SPACE:
		return "Space";
	case keys::APOSTROPHE:
		return "'";
	case keys::COMMA:
		return ",";
	case keys::MINUS:
		return "-";
	case keys::PERIOD:
		return ".";
	case keys::SLASH:
		return "/";
	case keys::SEMICOLON:
		return ";";
	case keys::EQUAL:
		return "=";
	case keys::LEFT_BRACKET:
		return "[";
	case keys::BACKSLASH:
		return "\\";
	case keys::RIGHT_BRACKET:
		return "]";
	case keys::GRAVE_ACCENT:
		return "`";
	case keys::ESCAPE:
		return "Escape";
	case keys::ENTER:
		return "Enter";
	case keys::TAB:
		return "Tab";
	case keys::BACKSPACE:
		return "Backspace";
	case keys::INSERT:
		return "Insert";
	case keys::DELETE_KEY:
		return "Delete";
	case keys::RIGHT:
		return "Right";
	case keys::LEFT:
		return "Left";
	case keys::DOWN:
		return "Down";
	case keys::UP:
		return "Up";
	case keys::PAGE_UP:
		return "Page Up";
	case keys::PAGE_DOWN:
		return "Page Down";
	case keys::HOME:
		return "Home";
	case keys::END:
		return "End";
	case keys::CAPS_LOCK:
		return "Caps Lock";
	case keys::SCROLL_LOCK:
		return "Scroll Lock";
	case keys::NUM_LOCK:
		return "Num Lock";
	case keys::PRINT_SCREEN:
		return "Print Screen";
	case keys::PAUSE:
		return "Pause";
	case keys::LEFT_SHIFT:
		return "Left Shift";
	case keys::LEFT_CONTROL:
		return "Left Ctrl";
	case keys::LEFT_ALT:
		return "Left Alt";
	case keys::LEFT_SUPER:
		return "Left Super";
	case keys::RIGHT_SHIFT:
		return "Right Shift";
	case keys::RIGHT_CONTROL:
		return "Right Ctrl";
	case keys::RIGHT_ALT:
		return "Right Alt";
	case keys::RIGHT_SUPER:
		return "Right Super";
	case keys::MENU:
		return "Menu";
	case keys::WORLD_1:
		return "World 1";
	case keys::WORLD_2:
		return "World 2";
	case keys::KP_DECIMAL:
		return "Num .";
	case keys::KP_DIVIDE:
		return "Num /";
	case keys::KP_MULTIPLY:
		return "Num *";
	case keys::KP_SUBTRACT:
		return "Num -";
	case keys::KP_ADD:
		return "Num +";
	case keys::KP_ENTER:
		return "Num Enter";
	case keys::KP_EQUAL:
		return "Num =";
	default:
		break;
	}
	if (key >= keys::F1 && key <= keys::F25) {
		return "F" + std::to_string(key - keys::F1 + 1);
	}
	if (key >= keys::KP_0 && key <= keys::KP_9) {
		return "Num " + std::to_string(key - keys::KP_0);
	}
	if (key >= keys::A && key <= keys::Z) {
		return std::string(1, static_cast<char>('A' + (key - keys::A)));
	}
	if (key >= keys::D0 && key <= keys::D9) {
		return std::string(1, static_cast<char>('0' + (key - keys::D0)));
	}
	return "Key " + std::to_string(key);
}
}
