#include "gl_backend.h"
#include "imgui.h"
#include "imgui_impl_opengl3.h"
#include <array>
#include <cstring>
#include <vector>
#ifdef _WIN32
#include <windows.h>
#include <cstdint>
#endif
#include <GL/gl.h>
#ifndef _WIN32
#include <GL/glx.h>
#endif

#ifndef GL_DRAW_FRAMEBUFFER
#define GL_DRAW_FRAMEBUFFER 0x8CA9
#endif
#ifndef GL_DRAW_FRAMEBUFFER_BINDING
#define GL_DRAW_FRAMEBUFFER_BINDING 0x8CA6
#endif
#ifndef GL_FRAMEBUFFER_SRGB
#define GL_FRAMEBUFFER_SRGB 0x8DB9
#endif
#ifndef GL_RASTERIZER_DISCARD
#define GL_RASTERIZER_DISCARD 0x8C89
#endif
#ifndef GL_SAMPLE_ALPHA_TO_COVERAGE
#define GL_SAMPLE_ALPHA_TO_COVERAGE 0x809E
#endif
#ifndef GL_PIXEL_UNPACK_BUFFER
#define GL_PIXEL_UNPACK_BUFFER 0x88EC
#endif
#ifndef GL_PIXEL_UNPACK_BUFFER_BINDING
#define GL_PIXEL_UNPACK_BUFFER_BINDING 0x88EF
#endif
#ifndef GL_UNPACK_SKIP_ROWS
#define GL_UNPACK_SKIP_ROWS 0x0CF3
#endif
#ifndef GL_UNPACK_SKIP_PIXELS
#define GL_UNPACK_SKIP_PIXELS 0x0CF4
#endif
#ifndef GL_BLEND_DST_RGB
#define GL_BLEND_DST_RGB 0x80C8
#define GL_BLEND_SRC_RGB 0x80C9
#define GL_BLEND_DST_ALPHA 0x80CA
#define GL_BLEND_SRC_ALPHA 0x80CB
#endif
#ifndef GL_BLEND_EQUATION_RGB
#define GL_BLEND_EQUATION_RGB 0x8009
#endif
#ifndef GL_BLEND_EQUATION_ALPHA
#define GL_BLEND_EQUATION_ALPHA 0x883D
#endif
#ifndef GL_MAX_DRAW_BUFFERS
#define GL_MAX_DRAW_BUFFERS 0x8824
#endif
#ifndef GL_COLOR_LOGIC_OP
#define GL_COLOR_LOGIC_OP 0x0BF2
#endif
#ifndef GL_MAJOR_VERSION
#define GL_MAJOR_VERSION 0x821B
#endif
#ifndef GL_MINOR_VERSION
#define GL_MINOR_VERSION 0x821C
#endif
#ifndef GL_NUM_EXTENSIONS
#define GL_NUM_EXTENSIONS 0x821D
#endif
#ifndef GL_PRIMITIVE_RESTART_FIXED_INDEX
#define GL_PRIMITIVE_RESTART_FIXED_INDEX 0x8D69
#endif
#ifndef GL_MULTISAMPLE
#define GL_MULTISAMPLE 0x809D
#endif

namespace hydra::opengl {

static bool fixedRestartSupported = false;

static bool hasContext() {
	return glGetString(GL_VERSION) != nullptr;
}

#ifdef _WIN32
using BindFramebuffer = void (APIENTRY *)(GLenum, GLuint);
using BindBuffer = void (APIENTRY *)(GLenum, GLuint);
using ColorMaskIndexed = void (APIENTRY *)(GLuint, GLboolean, GLboolean, GLboolean, GLboolean);
BindFramebuffer bindFramebuffer = nullptr;
BindBuffer bindBuffer = nullptr;
ColorMaskIndexed colorMaskIndexed = nullptr;

static bool isValidProc(void* ptr) {
	const auto value = reinterpret_cast<uintptr_t>(ptr);
	return value != 0 && value != 1 && value != 2 && value != 3 && value != static_cast<uintptr_t>(-1);
}
#else
constexpr auto bindFramebuffer = glBindFramebuffer;
constexpr auto bindBuffer = glBindBuffer;
constexpr auto colorMaskIndexed = glColorMaski;
#endif

template<class Proc>
static Proc glProc(const char* name) {
#ifdef _WIN32
	void* proc = reinterpret_cast<void*>(wglGetProcAddress(name));
	return isValidProc(proc) ? reinterpret_cast<Proc>(proc) : nullptr;
#else
	return reinterpret_cast<Proc>(glXGetProcAddressARB(reinterpret_cast<const GLubyte*>(name)));
#endif
}

static bool hasExtension(const char* expected) {
	using GetStringIndexed = const GLubyte* (APIENTRY *)(GLenum, GLuint);
	const auto getStringIndexed = glProc<GetStringIndexed>("glGetStringi");
	if (!getStringIndexed) return false;
	GLint extensions = 0;
	glGetIntegerv(GL_NUM_EXTENSIONS, &extensions);
	for (GLint i = 0; i < extensions; ++i) {
		const auto* name = reinterpret_cast<const char*>(getStringIndexed(GL_EXTENSIONS, static_cast<GLuint>(i)));
		if (name && std::strcmp(name, expected) == 0) return true;
	}
	return false;
}

class IndexedBlendState {
	using IsEnabled = GLboolean (APIENTRY *)(GLenum, GLuint);
	using SetEnabled = void (APIENTRY *)(GLenum, GLuint);
	using GetInteger = void (APIENTRY *)(GLenum, GLuint, GLint*);
	using SetFactors = void (APIENTRY *)(GLuint, GLenum, GLenum, GLenum, GLenum);
	using SetEquation = void (APIENTRY *)(GLuint, GLenum, GLenum);

