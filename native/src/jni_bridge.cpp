#include <jni.h>
#include "bridge.h"

#include <string>

namespace {

std::string toStdString(JNIEnv* env, jstring value) {
	if (!value) return {};
	const char* chars = env->GetStringUTFChars(value, nullptr);
	std::string result = chars ? chars : "";
	if (chars) env->ReleaseStringUTFChars(value, chars);
	return result;
}

}

extern "C" {

JNIEXPORT void JNICALL Java_com_hydraaddons_nativebridge_NativeUi_initNative(
	JNIEnv* env, jobject, jlong instance, jlong physicalDevice, jlong device, jint queueFamily, jlong queue, jstring fontDir
) {
	hydra::initRenderer(instance, physicalDevice, device, queueFamily, queue, toStdString(env, fontDir));
}

JNIEXPORT void JNICALL Java_com_hydraaddons_nativebridge_NativeUi_initOpenGlNative(JNIEnv* env, jobject, jstring fontDir) {
	hydra::initOpenGl(toStdString(env, fontDir));
}

JNIEXPORT jstring JNICALL Java_com_hydraaddons_nativebridge_NativeUi_renderOpenGlNative(
	JNIEnv* env, jobject, jint width, jint height, jfloat mouseX, jfloat mouseY
) {
	const std::string events = hydra::renderOpenGlFrame(width, height, mouseX, mouseY);
	if (events.empty()) return nullptr;
	return env->NewStringUTF(events.c_str());
}

JNIEXPORT void JNICALL Java_com_hydraaddons_nativebridge_NativeUi_shutdownNative(JNIEnv*, jobject) {
	hydra::shutdownRenderer();
}

JNIEXPORT void JNICALL Java_com_hydraaddons_nativebridge_NativeUi_setSchema(JNIEnv* env, jobject, jstring json) {
	hydra::setSchema(toStdString(env, json));
}

JNIEXPORT jstring JNICALL Java_com_hydraaddons_nativebridge_NativeUi_renderNative(
	JNIEnv* env, jobject, jlong image, jint width, jint height, jint format, jfloat mouseX, jfloat mouseY
) {
	const std::string events = hydra::renderFrame(image, width, height, format, mouseX, mouseY);
	if (events.empty()) return nullptr;
	return env->NewStringUTF(events.c_str());
}

JNIEXPORT void JNICALL Java_com_hydraaddons_nativebridge_NativeUi_setOpenNative(JNIEnv*, jobject, jboolean open) {
	hydra::setOpen(open == JNI_TRUE);
}

JNIEXPORT void JNICALL Java_com_hydraaddons_nativebridge_NativeUi_onMouseButtonNative(JNIEnv*, jobject, jint button, jboolean pressed) {
	hydra::onMouseButton(button, pressed == JNI_TRUE);
}

JNIEXPORT void JNICALL Java_com_hydraaddons_nativebridge_NativeUi_onScrollNative(JNIEnv*, jobject, jfloat delta) {
	hydra::onScroll(delta);
}

JNIEXPORT void JNICALL Java_com_hydraaddons_nativebridge_NativeUi_onKeyNative(JNIEnv*, jobject, jint key, jint action) {
	hydra::onKey(key, action);
}

JNIEXPORT void JNICALL Java_com_hydraaddons_nativebridge_NativeUi_onCharNative(JNIEnv*, jobject, jint codePoint) {
	hydra::onChar(codePoint);
}

JNIEXPORT void JNICALL Java_com_hydraaddons_nativebridge_NativeUi_invalidateSwapchainNative(JNIEnv*, jobject) {
	hydra::invalidateSwapchain();
}

}
