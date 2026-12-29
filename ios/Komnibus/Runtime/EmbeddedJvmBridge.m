#import "EmbeddedJvmBridge.h"

#import <dlfcn.h>
#import <pthread.h>
#import <stdint.h>
#import <stdlib.h>
#import <string.h>

// Minimal JNI 1.8/21 ABI structs so iOS builds cleanly without needing a host JDK jni.h.
typedef int32_t jint_k;
typedef void *jobject_k;
typedef jobject_k jclass_k;
typedef jobject_k jstring_k;
typedef jobject_k jarray_k;
typedef jarray_k jobjectArray_k;
typedef void *jmethodID_k;
typedef unsigned char jboolean_k;

typedef struct {
    char *optionString;
    void *extraInfo;
} JavaVMOption_k;

typedef struct {
    jint_k version;
    jint_k nOptions;
    JavaVMOption_k *options;
    jboolean_k ignoreUnrecognized;
} JavaVMInitArgs_k;

struct JNINativeInterface_k;
typedef const struct JNINativeInterface_k *JNIEnv_k;

struct JNIInvokeInterface_k;
typedef const struct JNIInvokeInterface_k *JavaVM_k;

// Offsets match the official JNI Specification function table.
struct JNINativeInterface_k {
    void *reserved[6];
    jclass_k (*FindClass)(JNIEnv_k *env, const char *name);
    void *pad1[106];
    jmethodID_k (*GetStaticMethodID)(JNIEnv_k *env, jclass_k clazz, const char *name, const char *sig);
    void *pad2[27];
    void (*CallStaticVoidMethod)(JNIEnv_k *env, jclass_k cls, jmethodID_k methodID, ...);
    void *pad3[30];
    jobjectArray_k (*NewObjectArray)(JNIEnv_k *env, jint_k len, jclass_k clazz, jobject_k init);
};

typedef jint_k (*CreateJavaVM_fn)(JavaVM_k **pvm, void **penv, void *args);

static BOOL gJvmStarted = NO;
static pthread_mutex_t gJvmMutex = PTHREAD_MUTEX_INITIALIZER;

typedef struct {
    char *libJvmPath;
    char *jarPath;
    char *rootDir;
    NSInteger port;
} LaunchParams;

static void *jvm_thread_main(void *ctx) {
    LaunchParams *params = (LaunchParams *)ctx;
    void *handle = dlopen(params->libJvmPath, RTLD_NOW | RTLD_GLOBAL);
    if (!handle) {
        NSLog(@"[KomnibusJVM] dlopen failed for %s: %s", params->libJvmPath, dlerror());
        goto cleanup;
    }

    CreateJavaVM_fn createVM = (CreateJavaVM_fn)dlsym(handle, "JNI_CreateJavaVM");
    if (!createVM) {
        NSLog(@"[KomnibusJVM] dlsym(JNI_CreateJavaVM) failed: %s", dlerror());
        goto cleanup;
    }

    char optClasspath[2048];
    char optRootDir[2048];
    char optPort[128];
    snprintf(optClasspath, sizeof(optClasspath), "-Djava.class.path=%s", params->jarPath);
    snprintf(optRootDir, sizeof(optRootDir), "-Dsuwayomi.tachidesk.config.server.rootDir=%s", params->rootDir);
    snprintf(optPort, sizeof(optPort), "-Dsuwayomi.tachidesk.config.server.port=%ld", (long)params->port);

    JavaVMOption_k options[] = {
        { optClasspath, NULL },
        { "-Xmx384m", NULL },
        { "-Xms64m", NULL },
        { "-XX:+UseSerialGC", NULL },
        { "-Djava.awt.headless=true", NULL },
        { "-Dsuwayomi.tachidesk.config.server.ip=127.0.0.1", NULL },
        { optPort, NULL },
        { "-Dsuwayomi.tachidesk.config.server.webUIEnabled=false", NULL },
        { "-Dsuwayomi.tachidesk.config.server.systemTrayEnabled=false", NULL },
        { "-Dsuwayomi.tachidesk.config.server.initialOpenInBrowserEnabled=false", NULL },
        { optRootDir, NULL },
    };

    JavaVMInitArgs_k vmArgs;
    vmArgs.version = 0x00010008; // JNI_VERSION_1_8 (accepted by JDK 21)
    vmArgs.nOptions = (jint_k)(sizeof(options) / sizeof(options[0]));
    vmArgs.options = options;
    vmArgs.ignoreUnrecognized = 1;

    JavaVM_k *vm = NULL;
    JNIEnv_k *env = NULL;
    jint_k rc = createVM(&vm, (void **)&env, &vmArgs);
    if (rc != 0 || env == NULL || *env == NULL) {
        NSLog(@"[KomnibusJVM] JNI_CreateJavaVM failed with code %d", rc);
        goto cleanup;
    }

    jclass_k mainClass = (*env)->FindClass(env, "suwayomi/tachidesk/MainKt");
    if (!mainClass) {
        NSLog(@"[KomnibusJVM] Could not find class suwayomi/tachidesk/MainKt");
        goto cleanup;
    }
    jmethodID_k mainMethod = (*env)->GetStaticMethodID(env, mainClass, "main", "([Ljava/lang/String;)V");
    if (!mainMethod) {
        NSLog(@"[KomnibusJVM] Could not find MainKt.main([Ljava/lang/String;)V");
        goto cleanup;
    }
    jclass_k stringClass = (*env)->FindClass(env, "java/lang/String");
    jobjectArray_k emptyArgs = (*env)->NewObjectArray(env, 0, stringClass, NULL);
    (*env)->CallStaticVoidMethod(env, mainClass, mainMethod, emptyArgs);

cleanup:
    free(params->libJvmPath);
    free(params->jarPath);
    free(params->rootDir);
    free(params);
    return NULL;
}

