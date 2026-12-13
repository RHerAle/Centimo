#include <jni.h>
#include <android/log.h>
#include <llama.h>
#include <ggml-backend.h>
#include <ggml-cpu.h>
#if defined(__aarch64__) && defined(__linux__)
#include <sys/auxv.h>
#include <asm/hwcap.h>
#ifndef HWCAP2_I8MM
#define HWCAP2_I8MM (1UL << 13)
#endif
#endif

#include <algorithm>
#include <atomic>
#include <chrono>
#include <cmath>
#include <cstdio>
#include <cstring>
#include <exception>
#include <mutex>
#include <string>
#include <vector>

#define LOG_TAG "CentimoLlama"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace {

std::once_flag g_backend_once;

struct CentimoLlamaHandle {
    llama_model * model = nullptr;
    llama_context * ctx = nullptr;
    const llama_vocab * vocab = nullptr;
    int32_t n_ctx = 3072;
    int32_t n_threads = 4;

    // Zero-Prefill KV-Cache / Recurrent-State Prefix Retention:
    // Mantiene el prefijo del system prompt ya prefillado en pos [0, cached_sys_tokens.size()).
    std::string cached_sys_key;
    std::vector<llama_token> cached_sys_tokens;
    std::vector<uint8_t> cached_sys_state;
    bool is_hybrid_or_recurrent = false;

    std::atomic<bool> cancel_flag{false};
};

static double now_ms() {
    using namespace std::chrono;
    return duration<double, std::milli>(steady_clock::now().time_since_epoch()).count();
}

static std::vector<llama_token> tokenize_text(
    const llama_vocab * vocab,
    const std::string & text,
    bool add_special,
    bool parse_special
) {
    int32_t cap = static_cast<int32_t>(text.size()) + 16;
    std::vector<llama_token> out(cap);
    int32_t n = llama_tokenize(vocab, text.c_str(), static_cast<int32_t>(text.size()),
                               out.data(), cap, add_special, parse_special);
    if (n < 0) {
        cap = -n + 4;
        out.resize(cap);
        n = llama_tokenize(vocab, text.c_str(), static_cast<int32_t>(text.size()),
                           out.data(), cap, add_special, parse_special);
    }
    if (n < 0) return {};
    out.resize(n);
    return out;
}

static std::string token_to_string(const llama_vocab * vocab, llama_token tok) {
    char buf[256];
    int32_t n = llama_token_to_piece(vocab, tok, buf, sizeof(buf), 0, false);
    if (n < 0) {
        std::string big(static_cast<size_t>(-n), '\0');
        n = llama_token_to_piece(vocab, tok, &big[0], static_cast<int32_t>(big.size()), 0, false);
        return n > 0 ? big.substr(0, static_cast<size_t>(n)) : "";
    }
    return n > 0 ? std::string(buf, static_cast<size_t>(n)) : "";
}

static llama_token greedy_argmax(const float * logits, int32_t n_vocab) {
    int32_t best = 0;
    float best_v = logits[0];
    for (int32_t i = 1; i < n_vocab; ++i) {
        if (logits[i] > best_v) {
            best_v = logits[i];
            best = i;
        }
    }
    return static_cast<llama_token>(best);
}

static void batch_clear(llama_batch & b) {
    b.n_tokens = 0;
}

static void batch_add(llama_batch & b, llama_token id, llama_pos pos, bool logits) {
    const int32_t idx = b.n_tokens;
    b.token[idx] = id;
    b.pos[idx] = pos;
    b.n_seq_id[idx] = 1;
    b.seq_id[idx][0] = 0;
    b.logits[idx] = logits ? 1 : 0;
    b.n_tokens++;
}

static bool decode_chunked(
    llama_context * ctx,
    const std::vector<llama_token> & tokens,
    int32_t start_pos,
    int32_t chunk_size,
    bool need_last_logit,
    std::atomic<bool> & cancel_flag
) {
    const int32_t total = static_cast<int32_t>(tokens.size());
    if (total == 0) return true;
    llama_batch batch = llama_batch_init(chunk_size, 0, 1);
    int32_t offset = 0;
    bool ok = true;
    while (offset < total) {
        if (cancel_flag.load(std::memory_order_relaxed)) {
            ok = false;
            break;
        }
        const int32_t take = std::min(chunk_size, total - offset);
        batch_clear(batch);
        for (int32_t i = 0; i < take; ++i) {
            const bool is_very_last = (offset + i == total - 1);
            batch_add(batch, tokens[offset + i], start_pos + offset + i, need_last_logit && is_very_last);
        }
        if (llama_decode(ctx, batch) != 0) {
            ok = false;
            break;
        }
        offset += take;
    }
    llama_batch_free(batch);
    return ok;
}

