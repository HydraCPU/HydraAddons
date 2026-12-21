#include "ui.h"
#include "json.hpp"

namespace hydra {

using json = nlohmann::json;

void HudPanel::load(const std::string& text) {
	const auto data = nlohmann::ordered_json::parse(text);
	HudPanel next;
	next.title = data.at("title").get<std::string>();
	next.status = data.at("status").get<std::string>();
	next.visible = data.at("visible").get<bool>();
	next.background = data.at("background").get<bool>();
	next.anchor = {data.at("x").get<int>() / 10000.f, data.at("y").get<int>() / 10000.f};
	for (const auto& [key, value] : data.at("rows").items()) next.rows.push_back({key, value.get<std::string>()});
	*this = std::move(next);
}

static SettingUi readSetting(const json& s) {
	SettingUi setting;
	setting.id = s.value("id", "");
	setting.label = s.value("label", "");
	setting.type = s.value("type", "TOGGLE");
	setting.unit = s.value("unit", "");
	if (setting.type == "TOGGLE") {
		setting.toggle = s.value("value", false);
		setting.value = setting.toggle ? 1.0 : 0.0;
	} else if (setting.type == "SLIDER" || setting.type == "RANGE") {
		setting.value = s.value("value", 0.0);
		setting.upper = s.value("upper", setting.value);
		setting.quadratic = s.value("quadratic", false);
		setting.min = s.value("min", 0.0);
		setting.max = s.value("max", 1.0);
		setting.step = s.value("step", 0.0);
	} else if (setting.type == "COLOR") {
		setting.value = s.value("value", 0xFFFFFF);
	} else if (setting.type == "DROPDOWN") {
		setting.value = s.value("value", 0);
		for (const auto& option : s.value("options", json::array())) {
			setting.options.push_back(option.get<std::string>());
		}
	} else if (setting.type == "KEYBIND") {
		setting.key = s.value("value", 0);
		setting.value = setting.key;
	}
	return setting;
}

static ModuleUi readModule(const json& item) {
	ModuleUi module;
	module.id = item.value("id", "");
	module.name = item.value("name", "");
	module.description = item.value("description", "");
	module.category = item.value("category", "");
	module.section = item.value("section", "");
	module.settingsOnly = item.value("settingsOnly", false);
	module.menuKey = item.value("menuKey", "");
	module.bindKey = item.value("bindKey", 0);
	module.holdBind = item.value("holdBind", false);
	module.enabled = item.value("enabled", false);
	for (const auto& s : item.value("settings", json::array())) {
		auto setting = readSetting(s);
		if (!module.menuKey.empty() && setting.id == module.menuKey) module.bindKey = setting.key;
		else module.settings.push_back(std::move(setting));
	}
	return module;
}

void MenuState::loadSchema(const std::string& text) {
	const json root = json::parse(text);
	std::vector<CategoryUi> nextCategories;
	std::vector<ModuleUi> nextModules;
	for (const auto& item : root.value("categories", json::array())) {
		CategoryUi category;
		category.id = item.value("id", "");
		category.name = item.value("name", "");
		category.icon = item.value("icon", "");
		for (const auto& section : item.value("sections", json::array())) {
			category.sections.push_back({section.at("id").get<std::string>(), section.at("name").get<std::string>()});
		}
		nextCategories.push_back(std::move(category));
	}

	for (const auto& item : root.value("modules", json::array())) {
		nextModules.push_back(readModule(item));
	}
	categories.swap(nextCategories);
	modules.swap(nextModules);
	for (const auto& module : modules)
		anims.try_emplace("toggle|" + module.id, module.enabled ? 1.0f : 0.0f);
	if (categories.empty()) categories.push_back({"COMBAT", "Combat", "swords", {}});
	const auto* category = findCategory(activeCategory);
	if (!category) {
		selectCategory(categories.front());
	} else if ((!category->sections.empty() || !activeSection.empty()) && !currentSection(*category)) {
		selectCategory(*category);
	}
	if (!openModule.empty()) {
		const auto* module = findModule(openModule);
		if (!module || !matchesSection(*module)) setPanel("");
	}
}
}
