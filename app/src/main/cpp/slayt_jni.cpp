// Adım 1: llama.cpp üzerinden yalnız CPU ile şema kısıtlı JSON üretir.
// JNI köprüsü. İstemler ve iş akışı Kotlin tarafında; burada model, gramer ve ölçüm var.

#include <jni.h>
#include <android/log.h>
#include <llama.h>
#include "json.h"
#include "json-schema-to-grammar.h"

#include <algorithm>
#include <atomic>
#include <chrono>
#include <cstdio>
#include <cstring>
#include <exception>
#include <string>
#include <vector>

#define TAG "SlaytNative"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)

namespace {

std::atomic<bool> g_cancel{false};

struct Session {
    llama_model * model = nullptr;
    llama_context * ctx = nullptr;
    const llama_vocab * vocab = nullptr;
};

bool abort_cb(void * /* data */) {
    return g_cancel.load();
}

int64_t now_us() {
    using namespace std::chrono;
    return duration_cast<microseconds>(steady_clock::now().time_since_epoch()).count();
}

std::string jstring_to_string(JNIEnv * env, jstring s) {
    if (s == nullptr) {
        return std::string();
    }
    const char * chars = env->GetStringUTFChars(s, nullptr);
    std::string out = chars != nullptr ? std::string(chars) : std::string();
    if (chars != nullptr) {
        env->ReleaseStringUTFChars(s, chars);
    }
    return out;
}

// Sohbet şablonunu modelin kendi şablonuyla uygular.
std::string build_prompt(llama_model * model, const std::string & system_prompt, const std::string & user_prompt) {
    const char * tmpl = llama_model_chat_template(model, nullptr);
    llama_chat_message msgs[2] = {
        { "system", system_prompt.c_str() },
        { "user",   user_prompt.c_str()   },
    };

    std::vector<char> buf(4096);
    int32_t n = llama_chat_apply_template(tmpl ? tmpl : "chatml", msgs, 2, true, buf.data(), (int32_t) buf.size());
    if (n > (int32_t) buf.size()) {
        buf.resize((size_t) n);
        n = llama_chat_apply_template(tmpl ? tmpl : "chatml", msgs, 2, true, buf.data(), (int32_t) buf.size());
    }
    if (n <= 0) {
        // Şablon uygulanamazsa düz bir istem kullan
        return system_prompt + "\n\n" + user_prompt + "\n\nJSON: ";
    }
    return std::string(buf.data(), (size_t) n);
}

// JSON şemasından GBNF grameri üretir. Şema boşsa boş metin döner (kısıtsız üretim).
std::string grammar_from_schema(const std::string & schema) {
    if (schema.empty()) {
        return std::string();
    }
    try {
        const common_json json = common_json::parse(schema);
        return json_schema_to_grammar(json);
    } catch (const std::exception & e) {
        LOGE("şema -> gramer hatası: %s", e.what());
        return std::string();
    } catch (...) {
        LOGE("şema -> gramer hatası: bilinmeyen");
        return std::string();
    }
}

// Ardışık konumlarla bir batch doldurur; logits yalnız son token için istenir.
void batch_set_tokens(llama_batch_ext * batch, const llama_token * tokens, int32_t n_tokens, llama_pos pos_0) {
    llama_batch_ext_clear(batch);
    for (int32_t i = 0; i < n_tokens; ++i) {
        const int32_t idx = llama_batch_ext_add_token(batch, 0, tokens[i]);
        const llama_pos pos = pos_0 + i;
        llama_batch_ext_set_pos(batch, idx, &pos);
    }
    llama_batch_ext_set_output_logits(batch, n_tokens - 1, true);
}

} // namespace

