#include <jni.h>
#include "bridge.h"

#include <cstdint>
#include <cstring>
#include <exception>
#include <string>
#include <vector>

namespace {

void throwJava(JNIEnv* env, const char* className, const char* message) {
	if (!env || env->ExceptionCheck()) return;
	jclass cls = env->FindClass(className);
	if (!cls) return;
	env->ThrowNew(cls, message ? message : "Native UI error");
	env->DeleteLocalRef(cls);
}

void appendUtf8(std::string& out, uint32_t cp) {
	if (cp <= 0x7Fu) {
		out.push_back(static_cast<char>(cp));
	} else if (cp <= 0x7FFu) {
		out.push_back(static_cast<char>(0xC0u | (cp >> 6)));
		out.push_back(static_cast<char>(0x80u | (cp & 0x3Fu)));
	} else if (cp <= 0xFFFFu) {
		out.push_back(static_cast<char>(0xE0u | (cp >> 12)));
		out.push_back(static_cast<char>(0x80u | ((cp >> 6) & 0x3Fu)));
		out.push_back(static_cast<char>(0x80u | (cp & 0x3Fu)));
	} else if (cp <= 0x10FFFFu) {
		out.push_back(static_cast<char>(0xF0u | (cp >> 18)));
		out.push_back(static_cast<char>(0x80u | ((cp >> 12) & 0x3Fu)));
		out.push_back(static_cast<char>(0x80u | ((cp >> 6) & 0x3Fu)));
		out.push_back(static_cast<char>(0x80u | (cp & 0x3Fu)));
	}
}

struct StringCharsGuard {
	JNIEnv* env;
	jstring value;
	const jchar* chars;
	~StringCharsGuard() {
		if (chars) env->ReleaseStringChars(value, chars);
	}
};

struct WaitSignalPublisher {
	void* buffer;
	long long signal;
	~WaitSignalPublisher() noexcept {
		const jlong value = static_cast<jlong>(signal);
		std::memcpy(buffer, &value, sizeof(value));
	}
};

std::string toStdString(JNIEnv* env, jstring value) {
	if (!env || !value || env->ExceptionCheck()) return {};
	const jsize length = env->GetStringLength(value);
	if (length <= 0) return {};
	const jchar* chars = env->GetStringChars(value, nullptr);
	if (!chars) return {};
	const StringCharsGuard guard{env, value, chars};
	std::string out;
	out.reserve(static_cast<size_t>(length));
	for (jsize i = 0; i < length; ++i) {
		const uint32_t unit = chars[i];
		if (unit >= 0xD800u && unit <= 0xDBFFu && i + 1 < length) {
			const uint32_t low = chars[i + 1];
			if (low >= 0xDC00u && low <= 0xDFFFu) {
				const uint32_t cp = 0x10000u + (((unit - 0xD800u) << 10) | (low - 0xDC00u));
				appendUtf8(out, cp);
				++i;
				continue;
			}
		}
		if (unit >= 0xD800u && unit <= 0xDFFFu) appendUtf8(out, 0xFFFDu);
		else appendUtf8(out, unit);
	}
	return out;
}

static bool isContinuation(const std::string& utf8, size_t index) {
	return index < utf8.size() && (static_cast<uint8_t>(utf8[index]) & 0xC0u) == 0x80u;
}

jstring toJString(JNIEnv* env, const std::string& utf8) {
	if (!env || env->ExceptionCheck()) return nullptr;
	std::vector<jchar> utf16;
	utf16.reserve(utf8.size());
	for (size_t i = 0; i < utf8.size();) {
		const uint8_t b0 = static_cast<uint8_t>(utf8[i]);
		uint32_t cp = 0xFFFDu;
		size_t step = 1;
		if (b0 < 0x80u) {
			cp = b0;
		} else if ((b0 & 0xE0u) == 0xC0u && isContinuation(utf8, i + 1)) {
			const uint32_t candidate = ((b0 & 0x1Fu) << 6) | (static_cast<uint8_t>(utf8[i + 1]) & 0x3Fu);
			if (candidate >= 0x80u) {
				cp = candidate;
				step = 2;
			}
		} else if ((b0 & 0xF0u) == 0xE0u && isContinuation(utf8, i + 1) && isContinuation(utf8, i + 2)) {
			const uint32_t candidate = ((b0 & 0x0Fu) << 12) | ((static_cast<uint8_t>(utf8[i + 1]) & 0x3Fu) << 6) |
									   (static_cast<uint8_t>(utf8[i + 2]) & 0x3Fu);
			if (candidate >= 0x800u && (candidate < 0xD800u || candidate > 0xDFFFu)) {
				cp = candidate;
				step = 3;
			}
		} else if ((b0 & 0xF8u) == 0xF0u && isContinuation(utf8, i + 1) && isContinuation(utf8, i + 2) &&
				   isContinuation(utf8, i + 3)) {
			const uint32_t candidate = ((b0 & 0x07u) << 18) | ((static_cast<uint8_t>(utf8[i + 1]) & 0x3Fu) << 12) |
									   ((static_cast<uint8_t>(utf8[i + 2]) & 0x3Fu) << 6) |
									   (static_cast<uint8_t>(utf8[i + 3]) & 0x3Fu);
			if (candidate >= 0x10000u && candidate <= 0x10FFFFu) {
				cp = candidate;
				step = 4;
			}
		}
		i += step;
		if (cp <= 0xFFFFu) {
			utf16.push_back(static_cast<jchar>(cp));
		} else {
			const uint32_t offset = cp - 0x10000u;
			utf16.push_back(static_cast<jchar>(0xD800u | (offset >> 10)));
			utf16.push_back(static_cast<jchar>(0xDC00u | (offset & 0x3FFu)));
		}
	}
	return env->NewString(utf16.data(), static_cast<jsize>(utf16.size()));
}

template<typename Fn>
void runSafely(JNIEnv* env, const char* exceptionClass, Fn fn) {
	try {
		fn();
	} catch (const std::exception& error) {
		throwJava(env, exceptionClass, error.what());
	} catch (...) {
		throwJava(env, exceptionClass, "Unknown native error");
	}
}

template<typename Render>
jstring renderSafely(JNIEnv* env, Render render) {
	try {
		const auto events = render();
		return events.empty() ? nullptr : toJString(env, events);
	} catch (const std::exception& error) {
		throwJava(env, "java/lang/IllegalStateException", error.what());
		return nullptr;
	} catch (...) {
		throwJava(env, "java/lang/IllegalStateException", "Unknown native render error");
		return nullptr;
	}
}

}

