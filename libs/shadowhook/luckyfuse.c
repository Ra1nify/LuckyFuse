#include <jni.h>
#include <link.h>
#include <stdbool.h>
#include <stdint.h>
#include <stdio.h>
#include <string.h>
#include <android/log.h>

#include "shadowhook.h"

#define TAG "LuckyFuseNative"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)

// The guard issues exit_group through a `blr` to a syscall trampoline, preceded by
// `mov w0, #94` (exit_group) + `mov w1, wzr` (status 0). Fixed file offsets for these
// sites drift on every guard rebuild (0x164E8/0x14F00 pointed at unrelated code in the
// 9.22.0 build), so the sites are located by pattern at load time instead:
//
//   movz w0, #94    0x52800BC0
//   mov  w1, wzr    0x2A1F03E1
//   blr  Xn         0xD63F0000 (masked)
//
// In the 9.22.0 build this yields exactly two sites (file offsets 0x146E4 blr x19 and
// 0x15C58 blr x21); the sequence occurs nowhere else in .text.

#define GUARD_NAME "libbiliroamingx.so"

#define MOVZ_W0_94 0x52800BC0u
#define MOV_W1_WZR 0x2A1F03E1u
#define BLR_MASK 0xFFFFFC1Fu
#define BLR_OPCODE 0xD63F0000u

#define MAX_EXIT_SITES 4

static volatile bool registered = false;
static volatile bool installed = false;
static volatile int blocked = 0;

static void *exit_stubs[MAX_EXIT_SITES];
static int exit_stub_count = 0;

// Skips the intercepted `blr`: running it would jump into the guard's exit path.
//
// `x0` is set to 0 so the code after the call reads a successful `syscall` result. The instruction
// that follows each site calls into a helper with that value, and leaving the syscall number there
// makes the helper take a different branch.
static void on_exit_blr(shadowhook_cpu_context_t *ctx, void *data) {
    (void) data;
    blocked++;
    ctx->regs[0] = 0;
    ctx->pc += 4;
}

static bool is_blr(uint32_t word) {
    return (word & BLR_MASK) == BLR_OPCODE;
}

// Scans the executable segments of the guard image for exit_group call sites
// (movz w0,#94; mov w1,wzr; blr) and intercepts each `blr`.
static int install_on_image(const struct dl_phdr_info *info) {
    if (installed) return 0;

    uintptr_t site_addrs[MAX_EXIT_SITES];
    int site_count = 0;

    for (size_t s = 0; s < info->dlpi_phnum; s++) {
        const ElfW(Phdr) *phdr = &info->dlpi_phdr[s];
        if (phdr->p_type != PT_LOAD || !(phdr->p_flags & PF_X)) continue;

        const uint32_t *words = (const uint32_t *) (info->dlpi_addr + phdr->p_vaddr);
        size_t word_count = phdr->p_filesz / sizeof(uint32_t);
        for (size_t i = 0; i + 2 < word_count; i++) {
            if (words[i] != MOVZ_W0_94 || words[i + 1] != MOV_W1_WZR || !is_blr(words[i + 2])) {
                continue;
            }
            if (site_count < MAX_EXIT_SITES) {
                site_addrs[site_count] = info->dlpi_addr + phdr->p_vaddr + (i + 2) * sizeof(uint32_t);
            }
            site_count++;
        }
    }

    if (site_count == 0) {
        LOGE("no exit_group sites matched the pattern; guard exit block not installed");
        return -2;
    }
    if (site_count > MAX_EXIT_SITES) {
        LOGE("too many exit_group pattern matches (%d > %d); refusing to install",
             site_count, MAX_EXIT_SITES);
        return -3;
    }

    for (int i = 0; i < site_count; i++) {
        void *stub = shadowhook_intercept_instr_addr((void *) site_addrs[i], on_exit_blr, NULL,
                                                    SHADOWHOOK_INTERCEPT_DEFAULT);
        if (stub == NULL) {
            int err = shadowhook_get_errno();
            LOGE("intercept 0x%lx failed: %d (%s)", (unsigned long) site_addrs[i], err,
                 shadowhook_to_errmsg(err));
            for (int j = 0; j < exit_stub_count; j++) {
                shadowhook_unintercept(exit_stubs[j]);
                exit_stubs[j] = NULL;
            }
            exit_stub_count = 0;
            return err;
        }
        exit_stubs[exit_stub_count++] = stub;
        LOGI("exit site intercepted at image offset 0x%lx",
             (unsigned long) (site_addrs[i] - info->dlpi_addr));
    }

    installed = true;
    LOGI("guard exit block installed: %d site(s), base=0x%lx",
         site_count, (unsigned long) info->dlpi_addr);
    return 0;
}