@implementation EmbeddedJvmBridge

+ (BOOL)isJvmStarted {
    pthread_mutex_lock(&gJvmMutex);
    BOOL started = gJvmStarted;
    pthread_mutex_unlock(&gJvmMutex);
    return started;
}

+ (BOOL)startSuwayomiWithJreDir:(NSString *)jreDir
                        jarPath:(NSString *)jarPath
                        rootDir:(NSString *)rootDir
                           port:(NSInteger)port
                          error:(NSError **)error {
    pthread_mutex_lock(&gJvmMutex);
    if (gJvmStarted) {
        pthread_mutex_unlock(&gJvmMutex);
        return YES;
    }

    NSFileManager *fm = [NSFileManager defaultManager];
    NSArray<NSString *> *candidates = @[
        [jreDir stringByAppendingPathComponent:@"lib/zero/libjvm.dylib"],
        [jreDir stringByAppendingPathComponent:@"lib/server/libjvm.dylib"],
        [jreDir stringByAppendingPathComponent:@"libjvm.dylib"],
    ];
    NSString *resolvedLibJvm = nil;
    for (NSString *path in candidates) {
        if ([fm fileExistsAtPath:path]) {
            resolvedLibJvm = path;
            break;
        }
    }

    if (!resolvedLibJvm) {
        pthread_mutex_unlock(&gJvmMutex);
        if (error) {
            *error = [NSError errorWithDomain:@"KomnibusJVM"
                                         code:1
                                     userInfo:@{NSLocalizedDescriptionKey: @"Embedded libjvm.dylib not found in JRE directory."}];
        }
        return NO;
    }

    if (![fm fileExistsAtPath:jarPath]) {
        pthread_mutex_unlock(&gJvmMutex);
        if (error) {
            *error = [NSError errorWithDomain:@"KomnibusJVM"
                                         code:2
                                     userInfo:@{NSLocalizedDescriptionKey: @"Embedded suwayomi-server.jar not found."}];
        }
        return NO;
    }

    [fm createDirectoryAtPath:rootDir withIntermediateDirectories:YES attributes:nil error:nil];

    LaunchParams *params = (LaunchParams *)calloc(1, sizeof(LaunchParams));
    params->libJvmPath = strdup(resolvedLibJvm.UTF8String);
    params->jarPath = strdup(jarPath.UTF8String);
    params->rootDir = strdup(rootDir.UTF8String);
    params->port = port;

    pthread_attr_t attr;
    pthread_attr_init(&attr);
    pthread_attr_setdetachstate(&attr, PTHREAD_CREATE_DETACHED);
    pthread_attr_setstacksize(&attr, 2 * 1024 * 1024);

    pthread_t thread;
    int createRc = pthread_create(&thread, &attr, jvm_thread_main, params);
    pthread_attr_destroy(&attr);

    if (createRc != 0) {
        free(params->libJvmPath);
        free(params->jarPath);
        free(params->rootDir);
        free(params);
        pthread_mutex_unlock(&gJvmMutex);
        if (error) {
            *error = [NSError errorWithDomain:@"KomnibusJVM"
                                         code:3
                                     userInfo:@{NSLocalizedDescriptionKey: @"Failed to spawn JVM background thread."}];
        }
        return NO;
    }

    gJvmStarted = YES;
    pthread_mutex_unlock(&gJvmMutex);
    return YES;
}

@end
