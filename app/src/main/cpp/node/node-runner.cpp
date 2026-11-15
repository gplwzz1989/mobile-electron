#include <jni.h>
#include <string>
#include <cstdlib>
#include <pthread.h>
#include <unistd.h>
#include <android/log.h>

#include "node.h"
#include "node-bridge.h"

#define TAG "NodeRuntimeNative"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)

static JavaVM* g_jvm = nullptr;
static jclass g_managerClass = nullptr;
static jmethodID g_onNodeMessageMethod = nullptr;

static void rcv_message(const char* channel_name, const char* msg) {
    if (!g_jvm || !g_managerClass || !g_onNodeMessageMethod) return;
    JNIEnv* env = nullptr;
    bool attached = false;
    jint res = g_jvm->GetEnv((void**)&env, JNI_VERSION_1_6);
    if (res == JNI_EDETACHED) {
        if (g_jvm->AttachCurrentThread(&env, nullptr) == 0) {
            attached = true;
        } else {
            LOGE("Failed to attach current thread to JVM");
            return;
        }
    }
    if (!env) return;

    jstring j_channel = env->NewStringUTF(channel_name ? channel_name : "");
    jstring j_msg = env->NewStringUTF(msg ? msg : "");
    env->CallStaticVoidMethod(g_managerClass, g_onNodeMessageMethod, j_channel, j_msg);
    env->DeleteLocalRef(j_channel);
    env->DeleteLocalRef(j_msg);

    if (attached) {
        g_jvm->DetachCurrentThread();
    }
}

// 标准输出与错误输出重定向至 Logcat
static int pipe_stdout[2];
static int pipe_stderr[2];
static pthread_t thread_stdout;
static pthread_t thread_stderr;

static void* thread_stderr_func(void*) {
    ssize_t redirect_size;
    char buf[2048];
    while ((redirect_size = read(pipe_stderr[0], buf, sizeof(buf) - 1)) > 0) {
        if (buf[redirect_size - 1] == '\n') --redirect_size;
        buf[redirect_size] = 0;
        __android_log_write(ANDROID_LOG_ERROR, "NODEJS-CONSOLE", buf);
    }
    return nullptr;
}

static void* thread_stdout_func(void*) {
    ssize_t redirect_size;
    char buf[2048];
    while ((redirect_size = read(pipe_stdout[0], buf, sizeof(buf) - 1)) > 0) {
        if (buf[redirect_size - 1] == '\n') --redirect_size;
        buf[redirect_size] = 0;
        __android_log_write(ANDROID_LOG_INFO, "NODEJS-CONSOLE", buf);
    }
    return nullptr;
}

static int start_redirecting_stdout_stderr() {
    setvbuf(stdout, nullptr, _IONBF, 0);
    if (pipe(pipe_stdout) != 0) return -1;
    dup2(pipe_stdout[1], STDOUT_FILENO);

    setvbuf(stderr, nullptr, _IONBF, 0);
    if (pipe(pipe_stderr) != 0) return -1;
    dup2(pipe_stderr[1], STDERR_FILENO);

    if (pthread_create(&thread_stdout, nullptr, thread_stdout_func, nullptr) == -1) return -1;
    pthread_detach(thread_stdout);

    if (pthread_create(&thread_stderr, nullptr, thread_stderr_func, nullptr) == -1) return -1;
    pthread_detach(thread_stderr);

    return 0;
}

#if defined(__arm__)
    #define CURRENT_ABI_NAME "armeabi-v7a"
#elif defined(__aarch64__)
    #define CURRENT_ABI_NAME "arm64-v8a"
#elif defined(__i386__)
    #define CURRENT_ABI_NAME "x86"
#elif defined(__x86_64__)
    #define CURRENT_ABI_NAME "x86_64"
#else
    #define CURRENT_ABI_NAME "unknown"
#endif