// Runs after the new image's .init/.init_array, so the guard is fully mapped here.
static void on_dl_init(struct dl_phdr_info *info, size_t size, void *data) {
    (void) size;
    (void) data;
    if (info == NULL || info->dlpi_name == NULL) return;
    if (strstr(info->dlpi_name, GUARD_NAME) == NULL) return;
    if (info->dlpi_addr == 0) return;

    install_on_image(info);
}

// Registers the dl-init callback that installs the interceptors once the guard is mapped.
//
// Returns 0 on success, or a negative errno on failure.
JNIEXPORT jint JNICALL
Java_io_github_ra1nify_luckyfuse_xposed_hook_NativePatch_installGuardExitBlockNative(
        JNIEnv *env, jclass clazz) {
    (void) env;
    (void) clazz;

    if (registered) return installed ? 0 : -4;

    int rc = shadowhook_init(SHADOWHOOK_MODE_SHARED, false);
    if (rc != 0) {
        LOGE("shadowhook_init failed: %d (%s)", rc,
             shadowhook_to_errmsg(shadowhook_get_init_errno()));
        return rc;
    }

    rc = shadowhook_register_dl_init_callback(on_dl_init, NULL, NULL);
    if (rc != 0) {
        LOGE("register_dl_init_callback failed: %d", rc);
        return rc;
    }

    registered = true;
    return 0;
}

// Removes both interceptors and the dl-init registration. Required before a hot reload
// is approved: the old generation's JNI callbacks must not outlive its classloader.
//
// Returns 0 when everything was removed, or a negative errno from the failing call.
JNIEXPORT jint JNICALL
Java_io_github_ra1nify_luckyfuse_xposed_hook_NativePatch_uninstallGuardExitBlockNative(
        JNIEnv *env, jclass clazz) {
    (void) env;
    (void) clazz;

    int rc = 0;
    for (int i = 0; i < exit_stub_count; i++) {
        if (exit_stubs[i] == NULL) continue;
        rc = shadowhook_unintercept(exit_stubs[i]);
        if (rc != 0) {
            LOGE("unintercept site %d failed: %d (%s)", i, rc, shadowhook_to_errmsg(rc));
            return rc;
        }
        exit_stubs[i] = NULL;
    }
    exit_stub_count = 0;
    if (registered) {
        rc = shadowhook_unregister_dl_init_callback(on_dl_init, NULL, NULL);
        if (rc != 0) {
            LOGE("unregister_dl_init_callback failed: %d", rc);
            return rc;
        }
        registered = false;
    }
    installed = false;
    LOGI("guard exit block uninstalled");
    return 0;
}

JNIEXPORT jint JNICALL
Java_io_github_ra1nify_luckyfuse_xposed_hook_NativePatch_blockedExitCountNative(
        JNIEnv *env, jclass clazz) {
    (void) env;
    (void) clazz;
    return blocked;
}

JNIEXPORT jstring JNICALL
Java_io_github_ra1nify_luckyfuse_xposed_hook_NativePatch_versionNative(
        JNIEnv *env, jclass clazz) {
    (void) clazz;
    const char *version = shadowhook_get_version();
    return (*env)->NewStringUTF(env, version == NULL ? "unknown" : version);
}
