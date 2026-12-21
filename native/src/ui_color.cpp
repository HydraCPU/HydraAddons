#include "ui_layout.h"
#include <algorithm>
#include <array>
#include <cstdio>

namespace hydra {

void ColorPicker::select(int color) {
	if (rgb == color) return;
	rgb = color;
	float h, s, v;
	ImGui::ColorConvertRGBtoHSV((rgb >> 16) / 255.f, ((rgb >> 8) & 255) / 255.f, (rgb & 255) / 255.f, h, s, v);
	if (s > 0) hue = h;
	if (v > 0) saturation = s;
	brightness = v;
}

void ColorPicker::updateRgb() {
	float r, g, b;
	ImGui::ColorConvertHSVtoRGB(hue, saturation, brightness, r, g, b);
	rgb = (int(std::round(r * 255)) << 16) | (int(std::round(g * 255)) << 8) | int(std::round(b * 255));
}

static ImU32 tint(int rgb, float alpha) {
	return rgba(rgb >> 16, (rgb >> 8) & 255, rgb & 255, 255 * alpha);
}

static ImU32 hueColor(float hue, float alpha) {
	float r, g, b;
	ImGui::ColorConvertHSVtoRGB(hue, 1, 1, r, g, b);
	return ImGui::ColorConvertFloat4ToU32({r, g, b, alpha});
}

static void drawHeader(MenuFrame& frame, const PanelLayout& panel, const SettingUi& setting, float y, int rgb) {
	const float s = frame.scale;
	const float right = panel.contentX + panel.contentWidth;
	drawCenteredText(frame.drawList, frame.regular, frame.labelSize, {panel.contentX, y}, frame.textWhite, setting.label.c_str());
	char text[8];
	std::snprintf(text, sizeof(text), "#%06X", static_cast<unsigned>(rgb));
	const float width = frame.regular->CalcTextSizeA(frame.labelSize, FLT_MAX, 0, text).x;
	drawCenteredText(frame.drawList, frame.regular, frame.labelSize, {right - width - 34 * s, y}, frame.textMuted, text);
	const ImVec2 min(right - 25 * s, y - 8 * s), max(right, y + 8 * s);
	frame.drawList->AddRectFilled(min, max, tint(rgb, frame.alpha), 4 * s);
	frame.drawList->AddRect(min, max, frame.borderStrong, 4 * s);
}

static void drawPresets(MenuFrame& frame, const PanelLayout& panel, ColorPicker& picker, float y) {
	constexpr std::array colors{0xFFFFFF, 0xFF5252, 0xFF983E, 0xFFDB49, 0x50E390, 0x40DCFF, 0x548AFF, 0xAE78FF, 0xFF74BB};
	const float s = frame.scale;
	const float radius = 9 * s;
	const float spacing = (panel.contentWidth - 2 * radius) / (colors.size() - 1);
	const bool inList = frame.mouse.y >= panel.listTop && frame.mouse.y < panel.listBottom;
	for (size_t i = 0; i < colors.size(); ++i) {
		const ImVec2 center(panel.contentX + radius + i * spacing, y);
		const bool hovered = inList && std::hypot(frame.mouse.x - center.x, frame.mouse.y - y) <= radius + 2 * s;
		if (hovered && frame.clickedLeft && !frame.clickConsumed) {
			picker.select(colors[i]);
			frame.clickConsumed = true;
		}
		frame.drawList->AddCircleFilled(center, radius, tint(colors[i], frame.alpha), 28);
		if (hovered || picker.rgb == colors[i])
			frame.drawList->AddCircle(center, radius + 2.5f * s, picker.rgb == colors[i] ? frame.textWhite : frame.textMuted, 28, s);
	}
}

static void drawSpectrum(MenuFrame& frame, const ColorPicker& picker, ImVec2 min, ImVec2 max, float hueY) {
	const float s = frame.scale;
	const float width = max.x - min.x;
	auto* draw = frame.drawList;
	roundedGradient(draw, min, max, tint(0xFFFFFF, frame.alpha), hueColor(picker.hue, frame.alpha), 7 * s, true);
	roundedGradient(draw, min, max, 0, tint(0, frame.alpha), 7 * s);
	draw->AddRect(min, max, frame.borderStrong, 7 * s);
	for (int i = 0; i < 6; ++i) {
		const ImU32 left = hueColor(i / 6.f, frame.alpha);
		const ImU32 right = hueColor((i + 1) / 6.f, frame.alpha);
		draw->AddRectFilledMultiColor({min.x + width * i / 6, hueY - 5 * s}, {min.x + width * (i + 1) / 6, hueY + 5 * s},
									  left, right, right, left);
	}
	const auto marker = [&](ImVec2 center, float radius, ImU32 color) {
		draw->AddCircleFilled(center, radius + s, tint(0, .6f * frame.alpha), 28);
		draw->AddCircleFilled(center, radius, tint(0xFFFFFF, frame.alpha), 28);
		draw->AddCircleFilled(center, radius - 2 * s, color, 28);
	};
	const float x = min.x + width * picker.saturation;
	const float y = max.y - (max.y - min.y) * picker.brightness;
	marker({x, y}, 6 * s, tint(picker.rgb, frame.alpha));
	marker({min.x + width * picker.hue, hueY}, 7 * s, hueColor(picker.hue, frame.alpha));
}

void drawColorPicker(MenuFrame& frame, const PanelLayout& panel, ModuleUi& module, SettingUi& setting, float rowY) {
	const float s = frame.scale;
	const ImVec2 min(panel.contentX, rowY + 36 * s);
	const ImVec2 max(min.x + panel.contentWidth, rowY + 169 * s);
	const float hueY = rowY + 189 * s;
	auto& state = frame.state;
	auto& picker = state.pickers[module.id + "|" + setting.id];
	picker.select(static_cast<int>(setting.value));
	if (frame.clickedLeft && !frame.clickConsumed && frame.mouse.y >= panel.listTop && frame.mouse.y < panel.listBottom) {
		const bool hue = inRect(frame.mouse, {min.x - 6 * s, hueY - 10 * s}, {max.x + 6 * s, hueY + 10 * s});
		if (hue || inRect(frame.mouse, min, max)) {
			state.draggingSlider = true;
			state.dragModule = module.id;
			state.dragSetting = setting.id;
			picker.dragHue = hue;
			frame.clickConsumed = true;
		}
	}
	if (state.draggingSlider && state.dragModule == module.id && state.dragSetting == setting.id &&
		(frame.mouseDown || frame.mouseReleased)) {
		const float fraction = std::clamp((frame.mouse.x - min.x) / panel.contentWidth, 0.f, 1.f);
		if (picker.dragHue) picker.hue = fraction;
		else {
			picker.saturation = fraction;
			picker.brightness = std::clamp((max.y - frame.mouse.y) / (max.y - min.y), 0.f, 1.f);
		}
		picker.updateRgb();
	}
	drawPresets(frame, panel, picker, rowY + 221 * s);
	drawHeader(frame, panel, setting, rowY + 12 * s, picker.rgb);
	drawSpectrum(frame, picker, min, max, hueY);
	if (picker.rgb != setting.value) {
		setting.value = picker.rgb;
		state.events.push_back({"value", module.id, setting.id, std::to_string(picker.rgb)});
	}
}

}
