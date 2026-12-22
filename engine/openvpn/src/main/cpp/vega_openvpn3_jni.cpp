#include <jni.h>
#include <android/log.h>
#include <memory>
#include <string>
#include <mutex>
#include <thread>
#include <atomic>

#include "ovpncli.hpp"

#define LOG_TAG "VegaOpenVpn3"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

namespace {
JavaVM* g_vm = nullptr;

class VegaOpenVpnClient final : public openvpn::ClientAPI::OpenVPNClient {
public:
    VegaOpenVpnClient(jobject callbackGlobalRef)
        : callback_(callbackGlobalRef) {}

    ~VegaOpenVpnClient() override {
        if (callback_ && g_vm) {
            JNIEnv* env = nullptr;
            bool attached = false;
            if (g_vm->GetEnv(reinterpret_cast<void**>(&env), JNI_VERSION_1_6) != JNI_OK) {
                if (g_vm->AttachCurrentThread(&env, nullptr) == JNI_OK) {
                    attached = true;
                }
            }
            if (env) {
                env->DeleteGlobalRef(callback_);
                callback_ = nullptr;
            }
            if (attached) g_vm->DetachCurrentThread();
        }
    }

    bool socket_protect(int socket, std::string remote, bool ipv6) override {
        JNIEnv* env = nullptr;
        bool attached = false;
        if (!attachEnv(&env, &attached)) return false;
        jclass cls = env->GetObjectClass(callback_);
        jmethodID mid = env->GetMethodID(cls, "onProtectSocket", "(I)Z");
        bool ok = mid ? env->CallBooleanMethod(callback_, mid, socket) == JNI_TRUE : false;
        env->DeleteLocalRef(cls);
        if (attached) g_vm->DetachCurrentThread();
        return ok;
    }

    void event(const openvpn::ClientAPI::Event& ev) override {
        JNIEnv* env = nullptr;
        bool attached = false;
        if (!attachEnv(&env, &attached)) return;
        jclass cls = env->GetObjectClass(callback_);
        jmethodID mid = env->GetMethodID(cls, "onEvent", "(Ljava/lang/String;Ljava/lang/String;Z)V");
        if (mid) {
            jstring name = env->NewStringUTF(ev.name.c_str());
            jstring info = env->NewStringUTF(ev.info.c_str());
            env->CallVoidMethod(callback_, mid, name, info, ev.error ? JNI_TRUE : JNI_FALSE);
            env->DeleteLocalRef(name);
            env->DeleteLocalRef(info);
        }
        env->DeleteLocalRef(cls);
        if (attached) g_vm->DetachCurrentThread();
    }

    void log(const openvpn::ClientAPI::LogInfo& li) override {
        LOGI("%s", li.text.c_str());
    }

    void acc_event(const openvpn::ClientAPI::AppCustomControlMessageEvent&) override {}
    bool pause_on_connection_timeout() override { return false; }

    void external_pki_cert_request(openvpn::ClientAPI::ExternalPKICertRequest& req) override {
        req.error = true;
        req.errorText = "External PKI is not enabled in VEGA OpenVPN 3 bridge; provide inline or Vault-managed certificates.";
    }

    void external_pki_sign_request(openvpn::ClientAPI::ExternalPKISignRequest& req) override {
        req.error = true;
        req.errorText = "External PKI signing is not enabled in VEGA OpenVPN 3 bridge; provide inline or Vault-managed private keys.";
    }

    bool tun_builder_new() override {
        tun_ipv4_.clear();
        tun_ipv4_prefix_ = 24;
        tun_mtu_ = 1400;
        return true;
    }

    bool tun_builder_set_mtu(int mtu) override {
        tun_mtu_ = mtu;
        return true;
    }

    bool tun_builder_add_address(const std::string& address, int prefix_length, const std::string&, bool ipv6, bool) override {
        if (!ipv6) {
            tun_ipv4_ = address;
            tun_ipv4_prefix_ = prefix_length;
        }
        return true;
    }

    bool tun_builder_set_dns_options(const openvpn::DnsOptions& dns) override {
        for (const auto& entry : dns.servers) {
            if (!entry.second.addresses.empty()) {
                last_dns_ = entry.second.addresses.front().address;
                return true;
            }
        }
        return true;
    }

    int tun_builder_establish() override {
        JNIEnv* env = nullptr;
        bool attached = false;
        if (!attachEnv(&env, &attached)) return -1;
        jclass cls = env->GetObjectClass(callback_);
        jmethodID mid = env->GetMethodID(cls, "onEstablishTun", "(Ljava/lang/String;IILjava/lang/String;)I");
        int fd = -1;
        if (mid) {
            jstring jaddr = env->NewStringUTF(tun_ipv4_.c_str());
            jstring jdns = env->NewStringUTF(last_dns_.c_str());
            fd = env->CallIntMethod(callback_, mid, jaddr, tun_ipv4_prefix_, tun_mtu_, jdns);
            env->DeleteLocalRef(jaddr);
            env->DeleteLocalRef(jdns);
        }
        env->DeleteLocalRef(cls);
        if (attached) g_vm->DetachCurrentThread();
        return fd;
    }

