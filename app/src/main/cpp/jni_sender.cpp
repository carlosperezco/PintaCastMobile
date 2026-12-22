/**
 * @file jni_sender.cpp
 * @brief Puente entre el núcleo del transmisor (vtv::sender::Sender) y la app PintaCast (Kotlin).
 *
 * - Kotlin → C++: SenderNative (start, stop, cola, reproducción, ajustes).
 * - C++ → Kotlin: SenderListener (onDevices, onStatus, onQueue en JSON, y openFd para leer
 *   archivos content:// cuando el TV los pide).
 *
 * Los avisos llegan en el hilo del núcleo; ese hilo se registra en la JVM la primera vez
 * (thread_local) y Kotlin los pasa al hilo principal.
 *
 * Archivos locales: Android no da rutas, da direcciones content://. El núcleo los lee con
 * ContentSource, que pide el descriptor a Kotlin (openFd) la primera vez que el TV los pide;
 * así solo quedan abiertos los archivos que se reproducen.
 */
#include <jni.h>

#ifdef __ANDROID__
#  include <android/log.h>
#endif

#include "vtvcore/file_source.h"
#include "vtvcore/json.h"
#include "vtvcore/log.h"
#include "vtvcore/net.h"
#include "vtvcore/sender.h"
#include "vtvcore/util.h"

#include <algorithm>
#include <memory>
#include <mutex>
#include <numeric>
#include <string>
#include <vector>

