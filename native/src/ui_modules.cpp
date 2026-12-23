#include "ui_layout.h"
#include <algorithm>
#include <cmath>
#include <cstdio>

namespace hydra {

static void drawSections(MenuFrame& frame, const CategoryUi& category, float& categoryY, ImVec2 itemMax) {
	const float lineX = frame.winMin.x + 23.0f * frame.scale;
	const float sectionStep = 28.0f * frame.scale;
	frame.drawList->AddLine(ImVec2(lineX, categoryY + 2.0f * frame.scale),
							ImVec2(lineX, categoryY + sectionStep * (category.sections.size() - 0.5f)),
							frame.borderSoft, frame.scale);
	for (const auto& section : category.sections) {
		const ImVec2 rowMin(lineX - 6.0f * frame.scale, categoryY);
		const ImVec2 rowMax(itemMax.x, categoryY + sectionStep);
		const bool over = inRect(frame.mouse, rowMin, rowMax);
		if (over && frame.clickedLeft && !frame.clickConsumed) {
			frame.state.search.reset();
			frame.state.activeSection = section.id;
			frame.state.modulesScroll = 0.0f;
			frame.state.modulesScrollTarget = 0.0f;
			frame.state.setPanel("");
			frame.clickConsumed = true;
		}
		const bool chosen = frame.state.activeSection == section.id;
		const float emphasis = frame.state.anim("section|" + category.id + "|" + section.id,
												chosen ? 1.0f
												: over ? 0.55f
													   : 0.0f,
												kAnimFast, frame.deltaTime);
		const auto shade = mixColor(frame.textMuted, frame.textWhite, emphasis);
		const float mid = categoryY + 14.0f * frame.scale;
		if (chosen) frame.drawList->AddCircleFilled(ImVec2(lineX, mid), 3.0f * frame.scale, frame.textWhite, 16);
		if (over)
			frame.drawList->AddRectFilled(ImVec2(lineX + 8.0f * frame.scale, categoryY + frame.scale),
										  ImVec2(rowMax.x, rowMax.y - frame.scale),
										  rgba(255, 255, 255, 9.0f * frame.alpha), 5.0f * frame.scale);
		drawCenteredText(frame.drawList, chosen ? frame.semibold : frame.regular, frame.labelSize,
						 ImVec2(frame.winMin.x + 38.0f * frame.scale, mid), shade, section.name.c_str());
		categoryY += sectionStep;
	}
	categoryY += 6.0f * frame.scale;
}

void drawSidebar(MenuFrame& frame) {
	frame.drawList->AddRectFilled(frame.winMin, ImVec2(frame.winMin.x + frame.sidebarWidth, frame.winMax.y),
								  rgba(255, 255, 255, 6 * frame.alpha), frame.radius, ImDrawFlags_RoundCornersLeft);
	const float sidebarEdge = std::round(frame.winMin.x + frame.sidebarWidth);
	frame.drawList->AddRectFilled(ImVec2(sidebarEdge, frame.winMin.y), ImVec2(sidebarEdge + 1.0f, frame.winMax.y),
								  rgba(255, 255, 255, 14 * frame.alpha));
	drawIcon(frame.drawList, "menu", ImVec2(frame.winMin.x + 22.0f * frame.scale, frame.headerCenter),
			 13.0f * frame.scale, frame.textWhite, 1.3f * frame.scale);
	drawCenteredText(frame.drawList, frame.semibold, std::round(14.0f * frame.scale),
					 ImVec2(frame.winMin.x + 38.0f * frame.scale, frame.headerCenter), frame.textWhite, "HydraAddons");
	frame.drawList->AddText(frame.regular, 8.5f * frame.scale,
							ImVec2(frame.winMin.x + 16.0f * frame.scale, frame.subBase - 6.8f * frame.scale),
							frame.textDim, "MOD MENU");
	frame.drawList->AddLine(ImVec2(frame.winMin.x + 16.0f * frame.scale, frame.dividerY),
							ImVec2(frame.winMin.x + frame.sidebarWidth - 16.0f * frame.scale, frame.dividerY),
							rgba(255, 255, 255, 12 * frame.alpha), 1.0f);

	float categoryY = frame.dividerY + 14.0f * frame.scale;
	for (const auto& category : frame.state.categories) {
		const ImVec2 itemMin(frame.winMin.x + 8.0f * frame.scale, categoryY);
		const ImVec2 itemMax(frame.winMin.x + frame.sidebarWidth - 8.0f * frame.scale, categoryY + 32.0f * frame.scale);
		const bool active = category.id == frame.state.activeCategory;
		const bool hovered = inRect(frame.mouse, itemMin, itemMax);
		const float hoverAnim =
			frame.state.anim("cathover|" + category.id, hovered ? 1.0f : 0.0f, kAnimFast, frame.deltaTime);
		const float activeAnim =
			frame.state.anim("catactive|" + category.id, active ? 1.0f : 0.0f, kAnimMedium, frame.deltaTime);
		const float bgAlpha = (4.0f + 4.0f * hoverAnim + 8.0f * activeAnim) * frame.alpha;
		if (bgAlpha > 0.5f) {
			frame.drawList->AddRectFilled(itemMin, itemMax, rgba(255, 255, 255, bgAlpha), 7.0f * frame.scale);
		}
		const ImU32 iconColor = mixColor(frame.textMuted, frame.textWhite, std::max(activeAnim, hoverAnim * 0.6f));
		const float categoryCenter = (itemMin.y + itemMax.y) * 0.5f;
		drawIcon(frame.drawList, category.icon, ImVec2(frame.winMin.x + 22.0f * frame.scale, categoryCenter),
				 12.0f * frame.scale, iconColor, 1.3f * frame.scale);
		const ImU32 labelColor = mixColor(frame.textMuted, frame.textWhite, std::max(activeAnim, hoverAnim * 0.5f));
		drawCenteredText(frame.drawList, active ? frame.semibold : frame.regular, 12.0f * frame.scale,
						 ImVec2(frame.winMin.x + 38.0f * frame.scale, categoryCenter), labelColor,
						 category.name.c_str());
		if (frame.clickedLeft && hovered && !frame.clickConsumed) {
			frame.state.selectCategory(category);
			frame.clickConsumed = true;
		}
		categoryY += 36.0f * frame.scale;
		if (category.id != frame.state.activeCategory || category.sections.empty()) continue;
		drawSections(frame, category, categoryY, itemMax);
	}
}

static void drawBindIcon(MenuFrame& frame, ImVec2 center, ImU32 color) {
	const float s = frame.scale;
	const auto at = [&](float x, float y) { return ImVec2(center.x + x * s, center.y + y * s); };
	frame.drawList->AddRectFilled(at(-3, -3), at(3, 3), color, 1.25f * s);
	for (float side : {-1.0f, 1.0f}) {
		const float x = side * 5.5f;
		frame.drawList->PathLineTo(at(side * 1.5f, -5.5f));
		frame.drawList->PathBezierQuadraticCurveTo(at(x, -5.5f), at(x, -3), 4);
		frame.drawList->PathLineTo(at(x, 3));
		frame.drawList->PathBezierQuadraticCurveTo(at(x, 5.5f), at(side * 1.5f, 5.5f), 4);
		frame.drawList->PathStroke(color, 1.5f * s);
	}
}

static ImU32 withAlpha(ImU32 color, float factor) {
	const auto alpha = static_cast<float>((color & IM_COL32_A_MASK) >> IM_COL32_A_SHIFT) *
					   std::clamp(factor, 0.0f, 1.0f);
	return (color & ~IM_COL32_A_MASK) | (static_cast<ImU32>(alpha + 0.5f) << IM_COL32_A_SHIFT);
}

static float drawModuleBind(MenuFrame& frame, ModuleUi& module, ImVec2 toggleMin, bool visible, bool inList) {
	const bool listening = frame.state.captureModule == module.id && frame.state.captureSetting.empty();
	const bool capturing = frame.state.bindVisual == module.id && frame.state.bindPhase > 0.0f;
	const bool menu = !module.menuKey.empty();
	if (!module.canBind() || (!menu && !visible && !listening && !capturing && !module.bindKey)) return toggleMin.x;

	const bool hasKey = module.bindKey != 0 || menu;
	const std::string label = hasKey ? glfwKeyName(module.bindKey) : "";
	const float size = std::round(11.0f * frame.scale);
	const float textWidth = frame.regular->CalcTextSizeA(size, FLT_MAX, 0.0f, label.c_str()).x;
	const float targetWidth = std::max(20.0f, textWidth / frame.scale + 10.0f);
	const float width = frame.state.anim("bindwidth|" + module.id, targetWidth, kAnimFast, frame.deltaTime) * frame.scale;
	const float right = toggleMin.x + (menu ? 36.0f : -10.0f) * frame.scale;
	const ImVec2 min(right - width, toggleMin.y);
	const ImVec2 max(right, toggleMin.y + 20.0f * frame.scale);
	const ImVec2 center((min.x + max.x) * 0.5f, (min.y + max.y) * 0.5f);
	const bool hovered = inList && inRect(frame.mouse, min, max);
	const float radius = 5.0f * frame.scale;
	const float capture = capturing ? easeOutCubic(frame.state.bindPhase) : 0.0f;
	const float base = 1.0f - capture;
	const bool conflict = !module.bindConflict.empty();
	const auto ink = withAlpha(conflict ? rgba(255, 190, 108, 255 * frame.alpha)
									  : (hovered || listening ? frame.textWhite : frame.textMuted), base);
	if (hovered && conflict && !listening)
		ImGui::SetTooltip("Minecraft uses this key for: %s\n%s", module.bindConflict.c_str(),
						  menu ? "Open HydraAddons with /ha." : "This HydraAddons hotkey is paused.");
	frame.drawList->AddRectFilled(min, max, rgba(255, 255, 255, (hovered ? 22 : 10) * frame.alpha), radius);
	const float borderAlpha = listening ? capture : hasKey ? base : capture;
	if (borderAlpha > 0.01f)
		frame.drawList->AddRect(min, max, withAlpha(listening ? frame.textMuted : frame.borderStrong, borderAlpha), radius);
	const int captureFirst = frame.drawList->VtxBuffer.Size;
	if (capturing) {
		for (int i = -1; i <= 1; ++i) {
			const auto dot = ImVec2(center.x + i * 4.5f * frame.scale, center.y);
			const float pulse = 0.7f + 0.3f * std::sin(ImGui::GetTime() * 7.0 - i);
			frame.drawList->AddCircleFilled(dot, 1.5f * frame.scale,
											rgba(255, 255, 255, 255 * pulse * capture * frame.alpha));
		}
		const float dotScale = 0.95f + 0.05f * capture;
		for (int i = captureFirst; i < frame.drawList->VtxBuffer.Size; ++i) {
			auto& v = frame.drawList->VtxBuffer[i];
			v.pos.x = center.x + (v.pos.x - center.x) * dotScale;
			v.pos.y = center.y + (v.pos.y - center.y) * dotScale;
		}
	}
	if (base > 0.01f) {
		if (hasKey) {
			const float inset = 4.0f * frame.scale;
			frame.drawList->PushClipRect(ImVec2(min.x + inset, min.y), ImVec2(max.x - inset, max.y), true);
			drawCenteredText(frame.drawList, frame.regular, size, ImVec2(center.x - textWidth * 0.5f, center.y), ink,
							 label.c_str());
			frame.drawList->PopClipRect();
		} else {
			drawBindIcon(frame, center, ink);
		}
	}
	if (module.supportsHoldBind && module.holdBind && !listening) {
		const float y = max.y - 2.5f * frame.scale;
		frame.drawList->AddLine(ImVec2(min.x + radius, y), ImVec2(max.x - radius, y), ink, frame.scale);
	}
	if (hovered && frame.clickedLeft && !frame.clickConsumed) {
		if (module.supportsHoldBind && (ImGui::IsKeyDown(ImGuiKey_LeftShift) || ImGui::IsKeyDown(ImGuiKey_RightShift))) {
			frame.state.setModuleBinding(module, module.bindKey, !module.holdBind);
		} else {
			frame.state.captureModule = module.id;
		}
		frame.clickConsumed = true;
	}
	return min.x;
}

static void drawCard(MenuFrame& frame, ModuleUi& module, ImVec2 cardMin, float cardW, float cardH, float listTop, float listBottom) {
	const ImVec2 cardMax(cardMin.x + cardW, cardMin.y + cardH);
	const bool inList = frame.mouse.y >= listTop && frame.mouse.y < listBottom;
	const bool hovered = inList && inRect(frame.mouse, cardMin, cardMax);
	const bool selected = frame.state.openModule == module.id;
	if (hovered && frame.clickedMiddle && !frame.clickConsumed && module.canBind()) {
		frame.state.captureModule = module.id;
		frame.clickConsumed = true;
	}
	const float hoverAnim = frame.state.anim("modhover|" + module.id,
											 hovered	? 1.0f
											 : selected ? 0.65f
														: 0.0f,
											 kAnimFast, frame.deltaTime);
	const float selectedAlpha = frame.state.anim("selected|" + module.id, selected ? 1.f : 0.f,
												 kAnimMedium, frame.deltaTime);
	const bool muted = !frame.state.openModule.empty() && !selected && !hovered;
	const float shade = frame.state.anim("muted|" + module.id, muted ? 1.f : 0.f, kAnimMedium, frame.deltaTime);
	const ImU32 cardTop = rgba(255, 255, 255, (11 + 9 * hoverAnim + 8 * selectedAlpha) * frame.alpha);
	const ImU32 cardBottom = rgba(255, 255, 255, (7 + 7 * hoverAnim) * frame.alpha);
	roundedGradient(frame.drawList, cardMin, cardMax, cardTop, cardBottom, 8.0f * frame.scale);
	frame.drawList->AddRect(cardMin, cardMax, mixColor(mixColor(frame.borderSoft, frame.borderStrong, hoverAnim),
										rgba(255, 255, 255, 104 * frame.alpha), selectedAlpha),
							8.0f * frame.scale, 1.0f, 0);
	const float labelX = cardMin.x + 14.0f * frame.scale;
	const ImVec2 toggleMin(cardMax.x - 50.0f * frame.scale, cardMin.y + 18.0f * frame.scale);
	const float labelEnd = drawModuleBind(frame, module, toggleMin, hovered || selected, inList) - 6.0f * frame.scale;
	frame.drawList->PushClipRect(cardMin, ImVec2(labelEnd, cardMax.y - 3.0f * frame.scale),
								 true);
	const int firstLabelVertex = frame.drawList->VtxBuffer.Size;
	frame.drawList->AddText(frame.semibold, 12.5f * frame.scale, ImVec2(labelX, cardMin.y + 10.0f * frame.scale),
							frame.textWhite, module.name.c_str());
	const std::string warning = module.bindConflict.empty() ? "" :
		"Minecraft: " + module.bindConflict + (module.menuKey.empty() ? "" : " (/ha)");
	const auto descriptionColor = warning.empty() ?
		mixColor(frame.textMuted, rgba(255, 255, 255, 175 * frame.alpha), hoverAnim) :
		rgba(255, 190, 108, 216 * frame.alpha);
	frame.drawList->AddText(frame.regular, 10.5f * frame.scale, ImVec2(labelX, cardMin.y + 29.0f * frame.scale),
							descriptionColor, warning.empty() ? module.description.c_str() : warning.c_str(),
							nullptr, labelEnd - labelX);
	centerTextBlock(frame.drawList, firstLabelVertex, (cardMin.y + cardMax.y) * 0.5f);
	frame.drawList->PopClipRect();

	if (module.settingsOnly && module.menuKey.empty()) {
		drawIcon(frame.drawList, "sliders", ImVec2(cardMax.x - 32.0f * frame.scale, cardMin.y + cardH * 0.5f),
				 15.0f * frame.scale, mixColor(frame.textMuted, frame.textWhite, hoverAnim), 1.4f * frame.scale);
	} else if (!module.settingsOnly) {
		const bool overToggle = inList && inRect(frame.mouse, toggleMin,
									   ImVec2(toggleMin.x + 36.0f * frame.scale, toggleMin.y + 20.0f * frame.scale));
		const float toggleHover =
			frame.state.anim("togglehover|" + module.id, overToggle ? 1.0f : 0.0f, kAnimFast, frame.deltaTime);
		const float toggleAnim =
			frame.state.anim("toggle|" + module.id, module.enabled ? 1.0f : 0.0f, kAnimFast, frame.deltaTime);
		drawToggle(frame.drawList, toggleMin, frame.scale, toggleAnim, toggleHover, frame.alpha);
	}
	if (shade > 0.001f)
		frame.drawList->AddRectFilled(cardMin, cardMax, rgba(15, 15, 18, 88 * shade * frame.alpha), 8 * frame.scale);
	if (!hovered || frame.clickConsumed) return;
	if ((frame.clickedRight || (frame.clickedLeft && module.settingsOnly)) && !module.settings.empty()) {
		frame.state.setPanel(selected ? "" : module.id);
		frame.clickConsumed = true;
	} else if (frame.clickedLeft && !module.settingsOnly) {
		frame.state.toggle(module);
		frame.clickConsumed = true;
	}
}

void drawModules(MenuFrame& frame, const PanelLayout& panel) {
	const auto& activeCat = *frame.state.findCategory(frame.state.activeCategory);
	const auto* section = frame.state.currentSection(activeCat);
	const float contentX = frame.winMin.x + frame.sidebarWidth + 26.0f * frame.scale;
	const float contentW = panel.min.x - contentX - 26.0f * frame.scale;
	const float searchLeft = drawSearch(frame, contentX + contentW, contentW);
	const bool searching = frame.state.search.filtering();
	frame.drawList->PushClipRect(ImVec2(contentX, frame.winMin.y), ImVec2(searchLeft - 8 * frame.scale, frame.dividerY), true);
	const float titleY = frame.headerBase - 14.4f * frame.scale;
	frame.drawList->AddText(frame.semibold, 18.0f * frame.scale, ImVec2(contentX, titleY), frame.textWhite,
							searching ? "Results" : activeCat.name.c_str());
	if (section && !searching) {
		const float offset =
			frame.semibold->CalcTextSizeA(18.0f * frame.scale, FLT_MAX, 0.0f, activeCat.name.c_str()).x;
		frame.drawList->AddText(frame.regular, 16.0f * frame.scale,
								ImVec2(contentX + offset + 10.0f * frame.scale, titleY + frame.scale), frame.textDim,
								"/");
		frame.drawList->AddText(frame.semibold, 18.0f * frame.scale,
								ImVec2(contentX + offset + 26.0f * frame.scale, titleY), frame.textWhite,
								section->name.c_str());
	}

	const int visibleModules = static_cast<int>(
		std::count_if(frame.state.modules.begin(), frame.state.modules.end(),
					  [&frame](const ModuleUi& module) { return frame.state.matchesSection(module); }));
	std::vector<std::string> matchedConfigs;
	if (searching) {
		for (const auto& name : frame.state.configs) {
			if (frame.state.search.matchesConfig(name)) matchedConfigs.push_back(name);
		}
	}
	const int totalCount = visibleModules + static_cast<int>(matchedConfigs.size());
	char countText[64];
	if (searching && !matchedConfigs.empty() && visibleModules > 0) {
		std::snprintf(countText, sizeof(countText), "%d RESULTS", totalCount);
	} else if (searching && !matchedConfigs.empty()) {
		std::snprintf(countText, sizeof(countText), "%d %s", static_cast<int>(matchedConfigs.size()),
					  matchedConfigs.size() == 1 ? "CONFIG" : "CONFIGS");
	} else {
		std::snprintf(countText, sizeof(countText), "%d %s", visibleModules,
					  visibleModules == 1 ? "MODULE" : "MODULES");
	}
	frame.drawList->AddText(frame.regular, 9.0f * frame.scale,
							ImVec2(contentX + frame.scale, frame.subBase - 7.2f * frame.scale), frame.textDim,
							countText);
	frame.drawList->PopClipRect();
	frame.drawList->AddLine(ImVec2(contentX, frame.dividerY), ImVec2(contentX + contentW, frame.dividerY),
							frame.borderSoft, 1.0f);

	const float cardH = 56.0f * frame.scale;
	const float rowStep = 64.0f * frame.scale;
	const float cardsTop = frame.dividerY + 14.0f * frame.scale;
	const float cardsBottom = frame.winMax.y - 14.0f * frame.scale;
	const float listHeight = std::max(1.0f, cardsBottom - cardsTop);
	const float totalHeight = totalCount > 0 ? (totalCount - 1) * rowStep + cardH + 6.0f * frame.scale : 0.0f;
	if (inRect(frame.mouse, ImVec2(contentX, cardsTop), ImVec2(contentX + contentW, cardsBottom)) &&
		frame.io.MouseWheel != 0.0f) {
		frame.state.modulesScrollTarget -= frame.io.MouseWheel * 50.0f * frame.scale;
	}
	const float maxScroll = std::max(0.0f, totalHeight - listHeight);
	frame.state.modulesScrollTarget = std::clamp(frame.state.modulesScrollTarget, 0.0f, maxScroll);
	frame.state.modulesScroll +=
		(frame.state.modulesScrollTarget - frame.state.modulesScroll) * (1.0f - std::exp(-18.0f * frame.deltaTime));
	if ((searching || section) && totalCount == 0) {
		frame.drawList->AddText(frame.regular, 12.0f * frame.scale, ImVec2(contentX, cardsTop + 6.0f * frame.scale),
								frame.textMuted, searching ? "No matching modules or configs" : "No modules yet");
	}
	frame.drawList->PushClipRect(ImVec2(contentX - 2.0f * frame.scale, cardsTop), ImVec2(contentX + contentW + 2.0f * frame.scale, cardsBottom), true);
	float cardY = cardsTop - frame.state.modulesScroll;
	for (auto& module : frame.state.modules) {
		if (!frame.state.matchesSection(module)) continue;
		if (cardY + cardH >= cardsTop && cardY <= cardsBottom) {
			drawCard(frame, module, ImVec2(contentX, cardY), contentW, cardH, cardsTop, cardsBottom);
		}
		cardY += rowStep;
	}
	bool configSelected = false;
	for (const auto& name : matchedConfigs) {
		if (cardY + cardH >= cardsTop && cardY <= cardsBottom) {
			const bool inList = frame.mouse.y >= cardsTop && frame.mouse.y < cardsBottom;
			if (drawConfigSearchRow(frame, name, ImVec2(contentX, cardY), contentW, cardH, inList)) {
				configSelected = true;
			}
		}
		cardY += rowStep;
	}
	frame.drawList->PopClipRect();
	if (configSelected) {
		frame.state.search.reset();
		frame.state.modulesScroll = 0.0f;
		frame.state.modulesScrollTarget = 0.0f;
		frame.state.setPanel("");
	}
	if (maxScroll > 0.5f && totalHeight > 0.0f) {
		const float trackX = contentX + contentW + 8.0f * frame.scale;
		const float trackH = listHeight;
		const float thumbH = std::min(trackH, std::max(24.0f * frame.scale, trackH * (listHeight / totalHeight)));
		const float thumbY = cardsTop + (trackH - thumbH) * std::clamp(frame.state.modulesScroll / maxScroll, 0.0f, 1.0f);
		frame.drawList->AddRectFilled(ImVec2(trackX, cardsTop), ImVec2(trackX + 3.0f * frame.scale, cardsBottom),
									  rgba(255, 255, 255, 18 * frame.alpha), 2.0f * frame.scale);
		frame.drawList->AddRectFilled(ImVec2(trackX, thumbY), ImVec2(trackX + 3.0f * frame.scale, thumbY + thumbH),
									  rgba(255, 255, 255, 120 * frame.alpha), 2.0f * frame.scale);
	}
}

}
