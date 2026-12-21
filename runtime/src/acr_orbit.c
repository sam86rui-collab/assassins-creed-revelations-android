/*
 * acr_orbit.c - Clean-room offline implementation of ubiorbitapi_r2_loader.dll
 * and uplay_r1_loader.dll for Assassin's Creed: Revelations.
 */
#define _GNU_SOURCE
#include "tmrt.h"
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <dirent.h>
#include <sys/stat.h>
#include <unistd.h>

extern char g_user_dir[];   /* k32_file.c */

/* ------------------------------------------------ queued async callbacks */
typedef struct {
    int used;
    uint32_t listener;
    int nargs;
    uint32_t args[5];
} orbit_cb;

#define MAX_CBS 128
static orbit_cb g_cbs[MAX_CBS];
static uint32_t g_next_req_id = 1;
static uint32_t g_orbit_impl;

static void queue_cb(uint32_t listener, int nargs, uint32_t a0, uint32_t a1, uint32_t a2, uint32_t a3, uint32_t a4) {
    if (!listener) return;
    for (int i = 0; i < MAX_CBS; i++) {
        if (!g_cbs[i].used) {
            g_cbs[i].used = 1;
            g_cbs[i].listener = listener;
            g_cbs[i].nargs = nargs;
            g_cbs[i].args[0] = a0; g_cbs[i].args[1] = a1; g_cbs[i].args[2] = a2;
            g_cbs[i].args[3] = a3; g_cbs[i].args[4] = a4;
            return;
        }
    }
    TM_WARN("orbit: callback queue full");
}

static void invoke_listener(uint32_t listener, int nargs, const uint32_t *a) {
    uint32_t vt = rd32(listener);
    uint32_t fn = vt ? rd32(vt) : 0;
    if (!fn) return;
    uint32_t saved_ecx = g_ecx;
    g_ecx = listener;
    switch (nargs) {
    case 1: tm_call_guest(fn, 1, a[0]); break;
    case 2: tm_call_guest(fn, 2, a[0], a[1]); break;
    case 3: tm_call_guest(fn, 3, a[0], a[1], a[2]); break;
    case 4: tm_call_guest(fn, 4, a[0], a[1], a[2], a[3]); break;
    case 5: tm_call_guest(fn, 5, a[0], a[1], a[2], a[3], a[4]); break;
    default: tm_call_guest(fn, 0); break;
    }
    g_ecx = saved_ecx;
}

/* ------------------------------------------------ local savegame storage */
static void saves_dir(uint32_t prod, char *out, size_t cap) {
    char base[1024];
    snprintf(base, sizeof base, "%s/Saves", g_user_dir);
    mkdir(base, 0755);
    snprintf(out, cap, "%s/%u", base, prod);
    mkdir(out, 0755);
}

static void save_path(uint32_t prod, uint32_t id, const char *ext, char *out, size_t cap) {
    char dir[1060];
    saves_dir(prod, dir, sizeof dir);
    snprintf(out, cap, "%s/%u.%s", dir, id, ext);
}

typedef struct {
    int used;
    uint32_t prod, id;
    uint32_t guest_obj;
    uint8_t *data;
    size_t size;
} orbit_reader;

typedef struct {
    int used;
    uint32_t prod, id;
    uint32_t guest_obj;
    uint8_t *data;
    size_t size, cap;
    uint16_t name_w[128];
} orbit_writer;

typedef struct {
    int used;
    uint32_t prod, id, size;
    uint32_t name_guest;
} orbit_info;

#define MAX_RW   32
#define MAX_INFO 64
static orbit_reader g_readers[MAX_RW];
static orbit_writer g_writers[MAX_RW];
static orbit_info   g_infos[MAX_INFO];
static uint32_t     g_list_arr;

#define H_READER 0x6F010000u
#define H_WRITER 0x6F020000u
#define H_INFO   0x6F030000u

static orbit_reader *reader_from_this(uint32_t self) {
    if (!self) return NULL;
    uint32_t h = self;
    if (h < H_READER || h >= H_READER + MAX_RW) h = rd32(self);
    uint32_t idx = h - H_READER;
    return (idx < MAX_RW && g_readers[idx].used) ? &g_readers[idx] : NULL;
}

