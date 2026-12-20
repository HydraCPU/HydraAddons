#include "ui_layout.h"
#include <algorithm>
#include <cmath>
#include <cstdio>

namespace hydra {

PanelLayout::PanelLayout(MenuFrame& frame) {
	width = 320.0f * frame.scale;
	constexpr float duration = 0.25f;
	const float direction = frame.state.openModule.empty() ? -1.0f : 1.0f;
	float& phase = frame.state.panelPhase;
	phase = std::clamp(phase + direction * frame.deltaTime / duration, 0.0f, 1.0f);
	if (phase == 0.0f) frame.state.displayedModule.clear();
	progress = phase * phase * (3.0f - 2.0f * phase);
	revealed = width * progress;
	min = ImVec2(frame.winMax.x - revealed, frame.winMin.y);
	max = frame.winMax;
	padding = 20.0f * frame.scale;
	contentX = min.x + padding;
	contentWidth = width - padding * 2.0f;
	listTop = frame.dividerY + 10.0f * frame.scale;
	listBottom = max.y - 14.0f * frame.scale;
}

static void drawHeader(MenuFrame& frame, const PanelLayout& panel, ModuleUi& module) {
	frame.drawList->AddText(frame.semibold, 16.0f * frame.scale,
							ImVec2(panel.contentX, frame.headerBase - 12.8f * frame.scale), frame.textWhite,
							module.name.c_str());

	const ImVec2 closeCenter(panel.min.x + panel.width - 26.0f * frame.scale, frame.headerCenter);
	if (!module.settingsOnly) {
		const ImVec2 min(closeCenter.x - 58 * frame.scale, frame.headerCenter - 10 * frame.scale);
		const ImVec2 max(min.x + 36 * frame.scale, min.y + 20 * frame.scale);
		const bool over = inRect(frame.mouse, min, max);
		const float progress = frame.state.anim("headerToggle|" + module.id, module.enabled ? 1.f : 0.f,
												kAnimFast, frame.deltaTime);
		drawToggle(frame.drawList, min, frame.scale, progress, over ? 1.f : 0.f, frame.alpha);
		if (frame.clickedLeft && over && !frame.clickConsumed) {
			frame.state.toggle(module);
			frame.clickConsumed = true;
		}
	}
	const float closeR = 9.0f * frame.scale;
	const bool closeHovered =
		std::hypot(frame.mouse.x - closeCenter.x, frame.mouse.y - closeCenter.y) <= closeR + 4.0f * frame.scale;
	const float closeHover = frame.state.anim("closehover", closeHovered ? 1.0f : 0.0f, kAnimFast, frame.deltaTime);
	if (closeHover > 0.01f) {
		frame.drawList->AddCircleFilled(closeCenter, closeR + 3.0f * frame.scale,
										rgba(255, 255, 255, 22 * closeHover * frame.alpha * panel.progress), 24);
	}
	const float cross = 3.6f * frame.scale;
	const ImU32 crossColor = mixColor(frame.textMuted, frame.textWhite, closeHover);
	frame.drawList->AddLine(ImVec2(closeCenter.x - cross, closeCenter.y - cross),
							ImVec2(closeCenter.x + cross, closeCenter.y + cross), crossColor, 1.5f * frame.scale);
	frame.drawList->AddLine(ImVec2(closeCenter.x + cross, closeCenter.y - cross),
							ImVec2(closeCenter.x - cross, closeCenter.y + cross), crossColor, 1.5f * frame.scale);
	if (frame.clickedLeft && closeHovered && !frame.clickConsumed) {
		frame.state.setPanel("");
		frame.clickConsumed = true;
	}

	frame.drawList->PushClipRect(ImVec2(panel.min.x, frame.headerCenter + 6.0f * frame.scale),
								 ImVec2(panel.max.x, frame.dividerY - 3.0f * frame.scale), true);
	frame.drawList->AddText(frame.regular, 11.0f * frame.scale,
							ImVec2(panel.contentX, frame.subBase - 8.8f * frame.scale), frame.textMuted,
							module.description.c_str(), nullptr, panel.width - panel.padding * 2.0f);
	frame.drawList->PopClipRect();
	frame.drawList->AddLine(ImVec2(panel.contentX, frame.dividerY), ImVec2(panel.contentX + panel.contentWidth, frame.dividerY),
							rgba(255, 255, 255, 16 * frame.alpha), 1.0f);
}

static void drawSettings(MenuFrame& frame, const PanelLayout& panel, ModuleUi& module) {
	const float listHeight = std::max(1.0f, panel.listBottom - panel.listTop);

	frame.drawList->PushClipRect(ImVec2(panel.min.x, panel.listTop), ImVec2(panel.max.x, panel.listBottom), true);

	float totalHeight = 0.0f;

	for (auto& setting : module.settings) {
		if (setting.type == "DROPDOWN") {
			const auto id = module.id + "\x1f" + setting.id;
			const bool open = frame.state.openDropdown == id;
			setting.expansion = frame.state.anim("dd|" + id, open ? 1.f : 0.f, 24.f, frame.deltaTime);
		}
		totalHeight += rowHeight(frame, setting);
	}
	totalHeight += 10.0f * frame.scale;

	if (!frame.state.openModule.empty() && inRect(frame.mouse, ImVec2(panel.min.x, panel.listTop), ImVec2(panel.max.x, panel.listBottom)) &&
		frame.io.MouseWheel != 0.0f) {
		frame.state.panelScrollTarget -= frame.io.MouseWheel * 50.0f * frame.scale;
	}
	const float maxScroll = std::max(0.0f, totalHeight - listHeight);
	frame.state.panelScrollTarget = std::clamp(frame.state.panelScrollTarget, 0.0f, maxScroll);
	frame.state.panelScroll +=
		(frame.state.panelScrollTarget - frame.state.panelScroll) * (1.0f - std::exp(-18.0f * frame.deltaTime));

	float rowY = panel.listTop + 6.0f * frame.scale - frame.state.panelScroll;
	for (auto& setting : module.settings) {
		const float height = rowHeight(frame, setting);
		if (rowY + height >= panel.listTop && rowY <= panel.listBottom)
			drawSetting(frame, panel, module, setting, rowY);
		rowY += height;
	}
	frame.drawList->PopClipRect();

	if (maxScroll > 0.5f) {
		const float trackX = panel.min.x + panel.width - 8.0f * frame.scale;
		const float trackTop = panel.listTop + 4.0f * frame.scale;
		const float trackBottom = panel.listBottom - 4.0f * frame.scale;
		const float trackH = trackBottom - trackTop;
		const float thumbH = std::max(24.0f * frame.scale, trackH * (listHeight / totalHeight));
		const float thumbY = trackTop + (trackH - thumbH) * (frame.state.panelScroll / maxScroll);
		frame.drawList->AddRectFilled(ImVec2(trackX, trackTop), ImVec2(trackX + 3.0f * frame.scale, trackBottom),
									  rgba(255, 255, 255, 18 * frame.alpha), 2.0f * frame.scale);
		frame.drawList->AddRectFilled(ImVec2(trackX, thumbY), ImVec2(trackX + 3.0f * frame.scale, thumbY + thumbH),
									  rgba(255, 255, 255, 120 * frame.alpha), 2.0f * frame.scale);
	}
}

void drawPanel(MenuFrame& frame, const PanelLayout& panel) {
	const float panelOpacity =
		frame.alpha * std::clamp((panel.revealed - 2.0f * frame.radius - 2.0f) / (64.0f * frame.scale), 0.0f, 1.0f);
	if (panelOpacity <= 0.0f) return;
	roundedGradient(frame.drawList, panel.min, panel.max, rgba(24, 24, 28, 250 * panelOpacity),
					rgba(15, 15, 18, 252 * panelOpacity), frame.radius);
	frame.drawList->AddRect(panel.min, panel.max, rgba(255, 255, 255, 18 * panelOpacity), frame.radius);
	ModuleUi* module = frame.state.findModule(frame.state.displayedModule);

	if (!module) return;
	const int firstVertex = frame.drawList->VtxBuffer.Size;
	if (frame.state.openModule.empty()) frame.clickConsumed = true;
	frame.drawList->PushClipRect(ImVec2(panel.min.x, frame.winMin.y + frame.radius),
								 ImVec2(panel.max.x, panel.max.y - frame.radius), true);
	const bool dismiss = frame.clickedLeft && !frame.clickConsumed && !inRect(frame.mouse, panel.min, panel.max);
	if (dismiss) frame.clickConsumed = true;

	drawHeader(frame, panel, *module);
	drawSettings(frame, panel, *module);
	frame.drawList->PopClipRect();
	if (panel.progress < 1.0f) {
		for (int i = firstVertex; i < frame.drawList->VtxBuffer.Size; ++i) {
			auto& color = frame.drawList->VtxBuffer[i].col;
			const auto opacity = static_cast<ImU32>(((color & IM_COL32_A_MASK) >> IM_COL32_A_SHIFT) * panel.progress);
			color = (color & ~IM_COL32_A_MASK) | (opacity << IM_COL32_A_SHIFT);
		}
	}
	if (dismiss) frame.state.setPanel("");
}

}
