#include "ui_layout.h"
#include <algorithm>
#include <array>
#include <cctype>
#include <cmath>
#include <cstdio>
#include <cstring>

namespace hydra {

static std::string trim(const std::string& raw) {
	std::size_t first = 0;
	while (first < raw.size() && static_cast<unsigned char>(raw[first]) <= ' ') ++first;
	std::size_t last = raw.size();
	while (last > first && static_cast<unsigned char>(raw[last - 1]) <= ' ') --last;
	return raw.substr(first, last - first);
}

static bool equalsIgnoreCaseAscii(const std::string& a, const std::string& b) {
	if (a.size() != b.size()) return false;
	for (std::size_t i = 0; i < a.size(); ++i) {
		const unsigned char ca = static_cast<unsigned char>(a[i]);
		const unsigned char cb = static_cast<unsigned char>(b[i]);
		const unsigned char la = (ca >= 'A' && ca <= 'Z') ? static_cast<unsigned char>(ca + 32) : ca;
		const unsigned char lb = (cb >= 'A' && cb <= 'Z') ? static_cast<unsigned char>(cb + 32) : cb;
		if (la != lb) return false;
	}
	return true;
}

static bool isReservedName(const std::string& name) {
	static constexpr std::array<const char*, 22> kReserved = {
		"CON", "PRN", "AUX", "NUL",
		"COM1", "COM2", "COM3", "COM4", "COM5", "COM6", "COM7", "COM8", "COM9",
		"LPT1", "LPT2", "LPT3", "LPT4", "LPT5", "LPT6", "LPT7", "LPT8", "LPT9",
	};
	const auto dot = name.find('.');
	const std::string base = dot == std::string::npos ? name : name.substr(0, dot);
	for (const char* entry : kReserved) {
		if (equalsIgnoreCaseAscii(base, entry)) return true;
	}
	return false;
}

static std::size_t utf8Length(const std::string& text) {
	std::size_t count = 0;
	for (unsigned char ch : text) {
		if ((ch & 0xC0) != 0x80) ++count;
	}
	return count;
}

std::string validateConfigName(const MenuState& state, const std::string& raw, const std::string& ignoreExisting) {
	const std::string name = trim(raw);
	if (name.empty()) return "Enter a config name";
	if (utf8Length(name) > 40) return "Name must be 40 characters or fewer";
	if (name == "." || name == ".." || name.back() == '.') return "Invalid config name";
	for (unsigned char ch : name) {
		if (ch < 0x20 || ch == '/' || ch == '\\' || ch == ':' || ch == '*' ||
			ch == '?' || ch == '"' || ch == '<' || ch == '>' || ch == '|') {
			return "Name contains forbidden characters";
		}
	}
	if (isReservedName(name)) return "Reserved system name";
	for (const auto& existing : state.configs) {
		if (!ignoreExisting.empty() && existing == ignoreExisting) continue;
		if (equalsIgnoreCaseAscii(existing, name)) return "Config already exists";
	}
	return {};
}

static bool drawPillButton(MenuFrame& frame, const std::string& id, ImVec2 min, ImVec2 max, const char* label,
						   bool active, bool danger, bool enabled) {
	const float s = frame.scale;
	const bool hovered = enabled && inRect(frame.mouse, min, max);
	const float hoverAnim = frame.state.anim(id, hovered ? 1.0f : 0.0f, kAnimFast, frame.deltaTime);
	const float radius = 6.0f * s;
	ImU32 fill;
	ImU32 border;
	ImU32 ink;
	if (!enabled) {
		fill = rgba(255, 255, 255, 6 * frame.alpha);
		border = rgba(255, 255, 255, 14 * frame.alpha);
		ink = frame.textDim;
	} else if (danger) {
		fill = rgba(215, 76, 76, (38 + 38 * hoverAnim) * frame.alpha);
		border = rgba(240, 108, 108, (90 + 70 * hoverAnim) * frame.alpha);
		ink = rgba(255, 210, 210, 255 * frame.alpha);
	} else if (active) {
		fill = rgba(255, 255, 255, (14 + 6 * hoverAnim) * frame.alpha);
		border = rgba(255, 255, 255, (30 + 14 * hoverAnim) * frame.alpha);
		ink = frame.textWhite;
	} else {
		fill = rgba(255, 255, 255, (10 + 14 * hoverAnim) * frame.alpha);
		border = mixColor(frame.borderSoft, frame.borderStrong, 0.4f + 0.6f * hoverAnim);
		ink = mixColor(frame.textMuted, frame.textWhite, hoverAnim);
	}
	frame.drawList->AddRectFilled(min, max, fill, radius);
	frame.drawList->AddRect(min, max, border, radius);
	const float fontSize = std::max(1.0f, std::round(11.0f * s));
	ImFont* font = active ? frame.semibold : frame.regular;
	const float textW = font->CalcTextSizeA(fontSize, FLT_MAX, 0.0f, label).x;
	const float cx = (min.x + max.x) * 0.5f;
	const float cy = (min.y + max.y) * 0.5f;
	drawCenteredText(frame.drawList, font, fontSize, ImVec2(cx - textW * 0.5f, cy), ink, label);
	if (hovered && frame.clickedLeft && !frame.clickConsumed) {
		frame.clickConsumed = true;
		return true;
	}
	return false;
}

static float pillWidth(const MenuFrame& frame, const char* label, float minW = 54.0f) {
	const float fontSize = std::max(1.0f, std::round(11.0f * frame.scale));
	const float textW = frame.regular->CalcTextSizeA(fontSize, FLT_MAX, 0.0f, label).x;
	return std::max(minW * frame.scale, textW + 20.0f * frame.scale);
}

static void emitSelectConfig(MenuFrame& frame, const std::string& name) {
	if (name == frame.state.activeConfig) return;
	frame.state.events.push_back({"config_select", "", "", name});
	frame.state.confirmDeleteConfig.clear();
}

static float drawStatusTag(MenuFrame& frame, float rightX, float centerY, const char* text, bool active) {
	const float s = frame.scale;
	const float fontSize = std::max(1.0f, std::round(11.0f * s));
	const float textW = frame.regular->CalcTextSizeA(fontSize, FLT_MAX, 0.0f, text).x;
	const float left = rightX - textW;
	const ImU32 ink = active ? rgba(255, 255, 255, 175 * frame.alpha) : frame.textDim;
	drawCenteredText(frame.drawList, frame.regular, fontSize, ImVec2(left, centerY), ink, text);
	if (active) {
		const float dotX = left - 8.0f * s;
		frame.drawList->AddCircleFilled(ImVec2(dotX, centerY), 2.4f * s, rgba(255, 255, 255, 185 * frame.alpha), 12);
		return dotX - 4.0f * s;
	}
	return left;
}

bool drawConfigSearchRow(MenuFrame& frame, const std::string& name, ImVec2 cardMin, float cardW, float cardH, bool inList) {
	const float s = frame.scale;
	const ImVec2 cardMax(cardMin.x + cardW, cardMin.y + cardH);
	const bool hovered = inList && inRect(frame.mouse, cardMin, cardMax);
	const bool active = name == frame.state.activeConfig;
	const float hoverAnim = frame.state.anim("cfghover|" + name, hovered ? 1.0f : active ? 0.35f : 0.0f,
											 kAnimFast, frame.deltaTime);
	const ImU32 topCol = rgba(255, 255, 255, (11 + 9 * hoverAnim + (active ? 3 : 0)) * frame.alpha);
	const ImU32 botCol = rgba(255, 255, 255, (7 + 7 * hoverAnim) * frame.alpha);
	roundedGradient(frame.drawList, cardMin, cardMax, topCol, botCol, 8.0f * s);
	frame.drawList->AddRect(cardMin, cardMax,
							mixColor(mixColor(frame.borderSoft, frame.borderStrong, hoverAnim),
									 rgba(255, 255, 255, 58 * frame.alpha), active ? 1.0f : 0.0f),
							8.0f * s);
	const float centerY = (cardMin.y + cardMax.y) * 0.5f;
	const float rightX = cardMax.x - 14.0f * s;
	const float tagLeft = drawStatusTag(frame, rightX, centerY, active ? "Active" : "Config", active);
	const float labelX = cardMin.x + 14.0f * s;
	frame.drawList->PushClipRect(cardMin, ImVec2(std::max(labelX, tagLeft - 10.0f * s), cardMax.y - 3.0f * s), true);
	const int firstVertex = frame.drawList->VtxBuffer.Size;
	frame.drawList->AddText(frame.semibold, 12.5f * s, ImVec2(labelX, cardMin.y + 10.0f * s), frame.textWhite, name.c_str());
	frame.drawList->AddText(frame.regular, 10.5f * s, ImVec2(labelX, cardMin.y + 29.0f * s), frame.textMuted,
							active ? "Active config profile" : "Click or press Enter to switch and save");
	centerTextBlock(frame.drawList, firstVertex, centerY);
	frame.drawList->PopClipRect();
	if (hovered && frame.clickedLeft && !frame.clickConsumed) {
		frame.clickConsumed = true;
		emitSelectConfig(frame, name);
		return true;
	}
	return false;
}

static float drawCreatePanel(MenuFrame& frame, float x, float y, float w) {
	const float s = frame.scale;
	const bool hasError = !frame.state.configError.empty();
	const float h = 68.0f * s;
	const ImVec2 min(x, y);
	const ImVec2 max(x + w, y + h);
	roundedGradient(frame.drawList, min, max, rgba(255, 255, 255, 16 * frame.alpha),
					rgba(255, 255, 255, 9 * frame.alpha), 8.0f * s);
	frame.drawList->AddRect(min, max, frame.borderStrong, 8.0f * s);

	const float pad = 12.0f * s;
	const float inputY = y + 12.0f * s;
	const float inputH = 28.0f * s;
	const float createW = pillWidth(frame, "Create", 68.0f);
	const float inputW = std::max(80.0f * s, w - pad * 2.0f - createW - 8.0f * s);
	const ImVec2 inputMin(x + pad, inputY);
	const ImVec2 inputMax(inputMin.x + inputW, inputY + inputH);
	frame.drawList->AddRectFilled(inputMin, inputMax, rgba(0, 0, 0, 88 * frame.alpha), 6.0f * s);
	frame.drawList->AddRect(inputMin, inputMax, hasError ? rgba(240, 108, 108, 180 * frame.alpha) : frame.borderStrong, 6.0f * s);

	ImGui::PushID("newConfigName");
	ImGui::PushFont(frame.regular, frame.labelSize);
	ImGui::PushStyleColor(ImGuiCol_FrameBg, 0u);
	ImGui::PushStyleColor(ImGuiCol_Text, frame.textWhite);
	ImGui::PushStyleColor(ImGuiCol_TextSelectedBg, rgba(255, 255, 255, 52 * frame.alpha));
	ImGui::PushStyleVar(ImGuiStyleVar_FramePadding, ImVec2(0, 4 * s));
	ImGui::SetCursorScreenPos(ImVec2(inputMin.x + 8.0f * s, inputY + (inputH - ImGui::GetFrameHeight()) * 0.5f));
	ImGui::SetNextItemWidth(std::max(1.0f, inputW - 16.0f * s));
	if (frame.state.focusConfigInput) {
		ImGui::SetKeyboardFocusHere();
		frame.state.focusConfigInput = false;
	}
	const bool enter = ImGui::InputText("##newConfig", frame.state.configNameBuf, sizeof(frame.state.configNameBuf),
										ImGuiInputTextFlags_EnterReturnsTrue);
	if (ImGui::IsItemEdited()) frame.state.configError.clear();
	if (frame.state.configNameBuf[0] == 0 && !ImGui::IsItemActive()) {
		drawCenteredText(frame.drawList, frame.regular, frame.labelSize,
						 ImVec2(inputMin.x + 8.0f * s, inputY + inputH * 0.5f), frame.textDim, "Config name...");
	}
	ImGui::PopStyleVar();
	ImGui::PopStyleColor(3);
	ImGui::PopFont();
	ImGui::PopID();

	const float btnX = inputMax.x + 8.0f * s;
	const bool createClicked = drawPillButton(frame, "cfgcreate|ok", ImVec2(btnX, inputY),
											  ImVec2(btnX + createW, inputY + inputH), "Create", true, false, true);
	const char* hint = hasError ? frame.state.configError.c_str()
		: frame.state.configCopyCurrent ? "Copies settings from active config" : "Starts clean with default settings";
	const ImU32 hintColor = hasError ? rgba(248, 128, 128, 255 * frame.alpha) : frame.textDim;
	drawCenteredText(frame.drawList, frame.regular, std::max(1.0f, std::round(10.5f * s)),
					 ImVec2(x + pad, max.y - 13.0f * s), hintColor, hint);
	if (enter || createClicked) {
		const std::string trimmed = trim(frame.state.configNameBuf);
		const std::string error = validateConfigName(frame.state, trimmed);
		if (!error.empty()) {
			frame.state.configError = error;
		} else {
			frame.state.events.push_back({"config_create", frame.state.configCopyCurrent ? "current" : "default", "", trimmed});
			frame.state.clearConfigUi();
			frame.state.modulesScroll = 0.0f;
			frame.state.modulesScrollTarget = 0.0f;
		}
	}
	return h + 10.0f * s;
}

static void drawConfigCard(MenuFrame& frame, const std::string& name, ImVec2 cardMin, float cardW, float cardH,
						   bool inList, bool canDelete) {
	const float s = frame.scale;
	const ImVec2 cardMax(cardMin.x + cardW, cardMin.y + cardH);
	const bool active = name == frame.state.activeConfig;
	const bool renaming = name == frame.state.renamingConfig;
	const bool confirmingDelete = name == frame.state.confirmDeleteConfig;
	const bool hovered = inList && inRect(frame.mouse, cardMin, cardMax);
	const float hoverAnim = frame.state.anim("cfghover|" + name, (hovered || renaming) ? 1.0f : active ? 0.35f : 0.0f,
											 kAnimFast, frame.deltaTime);
	const ImU32 topCol = rgba(255, 255, 255, (11 + 9 * hoverAnim + (active ? 3 : 0)) * frame.alpha);
	const ImU32 botCol = rgba(255, 255, 255, (7 + 7 * hoverAnim) * frame.alpha);
	roundedGradient(frame.drawList, cardMin, cardMax, topCol, botCol, 8.0f * s);
	frame.drawList->AddRect(cardMin, cardMax,
							mixColor(mixColor(frame.borderSoft, frame.borderStrong, hoverAnim),
									 rgba(255, 255, 255, 58 * frame.alpha), active ? 1.0f : 0.0f),
							8.0f * s);

	const float centerY = (cardMin.y + cardMax.y) * 0.5f;
	if (renaming) {
		const float pad = 12.0f * s;
		const float btnH = 26.0f * s;
		const float btnY = centerY - btnH * 0.5f - (frame.state.configError.empty() ? 0.0f : 6.0f * s);
		const float saveW = pillWidth(frame, "Save", 56.0f);
		const float cancelW = pillWidth(frame, "Cancel", 60.0f);
		const float inputW = std::max(80.0f * s, cardW - pad * 2.0f - saveW - cancelW - 16.0f * s);
		const ImVec2 inputMin(cardMin.x + pad, btnY);
		const ImVec2 inputMax(inputMin.x + inputW, btnY + btnH);
		const bool hasError = !frame.state.configError.empty();
		frame.drawList->AddRectFilled(inputMin, inputMax, rgba(0, 0, 0, 88 * frame.alpha), 6.0f * s);
		frame.drawList->AddRect(inputMin, inputMax, hasError ? rgba(240, 108, 108, 180 * frame.alpha) : frame.borderStrong, 6.0f * s);
		ImGui::PushID(name.c_str());
		ImGui::PushFont(frame.regular, frame.labelSize);
		ImGui::PushStyleColor(ImGuiCol_FrameBg, 0u);
		ImGui::PushStyleColor(ImGuiCol_Text, frame.textWhite);
		ImGui::PushStyleColor(ImGuiCol_TextSelectedBg, rgba(255, 255, 255, 52 * frame.alpha));
		ImGui::PushStyleVar(ImGuiStyleVar_FramePadding, ImVec2(0, 3 * s));
		ImGui::SetCursorScreenPos(ImVec2(inputMin.x + 8.0f * s, btnY + (btnH - ImGui::GetFrameHeight()) * 0.5f));
		ImGui::SetNextItemWidth(std::max(1.0f, inputW - 16.0f * s));
		if (frame.state.focusRenameInput) {
			ImGui::SetKeyboardFocusHere();
			frame.state.focusRenameInput = false;
		}
		const bool enter = ImGui::InputText("##renameConfig", frame.state.renameBuf, sizeof(frame.state.renameBuf),
											ImGuiInputTextFlags_EnterReturnsTrue | ImGuiInputTextFlags_AutoSelectAll);
		if (ImGui::IsItemEdited()) frame.state.configError.clear();
		ImGui::PopStyleVar();
		ImGui::PopStyleColor(3);
		ImGui::PopFont();
		ImGui::PopID();
		const float bx = inputMax.x + 8.0f * s;
		const bool saveClicked = drawPillButton(frame, "cfgbtn|" + name, ImVec2(bx, btnY),
												ImVec2(bx + saveW, btnY + btnH), "Save", true, false, inList);
		if (drawPillButton(frame, "cfgdel|" + name, ImVec2(bx + saveW + 8.0f * s, btnY),
						   ImVec2(bx + saveW + 8.0f * s + cancelW, btnY + btnH), "Cancel", false, false, inList)) {
			frame.state.clearConfigUi();
			return;
		}
		if (hasError) {
			drawCenteredText(frame.drawList, frame.regular, std::max(1.0f, std::round(10.0f * s)),
							 ImVec2(cardMin.x + pad, cardMax.y - 9.0f * s), rgba(248, 128, 128, 255 * frame.alpha),
							 frame.state.configError.c_str());
		}
		if (enter || saveClicked) {
			const std::string trimmed = trim(frame.state.renameBuf);
			if (trimmed == name) {
				frame.state.clearConfigUi();
			} else {
				const std::string error = validateConfigName(frame.state, trimmed, name);
				if (!error.empty()) {
					frame.state.configError = error;
				} else {
					frame.state.events.push_back({"config_rename", name, "", trimmed});
					frame.state.clearConfigUi();
				}
			}
		}
		return;
	}

	const float btnH = 26.0f * s;
	const float btnY = centerY - btnH * 0.5f;
	const float cardBtnW = std::max({
		pillWidth(frame, "Export", 64.0f),
		pillWidth(frame, "Copied", 64.0f),
		pillWidth(frame, "Rename", 64.0f),
		pillWidth(frame, "Delete", 64.0f),
		pillWidth(frame, "Confirm", 64.0f),
	});
	float rightCursor = cardMax.x - 12.0f * s;
	if (canDelete) {
		const char* delLabel = confirmingDelete ? "Confirm" : "Delete";
		const ImVec2 delMin(rightCursor - cardBtnW, btnY);
		const ImVec2 delMax(rightCursor, btnY + btnH);
		if (drawPillButton(frame, "cfgdel|" + name, delMin, delMax, delLabel, false, confirmingDelete, inList)) {
			if (confirmingDelete) {
				frame.state.events.push_back({"config_delete", "", "", name});
				frame.state.confirmDeleteConfig.clear();
			} else {
				frame.state.creatingConfig = false;
				frame.state.renamingConfig.clear();
				frame.state.configError.clear();
				frame.state.confirmDeleteConfig = name;
			}
			return;
		}
		rightCursor = delMin.x - 6.0f * s;
	}
	const ImVec2 renMin(rightCursor - cardBtnW, btnY);
	const ImVec2 renMax(rightCursor, btnY + btnH);
	if (drawPillButton(frame, "cfgbtn|" + name, renMin, renMax, "Rename", false, false, inList)) {
		frame.state.creatingConfig = false;
		frame.state.confirmDeleteConfig.clear();
		frame.state.configError.clear();
		frame.state.renamingConfig = name;
		std::snprintf(frame.state.renameBuf, sizeof(frame.state.renameBuf), "%s", name.c_str());
		frame.state.focusRenameInput = true;
		return;
	}
	rightCursor = renMin.x - 6.0f * s;
	const bool copied = frame.state.copiedTimer > 0.0f && frame.state.copiedConfig == name;
	const char* expLabel = copied ? "Copied" : "Export";
	const ImVec2 expMin(rightCursor - cardBtnW, btnY);
	const ImVec2 expMax(rightCursor, btnY + btnH);
	if (drawPillButton(frame, "cfgexp|" + name, expMin, expMax, expLabel, copied, false, inList)) {
		frame.state.events.push_back({"config_export", "", "", name});
		frame.state.copiedConfig = name;
		frame.state.copiedTimer = 1.6f;
		frame.state.confirmDeleteConfig.clear();
		return;
	}
	rightCursor = expMin.x - 12.0f * s;
	if (active) {
		rightCursor = drawStatusTag(frame, rightCursor, centerY, "Active", true) - 10.0f * s;
	}

	const float labelX = cardMin.x + 14.0f * s;
	frame.drawList->PushClipRect(cardMin, ImVec2(std::max(labelX, rightCursor), cardMax.y - 3.0f * s), true);
	const int firstVertex = frame.drawList->VtxBuffer.Size;
	frame.drawList->AddText(frame.semibold, 12.5f * s, ImVec2(labelX, cardMin.y + 10.0f * s), frame.textWhite, name.c_str());
	frame.drawList->AddText(frame.regular, 10.5f * s, ImVec2(labelX, cardMin.y + 29.0f * s), frame.textMuted,
							active ? "Changes auto-save here" : "Click to switch and save");
	centerTextBlock(frame.drawList, firstVertex, centerY);
	frame.drawList->PopClipRect();

	if (hovered && frame.clickedLeft && !frame.clickConsumed) {
		frame.clickConsumed = true;
		emitSelectConfig(frame, name);
	}
}

void drawConfigs(MenuFrame& frame) {
	const float s = frame.scale;
	const float contentX = frame.winMin.x + frame.sidebarWidth + 26.0f * s;
	const float contentW = frame.winMax.x - contentX - 26.0f * s;
	const float searchLeft = drawSearch(frame, contentX + contentW, contentW);
	frame.drawList->PushClipRect(ImVec2(contentX, frame.winMin.y), ImVec2(searchLeft - 8.0f * s, frame.dividerY), true);
	const float titleY = frame.headerBase - 14.4f * s;
	frame.drawList->AddText(frame.semibold, 18.0f * s, ImVec2(contentX, titleY), frame.textWhite, "Configs");
	const int count = static_cast<int>(frame.state.configs.size());
	char countText[64];
	std::snprintf(countText, sizeof(countText), "%d %s", count, count == 1 ? "CONFIG" : "CONFIGS");
	frame.drawList->AddText(frame.regular, 9.0f * s, ImVec2(contentX + s, frame.subBase - 7.2f * s), frame.textDim, countText);
	frame.drawList->PopClipRect();
	frame.drawList->AddLine(ImVec2(contentX, frame.dividerY), ImVec2(contentX + contentW, frame.dividerY),
							frame.borderSoft, 1.0f);

	float topY = frame.dividerY + 14.0f * s;
	const float actionW = std::max({
		pillWidth(frame, "New Config", 92.0f),
		pillWidth(frame, "Import", 92.0f),
		pillWidth(frame, "Cancel", 92.0f),
		pillWidth(frame, "Copy", 92.0f),
		pillWidth(frame, "Clean", 92.0f),
	});
	const float gap = 6.0f * s;
	const float newBtnH = 28.0f * s;
	const bool toggleCreate = drawPillButton(frame, "cfgnew|open", ImVec2(contentX, topY),
											 ImVec2(contentX + actionW, topY + newBtnH),
											 frame.state.creatingConfig ? "Cancel" : "New Config",
											 false, false, true);
	if (toggleCreate) {
		if (frame.state.creatingConfig) {
			frame.state.clearConfigUi();
		} else {
			frame.state.clearConfigUi();
			frame.state.creatingConfig = true;
			frame.state.configPickMode = true;
		}
	}
	if (frame.state.creatingConfig) {
		const float modeStart = contentX + actionW + gap;
		const bool copySelected = !frame.state.configPickMode && frame.state.configCopyCurrent;
		const bool cleanSelected = !frame.state.configPickMode && !frame.state.configCopyCurrent;
		if (drawPillButton(frame, "cfgmode|current", ImVec2(modeStart, topY),
						   ImVec2(modeStart + actionW, topY + newBtnH), "Copy", copySelected, false, true)) {
			frame.state.configCopyCurrent = true;
			frame.state.configPickMode = false;
			frame.state.configError.clear();
			frame.state.focusConfigInput = true;
		}
		if (drawPillButton(frame, "cfgmode|clean", ImVec2(modeStart + actionW + gap, topY),
						   ImVec2(modeStart + actionW * 2.0f + gap, topY + newBtnH), "Clean", cleanSelected, false, true)) {
			frame.state.configCopyCurrent = false;
			frame.state.configPickMode = false;
			frame.state.configError.clear();
			frame.state.focusConfigInput = true;
		}
	} else {
		const float importX = contentX + actionW + gap;
		if (drawPillButton(frame, "cfgimport|clip", ImVec2(importX, topY),
						   ImVec2(importX + actionW, topY + newBtnH), "Import", false, false, true)) {
			frame.state.clearConfigUi();
			frame.state.events.push_back({"config_import", "", "", ""});
		}
	}
	const bool showNotice = frame.state.configNoticeTimer > 0.0f && !frame.state.configNotice.empty();
	if (showNotice) {
		const float fontSize = std::max(1.0f, std::round(10.5f * s));
		const float textW = frame.regular->CalcTextSizeA(fontSize, FLT_MAX, 0.0f, frame.state.configNotice.c_str()).x;
		const ImU32 color = frame.state.configNoticeError ? rgba(248, 128, 128, 255 * frame.alpha) : rgba(255, 255, 255, 190 * frame.alpha);
		const float minRightX = contentX + (frame.state.creatingConfig ? actionW * 3.0f + gap * 2.0f : actionW * 2.0f + gap) + 12.0f * s;
		frame.drawList->PushClipRect(ImVec2(minRightX, topY), ImVec2(contentX + contentW, topY + newBtnH), true);
		drawCenteredText(frame.drawList, frame.regular, fontSize,
						 ImVec2(std::max(minRightX, contentX + contentW - textW), topY + newBtnH * 0.5f),
						 color, frame.state.configNotice.c_str());
		frame.drawList->PopClipRect();
	} else if (!frame.state.activeConfig.empty()) {
		const std::string activeText = "Active: " + frame.state.activeConfig;
		const float fontSize = std::max(1.0f, std::round(10.5f * s));
		const float activeW = frame.regular->CalcTextSizeA(fontSize, FLT_MAX, 0.0f, activeText.c_str()).x;
		drawCenteredText(frame.drawList, frame.regular, fontSize,
						 ImVec2(contentX + contentW - activeW, topY + newBtnH * 0.5f),
						 frame.textDim, activeText.c_str());
	}
	topY += newBtnH + 10.0f * s;
	if (frame.state.creatingConfig && !frame.state.configPickMode) {
		topY += drawCreatePanel(frame, contentX, topY, contentW);
	}

	const float cardH = 56.0f * s;
	const float rowStep = 64.0f * s;
	const float cardsTop = topY;
	const float cardsBottom = frame.winMax.y - 14.0f * s;
	const float listHeight = std::max(1.0f, cardsBottom - cardsTop);
	const float totalHeight = count > 0 ? (count - 1) * rowStep + cardH + 6.0f * s : 0.0f;
	if (inRect(frame.mouse, ImVec2(contentX, cardsTop), ImVec2(contentX + contentW, cardsBottom)) &&
		frame.io.MouseWheel != 0.0f) {
		frame.state.modulesScrollTarget -= frame.io.MouseWheel * 50.0f * s;
	}
	const float maxScroll = std::max(0.0f, totalHeight - listHeight);
	frame.state.modulesScrollTarget = std::clamp(frame.state.modulesScrollTarget, 0.0f, maxScroll);
	frame.state.modulesScroll +=
		(frame.state.modulesScrollTarget - frame.state.modulesScroll) * (1.0f - std::exp(-18.0f * frame.deltaTime));
	if (count == 0) {
		frame.drawList->AddText(frame.regular, 12.0f * s, ImVec2(contentX, cardsTop + 6.0f * s),
								frame.textMuted, "No configs yet");
	}
	const bool canDelete = frame.state.configs.size() > 1;
	frame.drawList->PushClipRect(ImVec2(contentX - 2.0f * s, cardsTop), ImVec2(contentX + contentW + 2.0f * s, cardsBottom), true);
	float cardY = cardsTop - frame.state.modulesScroll;
	for (const auto& name : frame.state.configs) {
		if (cardY + cardH >= cardsTop && cardY <= cardsBottom) {
			const bool inList = frame.mouse.y >= cardsTop && frame.mouse.y < cardsBottom;
			drawConfigCard(frame, name, ImVec2(contentX, cardY), contentW, cardH, inList, canDelete);
		}
		cardY += rowStep;
	}
	frame.drawList->PopClipRect();
	if (frame.clickedLeft && !frame.clickConsumed && !frame.state.confirmDeleteConfig.empty()) {
		frame.state.confirmDeleteConfig.clear();
	}
	if (maxScroll > 0.5f && totalHeight > 0.0f) {
		const float trackX = contentX + contentW + 8.0f * s;
		const float trackH = listHeight;
		const float thumbH = std::min(trackH, std::max(24.0f * s, trackH * (listHeight / totalHeight)));
		const float thumbY = cardsTop + (trackH - thumbH) * std::clamp(frame.state.modulesScroll / maxScroll, 0.0f, 1.0f);
		frame.drawList->AddRectFilled(ImVec2(trackX, cardsTop), ImVec2(trackX + 3.0f * s, cardsBottom),
									  rgba(255, 255, 255, 18 * frame.alpha), 2.0f * s);
		frame.drawList->AddRectFilled(ImVec2(trackX, thumbY), ImVec2(trackX + 3.0f * s, thumbY + thumbH),
									  rgba(255, 255, 255, 120 * frame.alpha), 2.0f * s);
	}
}

}