extern "C" JNIEXPORT jlong JNICALL
Java_com_slayt_uretici_NativeLlama_loadModel(
        JNIEnv * /* env */, jobject /* thiz */, jint fd, jint n_threads, jint n_ctx) {
    llama_backend_init();

    FILE * f = fdopen((int) fd, "rb");
    if (f == nullptr) {
        LOGE("fdopen başarısız: fd=%d", (int) fd);
        return 0;
    }

    llama_model_params mp = llama_model_default_params();
    mp.n_gpu_layers = 0; // yalnız CPU

    // llama.cpp FILE* sahipliğini alır ve kendisi kapatır.
    llama_model * model = llama_model_load_from_file_ptr(f, mp);
    if (model == nullptr) {
        LOGE("llama_model_load_from_file_ptr başarısız");
        return 0;
    }

    llama_context_params cp = llama_context_default_params();
    cp.n_ctx           = (uint32_t) n_ctx;
    cp.n_batch         = 256;
    cp.n_ubatch        = 256;
    cp.n_threads       = (int32_t) n_threads;
    cp.n_threads_batch = (int32_t) n_threads;
    cp.no_perf         = true;

    llama_context * ctx = llama_init_from_model(model, cp);
    if (ctx == nullptr) {
        LOGE("llama_init_from_model başarısız");
        llama_model_free(model);
        return 0;
    }

    llama_set_abort_callback(ctx, abort_cb, nullptr);

    auto * s = new Session{ model, ctx, llama_model_get_vocab(model) };
    LOGI("model yüklendi: threads=%d n_ctx=%u", (int) n_threads, (unsigned) llama_n_ctx(ctx));
    return (jlong) s;
}

extern "C" JNIEXPORT void JNICALL
Java_com_slayt_uretici_NativeLlama_freeModel(
        JNIEnv * /* env */, jobject /* thiz */, jlong handle) {
    auto * s = reinterpret_cast<Session *>(handle);
    if (s == nullptr) {
        return;
    }
    if (s->ctx != nullptr) {
        llama_free(s->ctx);
    }
    if (s->model != nullptr) {
        llama_model_free(s->model);
    }
    delete s;
}

extern "C" JNIEXPORT void JNICALL
Java_com_slayt_uretici_NativeLlama_requestCancel(
        JNIEnv * /* env */, jobject /* thiz */) {
    g_cancel.store(true);
}

