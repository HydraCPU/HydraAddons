#include <jni.h>
#include "bridge.h"

#include <string>
#include <exception>

namespace {

std::string toStdString(JNIEnv* env, jstring value) {
	if (!value) return {};
	const char* chars = env->GetStringUTFChars(value, nullptr);
	std::string result = chars ? chars : "";
	if (chars) env->ReleaseStringUTFChars(value, chars);
	return result;
}

template<typename Render>
jstring renderSafely(JNIEnv* env, Render render) {
	try {
		const auto events = render();
		return events.empty() ? nullptr : env->NewStringUTF(events.c_str());
	} catch (const std::exception& error) {
		env->ThrowNew(env->FindClass("java/lang/IllegalStateException"), error.what());
		return nullptr;
	}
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
	JNIEnv* env, jobject, jint width, jint height, jfloat mouseX, jfloat mouseY, jstring text, jfloat alpha
) {
	return renderSafely(env, [&] { return hydra::renderOpenGlFrame(width, height, mouseX, mouseY, {toStdString(env, text), alpha}); });
}

JNIEXPORT void JNICALL Java_com_hydraaddons_nativebridge_NativeUi_shutdownNative(JNIEnv*, jobject) {
	hydra::shutdownRenderer();
}

JNIEXPORT void JNICALL Java_com_hydraaddons_nativebridge_NativeUi_setPanelNative(JNIEnv* env, jobject, jstring json) {
	try {
		hydra::setPanelData(toStdString(env, json));
	} catch (const std::exception& error) {
		env->ThrowNew(env->FindClass("java/lang/IllegalArgumentException"), error.what());
	}
}

JNIEXPORT void JNICALL Java_com_hydraaddons_nativebridge_NativeUi_setSchema(JNIEnv* env, jobject, jstring json) {
	try {
		hydra::setSchema(toStdString(env, json));
	} catch (const std::exception& error) {
		env->ThrowNew(env->FindClass("java/lang/IllegalArgumentException"), error.what());
	}
}

JNIEXPORT jstring JNICALL Java_com_hydraaddons_nativebridge_NativeUi_renderNative(
	JNIEnv* env, jobject, jlong image, jint width, jint height, jint format, jfloat mouseX, jfloat mouseY, jobject waitBuffer, jstring text, jfloat alpha
) {
	auto* wait = static_cast<jlong*>(env->GetDirectBufferAddress(waitBuffer));
	if (!wait || env->GetDirectBufferCapacity(waitBuffer) < 1 || !*wait) return nullptr;
	return renderSafely(env, [&] {
		long long signal = *wait;
		auto events = hydra::renderFrame(image, width, height, format, mouseX, mouseY, signal, {toStdString(env, text), alpha});
		*wait = signal;
		return events;
	});
}

JNIEXPORT void JNICALL Java_com_hydraaddons_nativebridge_NativeUi_setOpenNative(JNIEnv*, jobject, jboolean open) {
	hydra::setOpen(open == JNI_TRUE);
}

JNIEXPORT void JNICALL Java_com_hydraaddons_nativebridge_NativeUi_cancelInputNative(JNIEnv*, jobject) {
	hydra::cancelInput();
}

JNIEXPORT void JNICALL Java_com_hydraaddons_nativebridge_NativeUi_onMouseButtonNative(
	JNIEnv*, jobject, jint button, jboolean pressed, jfloat relativeX, jfloat relativeY
) {
	hydra::onMouseButton(button, pressed == JNI_TRUE, relativeX, relativeY);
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
