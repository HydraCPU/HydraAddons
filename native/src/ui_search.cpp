#include "ui_layout.h"
#include <algorithm>
#include <cctype>

namespace hydra {

std::string normalizeSearchText(const std::string& value) {
	std::string result;
	for (unsigned char ch : value) {
		if (ch == ' ' || ch == '\t' || ch == '\n' || ch == '\r' || ch == '_' || ch == '-') continue;
		if (ch >= 'A' && ch <= 'Z') ch = static_cast<unsigned char>(ch - 'A' + 'a');
		result += static_cast<char>(ch);
	}
	return result;
}

void ModuleSearch::setQuery(const std::string& value) {
	query = normalizeSearchText(value);
}

void ModuleSearch::reset() {
	text[0] = 0;
	query.clear();
	focused = false;
	++revision;
}

bool ModuleSearch::matches(const ModuleUi& module) const {
	return normalizeSearchText(module.name).find(query) != std::string::npos ||
		   normalizeSearchText(module.id).find(query) != std::string::npos;
}

bool ModuleSearch::matchesConfig(const std::string& name) const {
	return !query.empty() && normalizeSearchText(name).find(query) != std::string::npos;
}

bool ModuleSearch::exactMatch(const std::string& value) const {
	return !query.empty() && normalizeSearchText(value) == query;
}

static void drawPlaceholder(MenuFrame& frame, ImVec2 leftCenter, float maxRight, const char* text) {
	if (maxRight <= leftCenter.x) return;
	frame.drawList->PushClipRect(ImVec2(leftCenter.x, leftCenter.y - frame.labelSize),
								 ImVec2(maxRight, leftCenter.y + frame.labelSize), true);
	ImFontBaked* baked = frame.regular->GetFontBaked(frame.labelSize);
	const ImFontGlyph* glyph = baked ? baked->FindGlyph('H') : nullptr;
	if (!glyph || !glyph->Visible || baked->Size <= 0.0f) {
		drawCenteredText(frame.drawList, frame.regular, frame.labelSize, leftCenter, frame.textMuted, text);
		frame.drawList->PopClipRect();
		return;
	}
	const float ratio = frame.labelSize / baked->Size;
	const float y = std::floor(leftCenter.y - (glyph->Y0 + glyph->Y1) * 0.5f * ratio + 0.5f);
	frame.drawList->AddText(frame.regular, frame.labelSize, ImVec2(leftCenter.x, y), frame.textMuted, text);
	frame.drawList->PopClipRect();
}

static void searchHint(MenuFrame& frame, ImVec2 min, ImVec2 max) {
	const float s = frame.scale;
	const float mid = (min.y + max.y) * 0.5f;
	const float x = max.x - 52 * s;
	const float boxRight = max.x - 6 * s;
	frame.drawList->AddRect(ImVec2(x, mid - 9 * s), ImVec2(boxRight, mid + 9 * s),
							frame.borderStrong, 4 * s);
	const int first = frame.drawList->VtxBuffer.Size;
	drawCenteredText(frame.drawList, frame.regular, std::max(1.0f, std::round(10.f * s)), ImVec2(x, mid),
					 frame.textMuted, "Ctrl+K");
	if (first == frame.drawList->VtxBuffer.Size) return;
	float textLeft = frame.drawList->VtxBuffer[first].pos.x;
	float textRight = textLeft;
	for (int i = first + 1; i < frame.drawList->VtxBuffer.Size; ++i) {
		const float vx = frame.drawList->VtxBuffer[i].pos.x;
		textLeft = std::min(textLeft, vx);
		textRight = std::max(textRight, vx);
	}
	const float shiftX = std::floor((x + boxRight - textLeft - textRight) * 0.5f + 0.5f);
	if (shiftX == 0.0f) return;
	for (int i = first; i < frame.drawList->VtxBuffer.Size; ++i)
		frame.drawList->VtxBuffer[i].pos.x += shiftX;
}

static void selectConfigFromSearch(MenuFrame& frame, const std::string& name) {
	if (name != frame.state.activeConfig) {
		frame.state.events.push_back({"config_select", "", "", name});
	}
	frame.state.search.reset();
	frame.state.modulesScroll = 0.0f;
	frame.state.modulesScrollTarget = 0.0f;
	frame.state.setPanel("");
}

float drawSearch(MenuFrame& frame, float right, float width) {
	auto& search = frame.state.search;
	const float s = frame.scale;
	const float mid = frame.headerCenter;
	const float left = right - std::min(268 * s, width * 0.52f);
	const ImVec2 min(left, mid - 15 * s);
	const ImVec2 max(right, mid + 15 * s);
	const bool over = inRect(frame.mouse, min, max);
	const bool shortcut = frame.io.KeyCtrl && ImGui::IsKeyPressed(ImGuiKey_K, false) &&
						  frame.state.captureModule.empty() && !frame.state.editingConfigInput();
	const bool clear = search.text[0] && over && frame.mouse.x >= right - 26 * s;
	const bool clicked = frame.clickedLeft && over && !frame.clickConsumed;
	if (clicked) frame.clickConsumed = true;
	if (clicked && clear) {
		search.reset();
		frame.state.modulesScroll = 0.0f;
		frame.state.modulesScrollTarget = 0.0f;
		frame.state.setPanel("");
	}

	const float emphasis = frame.state.anim("search", search.focused || shortcut ? 1.f : over ? 0.45f : 0.f,
										   kAnimFast, frame.deltaTime);
	frame.drawList->AddRectFilled(min, max, rgba(255, 255, 255, (9 + emphasis * 6) * frame.alpha), 8 * s);
	frame.drawList->AddRect(min, max, mixColor(frame.borderStrong, frame.textMuted, emphasis), 8 * s);
	const ImVec2 lens(left + 14 * s, mid - s);
	frame.drawList->AddCircle(lens, 4.5f * s, frame.textMuted, 20, 1.4f * s);
	frame.drawList->AddLine(ImVec2(lens.x + 3 * s, lens.y + 3 * s),
							ImVec2(lens.x + 7 * s, lens.y + 7 * s), frame.textMuted, 1.5f * s);

	ImGui::PushID(static_cast<int>(search.revision));
	ImGui::PushFont(frame.regular, frame.labelSize);
	ImGui::PushStyleColor(ImGuiCol_FrameBg, 0u);
	ImGui::PushStyleColor(ImGuiCol_Text, frame.textWhite);
	ImGui::PushStyleColor(ImGuiCol_TextSelectedBg, rgba(255, 255, 255, 52 * frame.alpha));
	ImGui::PushStyleVar(ImGuiStyleVar_FramePadding, ImVec2(0, 3 * s));
	ImGui::SetCursorScreenPos(ImVec2(left + 28 * s, mid - ImGui::GetFrameHeight() * 0.5f));
	ImGui::SetNextItemWidth(std::max(1.0f, right - left - 56 * s));
	if (shortcut || (clicked && !clear && !search.focused)) ImGui::SetKeyboardFocusHere();
	const bool enter = ImGui::InputText("##moduleSearch", search.text, sizeof(search.text),
										ImGuiInputTextFlags_EnterReturnsTrue | ImGuiInputTextFlags_AutoSelectAll);
	search.focused = ImGui::IsItemActive();
	const bool edited = ImGui::IsItemEdited();
	ImGui::PopStyleVar();
	ImGui::PopStyleColor(3);
	ImGui::PopFont();
	ImGui::PopID();

	if (edited) {
		search.setQuery(search.text);
		frame.state.modulesScroll = 0.0f;
		frame.state.modulesScrollTarget = 0.0f;
		frame.state.setPanel("");
	}
	if (enter && search.filtering()) {
		const std::string* exactConfig = nullptr;
		const std::string* firstConfig = nullptr;
		for (const auto& name : frame.state.configs) {
			if (!search.matchesConfig(name)) continue;
			if (!firstConfig) firstConfig = &name;
			if (search.exactMatch(name)) {
				exactConfig = &name;
				break;
			}
		}
		const ModuleUi* exactModule = nullptr;
		const ModuleUi* firstModule = nullptr;
		for (const auto& module : frame.state.modules) {
			if (!frame.state.matchesSection(module)) continue;
			if (!firstModule) firstModule = &module;
			if (search.exactMatch(module.name) || search.exactMatch(module.id)) {
				exactModule = &module;
				break;
			}
		}
		const ModuleUi* targetModule = nullptr;
		if (exactConfig) {
			selectConfigFromSearch(frame, *exactConfig);
		} else if (frame.state.activeCategory == "CONFIGS" && firstConfig) {
			selectConfigFromSearch(frame, *firstConfig);
		} else if (exactModule) {
			targetModule = exactModule;
		} else if (firstModule) {
			targetModule = firstModule;
		} else if (firstConfig) {
			selectConfigFromSearch(frame, *firstConfig);
		}
		if (targetModule) {
			if (!targetModule->menuKey.empty()) {
				frame.state.clearCapturePending();
				frame.state.captureModule = targetModule->id;
			} else if (!targetModule->settings.empty()) {
				frame.state.setPanel(targetModule->id);
			}
		}
	}
	if (search.text[0]) {
		const auto color = clear ? frame.textWhite : frame.textMuted;
		for (float sign : {-1.f, 1.f}) {
			frame.drawList->AddLine(ImVec2(right - 17 * s, mid - sign * 3 * s),
									ImVec2(right - 11 * s, mid + sign * 3 * s), color, 1.4f * s);
		}
	} else if (!search.focused) {
		drawPlaceholder(frame, ImVec2(left + 28 * s, mid), max.x - 58 * s, "Search modules or configs");
		searchHint(frame, min, max);
	}
	return left;
}

}
