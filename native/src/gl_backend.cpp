#include "gl_backend.h"
#include "imgui.h"
#include "imgui_impl_opengl3.h"
#ifdef _WIN32
#include <windows.h>
#endif
#include <GL/gl.h>

namespace hydra::opengl {

#ifdef _WIN32
using BindFramebuffer = void (APIENTRY *)(GLenum, GLuint);
BindFramebuffer bindFramebuffer = nullptr;
#else
constexpr auto bindFramebuffer = glBindFramebuffer;
#endif

bool initialize() {
#ifdef _WIN32
	bindFramebuffer = reinterpret_cast<BindFramebuffer>(wglGetProcAddress("glBindFramebuffer"));
	if (!bindFramebuffer) return false;
#endif
	return ImGui_ImplOpenGL3_Init("#version 150");
}

void draw() {
	constexpr GLenum drawFramebuffer = 0x8CA9;
	constexpr GLenum drawFramebufferBinding = 0x8CA6;
	GLint previous = 0;
	glGetIntegerv(drawFramebufferBinding, &previous);
	if (previous != 0) bindFramebuffer(drawFramebuffer, 0);
	ImGui_ImplOpenGL3_RenderDrawData(ImGui::GetDrawData());
	if (previous != 0) bindFramebuffer(drawFramebuffer, static_cast<GLuint>(previous));
}

void shutdown() {
	ImGui_ImplOpenGL3_Shutdown();
}

}