/**
 * Construye prefijo de sistema y sufijo de usuario respetando la plantilla del modelo
 * (Qwen / ChatML o Gemma) de forma que el prefijo sea 100 % reutilizable entre tickets.
 */
static std::pair<std::string, std::string> build_split_prompt(
    const llama_model * model,
    const std::string & system_prompt,
    const std::string & user_prompt
) {
    const char * tmpl = llama_model_chat_template(model, nullptr);
    std::string tmpl_str = tmpl ? std::string(tmpl) : "";

    // ChatML (Qwen 2.5 / Qwen 3 / Qwen 3.5): suprime <think> solo si el modelo lo soporta
    if (tmpl_str.find("<|im_start|>") != std::string::npos) {
        std::string prefix = "<|im_start|>system\n" + system_prompt + "<|im_end|>\n";
        std::string think_skip = (tmpl_str.find("<think>") != std::string::npos) ? "<think>\n\n</think>\n" : "";
        std::string suffix = "<|im_start|>user\n" + user_prompt + "<|im_end|>\n<|im_start|>assistant\n" + think_skip;
        return {prefix, suffix};
    }
    // Gemma 4 (<|turn> / <turn|>)
    if (tmpl_str.find("<|turn>") != std::string::npos) {
        std::string prefix = "<|turn>system\n" + system_prompt + "<turn|>\n";
        std::string thought_skip = (tmpl_str.find("<|thought>") != std::string::npos) ? "<|thought>\n<thought|>" : "";
        std::string suffix = "<|turn>user\n" + user_prompt + "<turn|>\n<|turn>model\n" + thought_skip;
        return {prefix, suffix};
    }
    // Gemma 2 / Gemma 3 (<start_of_turn>)
    if (tmpl_str.find("<start_of_turn>") != std::string::npos) {
        std::string prefix = "<start_of_turn>user\n" + system_prompt + "\n\n";
        std::string suffix = user_prompt + "<end_of_turn>\n<start_of_turn>model\n";
        return {prefix, suffix};
    }

    // Fallback estándar vía llama_chat_apply_template
    std::string prefix = "System: " + system_prompt + "\n\n";
    std::string suffix = "User:\n" + user_prompt + "\n\nAssistant:\n";
    return {prefix, suffix};
}

/**
 * Prompt-Lookup Self-Speculative Decoding (N-gram = 3, hasta 4 tokens borrador):
 * busca coincidencias recientes en el historial (OCR + salida previa) para proponer
 * hasta 4 tokens y verificarlos en una sola lectura de memoria (0 % pérdida de precisión).
 */
static std::vector<llama_token> find_ngram_draft(
    const std::vector<llama_token> & history,
    int32_t max_draft
) {
    constexpr int32_t N = 3;
    const int32_t len = static_cast<int32_t>(history.size());
    if (len < N + 2) return {};
    const llama_token t0 = history[len - 3];
    const llama_token t1 = history[len - 2];
    const llama_token t2 = history[len - 1];

    // Buscar hacia atrás la aparición más reciente del 3-grama
    for (int32_t i = len - 4; i >= 0; --i) {
        if (history[i] == t0 && history[i + 1] == t1 && history[i + 2] == t2) {
            std::vector<llama_token> draft;
            const int32_t start = i + N;
            const int32_t limit = std::min(start + max_draft, len - N);
            for (int32_t k = start; k < limit; ++k) {
                draft.push_back(history[k]);
            }
            if (!draft.empty()) return draft;
        }
    }
    return {};
}

static std::string json_escape(const std::string & s) {
    std::string out;
    out.reserve(s.size() + 16);
    for (unsigned char c : s) {
        switch (c) {
            case '"': out += "\\\""; break;
            case '\\': out += "\\\\"; break;
            case '\n': out += "\\n"; break;
            case '\r': out += "\\r"; break;
            case '\t': out += "\\t"; break;
            default:
                if (c < 0x20) {
                    char buf[8];
                    std::snprintf(buf, sizeof(buf), "\\u%04x", c);
                    out += buf;
                } else {
                    out.push_back(static_cast<char>(c));
                }
        }
    }
    return out;
}

} // namespace