// Tek bir istek üretir. system_prompt + user_prompt sohbet şablonuyla paketlenir.
// schema_json boş değilse çıktı bu JSON şemasına uymaya zorlanır (GBNF).
// metrics: [0] ilk token ms, [1] toplam ms, [2] istem ms, [3] üretilen token, [4] durum
// durum: 0 tamam, 1 iptal, 2 hata
extern "C" JNIEXPORT jstring JNICALL
Java_com_slayt_uretici_NativeLlama_generate(
        JNIEnv * env, jobject /* thiz */, jlong handle, jstring system_prompt, jstring user_prompt,
        jstring schema_json, jint max_tokens, jlongArray metrics, jobject callback) {
    jlong m[5] = { 0, 0, 0, 0, 0 };
    auto fail = [&](const char * msg) -> jstring {
        LOGE("%s", msg);
        m[4] = 2;
        env->SetLongArrayRegion(metrics, 0, 5, m);
        return nullptr;
    };
    auto * s = reinterpret_cast<Session *>(handle);
    if (s == nullptr) {
        return fail("oturum yok");
    }
    g_cancel.store(false);
    const int64_t t_start = now_us();

    const std::string system_str = jstring_to_string(env, system_prompt);
    const std::string user_str   = jstring_to_string(env, user_prompt);
    const std::string schema_str = jstring_to_string(env, schema_json);

    const std::string grammar = grammar_from_schema(schema_str);

    const std::string prompt = build_prompt(s->model, system_str, user_str);
    const int32_t n_ctx   = (int32_t) llama_n_ctx(s->ctx);
    const int32_t n_batch = (int32_t) llama_n_batch(s->ctx);

    // İstem token'ları
    int32_t n_prompt = -llama_tokenize(s->vocab, prompt.c_str(), (int32_t) prompt.size(), nullptr, 0, true, true);
    if (n_prompt <= 0) {
        return fail("tokenize boyutu alınamadı");
    }
    std::vector<llama_token> prompt_tokens((size_t) n_prompt);
    if (llama_tokenize(s->vocab, prompt.c_str(), (int32_t) prompt.size(),
                       prompt_tokens.data(), n_prompt, true, true) < 0) {
        return fail("tokenize başarısız");
    }

    // Bağlam taşmasına karşı istemi kıs
    const int32_t budget = n_ctx - (int32_t) max_tokens - 8;
    if (n_prompt > budget) {
        LOGI("istem kısaltıldı: %d -> %d token", (int) n_prompt, (int) budget);
        n_prompt = budget;
        prompt_tokens.resize((size_t) n_prompt);
    }

    llama_memory_clear(llama_get_memory(s->ctx), true);

    // Örnekleyici zinciri: gramer (biçim) -> top_k -> top_p -> sıcaklık -> seçim
    llama_sampler_chain_params sparams = llama_sampler_chain_default_params();
    sparams.no_perf = true;
    llama_sampler * chain = llama_sampler_chain_init(sparams);
    if (!grammar.empty()) {
        llama_sampler_chain_add(chain, llama_sampler_init_grammar(s->vocab, grammar.c_str(), "root"));
    }
    llama_sampler_chain_add(chain, llama_sampler_init_top_k(40));
    llama_sampler_chain_add(chain, llama_sampler_init_top_p(0.95f, 1));
    llama_sampler_chain_add(chain, llama_sampler_init_temp(0.7f));
    llama_sampler_chain_add(chain, llama_sampler_init_dist(LLAMA_DEFAULT_SEED));

    jmethodID on_token = nullptr;
    if (callback != nullptr) {
        jclass cls = env->GetObjectClass(callback);
        on_token = env->GetMethodID(cls, "onToken", "(Ljava/lang/String;)V");
        env->DeleteLocalRef(cls);
        if (env->ExceptionCheck()) {
            env->ExceptionClear();
            on_token = nullptr;
        }
    }

    llama_batch_ext * batch = llama_batch_ext_init(s->ctx);

    std::string out;
    int32_t n_gen = 0;
    int32_t pos = 0;
    int64_t t_first = 0;
    int status = 0; // 0 tamam, 1 iptal, 2 hata

    // 1) İstem (parça parça)
    for (int32_t off = 0; off < n_prompt; off += n_batch) {
        const int32_t chunk = std::min(n_batch, n_prompt - off);
        batch_set_tokens(batch, prompt_tokens.data() + off, chunk, pos);
        if (llama_process(s->ctx, LLAMA_PROCESS_TYPE_DECODE, batch) != 0) {
            LOGE("istem çalıştırma hatası: off=%d", (int) off);
            status = 2;
            break;
        }
        pos += chunk;
        if (g_cancel.load()) {
            status = 1;
            break;
        }
    }

    const int64_t t_prompt = now_us();

    // 2) Token token üretim
    while (status == 0) {
        const llama_token id = llama_sampler_sample(chain, s->ctx, -1);
        if (llama_vocab_is_eog(s->vocab, id)) {
            break;
        }
        if (n_gen == 0) {
            t_first = now_us();
        }

        char buf[256];
        const int32_t n = llama_token_to_piece(s->vocab, id, buf, sizeof(buf), 0, false);
        if (n < 0) {
            LOGE("token_to_piece hatası: %d", (int) id);
            status = 2;
            break;
        }
        out.append(buf, (size_t) n);
        n_gen++;

        if (on_token != nullptr) {
            jstring piece = env->NewStringUTF(out.c_str() + out.size() - (size_t) n);
            if (piece != nullptr) {
                env->CallVoidMethod(callback, on_token, piece);
                env->DeleteLocalRef(piece);
                if (env->ExceptionCheck()) {
                    env->ExceptionClear();
                    on_token = nullptr;
                }
            } else {
                env->ExceptionClear();
            }
        }

        if (n_gen >= (int32_t) max_tokens) {
            break;
        }
        if (g_cancel.load()) {
            status = 1;
            break;
        }

        batch_set_tokens(batch, &id, 1, pos);
        pos++;
        if (llama_process(s->ctx, LLAMA_PROCESS_TYPE_DECODE, batch) != 0) {
            LOGE("üretim çalıştırma hatası: pos=%d", (int) pos);
            status = 2;
            break;
        }
    }

    const int64_t t_end = now_us();

    m[0] = t_first > 0 ? (t_first - t_start) / 1000 : 0;
    m[1] = (t_end - t_start) / 1000;
    m[2] = (t_prompt - t_start) / 1000;
    m[3] = n_gen;
    m[4] = status;
    env->SetLongArrayRegion(metrics, 0, 5, m);

    llama_batch_ext_free(batch);
    llama_sampler_free(chain);

    LOGI("üretim bitti: %d token, ilk token %lld ms, toplam %lld ms, durum %d",
         (int) n_gen, (long long) m[0], (long long) m[1], status);

    if (status == 2) {
        return nullptr;
    }
    return env->NewStringUTF(out.c_str());
}
