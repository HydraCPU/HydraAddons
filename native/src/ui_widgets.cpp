#include "ui_layout.h"
#include <algorithm>
#include <charconv>
#include <cmath>
#include <cstdio>

namespace hydra {

constexpr float fieldStride = 56.f;
constexpr float optionStride = 28.f;
constexpr float optionPadding = 4.f;
constexpr float listGap = 4.f;

static float optionListHeight(const SettingUi& setting) {
	return (setting.options.size() * optionStride + 2 * optionPadding) * setting.expansion;
}

float rowHeight(const MenuFrame& frame, const SettingUi& setting) {
	if (setting.type == "COLOR") return (setting.expansion > 0 ? kColorExpanded : kColorRow) * frame.scale;
	if (setting.type == "TOGGLE" || setting.type == "POSITION") return 36.f * frame.scale;
	if (setting.type == "RANGE" || setting.type == "SLIDER") return 46.f * frame.scale;
	if (setting.type != "DROPDOWN" || setting.options.empty()) return fieldStride * frame.scale;
	return (fieldStride + listGap * setting.expansion + optionListHeight(setting)) * frame.scale;
}

static void toggle(MenuFrame& frame, const PanelLayout& panel, ModuleUi& module, SettingUi& setting, float rowY,
				   const std::string& animationKey) {
	const float rowHeightPx = rowHeight(frame, setting);
	drawCenteredText(frame.drawList, frame.regular, 12.0f * frame.scale,
					 ImVec2(panel.contentX, rowY + rowHeightPx * 0.5f), frame.textWhite, setting.label.c_str());
	const float toggleWidth = 36.0f * frame.scale;
	const float toggleHeight = 20.0f * frame.scale;
	const ImVec2 toggleMin(panel.contentX + panel.contentWidth - toggleWidth,
						   rowY + (rowHeightPx - toggleHeight) * 0.5f);
	const ImVec2 toggleMax(toggleMin.x + toggleWidth, toggleMin.y + toggleHeight);
	const bool inList = frame.mouse.y >= panel.listTop && frame.mouse.y < panel.listBottom;
	const bool tHovered = inList && inRect(frame.mouse, toggleMin, toggleMax);
	const float tHover =
		frame.state.anim("sethover|" + animationKey, tHovered ? 1.0f : 0.0f, kAnimFast, frame.deltaTime);
	const float tAnim =
		frame.state.anim("settoggle|" + animationKey, setting.toggle ? 1.0f : 0.0f, kAnimFast, frame.deltaTime);
	drawToggle(frame.drawList, toggleMin, frame.scale, tAnim, tHover, frame.alpha);
	if (frame.clickedLeft && tHovered && !frame.clickConsumed) {
		setting.toggle = !setting.toggle;
		setting.value = setting.toggle ? 1.0 : 0.0;
		frame.state.events.push_back({"value", module.id, setting.id, setting.toggle ? "true" : "false"});
		frame.clickConsumed = true;
	}
}

static void keybind(MenuFrame& frame, const PanelLayout& panel, ModuleUi& module, SettingUi& setting, float rowY,
					const std::string& animationKey) {
	const float labelCenter = rowY + 9.0f * frame.scale;
	drawCenteredText(frame.drawList, frame.regular, frame.labelSize, ImVec2(panel.contentX, labelCenter),
					 frame.textMuted, setting.label.c_str());
	const ImVec2 boxMin(panel.contentX, rowY + 21.0f * frame.scale);
	const ImVec2 boxMax(panel.contentX + panel.contentWidth, rowY + 49.0f * frame.scale);
	const bool inList = frame.mouse.y >= panel.listTop && frame.mouse.y < panel.listBottom;
	const bool hovered = inList && inRect(frame.mouse, boxMin, boxMax);
	const bool listening = frame.state.captureModule == module.id && frame.state.captureSetting == setting.id;
	const float hoverAnim =
		frame.state.anim("kbhover|" + animationKey, hovered ? 1.0f : 0.0f, kAnimFast, frame.deltaTime);
	const float pulse = listening ? 0.5f + 0.5f * std::sin(static_cast<float>(ImGui::GetTime()) * 6.0f) : 0.0f;
	frame.drawList->AddRectFilled(boxMin, boxMax, rgba(255, 255, 255, (14.0f + 8.0f * hoverAnim) * frame.alpha),
								  7.0f * frame.scale);
	const ImU32 boxBorder = listening ? rgba(255, 255, 255, (110.0f + 120.0f * pulse) * frame.alpha)
									  : mixColor(frame.borderSoft, frame.borderStrong, hoverAnim);
	frame.drawList->AddRect(boxMin, boxMax, boxBorder, 7.0f * frame.scale, listening ? 1.5f : 1.0f, 0);
	const std::string label = listening ? "Press a key..." : glfwKeyName(setting.key);
	drawCenteredText(frame.drawList, frame.regular, frame.labelSize,
					 ImVec2(boxMin.x + 10.0f * frame.scale, (boxMin.y + boxMax.y) * 0.5f),
					 listening ? frame.textMuted : frame.textWhite, label.c_str());
	if (frame.clickedLeft && hovered && !frame.clickConsumed) {
		frame.state.captureModule = module.id;
		frame.state.captureSetting = setting.id;
		frame.clickConsumed = true;
	}
}

static void options(MenuFrame& frame, const PanelLayout& panel, ModuleUi& module, SettingUi& setting,
					const std::string& animationKey, ImVec2 fieldMin, ImVec2 fieldMax, int index, bool isOpen) {
	const float optionsH = optionListHeight(setting) * frame.scale;
	const ImVec2 listMin(fieldMin.x, fieldMax.y + listGap * setting.expansion * frame.scale);
	const ImVec2 listMax(fieldMax.x, listMin.y + optionsH);
	frame.drawList->AddRectFilled(listMin, listMax, rgba(28, 28, 33, 250 * frame.alpha), 7.0f * frame.scale);
	frame.drawList->AddRect(listMin, listMax, rgba(255, 255, 255, 28 * frame.alpha), 7.0f * frame.scale, 1.0f, 0);
	frame.drawList->PushClipRect(listMin, listMax, true);
	const bool inList = frame.mouse.y >= panel.listTop && frame.mouse.y < panel.listBottom;
	for (size_t i = 0; i < setting.options.size(); ++i) {
		const float oy0 = listMin.y + (optionPadding + i * optionStride) * frame.scale;
		const ImVec2 optMin(listMin.x + 4.0f * frame.scale, oy0 + 2.0f * frame.scale);
		const ImVec2 optMax(listMax.x - 4.0f * frame.scale, oy0 + (optionStride - 2.f) * frame.scale);
		const bool optHovered = isOpen && inList && optMax.y <= listMax.y && inRect(frame.mouse, optMin, optMax);
		const float optHover = frame.state.anim("ddopt|" + animationKey + "|" + std::to_string(i),
												optHovered ? 1.0f : 0.0f, kAnimFast, frame.deltaTime);
		if (optHover > 0.01f) {
			frame.drawList->AddRectFilled(optMin, optMax, rgba(255, 255, 255, 6.0f * optHover * frame.alpha),
										  5.0f * frame.scale);
		}
		const bool selected = static_cast<int>(i) == index;
		const ImU32 optColor = selected ? frame.textWhite : mixColor(frame.textMuted, frame.textWhite, optHover);
		drawCenteredText(frame.drawList, selected ? frame.semibold : frame.regular, frame.labelSize,
						 ImVec2(optMin.x + 8.0f * frame.scale, (optMin.y + optMax.y) * 0.5f), optColor,
						 setting.options[i].c_str());
		if (frame.clickedLeft && optHovered && !frame.clickConsumed) {
			setting.value = static_cast<double>(i);
			frame.state.events.push_back({"value", module.id, setting.id, std::to_string(i)});
			frame.state.openDropdown.clear();
			frame.clickConsumed = true;
		}
	}
	frame.drawList->PopClipRect();
}

static void dropdown(MenuFrame& frame, const PanelLayout& panel, ModuleUi& module, SettingUi& setting, float rowY,
					 const std::string& animationKey) {
	const float labelCenter = rowY + 9.0f * frame.scale;
	const std::string dropdownId = module.id + "\x1f" + setting.id;
	const bool isOpen = frame.state.openDropdown == dropdownId;
	drawCenteredText(frame.drawList, frame.regular, frame.labelSize, ImVec2(panel.contentX, labelCenter),
					 frame.textMuted, setting.label.c_str());
	const ImVec2 fieldMin(panel.contentX, rowY + 21.0f * frame.scale);
	const ImVec2 fieldMax(panel.contentX + panel.contentWidth, rowY + 49.0f * frame.scale);
	const bool inList = frame.mouse.y >= panel.listTop && frame.mouse.y < panel.listBottom;
	const bool hovered = inList && inRect(frame.mouse, fieldMin, fieldMax);
	const float hoverAnim =
		frame.state.anim("ddhover|" + animationKey, hovered ? 1.0f : 0.0f, kAnimFast, frame.deltaTime);
	const float expansion = setting.expansion;
	frame.drawList->AddRectFilled(
		fieldMin, fieldMax,
		mixColor(rgba(255, 255, 255, 14 * frame.alpha), rgba(255, 255, 255, 22 * frame.alpha), hoverAnim),
		7.0f * frame.scale);
	frame.drawList->AddRect(fieldMin, fieldMax,
							mixColor(frame.borderSoft, frame.borderStrong, std::max(hoverAnim, expansion)),
							7.0f * frame.scale, 1.0f, 0);
	const int index =
		std::clamp(static_cast<int>(setting.value), 0, std::max(0, static_cast<int>(setting.options.size()) - 1));
	const std::string current = setting.options.empty() ? "" : setting.options[index];
	const float fieldCenter = (fieldMin.y + fieldMax.y) * 0.5f;
	drawCenteredText(frame.drawList, frame.regular, frame.labelSize,
					 ImVec2(fieldMin.x + 10.0f * frame.scale, fieldCenter), frame.textWhite, current.c_str());

	const ImVec2 chevCenter(fieldMax.x - 15.0f * frame.scale, fieldCenter);
	const float arrowHalf = (1.0f - 2.0f * expansion) * 1.75f * frame.scale;
	frame.drawList->AddLine(ImVec2(chevCenter.x - 3.5f * frame.scale, chevCenter.y - arrowHalf),
							ImVec2(chevCenter.x, chevCenter.y + arrowHalf), frame.textMuted, 1.4f * frame.scale);
	frame.drawList->AddLine(ImVec2(chevCenter.x + 3.5f * frame.scale, chevCenter.y - arrowHalf),
							ImVec2(chevCenter.x, chevCenter.y + arrowHalf), frame.textMuted, 1.4f * frame.scale);

	if (frame.clickedLeft && hovered && !frame.clickConsumed) {
		frame.state.openDropdown = isOpen ? "" : dropdownId;
		frame.clickConsumed = true;
	}

	if (expansion > 0.01f && !setting.options.empty()) {
		options(frame, panel, module, setting, animationKey, fieldMin, fieldMax, index, isOpen);
	}
}

static std::string formatDouble(double value) {
	char buf[64];
	const auto [ptr, ec] = std::to_chars(buf, buf + sizeof(buf), value, std::chars_format::fixed, 6);
	return ec == std::errc{} ? std::string(buf, ptr) : "0.000000";
}

static void dragSlider(MenuFrame& frame, const PanelLayout& panel, ModuleUi& module, SettingUi& setting, bool range,
					   double span) {
	if (!ImGui::IsMousePosValid(&frame.mouse) || span < 0.0) return;
	const double frac = std::clamp((frame.mouse.x - panel.contentX) / std::max(1.0f, panel.contentWidth), 0.0f, 1.0f);
	double raw = setting.min + (setting.quadratic ? frac * frac : frac) * span;
	if (setting.step > 0.0) {
		const double stepped = std::round((raw - setting.min) / setting.step) * setting.step + setting.min;
		if (std::isfinite(stepped)) raw = stepped;
	}
	if (!std::isfinite(raw)) return;
	raw = std::clamp(std::round(raw * 1000000.0) / 1000000.0, setting.min, setting.max);
	if (frame.state.chooseThumb && raw != setting.value) {
		frame.state.dragUpper = raw > setting.value;
		frame.state.chooseThumb = false;
	}
	if (range) raw = frame.state.dragUpper ? std::max(raw, setting.value) : std::min(raw, setting.upper);
	double& thumb = frame.state.dragUpper ? setting.upper : setting.value;
	if (raw != thumb) {
		thumb = raw;
		if (range) {
			frame.state.events.push_back({"range", module.id, setting.id,
				std::to_string(std::llround(setting.value)), std::to_string(std::llround(setting.upper))});
		} else {
			frame.state.events.push_back({"value", module.id, setting.id, formatDouble(raw)});
		}
	}
}

static void sliderLabel(MenuFrame& frame, const PanelLayout& panel, SettingUi& setting, float labelCenter, bool range) {
	char valueText[64];
	const char* space = setting.unit.empty() || setting.unit == "%" ? "" : " ";
	if (range) {
		std::snprintf(valueText, sizeof(valueText), "%.0f – %.0f%s%s", setting.value, setting.upper, space,
					  setting.unit.c_str());
	} else {
		const int decimals = decimalPlaces(setting.step);
		std::snprintf(valueText, sizeof(valueText), "%.*f%s%s", decimals, setting.value, space,
					  setting.unit.c_str());
	}
	drawCenteredText(frame.drawList, frame.regular, frame.labelSize, ImVec2(panel.contentX, labelCenter),
					 frame.textWhite, setting.label.c_str());
	const float valueW = frame.regular->CalcTextSizeA(frame.labelSize, FLT_MAX, 0.0f, valueText).x;
	drawCenteredText(frame.drawList, frame.regular, frame.labelSize,
					 ImVec2(panel.contentX + panel.contentWidth - valueW, labelCenter), frame.textMuted, valueText);
}

static void slider(MenuFrame& frame, const PanelLayout& panel, ModuleUi& module, SettingUi& setting, float rowY,
				   const std::string& animationKey) {
	const bool range = setting.type == "RANGE";
	const float trackY = rowY + 28.0f * frame.scale;
	const float trackH = 5.0f * frame.scale;
	const ImVec2 trackMin(panel.contentX, trackY);
	const ImVec2 trackMax(panel.contentX + panel.contentWidth, trackY + trackH);
	const double span = setting.max - setting.min;
	const auto xAt = [&](double value) {
		const double t = span > 0 ? std::clamp((value - setting.min) / span, 0.0, 1.0) : 0.0;
		return panel.contentX + panel.contentWidth * static_cast<float>(setting.quadratic ? std::sqrt(t) : t);
	};
	const ImVec2 hitMin(panel.contentX - 8.0f * frame.scale, std::max(panel.listTop, trackY - 10.0f * frame.scale));
	const ImVec2 hitMax(panel.contentX + panel.contentWidth + 8.0f * frame.scale,
						std::min(panel.listBottom, trackY + trackH + 10.0f * frame.scale));
	const bool hovered = inRect(frame.mouse, hitMin, hitMax);
	if (frame.clickedLeft && hovered && !frame.clickConsumed) {
		frame.state.draggingSlider = true;
		frame.state.dragModule = module.id;
		frame.state.dragSetting = setting.id;
		frame.state.chooseThumb = range && setting.value == setting.upper;
		frame.state.dragUpper = range && frame.mouse.x > (xAt(setting.value) + xAt(setting.upper)) * 0.5f;
		frame.clickConsumed = true;
	}
	const bool activeDrag =
		frame.state.draggingSlider && frame.state.dragModule == module.id && frame.state.dragSetting == setting.id;
	const float hoverAnim = frame.state.anim("sliderhover|" + animationKey, (hovered || activeDrag) ? 1.0f : 0.0f,
											 kAnimFast, frame.deltaTime);
	if (activeDrag && (frame.mouseDown || frame.mouseReleased)) {
		dragSlider(frame, panel, module, setting, range, span);
	}
	sliderLabel(frame, panel, setting, rowY + 9.0f * frame.scale, range);
	const float left = range ? xAt(setting.value) : panel.contentX;
	const float right = xAt(range ? setting.upper : setting.value);
	frame.drawList->AddRectFilled(trackMin, trackMax, rgba(255, 255, 255, 26 * frame.alpha), trackH * 0.5f);
	if (right > left + 1.0f) {
		frame.drawList->AddRectFilled(ImVec2(left, trackY), ImVec2(right, trackMax.y),
									  rgba(246, 247, 250, 235 * frame.alpha), trackH * 0.5f);
	}
	const auto drawThumb = [&](float x) {
		const ImVec2 center(x, trackY + trackH * 0.5f);
		const float thumbRadius = (5.5f + 1.5f * hoverAnim) * frame.scale;
		frame.drawList->AddCircleFilled(center, thumbRadius + 2.0f * frame.scale, rgba(0, 0, 0, 50 * frame.alpha), 24);
		frame.drawList->AddCircleFilled(center, thumbRadius, frame.textWhite, 24);
	};
	if (range && left != right) drawThumb(left);
	drawThumb(right);
}

static void positionButton(MenuFrame& frame, const PanelLayout& panel, ModuleUi& module, SettingUi& setting, float y) {
	const float s = frame.scale;
	const ImVec2 min(panel.contentX, y + 3 * s);
	const ImVec2 max(min.x + panel.contentWidth, y + 33 * s);
	const bool over = inRect(frame.mouse, min, max) && frame.mouse.y >= panel.listTop && frame.mouse.y < panel.listBottom;
	frame.drawList->AddRectFilled(min, max, rgba(255, 255, 255, (over ? 27 : 14) * frame.alpha), 7 * s);
	frame.drawList->AddRect(min, max, frame.borderStrong, 7 * s);
	const float width = frame.semibold->CalcTextSizeA(frame.labelSize, FLT_MAX, 0, setting.label.c_str()).x;
	drawCenteredText(frame.drawList, frame.semibold, frame.labelSize, {(min.x + max.x - width) / 2, y + 18 * s},
					 frame.textWhite, setting.label.c_str());
	if (over && frame.clickedLeft && !frame.clickConsumed) {
		frame.clickConsumed = true;
		frame.state.cancelInput();
		frame.state.editor = {module.id, setting.id};
	}
}

void drawSetting(MenuFrame& frame, const PanelLayout& panel, ModuleUi& module, SettingUi& setting, float rowY) {
	const std::string animationKey = module.id + "|" + setting.id;

	if (setting.type == "COLOR")
		drawColorPicker(frame, panel, module, setting, rowY);
	else if (setting.type == "POSITION")
		positionButton(frame, panel, module, setting, rowY);
	else if (setting.type == "TOGGLE")
		toggle(frame, panel, module, setting, rowY, animationKey);
	else if (setting.type == "KEYBIND")
		keybind(frame, panel, module, setting, rowY, animationKey);
	else if (setting.type == "DROPDOWN")
		dropdown(frame, panel, module, setting, rowY, animationKey);
	else if (setting.type == "RANGE" || setting.type == "SLIDER")
		slider(frame, panel, module, setting, rowY, animationKey);
}

}
