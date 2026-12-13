#include <jni.h>
#include <algorithm>
#include <cmath>
#include <cstdint>
#include <vector>

extern "C" {

/**
 * Conversión acelerada en C++ (-O3 ARM64 NEON) de píxeles ARGB_8888 a tensor BGR NCHW float32
 * normalizado para PaddleOCR DBNet / SVTR.
 */
JNIEXPORT void JNICALL
Java_com_rherale_centimo_ai_PaddleOcrNative_nativePixelsToBgrNchw(
    JNIEnv * env,
    jclass,
    jintArray jPixels,
    jint width,
    jint height,
    jfloat meanB,
    jfloat meanG,
    jfloat meanR,
    jfloat invStdB,
    jfloat invStdG,
    jfloat invStdR,
    jfloatArray jOut
) {
    const int32_t plane = width * height;
    if (plane <= 0) return;

    jint * px = static_cast<jint *>(env->GetPrimitiveArrayCritical(jPixels, nullptr));
    jfloat * out = static_cast<jfloat *>(env->GetPrimitiveArrayCritical(jOut, nullptr));
    if (px && out) {
        jfloat * outB = out;
        jfloat * outG = out + plane;
        jfloat * outR = out + 2 * plane;
        constexpr float inv255 = 1.0f / 255.0f;
        for (int32_t i = 0; i < plane; ++i) {
            const uint32_t p = static_cast<uint32_t>(px[i]);
            const float r = static_cast<float>((p >> 16) & 0xFFu) * inv255;
            const float g = static_cast<float>((p >> 8) & 0xFFu) * inv255;
            const float b = static_cast<float>(p & 0xFFu) * inv255;
            outB[i] = (b - meanB) * invStdB;
            outG[i] = (g - meanG) * invStdG;
            outR[i] = (r - meanR) * invStdR;
        }
    }
    if (out) env->ReleasePrimitiveArrayCritical(jOut, out, 0);
    if (px) env->ReleasePrimitiveArrayCritical(jPixels, px, JNI_ABORT);
}

/**
 * Extractor nativo C++ (-O3) de cajas DBNet mediante BFS 4-vecinos + expansión unclip.
 * Devuelve un array plano [left, top, right, bottom, score, ...] de 5 floats por caja.
 */
JNIEXPORT jfloatArray JNICALL
Java_com_rherale_centimo_ai_PaddleOcrNative_nativeExtractDbBoxes(
    JNIEnv * env,
    jclass,
    jfloatArray jProbMap,
    jint mapW,
    jint mapH,
    jint origW,
    jint origH,
    jfloat binThresh,
    jfloat boxThresh,
    jfloat unclipRatio
) {
    const int32_t total = mapW * mapH;
    if (mapW <= 0 || mapH <= 0 || total <= 0) {
        return env->NewFloatArray(0);
    }

    std::vector<float> prob(static_cast<size_t>(total));
    env->GetFloatArrayRegion(jProbMap, 0, total, prob.data());

    std::vector<uint8_t> visited(static_cast<size_t>(total), 0);
    std::vector<int32_t> queue(static_cast<size_t>(total));
    std::vector<float> out;
    out.reserve(512);

    const float scaleX = static_cast<float>(origW) / static_cast<float>(mapW);
    const float scaleY = static_cast<float>(origH) / static_cast<float>(mapH);

    for (int32_t y = 0; y < mapH; ++y) {
        const int32_t rowOff = y * mapW;
        for (int32_t x = 0; x < mapW; ++x) {
            const int32_t startIdx = rowOff + x;
            if (visited[startIdx] || prob[startIdx] < binThresh) continue;

            int32_t head = 0;
            int32_t tail = 0;
            queue[tail++] = startIdx;
            visited[startIdx] = 1;

            int32_t minX = x, maxX = x, minY = y, maxY = y;
            int32_t count = 0;
            float scoreSum = 0.0f;

            while (head < tail) {
                const int32_t idx = queue[head++];
                const int32_t cy = idx / mapW;
                const int32_t cx = idx - cy * mapW;
                count++;
                scoreSum += prob[idx];
                if (cx < minX) minX = cx;
                if (cx > maxX) maxX = cx;
                if (cy < minY) minY = cy;
                if (cy > maxY) maxY = cy;

                if (cx > 0) {
                    const int32_t n = idx - 1;
                    if (!visited[n] && prob[n] >= binThresh) { visited[n] = 1; queue[tail++] = n; }
                }
                if (cx + 1 < mapW) {
                    const int32_t n = idx + 1;
                    if (!visited[n] && prob[n] >= binThresh) { visited[n] = 1; queue[tail++] = n; }
                }
                if (cy > 0) {
                    const int32_t n = idx - mapW;
                    if (!visited[n] && prob[n] >= binThresh) { visited[n] = 1; queue[tail++] = n; }
                }
                if (cy + 1 < mapH) {
                    const int32_t n = idx + mapW;
                    if (!visited[n] && prob[n] >= binThresh) { visited[n] = 1; queue[tail++] = n; }
                }
            }

            const int32_t boxW = maxX - minX + 1;
            const int32_t boxH = maxY - minY + 1;
            if (count < 8 || boxW < 4 || boxH < 3) continue;
            const float meanScore = scoreSum / static_cast<float>(count);
            if (meanScore < boxThresh) continue;

            const float area = static_cast<float>(boxW * boxH);
            const float perimeter = 2.0f * static_cast<float>(boxW + boxH);
            const float maxExp = std::max(boxH * 0.75f, 4.0f);
            const float expand = std::clamp(area * unclipRatio / perimeter, 1.0f, maxExp);
            const float expandX = expand * 1.15f;
            const float expandY = expand * 0.85f;

            const int32_t oLeft = std::clamp(static_cast<int32_t>(std::lround((minX - expandX) * scaleX)), 0, origW - 1);
            const int32_t oTop = std::clamp(static_cast<int32_t>(std::lround((minY - expandY) * scaleY)), 0, origH - 1);
            const int32_t oRight = std::clamp(static_cast<int32_t>(std::lround((maxX + 1 + expandX) * scaleX)), oLeft + 1, origW);
            const int32_t oBottom = std::clamp(static_cast<int32_t>(std::lround((maxY + 1 + expandY) * scaleY)), oTop + 1, origH);

            if (oRight - oLeft >= 6 && oBottom - oTop >= 6) {
                out.push_back(static_cast<float>(oLeft));
                out.push_back(static_cast<float>(oTop));
                out.push_back(static_cast<float>(oRight));
                out.push_back(static_cast<float>(oBottom));
                out.push_back(meanScore);
            }
        }
    }

    jfloatArray res = env->NewFloatArray(static_cast<jsize>(out.size()));
    if (res && !out.empty()) {
        env->SetFloatArrayRegion(res, 0, static_cast<jsize>(out.size()), out.data());
    }
    return res;
}

} // extern "C"
