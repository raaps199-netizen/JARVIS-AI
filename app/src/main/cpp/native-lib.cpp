#include <jni.h>
#include <android/log.h>
#include <algorithm>
#include <cstdint>
#include <mutex>
#include <string>
#include <thread>
#include <vector>
#include "llama.h"

#define LOG_TAG "JarvisLocalAI"
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace {
std::mutex g_mutex;
llama_model * g_model = nullptr;
bool g_backend_initialized = false;

jstring toJavaString(JNIEnv * env, const std::string & value) {
    return env->NewStringUTF(value.c_str());
}

std::string fromJavaString(JNIEnv * env, jstring value) {
    if (value == nullptr) return {};
    const char * chars = env->GetStringUTFChars(value, nullptr);
    if (chars == nullptr) return {};
    std::string result(chars);
    env->ReleaseStringUTFChars(value, chars);
    return result;
}
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_daffa_jarvis_LocalLlmEngine_nativeLoadModel(
        JNIEnv * env, jobject, jstring model_path, jint) {
    std::lock_guard<std::mutex> lock(g_mutex);
    const std::string path = fromJavaString(env, model_path);
    if (path.empty()) return toJavaString(env, "Path model kosong.");

    if (!g_backend_initialized) {
        llama_backend_init();
        g_backend_initialized = true;
    }

    if (g_model != nullptr) {
        llama_model_free(g_model);
        g_model = nullptr;
    }

    llama_model_params model_params = llama_model_default_params();
    model_params.n_gpu_layers = 0;
    model_params.use_mmap = true;
    model_params.use_mlock = false;
    g_model = llama_model_load_from_file(path.c_str(), model_params);

    if (g_model == nullptr) {
        LOGE("Unable to load model at %s", path.c_str());
        return toJavaString(env, "llama.cpp gagal membaca file GGUF. Pastikan unduhan model utuh.");
    }
    return toJavaString(env, "");
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_daffa_jarvis_LocalLlmEngine_nativeGenerate(
        JNIEnv * env, jobject, jstring prompt_value, jint max_tokens) {
    std::lock_guard<std::mutex> lock(g_mutex);
    if (g_model == nullptr) return toJavaString(env, "Model belum dimuat.");

    const std::string prompt = fromJavaString(env, prompt_value);
    if (prompt.empty()) return toJavaString(env, "Prompt kosong.");

    const llama_vocab * vocab = llama_model_get_vocab(g_model);
    const int32_t required = llama_tokenize(
            vocab, prompt.c_str(), static_cast<int32_t>(prompt.size()),
            nullptr, 0, true, true);
    const int32_t token_capacity = required < 0 ? -required : required;
    if (token_capacity <= 0) return toJavaString(env, "Gagal membaca token prompt.");
    if (token_capacity > 900) {
        return toJavaString(env, "Prompt terlalu panjang untuk mode hemat. Mulai chat baru atau kirim pesan lebih singkat.");
    }

    std::vector<llama_token> prompt_tokens(static_cast<size_t>(token_capacity));
    const int32_t prompt_count = llama_tokenize(
            vocab, prompt.c_str(), static_cast<int32_t>(prompt.size()),
            prompt_tokens.data(), token_capacity, true, true);
    if (prompt_count < 0) return toJavaString(env, "Tokenisasi prompt gagal.");
    prompt_tokens.resize(static_cast<size_t>(prompt_count));

    llama_context_params context_params = llama_context_default_params();
    context_params.n_ctx = 1024;
    context_params.n_batch = 256;
    context_params.n_ubatch = 128;
    const int hardware_threads = static_cast<int>(std::thread::hardware_concurrency());
    const int worker_threads = std::max(2, std::min(4, hardware_threads > 0 ? hardware_threads : 4));
    context_params.n_threads = worker_threads;
    context_params.n_threads_batch = worker_threads;

    llama_context * context = llama_init_from_model(g_model, context_params);
    if (context == nullptr) {
        return toJavaString(env, "Gagal membuat konteks AI. Memori perangkat mungkin tidak cukup.");
    }

    llama_sampler_chain_params sampler_params = llama_sampler_chain_default_params();
    llama_sampler * sampler = llama_sampler_chain_init(sampler_params);
    llama_sampler_chain_add(sampler, llama_sampler_init_top_k(40));
    llama_sampler_chain_add(sampler, llama_sampler_init_top_p(0.9f, 1));
    llama_sampler_chain_add(sampler, llama_sampler_init_temp(0.7f));
    llama_sampler_chain_add(sampler, llama_sampler_init_dist(LLAMA_DEFAULT_SEED));

    bool decode_failed = false;
    size_t offset = 0;
    while (offset < prompt_tokens.size()) {
        const int32_t count = static_cast<int32_t>(
                std::min<size_t>(128, prompt_tokens.size() - offset));
        llama_batch batch = llama_batch_get_one(prompt_tokens.data() + offset, count);
        if (llama_decode(context, batch) != 0) {
            decode_failed = true;
            break;
        }
        offset += static_cast<size_t>(count);
    }

    std::string output;
    if (!decode_failed) {
        const int limit = std::max(1, std::min(96, static_cast<int>(max_tokens)));
        for (int i = 0; i < limit; ++i) {
            const llama_token token = llama_sampler_sample(sampler, context, -1);
            if (llama_vocab_is_eog(vocab, token)) break;
            llama_sampler_accept(sampler, token);

            char piece[256];
            int32_t piece_size = llama_token_to_piece(vocab, token, piece, sizeof(piece), 0, true);
            if (piece_size < 0) {
                std::vector<char> larger(static_cast<size_t>(-piece_size) + 1);
                piece_size = llama_token_to_piece(vocab, token, larger.data(),
                        static_cast<int32_t>(larger.size()), 0, true);
                if (piece_size > 0) output.append(larger.data(), static_cast<size_t>(piece_size));
            } else if (piece_size > 0) {
                output.append(piece, static_cast<size_t>(piece_size));
            }

            llama_token next_token = token;
            llama_batch next_batch = llama_batch_get_one(&next_token, 1);
            if (i + 1 < limit && llama_decode(context, next_batch) != 0) {
                decode_failed = true;
                break;
            }
        }
    }

    llama_sampler_free(sampler);
    llama_free(context);
    if (decode_failed) return toJavaString(env, "Proses inferensi gagal. Coba pertanyaan lebih singkat.");
    return toJavaString(env, output);
}

extern "C" JNIEXPORT void JNICALL
Java_com_daffa_jarvis_LocalLlmEngine_nativeRelease(JNIEnv *, jobject) {
    std::lock_guard<std::mutex> lock(g_mutex);
    if (g_model != nullptr) {
        llama_model_free(g_model);
        g_model = nullptr;
    }
    if (g_backend_initialized) {
        llama_backend_free();
        g_backend_initialized = false;
    }
}