	static constexpr std::array<GLenum, 6> PARAMETERS = {
		GL_BLEND_SRC_RGB, GL_BLEND_DST_RGB, GL_BLEND_SRC_ALPHA, GL_BLEND_DST_ALPHA,
		GL_BLEND_EQUATION_RGB, GL_BLEND_EQUATION_ALPHA,
	};
	struct Target {
		GLboolean enabled = GL_FALSE;
		std::array<GLint, PARAMETERS.size()> parameters{};
	};

	std::vector<Target> targets;
	IsEnabled isEnabled = nullptr;
	SetEnabled enable = nullptr;
	SetEnabled disable = nullptr;
	GetInteger getInteger = nullptr;
	SetFactors setFactors = nullptr;
	SetEquation setEquation = nullptr;

public:
	bool initialize(bool core, bool extension) {
		GLint count = 0;
		glGetIntegerv(GL_MAX_DRAW_BUFFERS, &count);
		if (count < 1) return false;
		if (count == 1) return true;
		isEnabled = glProc<IsEnabled>("glIsEnabledi");
		enable = glProc<SetEnabled>("glEnablei");
		disable = glProc<SetEnabled>("glDisablei");
		if (!isEnabled || !enable || !disable) return false;
		if (core || extension) {
			getInteger = glProc<GetInteger>("glGetIntegeri_v");
			setFactors = glProc<SetFactors>(core ? "glBlendFuncSeparatei" : "glBlendFuncSeparateiARB");
			setEquation = glProc<SetEquation>(core ? "glBlendEquationSeparatei" : "glBlendEquationSeparateiARB");
			if (!getInteger || !setFactors || !setEquation) return false;
		}
		targets.resize(static_cast<std::size_t>(count));
		return true;
	}

	void capture() {
		for (GLuint i = 0; i < targets.size(); ++i) {
			auto& target = targets[i];
			target.enabled = isEnabled(GL_BLEND, i);
			if (getInteger) {
				for (std::size_t param = 0; param < PARAMETERS.size(); ++param)
					getInteger(PARAMETERS[param], i, &target.parameters[param]);
			}
		}
	}