extern "C" {

JNIEXPORT jstring JNICALL
Java_com_rherale_centimo_ai_LlamaCppNative_nativeGetCpuFeatures(JNIEnv * env, jclass) {
    std::string feat;
    if (ggml_cpu_has_neon()) feat += "NEON ";
    if (ggml_cpu_has_fp16_va()) feat += "FP16 ";
    if (ggml_cpu_has_dotprod()) feat += "DOTPROD ";
    bool has_i8mm = ggml_cpu_has_matmul_int8() != 0;
#if defined(__aarch64__) && defined(__linux__)
    if ((getauxval(AT_HWCAP2) & HWCAP2_I8MM) != 0) {
        has_i8mm = true;
    }
#endif
    if (has_i8mm) feat += "I8MM ";
#ifdef GGML_USE_CPU_KLEIDIAI
    feat += "KleidiAI ";
#endif
#ifdef GGML_USE_CPU_REPACK
    feat += "Repack ";
#endif
#ifdef GGML_USE_VULKAN
    feat += "Vulkan ";
#endif
    if (!feat.empty() && feat.back() == ' ') feat.pop_back();
    return env->NewStringUTF(feat.c_str());
}

JNIEXPORT jstring JNICALL
Java_com_rherale_centimo_ai_LlamaCppNative_nativeGetGpuBackendInfo(JNIEnv * env, jclass) {
    try {
        std::call_once(g_backend_once, []() {
            llama_backend_init();
        });
        const size_t n = ggml_backend_dev_count();
        for (size_t i = 0; i < n; ++i) {
            ggml_backend_dev_t dev = ggml_backend_dev_get(i);
            if (!dev) continue;
            const auto type = ggml_backend_dev_type(dev);
            if (type == GGML_BACKEND_DEVICE_TYPE_GPU || type == GGML_BACKEND_DEVICE_TYPE_IGPU) {
                const char * desc = ggml_backend_dev_description(dev);
                const char * name = ggml_backend_dev_name(dev);
                std::string label = desc && desc[0] ? std::string(desc) : (name ? std::string(name) : "Vulkan GPU");
                return env->NewStringUTF(label.c_str());
            }
        }
    } catch (const std::exception & e) {
        LOGE("Excepción detectando GPU Vulkan: %s", e.what());
    } catch (...) {
        LOGE("Excepción desconocida detectando GPU Vulkan");
    }
    return env->NewStringUTF("");
}

JNIEXPORT jlong JNICALL
Java_com_rherale_centimo_ai_LlamaCppNative_nativeLoadModel(
    JNIEnv * env,
    jclass,
    jstring jModelPath,
    jint nCtx,
    jint nThreads,
    jint nGpuLayers
) {
    try {
        std::call_once(g_backend_once, []() {
            llama_backend_init();
        });

        const char * path_c = env->GetStringUTFChars(jModelPath, nullptr);
        std::string model_path(path_c ? path_c : "");
        env->ReleaseStringUTFChars(jModelPath, path_c);

        const int32_t gpu_layers = std::max<int32_t>(0, nGpuLayers);
        llama_model_params mparams = llama_model_default_params();
        mparams.n_gpu_layers = gpu_layers;

        llama_model * model = llama_model_load_from_file(model_path.c_str(), mparams);
        if (!model) {
            LOGE("No se pudo cargar modelo GGUF: %s", model_path.c_str());
            return 0;
        }

        llama_context_params cparams = llama_context_default_params();
        cparams.n_ctx = std::max<int32_t>(1024, nCtx);
        cparams.n_threads = std::max<int32_t>(1, nThreads);
        cparams.n_threads_batch = std::max<int32_t>(1, nThreads);
        if (gpu_layers > 0) {
            // Perfil estable para Vulkan móvil (Mali/Immortalis/Adreno):
            // lotes cortos (n_ubatch=64) para no disparar el watchdog TDR (VK_ERROR_DEVICE_LOST)
            // y KV-cache F16 estándar sin shaders Flash-Attention experimentales en móvil.
            cparams.n_batch = 128;
            cparams.n_ubatch = 64;
            cparams.flash_attn_type = LLAMA_FLASH_ATTN_TYPE_DISABLED;
            cparams.type_k = GGML_TYPE_F16;
            cparams.type_v = GGML_TYPE_F16;
        } else {
            cparams.n_batch = 512;
            cparams.n_ubatch = 256;
            cparams.flash_attn_type = LLAMA_FLASH_ATTN_TYPE_ENABLED;
            cparams.type_k = GGML_TYPE_Q8_0;
            cparams.type_v = GGML_TYPE_Q8_0;
        }

        llama_context * ctx = llama_init_from_model(model, cparams);
        if (!ctx) {
            cparams.type_k = GGML_TYPE_F16;
            cparams.type_v = GGML_TYPE_F16;
            cparams.flash_attn_type = LLAMA_FLASH_ATTN_TYPE_DISABLED;
            ctx = llama_init_from_model(model, cparams);
        }
        if (!ctx) {
            LOGE("No se pudo inicializar contexto llama.cpp");
            llama_model_free(model);
            return 0;
        }

        auto * h = new CentimoLlamaHandle();
        h->model = model;
        h->ctx = ctx;
        h->vocab = llama_model_get_vocab(model);
        h->n_ctx = cparams.n_ctx;
        h->n_threads = cparams.n_threads;
        h->is_hybrid_or_recurrent = llama_model_is_hybrid(model) || llama_model_is_recurrent(model);
        LOGI("Modelo GGUF cargado con éxito (ctx=%d, threads=%d, gpu_layers=%d, hybrid=%d)",
             h->n_ctx, h->n_threads, gpu_layers, h->is_hybrid_or_recurrent ? 1 : 0);
        return reinterpret_cast<jlong>(h);
    } catch (const std::exception & e) {
        LOGE("Excepción C++ cargando GGUF: %s", e.what());
        return 0;
    } catch (...) {
        LOGE("Excepción C++ desconocida cargando GGUF");
        return 0;
    }
}

JNIEXPORT void JNICALL
Java_com_rherale_centimo_ai_LlamaCppNative_nativeCancel(JNIEnv *, jclass, jlong handlePtr) {
    auto * h = reinterpret_cast<CentimoLlamaHandle *>(handlePtr);
    if (h) {
        h->cancel_flag.store(true, std::memory_order_relaxed);
    }
}

JNIEXPORT void JNICALL
Java_com_rherale_centimo_ai_LlamaCppNative_nativeFree(JNIEnv *, jclass, jlong handlePtr) {
    auto * h = reinterpret_cast<CentimoLlamaHandle *>(handlePtr);
    if (!h) return;
    try {
        h->cancel_flag.store(true, std::memory_order_relaxed);
        if (h->ctx) llama_free(h->ctx);
        if (h->model) llama_model_free(h->model);
    } catch (const std::exception & e) {
        LOGE("Excepción liberando contexto llama.cpp: %s", e.what());
    } catch (...) {
        LOGE("Excepción desconocida liberando contexto llama.cpp");
    }
    delete h;
}

JNIEXPORT jstring JNICALL
Java_com_rherale_centimo_ai_LlamaCppNative_nativeGenerate(
    JNIEnv * env,
    jclass,
    jlong handlePtr,
    jstring jSystemPrompt,
    jstring jUserPrompt,
    jint maxTokens,
    jboolean useSpeculativeLookup
) {
    auto * h = reinterpret_cast<CentimoLlamaHandle *>(handlePtr);
    if (!h || !h->ctx || !h->model || !h->vocab) {
        return env->NewStringUTF("{\"error\":\"Motor llama.cpp no inicializado\"}");
    }

    h->cancel_flag.store(false, std::memory_order_relaxed);

    const char * sys_c = env->GetStringUTFChars(jSystemPrompt, nullptr);
    const char * usr_c = env->GetStringUTFChars(jUserPrompt, nullptr);
    std::string system_prompt(sys_c ? sys_c : "");
    std::string user_prompt(usr_c ? usr_c : "");
    env->ReleaseStringUTFChars(jSystemPrompt, sys_c);
    env->ReleaseStringUTFChars(jUserPrompt, usr_c);

    try {
    const double t_start = now_ms();
    auto [prefix_text, suffix_text] = build_split_prompt(h->model, system_prompt, user_prompt);

    llama_memory_t mem = llama_get_memory(h->ctx);
    bool kv_reused = false;
    int32_t prefill_tokens_run = 0;

    // 1) Prefijo del sistema: reutilizar KV-cache (o snapshot recurrente en modelos híbridos)
    if (h->cached_sys_key == prefix_text && !h->cached_sys_tokens.empty()) {
        if (h->is_hybrid_or_recurrent) {
            if (!h->cached_sys_state.empty()) {
                llama_memory_clear(mem, true);
                if (llama_state_seq_set_data(h->ctx, h->cached_sys_state.data(), h->cached_sys_state.size(), 0) > 0) {
                    kv_reused = true;
                }
            }
        } else {
            if (llama_memory_seq_rm(mem, 0, static_cast<llama_pos>(h->cached_sys_tokens.size()), -1)) {
                kv_reused = true;
            }
        }
    }

    if (!kv_reused) {
        llama_memory_clear(mem, true);
        h->cached_sys_state.clear();
        h->cached_sys_tokens = tokenize_text(h->vocab, prefix_text, true, true);
        if (!decode_chunked(h->ctx, h->cached_sys_tokens, 0, 64, false, h->cancel_flag)) {
            h->cached_sys_key.clear();
            h->cached_sys_tokens.clear();
            return env->NewStringUTF("{\"error\":\"Prefill del sistema cancelado o fallido\"}");
        }
        h->cached_sys_key = prefix_text;
        prefill_tokens_run += static_cast<int32_t>(h->cached_sys_tokens.size());

        // En modelos híbridos (p. ej. Qwen 3.5 Gated DeltaNet), guardar snapshot de estado del prefijo (<= 64 MB)
        if (h->is_hybrid_or_recurrent) {
            const size_t st_size = llama_state_seq_get_size(h->ctx, 0);
            if (st_size > 0 && st_size <= 64u * 1024u * 1024u) {
                h->cached_sys_state.resize(st_size);
                if (llama_state_seq_get_data(h->ctx, h->cached_sys_state.data(), st_size, 0) == 0) {
                    h->cached_sys_state.clear();
                }
            }
        }
    }

    // 2) Prefill solo del sufijo del ticket actual
    std::vector<llama_token> suffix_tokens = tokenize_text(h->vocab, suffix_text, false, true);
    const int32_t sys_len = static_cast<int32_t>(h->cached_sys_tokens.size());
    if (sys_len + static_cast<int32_t>(suffix_tokens.size()) + 16 >= h->n_ctx) {
        return env->NewStringUTF("{\"error\":\"Ticket demasiado largo para la ventana de contexto\"}");
    }

    if (!decode_chunked(h->ctx, suffix_tokens, sys_len, 64, true, h->cancel_flag)) {
        return env->NewStringUTF("{\"error\":\"Prefill del ticket cancelado o fallido\"}");
    }
    prefill_tokens_run += static_cast<int32_t>(suffix_tokens.size());

    const int32_t n_vocab = llama_vocab_n_tokens(h->vocab);
    int32_t cur_pos = sys_len + static_cast<int32_t>(suffix_tokens.size());

    // Primer token generado tras el prefill
    const float * first_logits = llama_get_logits_ith(h->ctx, -1);
    if (!first_logits) {
        return env->NewStringUTF("{\"error\":\"Sin logits tras prefill\"}");
    }
    llama_token next_tok = greedy_argmax(first_logits, n_vocab);
    const double t_first_tok = now_ms();

    std::vector<llama_token> history;
    history.reserve(suffix_tokens.size() + static_cast<size_t>(maxTokens) + 16);
    history.insert(history.end(), suffix_tokens.begin(), suffix_tokens.end());

    std::string generated;
    generated.reserve(1024);

    int32_t decoded_count = 0;
    int32_t spec_accepted = 0;
    const int32_t max_pos = h->n_ctx - 8;
    const int32_t k_max_draft = 4;

    llama_batch step_batch = llama_batch_init(k_max_draft + 2, 0, 1);

    auto emit_token = [&](llama_token tok) -> bool {
        if (llama_vocab_is_eog(h->vocab, tok)) return false;
        generated += token_to_string(h->vocab, tok);
        history.push_back(tok);
        decoded_count++;
        return decoded_count < maxTokens;
    };

    const bool can_speculate = (useSpeculativeLookup == JNI_TRUE) && !h->is_hybrid_or_recurrent;
    if (emit_token(next_tok)) {
        while (decoded_count < maxTokens && cur_pos + k_max_draft + 2 < max_pos) {
            if (h->cancel_flag.load(std::memory_order_relaxed)) break;

            std::vector<llama_token> draft;
            if (can_speculate) {
                draft = find_ngram_draft(history, k_max_draft);
            }

            if (!draft.empty()) {
                // Evaluar [next_tok, draft[0], ..., draft[k-1]] en UNA sola pasada paralela
                batch_clear(step_batch);
                batch_add(step_batch, next_tok, cur_pos, true);
                for (size_t d = 0; d < draft.size(); ++d) {
                    batch_add(step_batch, draft[d], cur_pos + 1 + static_cast<int32_t>(d), true);
                }
                if (llama_decode(h->ctx, step_batch) != 0) break;

                int32_t accepted = 0;
                bool keep_going = true;
                llama_token correction = 0;
                for (size_t d = 0; d < draft.size(); ++d) {
                    const float * l = llama_get_logits_ith(h->ctx, static_cast<int32_t>(d));
                    llama_token verified = greedy_argmax(l, n_vocab);
                    if (verified == draft[d]) {
                        accepted++;
                        spec_accepted++;
                        if (!emit_token(verified)) {
                            keep_going = false;
                            break;
                        }
                    } else {
                        correction = verified;
                        break;
                    }
                }

                if (!keep_going) {
                    cur_pos += 1 + accepted;
                    break;
                }

                if (accepted == static_cast<int32_t>(draft.size())) {
                    // Todos los borradores aceptados: tomar también el token bonus del último logit
                    const float * bonus_l = llama_get_logits_ith(h->ctx, static_cast<int32_t>(draft.size()));
                    llama_token bonus = greedy_argmax(bonus_l, n_vocab);
                    cur_pos += 1 + accepted;
                    if (!emit_token(bonus)) break;
                    next_tok = bonus;
                } else {
                    // Descartar de la KV-cache únicamente los tokens borrador rechazados
                    const int32_t keep_until = cur_pos + 1 + accepted;
                    llama_memory_seq_rm(mem, 0, keep_until, -1);
                    cur_pos = keep_until;
                    if (!emit_token(correction)) break;
                    next_tok = correction;
                }
            } else {
                // Paso greedy estándar de 1 token
                batch_clear(step_batch);
                batch_add(step_batch, next_tok, cur_pos, true);
                if (llama_decode(h->ctx, step_batch) != 0) break;
                cur_pos++;

                const float * logits = llama_get_logits_ith(h->ctx, 0);
                next_tok = greedy_argmax(logits, n_vocab);
                if (!emit_token(next_tok)) break;
            }
        }
    }

    llama_batch_free(step_batch);
    const double t_end = now_ms();

    const double ttft_sec = std::max(0.001, (t_first_tok - t_start) / 1000.0);
    const double decode_sec = std::max(0.001, (t_end - t_first_tok) / 1000.0);
    const double prefill_tps = prefill_tokens_run > 0 ? (prefill_tokens_run / ttft_sec) : 0.0;
    const double decode_tps = decoded_count > 1 ? ((decoded_count - 1) / decode_sec) : (decoded_count / decode_sec);
    const long wall_ms = static_cast<long>(std::max(1.0, t_end - t_start));

    char metrics_suffix[320];
    std::snprintf(
        metrics_suffix,
        sizeof(metrics_suffix),
        "\",\"ttftSec\":%.3f,\"prefillTokens\":%d,\"decodeTokens\":%d,"
        "\"prefillTokPerSec\":%.2f,\"decodeTokPerSec\":%.2f,\"specAccepted\":%d,"
        "\"kvReused\":%s,\"wallMs\":%ld}",
        ttft_sec,
        prefill_tokens_run,
        decoded_count,
        prefill_tps,
        decode_tps,
        spec_accepted,
        kv_reused ? "true" : "false",
        wall_ms
    );
    std::string out_json;
    std::string escaped = json_escape(generated);
    out_json.reserve(escaped.size() + sizeof(metrics_suffix) + 16);
    out_json += "{\"text\":\"";
    out_json += escaped;
    out_json += metrics_suffix;
    return env->NewStringUTF(out_json.c_str());
    } catch (const std::exception & e) {
        LOGE("Excepción C++ durante inferencia llama.cpp: %s", e.what());
        std::string err = "{\"error\":\"" + json_escape(e.what()) + "\"}";
        return env->NewStringUTF(err.c_str());
    } catch (...) {
        LOGE("Excepción C++ desconocida durante inferencia llama.cpp");
        return env->NewStringUTF("{\"error\":\"Error nativo desconocido en llama.cpp\"}");
    }
}

} // extern "C"