extern "C" {

JNIEXPORT jintArray JNICALL Java_com_hydraaddons_nativebridge_NativeUi_extractDungeonMap(
	JNIEnv* env, jobject, jstring json, jint width, jint height, jboolean needAtlas
) {
	jintArray result = nullptr;
	runSafely(env, "java/lang/IllegalStateException", [&] {
		const auto panel = toStdString(env, json);
		if (env->ExceptionCheck()) return;
		const auto mesh = hydra::extractDungeonMap(panel, width, height, needAtlas);
		if (mesh.empty()) return;
		const auto size = static_cast<jsize>(mesh.size());
		result = env->NewIntArray(size);
		if (result) env->SetIntArrayRegion(result, 0, size, mesh.data());
	});
	return result;
}

JNIEXPORT void JNICALL Java_com_hydraaddons_nativebridge_NativeUi_initNative(
	JNIEnv* env, jobject, jlong instance, jlong physicalDevice, jlong device, jint queueFamily, jlong queue, jstring fontDir
) {
	runSafely(env, "java/lang/IllegalStateException", [&] {
		auto dir = toStdString(env, fontDir);
		if (env->ExceptionCheck()) return;
		hydra::initRenderer(instance, physicalDevice, device, queueFamily, queue, dir);
	});
}

JNIEXPORT void JNICALL Java_com_hydraaddons_nativebridge_NativeUi_initOpenGlNative(JNIEnv* env, jobject, jstring fontDir) {
	runSafely(env, "java/lang/IllegalStateException", [&] {
		auto dir = toStdString(env, fontDir);
		if (env->ExceptionCheck()) return;
		hydra::initOpenGl(dir);
	});
}

JNIEXPORT jstring JNICALL Java_com_hydraaddons_nativebridge_NativeUi_renderOpenGlNative(
	JNIEnv* env, jobject, jint width, jint height, jfloat mouseX, jfloat mouseY, jstring text, jfloat alpha
) {
	return renderSafely(env, [&]() -> std::string {
		auto alertText = toStdString(env, text);
		if (env->ExceptionCheck()) return {};
		return hydra::renderOpenGlFrame(width, height, mouseX, mouseY, {std::move(alertText), alpha});
	});
}

JNIEXPORT void JNICALL Java_com_hydraaddons_nativebridge_NativeUi_shutdownNative(JNIEnv* env, jobject) {
	runSafely(env, "java/lang/IllegalStateException", [] { hydra::shutdownRenderer(); });
}

JNIEXPORT void JNICALL Java_com_hydraaddons_nativebridge_NativeUi_setPanelNative(JNIEnv* env, jobject, jstring json) {
	runSafely(env, "java/lang/IllegalArgumentException", [&] {
		auto payload = toStdString(env, json);
		if (env->ExceptionCheck()) return;
		hydra::setPanelData(payload);
	});
}

JNIEXPORT void JNICALL Java_com_hydraaddons_nativebridge_NativeUi_setSchema(JNIEnv* env, jobject, jstring json) {
	runSafely(env, "java/lang/IllegalArgumentException", [&] {
		auto payload = toStdString(env, json);
		if (env->ExceptionCheck()) return;
		hydra::setSchema(payload);
	});
}

JNIEXPORT jstring JNICALL Java_com_hydraaddons_nativebridge_NativeUi_renderNative(
	JNIEnv* env, jobject, jlong image, jint width, jint height, jint format, jfloat mouseX, jfloat mouseY, jobject waitBuffer, jstring text, jfloat alpha
) {
	if (!env || !waitBuffer) return nullptr;
	void* rawWait = env->GetDirectBufferAddress(waitBuffer);
	const jlong capacity = env->GetDirectBufferCapacity(waitBuffer);
	if (env->ExceptionCheck() || !rawWait || capacity < 1) return nullptr;
	jlong initialWait = 0;
	std::memcpy(&initialWait, rawWait, sizeof(initialWait));
	if (!initialWait) return nullptr;
	return renderSafely(env, [&]() -> std::string {
		auto alertText = toStdString(env, text);
		if (env->ExceptionCheck()) return {};
		WaitSignalPublisher wait{rawWait, initialWait};
		return hydra::renderFrame(image, width, height, format, mouseX, mouseY, wait.signal, {std::move(alertText), alpha});
	});
}

JNIEXPORT void JNICALL Java_com_hydraaddons_nativebridge_NativeUi_setOpenNative(JNIEnv* env, jobject, jboolean open) {
	runSafely(env, "java/lang/IllegalStateException", [&] { hydra::setOpen(open == JNI_TRUE); });
}

JNIEXPORT void JNICALL Java_com_hydraaddons_nativebridge_NativeUi_cancelInputNative(JNIEnv* env, jobject) {
	runSafely(env, "java/lang/IllegalStateException", [] { hydra::cancelInput(); });
}

JNIEXPORT void JNICALL Java_com_hydraaddons_nativebridge_NativeUi_onMouseButtonNative(
	JNIEnv* env, jobject, jint button, jboolean pressed, jfloat relativeX, jfloat relativeY
) {
	runSafely(env, "java/lang/IllegalStateException", [&] {
		hydra::onMouseButton(button, pressed == JNI_TRUE, relativeX, relativeY);
	});
}

JNIEXPORT void JNICALL Java_com_hydraaddons_nativebridge_NativeUi_onScrollNative(JNIEnv* env, jobject, jfloat delta) {
	runSafely(env, "java/lang/IllegalStateException", [&] { hydra::onScroll(delta); });
}

JNIEXPORT void JNICALL Java_com_hydraaddons_nativebridge_NativeUi_onKeyNative(JNIEnv* env, jobject, jint key, jint action) {
	runSafely(env, "java/lang/IllegalStateException", [&] { hydra::onKey(key, action); });
}

JNIEXPORT void JNICALL Java_com_hydraaddons_nativebridge_NativeUi_onCharNative(JNIEnv* env, jobject, jint codePoint) {
	runSafely(env, "java/lang/IllegalStateException", [&] { hydra::onChar(codePoint); });
}

JNIEXPORT void JNICALL Java_com_hydraaddons_nativebridge_NativeUi_invalidateSwapchainNative(JNIEnv* env, jobject) {
	runSafely(env, "java/lang/IllegalStateException", [] { hydra::invalidateSwapchain(); });
}

}