namespace {

using vtv::JsonValue;
using vtv::JsonWriter;
using vtv::sender::DeviceInfo;
using vtv::sender::QueueInfo;
using vtv::sender::QueueItem;
using vtv::sender::Sender;
using vtv::sender::Status;

JavaVM* g_vm = nullptr;

// -----------------------------------------------------------------------------
// JNIEnv por hilo
// -----------------------------------------------------------------------------
struct ThreadEnv {
    JNIEnv* env = nullptr;
    bool attached = false;
    ~ThreadEnv()
    {
        if (attached && g_vm) g_vm->DetachCurrentThread();
    }
};

JNIEnv* currentEnv()
{
    thread_local ThreadEnv te;
    if (te.env) return te.env;
    if (!g_vm) return nullptr;
    JNIEnv* e = nullptr;
    if (g_vm->GetEnv(reinterpret_cast<void**>(&e), JNI_VERSION_1_6) == JNI_OK) {
        te.env = e;
        return e;
    }
#ifdef __ANDROID__
    if (g_vm->AttachCurrentThread(&e, nullptr) == JNI_OK) {
#else
    if (g_vm->AttachCurrentThread(reinterpret_cast<void**>(&e), nullptr) == JNI_OK) {
#endif
        te.env = e;
        te.attached = true;
    }
    return e;
}

void clearException(JNIEnv* e)
{
    if (e && e->ExceptionCheck()) {
        e->ExceptionDescribe();
        e->ExceptionClear();
    }
}

/// UTF-8 → String de Java (NewStringUTF no admite caracteres fuera del plano básico, como los emoji).
jstring toJString(JNIEnv* e, const std::string& s)
{
    std::u16string u;
    u.reserve(s.size());
    for (size_t i = 0; i < s.size();) {
        const unsigned char c = static_cast<unsigned char>(s[i]);
        uint32_t cp = 0xFFFD;
        size_t n = 1;
        if (c < 0x80) { cp = c; }
        else if ((c >> 5) == 0x6 && i + 1 < s.size()) { cp = ((c & 0x1Fu) << 6) | (s[i + 1] & 0x3Fu); n = 2; }
        else if ((c >> 4) == 0xE && i + 2 < s.size()) { cp = ((c & 0x0Fu) << 12) | ((s[i + 1] & 0x3Fu) << 6) | (s[i + 2] & 0x3Fu); n = 3; }
        else if ((c >> 3) == 0x1E && i + 3 < s.size()) {
            cp = ((c & 0x07u) << 18) | ((s[i + 1] & 0x3Fu) << 12) | ((s[i + 2] & 0x3Fu) << 6) | (s[i + 3] & 0x3Fu);
            n = 4;
        }
        i += n;
        if (cp >= 0x10000) {
            cp -= 0x10000;
            u += static_cast<char16_t>(0xD800 + (cp >> 10));
            u += static_cast<char16_t>(0xDC00 + (cp & 0x3FF));
        } else {
            u += static_cast<char16_t>(cp);
        }
    }
    return e->NewString(reinterpret_cast<const jchar*>(u.data()), static_cast<jsize>(u.size()));
}

/// String de Java → UTF-8 estándar. GetStringUTFChars devuelve "UTF-8 modificado"
/// (los emoji salen como pares sustitutos), que no es válido en XML ni en JSON.
std::string fromJString(JNIEnv* e, jstring s)
{
    if (!s) return {};
    const jsize len = e->GetStringLength(s);
    const jchar* c = e->GetStringChars(s, nullptr);
    if (!c) return {};
    std::string r;
    r.reserve(static_cast<size_t>(len));
    for (jsize i = 0; i < len; ++i) {
        uint32_t cp = c[i];
        if (cp >= 0xD800 && cp <= 0xDBFF && i + 1 < len && c[i + 1] >= 0xDC00 && c[i + 1] <= 0xDFFF) {
            cp = 0x10000 + ((cp - 0xD800) << 10) + (c[i + 1] - 0xDC00u);
            ++i;
        } else if (cp >= 0xD800 && cp <= 0xDFFF) {
            cp = 0xFFFD; // sustituto suelto
        }
        vtv::util::appendUtf8(r, cp);
    }
    e->ReleaseStringChars(s, c);
    return r;
}

// -----------------------------------------------------------------------------
// Oyente de Kotlin (SenderListener)
// -----------------------------------------------------------------------------
class Listener {
public:
    Listener(JNIEnv* e, jobject obj)
    {
        obj_ = e->NewGlobalRef(obj);
        jclass c = e->GetObjectClass(obj);
        onDevices_ = e->GetMethodID(c, "onDevices", "(Ljava/lang/String;)V");
        onStatus_ = e->GetMethodID(c, "onStatus", "(Ljava/lang/String;)V");
        onQueue_ = e->GetMethodID(c, "onQueue", "(Ljava/lang/String;)V");
        openFd_ = e->GetMethodID(c, "openFd", "(Ljava/lang/String;)I");
        e->DeleteLocalRef(c);
        ok_ = onDevices_ && onStatus_ && onQueue_ && openFd_;
        clearException(e);
    }
    ~Listener()
    {
        if (JNIEnv* e = currentEnv()) e->DeleteGlobalRef(obj_);
    }
    bool ok() const { return ok_; }

    void devices(const std::string& json) { callString(onDevices_, json); }
    void status(const std::string& json) { callString(onStatus_, json); }
    void queue(const std::string& json) { callString(onQueue_, json); }

    /// Descriptor de archivo para leer @p ref (content://…); -1 si no se puede.
    int openFd(const std::string& ref)
    {
        JNIEnv* e = currentEnv();
        if (!e) return -1;
        jstring s = toJString(e, ref);
        const jint fd = e->CallIntMethod(obj_, openFd_, s);
        clearException(e);
        e->DeleteLocalRef(s);
        return fd;
    }

private:
    void callString(jmethodID m, const std::string& v)
    {
        JNIEnv* e = currentEnv();
        if (!e || !ok_) return;
        jstring s = toJString(e, v);
        e->CallVoidMethod(obj_, m, s);
        clearException(e);
        e->DeleteLocalRef(s);
    }

    jobject obj_ = nullptr;
    jmethodID onDevices_ = nullptr, onStatus_ = nullptr, onQueue_ = nullptr, openFd_ = nullptr;
    bool ok_ = false;
};

std::mutex g_mutex;                    ///< Protege g_sender y g_listener.
std::shared_ptr<Listener> g_listener;
std::unique_ptr<Sender> g_sender;

// -----------------------------------------------------------------------------
// Archivo content:// que se abre al primer uso
// -----------------------------------------------------------------------------
class ContentSource : public vtv::FileSource {
public:
    ContentSource(std::string ref, std::weak_ptr<Listener> l) : ref_(std::move(ref)), listener_(std::move(l)) {}

    uint64_t size() const override
    {
        std::lock_guard<std::mutex> lock(m_);
        return ensure() ? inner_->size() : 0;
    }
    long long readAt(uint64_t offset, void* buf, size_t len) override
    {
        std::lock_guard<std::mutex> lock(m_);
        return ensure() ? inner_->readAt(offset, buf, len) : -1;
    }

private:
    bool ensure() const
    {
        if (inner_) return true;
        auto l = listener_.lock();
        if (!l) return false;
        const int fd = l->openFd(ref_);
#ifndef _WIN32
        if (fd >= 0) inner_ = vtv::fileSourceFromFd(fd);
#endif
        if (!inner_) vtv::log::warn("jni", "No se puede abrir " + ref_);
        return inner_ != nullptr;
    }

    std::string ref_;
    std::weak_ptr<Listener> listener_;
    mutable std::mutex m_;
    mutable std::shared_ptr<vtv::FileSource> inner_;
};

// -----------------------------------------------------------------------------
// JSON hacia Kotlin
// -----------------------------------------------------------------------------
std::string devicesJson(const std::vector<DeviceInfo>& list)
{
    JsonWriter w;
    w.beginArray();
    for (const auto& d : list) {
        w.beginObject();
        w.key("id").value(d.id);
        w.key("name").value(d.name);
        w.key("model").value(d.model);
        w.key("address").value(d.address);
        w.key("pintaTV").value(d.pintaTV);
        w.endObject();
    }
    w.endArray();
    return w.str();
}

const char* sleepName(vtv::sender::Sleep s)
{
    switch (s) {
    case vtv::sender::Sleep::AfterCurrent: return "after_current";
    case vtv::sender::Sleep::Timer: return "timer";
    default: return "off";
    }
}

std::string statusJson(const Status& s)
{
    JsonWriter w;
    w.beginObject();
    w.key("deviceId").value(s.deviceId);
    w.key("reachable").value(s.reachable);
    w.key("state").value(s.state);
    w.key("position").value(s.position, 2);
    w.key("duration").value(s.duration, 2);
    w.key("volume").value(s.volume);
    w.key("muted").value(s.muted);
    w.key("current").value(s.current);
    w.key("error").value(s.error);
    w.key("errorDetail").value(s.errorDetail);
    w.key("speed").value(s.speed, 2);
    w.key("subScale").value(s.subtitleScale, 2);
    w.key("subDelay").value(s.subtitleDelay, 2);
    w.key("caps").beginObject();
    w.key("speed").value(s.caps.speed);
    w.key("subScale").value(s.caps.subtitleScale);
    w.key("subDelay").value(s.caps.subtitleDelay);
    w.endObject();
    w.key("sleep").value(sleepName(s.sleep));
    w.key("sleepRemaining").value(s.sleepRemaining);
    w.key("tracks").beginArray();
    for (const auto& t : s.tracks) {
        w.beginObject();
        w.key("type").value(static_cast<int>(t.type));
        w.key("id").value(t.id);
        w.key("label").value(vtv::trackLabel(t));
        w.key("selected").value(t.selected);
        w.endObject();
    }
    w.endArray();
    w.endObject();
    return w.str();
}

std::string queueJson(const std::vector<QueueItem>& q, int current, const QueueInfo& info)
{
    JsonWriter w;
    w.beginObject();
    w.key("remote").value(info.remote);
    w.key("owner").value(info.ownerName);
    w.key("current").value(current);
    w.key("items").beginArray();
    for (const auto& it : q) {
        w.beginObject();
        w.key("title").value(it.title);
        w.key("local").value(it.isLocal() || !it.file.name.empty());
        w.key("subtitles").value(it.subtitleCount());
        w.key("url").value(it.url == "remote:" ? std::string() : it.url);
        w.key("ref").value(it.file.ref);
        w.endObject();
    }
    w.endArray();
    w.endObject();
    return w.str();
}

// -----------------------------------------------------------------------------
// JSON desde Kotlin: elementos para la cola
//   [{"title":"…","url":"https://…","subUrls":["…"]}
//    {"title":"…","name":"Película.mkv","ref":"content://…","subs":[{"name":"x.srt","ref":"content://…"}]}]
//   Opcional en archivos: "fd" (descriptor ya abierto; el núcleo lo cierra).
// -----------------------------------------------------------------------------
vtv::sender::LocalFile localFile(const JsonValue& v, const std::shared_ptr<Listener>& l)
{
    vtv::sender::LocalFile f;
    f.name = v.str("name");
    f.ref = v.str("ref");
    const int fd = static_cast<int>(v.num("fd", -1));
#ifndef _WIN32
    // "fd": descriptor ya abierto (archivos compartidos: el permiso solo dura mientras la app los recibe).
    if (fd >= 0) f.source = vtv::fileSourceFromFd(fd);
#endif
    if (!f.source && !f.ref.empty()) f.source = std::make_shared<ContentSource>(f.ref, l);
    return f;
}

std::vector<QueueItem> parseItems(const std::string& json, const std::shared_ptr<Listener>& l)
{
    std::vector<QueueItem> out;
    JsonValue v;
    if (!vtv::parseJson(json, v) || !v.isArray()) return out;
    for (const auto& e : v.items) {
        if (!e.isObject()) continue;
        QueueItem it;
        if (!e.str("url").empty()) {
            it = QueueItem::fromUrl(e.str("url"), e.str("title"));
        } else {
            it.file = localFile(e, l);
            if (!it.file.valid() || it.file.name.empty()) continue;
            it.title = e.str("title");
            if (it.title.empty()) it.title = it.file.name;
            it.mime = vtv::mimeFromExtension(it.file.name);
        }
        if (const JsonValue* subs = e.get("subs"); subs && subs->isArray())
            for (const auto& s : subs->items) {
                auto f = localFile(s, l);
                if (f.valid() && !f.name.empty()) it.subtitles.push_back(std::move(f));
            }
        if (const JsonValue* su = e.get("subUrls"); su && su->isArray())
            for (const auto& s : su->items)
                if (s.type == JsonValue::Type::String) it.subtitleUrls.push_back(s.string);
        out.push_back(std::move(it));
    }
    return out;
}

/// Ejecuta @p fn con el transmisor si está activo.
template <typename F>
void withSender(F&& fn)
{
    std::lock_guard<std::mutex> lock(g_mutex);
    if (g_sender) fn(*g_sender);
}

} // namespace

// =============================================================================
// Funciones nativas de com.donatellatech.pintacastmobile.SenderNative
// =============================================================================
#define VTV_FN(name) JNICALL Java_com_donatellatech_pintacastmobile_SenderNative_##name

extern "C" {

JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM* vm, void*)
{
    g_vm = vm;
    vtv::net::init();
#ifdef __ANDROID__
    vtv::log::setSink([](vtv::log::Level lv, const std::string& tag, const std::string& msg) {
        const int prio = lv == vtv::log::Level::Error  ? ANDROID_LOG_ERROR
                         : lv == vtv::log::Level::Warn ? ANDROID_LOG_WARN
                         : lv == vtv::log::Level::Info ? ANDROID_LOG_INFO
                                                       : ANDROID_LOG_DEBUG;
        __android_log_print(prio, "PintaCast", "%s: %s", tag.c_str(), msg.c_str());
    });
#endif
    return JNI_VERSION_1_6;
}

JNIEXPORT jboolean VTV_FN(start)(JNIEnv* env, jobject, jobject listener, jint port, jstring name)
{
    std::unique_ptr<Sender> old;
    std::shared_ptr<Listener> l = std::make_shared<Listener>(env, listener);
    if (!l->ok()) {
        vtv::log::error("jni", "SenderListener no tiene los métodos esperados");
        return JNI_FALSE;
    }
    auto sender = std::make_unique<Sender>();
    sender->setName(fromJString(env, name));
    std::weak_ptr<Listener> wl = l;
    sender->setCallbacks(
        [wl](const std::vector<DeviceInfo>& d) {
            if (auto x = wl.lock()) x->devices(devicesJson(d));
        },
        [wl](const Status& s) {
            if (auto x = wl.lock()) x->status(statusJson(s));
        },
        [wl](const std::vector<QueueItem>& q, int cur, const QueueInfo& info) {
            if (auto x = wl.lock()) x->queue(queueJson(q, cur, info));
        });
    {
        std::lock_guard<std::mutex> lock(g_mutex);
        old = std::move(g_sender);
    }
    if (old) old->stop();   // fuera del cerrojo: sus avisos pueden estar en curso
    old.reset();
    if (!sender->start(static_cast<uint16_t>(port))) return JNI_FALSE;
    std::lock_guard<std::mutex> lock(g_mutex);
    g_listener = l;
    g_sender = std::move(sender);
    return JNI_TRUE;
}

JNIEXPORT void VTV_FN(stop)(JNIEnv*, jobject)
{
    std::unique_ptr<Sender> s;
    {
        std::lock_guard<std::mutex> lock(g_mutex);
        s = std::move(g_sender);
    }
    if (s) s->stop();
    s.reset();
    std::lock_guard<std::mutex> lock(g_mutex);
    g_listener.reset();
}

JNIEXPORT void VTV_FN(refresh)(JNIEnv*, jobject) { withSender([](Sender& s) { s.refresh(); }); }

JNIEXPORT void VTV_FN(selectDevice)(JNIEnv* env, jobject, jstring id)
{
    const std::string v = fromJString(env, id);
    withSender([&](Sender& s) { s.selectDevice(v); });
}

JNIEXPORT void VTV_FN(setName)(JNIEnv* env, jobject, jstring name)
{
    const std::string v = fromJString(env, name);
    withSender([&](Sender& s) { s.setName(v); });
}

JNIEXPORT void VTV_FN(addItems)(JNIEnv* env, jobject, jstring json, jboolean playNow)
{
    const std::string j = fromJString(env, json);
    std::lock_guard<std::mutex> lock(g_mutex);
    if (!g_sender) return;
    auto items = parseItems(j, g_listener);
    g_sender->addToQueue(std::move(items), playNow == JNI_TRUE);
}

JNIEXPORT void VTV_FN(removeFromQueue)(JNIEnv*, jobject, jint i) { withSender([i](Sender& s) { s.removeFromQueue(i); }); }
JNIEXPORT void VTV_FN(moveInQueue)(JNIEnv*, jobject, jint from, jint to)
{
    withSender([from, to](Sender& s) { s.moveInQueue(from, to); });
}
JNIEXPORT void VTV_FN(clearQueue)(JNIEnv*, jobject) { withSender([](Sender& s) { s.clearQueue(); }); }
JNIEXPORT void VTV_FN(playIndex)(JNIEnv*, jobject, jint i) { withSender([i](Sender& s) { s.playIndex(i); }); }

JNIEXPORT void VTV_FN(play)(JNIEnv*, jobject) { withSender([](Sender& s) { s.play(); }); }
JNIEXPORT void VTV_FN(pause)(JNIEnv*, jobject) { withSender([](Sender& s) { s.pause(); }); }
JNIEXPORT void VTV_FN(togglePause)(JNIEnv*, jobject) { withSender([](Sender& s) { s.togglePause(); }); }
JNIEXPORT void VTV_FN(stopPlayback)(JNIEnv*, jobject) { withSender([](Sender& s) { s.stopPlayback(); }); }
JNIEXPORT void VTV_FN(next)(JNIEnv*, jobject) { withSender([](Sender& s) { s.next(); }); }
JNIEXPORT void VTV_FN(previous)(JNIEnv*, jobject) { withSender([](Sender& s) { s.previous(); }); }
JNIEXPORT void VTV_FN(seek)(JNIEnv*, jobject, jdouble v) { withSender([v](Sender& s) { s.seek(v); }); }
JNIEXPORT void VTV_FN(seekBy)(JNIEnv*, jobject, jdouble v) { withSender([v](Sender& s) { s.seekBy(v); }); }
JNIEXPORT void VTV_FN(setVolume)(JNIEnv*, jobject, jint v) { withSender([v](Sender& s) { s.setVolume(v); }); }
JNIEXPORT void VTV_FN(setMute)(JNIEnv*, jobject, jboolean m)
{
    withSender([m](Sender& s) { s.setMute(m == JNI_TRUE); });
}
JNIEXPORT void VTV_FN(selectTrack)(JNIEnv*, jobject, jint type, jint id)
{
    const auto t = type == 0 ? vtv::TrackInfo::Type::Audio : vtv::TrackInfo::Type::Subtitle;
    withSender([t, id](Sender& s) { s.selectTrack(t, id); });
}
JNIEXPORT void VTV_FN(setSpeed)(JNIEnv*, jobject, jdouble v) { withSender([v](Sender& s) { s.setSpeed(v); }); }
JNIEXPORT void VTV_FN(setSubtitleScale)(JNIEnv*, jobject, jdouble v) { withSender([v](Sender& s) { s.setSubtitleScale(v); }); }
JNIEXPORT void VTV_FN(setSubtitleDelay)(JNIEnv*, jobject, jdouble v) { withSender([v](Sender& s) { s.setSubtitleDelay(v); }); }

/// mode: 0 = desactivado, 1 = al terminar este, 2 = temporizador de @p minutes minutos.
JNIEXPORT void VTV_FN(setSleep)(JNIEnv*, jobject, jint mode, jint minutes)
{
    const auto m = mode == 1 ? vtv::sender::Sleep::AfterCurrent : mode == 2 ? vtv::sender::Sleep::Timer : vtv::sender::Sleep::Off;
    withSender([m, minutes](Sender& s) { s.setSleep(m, minutes); });
}

/// Orden natural ("Episodio 2" antes que "Episodio 10"): devuelve los índices ordenados.
JNIEXPORT jintArray VTV_FN(naturalOrder)(JNIEnv* env, jobject, jobjectArray keys)
{
    const jsize n = keys ? env->GetArrayLength(keys) : 0;
    std::vector<std::string> k(static_cast<size_t>(n));
    for (jsize i = 0; i < n; ++i) {
        auto s = static_cast<jstring>(env->GetObjectArrayElement(keys, i));
        k[static_cast<size_t>(i)] = fromJString(env, s);
        env->DeleteLocalRef(s);
    }
    std::vector<jint> idx(static_cast<size_t>(n));
    std::iota(idx.begin(), idx.end(), 0);
    std::stable_sort(idx.begin(), idx.end(), [&k](jint a, jint b) {
        return vtv::sender::naturalLess(k[static_cast<size_t>(a)], k[static_cast<size_t>(b)]);
    });
    jintArray out = env->NewIntArray(n);
    if (out && n) env->SetIntArrayRegion(out, 0, n, idx.data());
    return out;
}

/// ¿Vídeo o audio según la extensión? (para añadir carpetas)
JNIEXPORT jboolean VTV_FN(isMediaName)(JNIEnv* env, jobject, jstring name)
{
    return vtv::sender::isMediaFile(fromJString(env, name)) ? JNI_TRUE : JNI_FALSE;
}

} // extern "C"