extern "C" {

JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM* vm, void* reserved) {
    g_jvm = vm;
    JNIEnv* env = nullptr;
    if (vm->GetEnv((void**)&env, JNI_VERSION_1_6) != JNI_OK) {
        return JNI_ERR;
    }
    jclass localClass = env->FindClass("com/example/cookiebrowser/core/NodeRuntimeManager");
    if (localClass != nullptr) {
        g_managerClass = (jclass)env->NewGlobalRef(localClass);
        g_onNodeMessageMethod = env->GetStaticMethodID(g_managerClass, "onNodeMessageReceived", "(Ljava/lang/String;Ljava/lang/String;)V");
        env->DeleteLocalRef(localClass);
    }
    return JNI_VERSION_1_6;
}

JNIEXPORT void JNICALL
Java_com_example_cookiebrowser_core_NodeRuntimeManager_sendMessageToNodeChannel(
        JNIEnv *env,
        jclass /* clazz */,
        jstring channelName,
        jstring msg) {
    if (!channelName || !msg) return;
    const char* nativeChannelName = env->GetStringUTFChars(channelName, nullptr);
    const char* nativeMessage = env->GetStringUTFChars(msg, nullptr);
    node_bridge_notify(nativeChannelName, nativeMessage);
    env->ReleaseStringUTFChars(channelName, nativeChannelName);
    env->ReleaseStringUTFChars(msg, nativeMessage);
}

JNIEXPORT jstring JNICALL
Java_com_example_cookiebrowser_core_NodeRuntimeManager_getCurrentABIName(
        JNIEnv *env,
        jclass /* clazz */) {
    return env->NewStringUTF(CURRENT_ABI_NAME);
}

JNIEXPORT void JNICALL
Java_com_example_cookiebrowser_core_NodeRuntimeManager_registerNodeDataDirPath(
        JNIEnv *env,
        jclass /* clazz */,
        jstring dataDir) {
    if (!dataDir) return;
    const char* nativeDataDir = env->GetStringUTFChars(dataDir, nullptr);
    node_register_data_dir_path(nativeDataDir);
    env->ReleaseStringUTFChars(dataDir, nativeDataDir);
}

JNIEXPORT jint JNICALL
Java_com_example_cookiebrowser_core_NodeRuntimeManager_startNodeWithArguments(
        JNIEnv *env,
        jclass /* clazz */,
        jobjectArray arguments,
        jstring modulesPath,
        jboolean option_redirectOutputToLogcat) {

    if (modulesPath) {
        const char* path_path = env->GetStringUTFChars(modulesPath, nullptr);
        setenv("NODE_PATH", path_path, 1);
        env->ReleaseStringUTFChars(modulesPath, path_path);
    }

    jsize argument_count = env->GetArrayLength(arguments);

    int c_arguments_size = 0;
    for (int i = 0; i < argument_count; i++) {
        jstring j_arg = (jstring)env->GetObjectArrayElement(arguments, i);
        const char* arg_str = env->GetStringUTFChars(j_arg, nullptr);
        c_arguments_size += strlen(arg_str) + 1;
        env->ReleaseStringUTFChars(j_arg, arg_str);
        env->DeleteLocalRef(j_arg);
    }

    char* args_buffer = (char*)calloc(c_arguments_size, sizeof(char));
    char** argv = (char**)calloc(argument_count, sizeof(char*));

    char* current_args_position = args_buffer;
    for (int i = 0; i < argument_count; i++) {
        jstring j_arg = (jstring)env->GetObjectArrayElement(arguments, i);
        const char* arg_str = env->GetStringUTFChars(j_arg, nullptr);
        size_t len = strlen(arg_str);
        strncpy(current_args_position, arg_str, len);
        argv[i] = current_args_position;
        current_args_position += len + 1;
        env->ReleaseStringUTFChars(j_arg, arg_str);
        env->DeleteLocalRef(j_arg);
    }

    node_register_bridge_cb(&rcv_message);

    if (option_redirectOutputToLogcat) {
        if (start_redirecting_stdout_stderr() == -1) {
            LOGE("Failed to redirect stdout/stderr to logcat");
        }
    }

    LOGI("Starting Node.js runtime with %d arguments...", argument_count);
    int exit_code = node::Start(argument_count, argv);
    LOGI("Node.js runtime exited with code: %d", exit_code);

    free(args_buffer);
    free(argv);

    return (jint)exit_code;
}

} // extern "C"