static orbit_writer *writer_from_this(uint32_t self) {
    if (!self) return NULL;
    uint32_t h = self;
    if (h < H_WRITER || h >= H_WRITER + MAX_RW) h = rd32(self);
    uint32_t idx = h - H_WRITER;
    return (idx < MAX_RW && g_writers[idx].used) ? &g_writers[idx] : NULL;
}

static orbit_info *info_from_this(uint32_t self) {
    if (!self) return NULL;
    uint32_t h = self;
    if (h < H_INFO || h >= H_INFO + MAX_INFO) h = rd32(self);
    uint32_t idx = h - H_INFO;
    return (idx < MAX_INFO && g_infos[idx].used) ? &g_infos[idx] : NULL;
}

/* ------------------------------------------------ OrbitClient C++ __thiscall shims */
static void shim_OrbitClient_ctor(void) {
    if (!g_orbit_impl) {
        g_orbit_impl = tm_galloc(64);
        memset(G2H(g_orbit_impl), 0, 64);
    }
    if (g_ecx) wr32(g_ecx, g_orbit_impl);
    TM_INFO("orbit: OrbitClient::OrbitClient(this=%08X)", g_ecx);
    RET(g_ecx, 0);
}

static void shim_OrbitClient_dtor(void) {
    TM_INFO("orbit: OrbitClient::~OrbitClient(this=%08X)", g_ecx);
    RET(0, 0);
}

static void shim_OrbitClient_GetInstallationErrorNum(void) { RET(0, 0); }

static void shim_OrbitClient_GetInstallationErrorString(void) {
    static uint32_t empty_w;
    if (!empty_w) { empty_w = tm_galloc(4); wr16(empty_w, 0); }
    RET(empty_w, 1);
}

static void shim_OrbitClient_Update(void) {
    orbit_cb snap[MAX_CBS];
    int n = 0;
    for (int i = 0; i < MAX_CBS; i++) {
        if (g_cbs[i].used) {
            snap[n++] = g_cbs[i];
            g_cbs[i].used = 0;
        }
    }
    for (int i = 0; i < n; i++) {
        invoke_listener(snap[i].listener, snap[i].nargs, snap[i].args);
    }
    RET(0, 0);
}

static void shim_OrbitClient_StartProcess(void) {
    TM_INFO("orbit: StartProcess() ignored");
    RET(0, 3);
}

static void shim_OrbitClient_StartLauncher(void) {
    TM_INFO("orbit: StartLauncher(prod=%u, lang=%u) -> 0 (continue)", ARG(0), ARG(1));
    RET(0, 4);
}

static void shim_OrbitClient_GetRequestUniqueId(void) { RET(g_next_req_id++, 0); }

static void shim_OrbitClient_GetLoginDetails(void) {
    uint32_t req = ARG(0), lst = ARG(1);
    static uint32_t s_acc, s_usr_w, s_pwd;
    if (!s_acc) {
        s_acc = tm_gstrdup("offline_player");
        s_usr_w = tm_gwstrdup_utf8("Ezio");
        s_pwd = tm_gstrdup("offline");
    }
    TM_INFO("orbit: GetLoginDetails(req=%u, listener=%08X)", req, lst);
    queue_cb(lst, 4, req, s_acc, s_usr_w, s_pwd, 0);
    RET(0, 2);
}