    void tun_builder_teardown(bool) override {}

private:
    bool attachEnv(JNIEnv** env, bool* attached) {
        if (!g_vm || !callback_) return false;
        if (g_vm->GetEnv(reinterpret_cast<void**>(env), JNI_VERSION_1_6) == JNI_OK) {
            *attached = false;
            return true;
        }
        if (g_vm->AttachCurrentThread(env, nullptr) == JNI_OK) {
            *attached = true;
            return true;
        }
        return false;
    }

    jobject callback_;
    std::string tun_ipv4_;
    int tun_ipv4_prefix_ = 24;
    int tun_mtu_ = 1400;
    std::string last_dns_;
};

std::mutex g_client_mutex;
std::unique_ptr<VegaOpenVpnClient> g_client;
std::thread g_worker;
} // namespace

extern "C" JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM* vm, void*) {
    g_vm = vm;
    return JNI_VERSION_1_6;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_vegavpn_engine_openvpn_OpenVpn3NativeBridge_nativeVersion(JNIEnv* env, jobject) {
    return env->NewStringUTF(openvpn::ClientAPI::OpenVPNClientHelper::platform().c_str());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_vegavpn_engine_openvpn_OpenVpn3NativeBridge_nativeEvalConfig(
    JNIEnv* env, jobject, jstring configContent) {
    const char* c = env->GetStringUTFChars(configContent, nullptr);
    openvpn::ClientAPI::Config cfg;
    cfg.content = c ? c : "";
    env->ReleaseStringUTFChars(configContent, c);

    openvpn::ClientAPI::OpenVPNClientHelper helper;
    openvpn::ClientAPI::EvalConfig eval = helper.eval_config(cfg);
    if (eval.error) {
        std::string msg = "ERROR:" + eval.message;
        return env->NewStringUTF(msg.c_str());
    }
    return env->NewStringUTF("OK");
}

extern "C" JNIEXPORT jint JNICALL
Java_com_vegavpn_engine_openvpn_OpenVpn3NativeBridge_nativeStart(
    JNIEnv* env, jobject, jstring configContent, jstring username, jstring password, jobject callback) {
    std::lock_guard<std::mutex> lock(g_client_mutex);
    if (g_client) {
        g_client->stop();
        if (g_worker.joinable()) g_worker.join();
        g_client.reset();
    }

    jobject globalCb = env->NewGlobalRef(callback);
    auto client = std::make_unique<VegaOpenVpnClient>(globalCb);

    const char* cCfg = env->GetStringUTFChars(configContent, nullptr);
    openvpn::ClientAPI::Config cfg;
    cfg.content = cCfg ? cCfg : "";
    cfg.tunPersist = false;
    cfg.disableClientCert = false;
    env->ReleaseStringUTFChars(configContent, cCfg);

    auto eval = client->eval_config(cfg);
    if (eval.error) {
        LOGE("eval_config failed: %s", eval.message.c_str());
        return -2;
    }

    if (username && password) {
        const char* u = env->GetStringUTFChars(username, nullptr);
        const char* p = env->GetStringUTFChars(password, nullptr);
        openvpn::ClientAPI::ProvideCreds creds;
        creds.username = u ? u : "";
        creds.password = p ? p : "";
        env->ReleaseStringUTFChars(username, u);
        env->ReleaseStringUTFChars(password, p);
        client->provide_creds(creds);
    }

    VegaOpenVpnClient* rawPtr = client.get();
    g_client = std::move(client);
    g_worker = std::thread([rawPtr]() {
        openvpn::ClientAPI::Status st = rawPtr->connect();
        if (st.error) {
            LOGE("connect failed: %s", st.message.c_str());
        }
    });
    return 0;
}

extern "C" JNIEXPORT void JNICALL
Java_com_vegavpn_engine_openvpn_OpenVpn3NativeBridge_nativeStop(JNIEnv*, jobject) {
    std::lock_guard<std::mutex> lock(g_client_mutex);
    if (g_client) {
        g_client->stop();
    }
    if (g_worker.joinable()) {
        g_worker.join();
    }
    g_client.reset();
}

extern "C" JNIEXPORT jlongArray JNICALL
Java_com_vegavpn_engine_openvpn_OpenVpn3NativeBridge_nativeStats(JNIEnv* env, jobject) {
    jlong vals[2] = {0, 0};
    {
        std::lock_guard<std::mutex> lock(g_client_mutex);
        if (g_client) {
            auto st = g_client->transport_stats();
            vals[0] = static_cast<jlong>(st.bytesIn);
            vals[1] = static_cast<jlong>(st.bytesOut);
        }
    }
    jlongArray arr = env->NewLongArray(2);
    env->SetLongArrayRegion(arr, 0, 2, vals);
    return arr;
}