	void restore() const {
		if (targets.empty()) return;
		const auto& first = targets.front();
		for (GLuint i = 1; i < targets.size(); ++i) {
			const auto& target = targets[i];
			if (target.enabled != first.enabled) (target.enabled ? enable : disable)(GL_BLEND, i);
			if (setFactors && target.parameters != first.parameters) {
				const auto& p = target.parameters;
				setFactors(i, p[0], p[1], p[2], p[3]);
				setEquation(i, p[4], p[5]);
			}
		}
	}
};

static IndexedBlendState indexedBlend;

static void resetContextState() {
	fixedRestartSupported = false;
	indexedBlend = {};
#ifdef _WIN32
	bindFramebuffer = nullptr;
	bindBuffer = nullptr;
	colorMaskIndexed = nullptr;
#endif
}

bool initialize() {
	if (!hasContext()) return false;
	GLint major = 0, minor = 0;
	glGetIntegerv(GL_MAJOR_VERSION, &major);
	glGetIntegerv(GL_MINOR_VERSION, &minor);
	fixedRestartSupported = major > 4 || (major == 4 && minor >= 3) || hasExtension("GL_ARB_ES3_compatibility");
	if (!indexedBlend.initialize(major >= 4, major < 4 && hasExtension("GL_ARB_draw_buffers_blend"))) {
		resetContextState();
		return false;
	}
#ifdef _WIN32
	bindFramebuffer = glProc<BindFramebuffer>("glBindFramebuffer");
	bindBuffer = glProc<BindBuffer>("glBindBuffer");
	colorMaskIndexed = glProc<ColorMaskIndexed>("glColorMaski");
	if (!bindFramebuffer || !bindBuffer || !colorMaskIndexed) {
		resetContextState();
		return false;
	}
#endif
	if (!ImGui_ImplOpenGL3_Init("#version 150")) {
		resetContextState();
		return false;
	}
	if (!ImGui_ImplOpenGL3_CreateDeviceObjects()) {
		ImGui_ImplOpenGL3_Shutdown();
		resetContextState();
		return false;
	}
	return true;
}

void draw() {
	ImDrawData* drawData = ImGui::GetDrawData();
	if (!drawData || drawData->TotalVtxCount == 0) return;
	GLint previous = 0;
	GLint previousPbo = 0;
	GLint skipRows = 0;
	GLint skipPixels = 0;
	GLboolean colorMask[4] = {GL_TRUE, GL_TRUE, GL_TRUE, GL_TRUE};
	glGetIntegerv(GL_DRAW_FRAMEBUFFER_BINDING, &previous);
	glGetIntegerv(GL_PIXEL_UNPACK_BUFFER_BINDING, &previousPbo);
	glGetIntegerv(GL_UNPACK_SKIP_ROWS, &skipRows);
	glGetIntegerv(GL_UNPACK_SKIP_PIXELS, &skipPixels);
	glGetBooleanv(GL_COLOR_WRITEMASK, colorMask);
	const GLboolean srgb = glIsEnabled(GL_FRAMEBUFFER_SRGB);
	const GLboolean discard = glIsEnabled(GL_RASTERIZER_DISCARD);
	const GLboolean alphaToCoverage = glIsEnabled(GL_SAMPLE_ALPHA_TO_COVERAGE);
	const GLboolean logicOp = glIsEnabled(GL_COLOR_LOGIC_OP);
	const bool primitiveRestart = fixedRestartSupported && glIsEnabled(GL_PRIMITIVE_RESTART_FIXED_INDEX);
	const GLboolean multisample = glIsEnabled(GL_MULTISAMPLE);
	if (previous != 0) bindFramebuffer(GL_DRAW_FRAMEBUFFER, 0);
	if (previousPbo != 0) bindBuffer(GL_PIXEL_UNPACK_BUFFER, 0);
	if (skipRows != 0) glPixelStorei(GL_UNPACK_SKIP_ROWS, 0);
	if (skipPixels != 0) glPixelStorei(GL_UNPACK_SKIP_PIXELS, 0);
	colorMaskIndexed(0, GL_TRUE, GL_TRUE, GL_TRUE, GL_TRUE);
	if (srgb) glDisable(GL_FRAMEBUFFER_SRGB);
	if (discard) glDisable(GL_RASTERIZER_DISCARD);
	if (alphaToCoverage) glDisable(GL_SAMPLE_ALPHA_TO_COVERAGE);
	if (logicOp) glDisable(GL_COLOR_LOGIC_OP);
	if (primitiveRestart) glDisable(GL_PRIMITIVE_RESTART_FIXED_INDEX);
	if (multisample) glDisable(GL_MULTISAMPLE);
	indexedBlend.capture();
	ImGui_ImplOpenGL3_RenderDrawData(drawData);
	indexedBlend.restore();
	if (multisample) glEnable(GL_MULTISAMPLE);
	if (primitiveRestart) glEnable(GL_PRIMITIVE_RESTART_FIXED_INDEX);
	if (logicOp) glEnable(GL_COLOR_LOGIC_OP);
	if (alphaToCoverage) glEnable(GL_SAMPLE_ALPHA_TO_COVERAGE);
	if (discard) glEnable(GL_RASTERIZER_DISCARD);
	if (srgb) glEnable(GL_FRAMEBUFFER_SRGB);
	colorMaskIndexed(0, colorMask[0], colorMask[1], colorMask[2], colorMask[3]);
	if (skipPixels != 0) glPixelStorei(GL_UNPACK_SKIP_PIXELS, skipPixels);
	if (skipRows != 0) glPixelStorei(GL_UNPACK_SKIP_ROWS, skipRows);
	if (previousPbo != 0) bindBuffer(GL_PIXEL_UNPACK_BUFFER, static_cast<GLuint>(previousPbo));
	if (previous != 0) bindFramebuffer(GL_DRAW_FRAMEBUFFER, static_cast<GLuint>(previous));
}

void shutdown() {
	if (hasContext()) ImGui_ImplOpenGL3_Shutdown();
	resetContextState();
}

}