static void shim_OrbitClient_GetSavegameList(void) {
    uint32_t req = ARG(0), lst = ARG(1), prod = ARG(2);
    char dir[1060];
    saves_dir(prod, dir, sizeof dir);
    for (int i = 0; i < MAX_INFO; i++) {
        if (g_infos[i].used && g_infos[i].name_guest) tm_gfree(g_infos[i].name_guest);
        g_infos[i].used = 0;
        g_infos[i].name_guest = 0;
    }
    uint32_t count = 0;
    if (!g_list_arr) g_list_arr = tm_galloc(MAX_INFO * 4);
    DIR *d = opendir(dir);
    if (d) {
        struct dirent *de;
        while ((de = readdir(d)) != NULL && count < MAX_INFO) {
            unsigned id = 0;
            char tail[8] = {0};
            if (sscanf(de->d_name, "%u.%7s", &id, tail) == 2 && !strcmp(tail, "sav")) {
                char p[1200];
                snprintf(p, sizeof p, "%s/%s", dir, de->d_name);
                struct stat st;
                if (stat(p, &st) == 0 && st.st_size > 0) {
                    orbit_info *inf = &g_infos[count];
                    inf->used = 1;
                    inf->prod = prod;
                    inf->id = id;
                    inf->size = (uint32_t)st.st_size;
                    inf->name_guest = tm_galloc(256);
                    memset(G2H(inf->name_guest), 0, 256);
                    char np[1200];
                    save_path(prod, id, "name", np, sizeof np);
                    FILE *nf = fopen(np, "rb");
                    if (nf) {
                        size_t r = fread(G2H(inf->name_guest), 1, 254, nf);
                        (void)r;
                        fclose(nf);
                    } else {
                        char defn[32]; snprintf(defn, sizeof defn, "Save %u", id);
                        tm_u2w(defn, inf->name_guest, 127);
                    }
                    wr32(g_list_arr + 4 * count, H_INFO + count);
                    count++;
                }
            }
        }
        closedir(d);
    }
    TM_INFO("orbit: GetSavegameList(req=%u, prod=%u) -> %u saves", req, prod, count);
    queue_cb(lst, 3, req, g_list_arr, count, 0, 0);
    RET(0, 3);
}

static void shim_OrbitClient_GetSavegameReader(void) {
    uint32_t req = ARG(0), lst = ARG(1), prod = ARG(2), id = ARG(3);
    char p[1200];
    save_path(prod, id, "sav", p, sizeof p);
    FILE *f = fopen(p, "rb");
    if (!f) {
        TM_INFO("orbit: GetSavegameReader(prod=%u, id=%u) -> not found", prod, id);
        queue_cb(lst, 3, req, 1, 0, 0, 0);
        RET(0, 4);
    }
    fseek(f, 0, SEEK_END); long sz = ftell(f); fseek(f, 0, SEEK_SET);
    int slot = -1;
    for (int i = 0; i < MAX_RW; i++) if (!g_readers[i].used) { slot = i; break; }
    if (slot < 0 || sz < 0) {
        fclose(f);
        queue_cb(lst, 3, req, 1, 0, 0, 0);
        RET(0, 4);
    }
    g_readers[slot].used = 1;
    g_readers[slot].prod = prod;
    g_readers[slot].id = id;
    g_readers[slot].size = (size_t)sz;
    g_readers[slot].data = malloc((size_t)sz + 1);
    if (sz > 0) { size_t r = fread(g_readers[slot].data, 1, (size_t)sz, f); (void)r; }
    fclose(f);
    if (!g_readers[slot].guest_obj) g_readers[slot].guest_obj = tm_galloc(8);
    wr32(g_readers[slot].guest_obj, H_READER + (uint32_t)slot);
    TM_INFO("orbit: GetSavegameReader(prod=%u, id=%u) -> obj=%08X (%ld bytes)", prod, id, g_readers[slot].guest_obj, sz);
    queue_cb(lst, 3, req, 0, g_readers[slot].guest_obj, 0, 0);
    RET(0, 4);
}

static void shim_OrbitClient_GetSavegameWriter(void) {
    uint32_t req = ARG(0), lst = ARG(1), prod = ARG(2), id = ARG(3);
    int slot = -1;
    for (int i = 0; i < MAX_RW; i++) if (!g_writers[i].used) { slot = i; break; }
    if (slot < 0) {
        queue_cb(lst, 3, req, 1, 0, 0, 0);
        RET(0, 5);
    }
    uint32_t obj = g_writers[slot].guest_obj;
    memset(&g_writers[slot], 0, sizeof g_writers[slot]);
    g_writers[slot].used = 1;
    g_writers[slot].prod = prod;
    g_writers[slot].id = id;
    if (!obj) obj = tm_galloc(8);
    g_writers[slot].guest_obj = obj;
    wr32(obj, H_WRITER + (uint32_t)slot);
    TM_INFO("orbit: GetSavegameWriter(prod=%u, id=%u) -> obj=%08X", prod, id, obj);
    queue_cb(lst, 3, req, 0, obj, 0, 0);
    RET(0, 5);
}

static void shim_OrbitClient_RemoveSavegame(void) {
