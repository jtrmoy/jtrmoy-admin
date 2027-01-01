#include "jshare_mtp.h"

#include <libmtp.h>
#include <libusb.h>

#include <ctype.h>
#include <errno.h>
#include <fcntl.h>
#include <stdarg.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <strings.h>
#include <sys/stat.h>
#include <time.h>
#include <unistd.h>

#ifndef SF_DATALESS
#define SF_DATALESS 0x40000000
#endif

static char g_last_error[512];
static char g_log_path[1024];
static int g_inited = 0;
static libusb_context *g_usb = NULL;

static void set_error(const char *msg);

static void ensure_log_path(void) {
    if (g_log_path[0] != '\0') {
        return;
    }
    const char *home = getenv("HOME");
    if (home == NULL || home[0] == '\0') {
        home = "/tmp";
    }
    snprintf(g_log_path, sizeof(g_log_path), "%s/Library/Logs/JShare/jshare.log", home);
}

static void jshare_log(const char *fmt, ...) {
    ensure_log_path();
    char dir[1024];
    snprintf(dir, sizeof(dir), "%s", g_log_path);
    char *slash = strrchr(dir, '/');
    if (slash != NULL) {
        *slash = '\0';
        char parent[1024];
        snprintf(parent, sizeof(parent), "%s", dir);
        char *slash2 = strrchr(parent, '/');
        if (slash2 != NULL) {
            *slash2 = '\0';
            mkdir(parent, 0755);
        }
        mkdir(dir, 0755);
    }

    FILE *fp = fopen(g_log_path, "a");
    if (fp == NULL) {
        return;
    }
    time_t now = time(NULL);
    struct tm tm_now;
    localtime_r(&now, &tm_now);
    char stamp[32];
    strftime(stamp, sizeof(stamp), "%Y-%m-%dT%H:%M:%S", &tm_now);
    fprintf(fp, "%s ", stamp);
    va_list args;
    va_start(args, fmt);
    vfprintf(fp, fmt, args);
    va_end(args);
    fputc('\n', fp);
    fclose(fp);
}

static void format_error_stack(LIBMTP_mtpdevice_t *device, char *buf, size_t buflen) {
    if (buflen == 0) {
        return;
    }
    buf[0] = '\0';
    if (device == NULL) {
        return;
    }
    size_t used = 0;
    for (LIBMTP_error_t *err = LIBMTP_Get_Errorstack(device); err != NULL; err = err->next) {
        const char *text = err->error_text != NULL ? err->error_text : "";
        int n = snprintf(buf + used, buflen - used, "%s%s", used == 0 ? "" : " | ", text);
        if (n < 0 || (size_t)n >= buflen - used) {
            buf[buflen - 1] = '\0';
            return;
        }
        used += (size_t)n;
    }
}

static void log_transfer_failure(LIBMTP_mtpdevice_t *device, const char *op,
                                 uint32_t storage_id, uint32_t parent_id,
                                 const char *filename, uint64_t size) {
    char stack[2048];
    format_error_stack(device, stack, sizeof(stack));
    jshare_log("%s failed storage=%u parent=%u name=%s size=%llu error=%s stack=%s",
               op,
               storage_id,
               parent_id,
               filename != NULL ? filename : "",
               (unsigned long long)size,
               g_last_error,
               stack[0] != '\0' ? stack : "(empty)");
}

uint32_t jshare_mtp_object_compressed_size(uint64_t file_size) {
    if (file_size > 0xffffffffULL) {
        return 0xffffffffu;
    }
    return (uint32_t)file_size;
}

uint32_t jshare_mtp_parent_for_send(uint32_t parent_id) {
    if (parent_id == 0 || parent_id == 0xffffffffu) {
        return 0;
    }
    return parent_id;
}

const char *jshare_mtp_log_path(void) {
    ensure_log_path();
    return g_log_path;
}

void jshare_mtp_clear_errors(void *device) {
    if (device != NULL) {
        LIBMTP_Clear_Errorstack((LIBMTP_mtpdevice_t *)device);
    }
    set_error(NULL);
}

static void set_error(const char *msg) {
    if (msg == NULL) {
        g_last_error[0] = '\0';
        return;
    }
    snprintf(g_last_error, sizeof(g_last_error), "%s", msg);
}

static void set_error_from_device(LIBMTP_mtpdevice_t *device, const char *fallback) {
    if (device != NULL) {
        LIBMTP_error_t *err = LIBMTP_Get_Errorstack(device);
        if (err != NULL && err->error_text != NULL) {
            set_error(err->error_text);
            LIBMTP_Clear_Errorstack(device);
            return;
        }
        LIBMTP_Clear_Errorstack(device);
    }
    set_error(fallback);
}

static void copy_cstr(char *dst, size_t dstlen, const char *src) {
    if (dstlen == 0) {
        return;
    }
    if (src == NULL) {
        dst[0] = '\0';
        return;
    }
    snprintf(dst, dstlen, "%s", src);
}

static int contains_ci(const char *hay, const char *needle) {
    if (hay == NULL || needle == NULL || needle[0] == '\0') {
        return 0;
    }
    size_t nlen = strlen(needle);
    for (const char *p = hay; *p; p++) {
        size_t i = 0;
        while (i < nlen && p[i] &&
               tolower((unsigned char)p[i]) == tolower((unsigned char)needle[i])) {
            i++;
        }
        if (i == nlen) {
            return 1;
        }
    }
    return 0;
}

static int known_android_vendor(uint16_t vid) {
    switch (vid) {
        case 0x2a70: /* OnePlus */
        case 0x18d1: /* Google */
        case 0x04e8: /* Samsung */
        case 0x2717: /* Xiaomi */
        case 0x22d9: /* Oppo / OnePlus older */
        case 0x2d95: /* vivo */
        case 0x12d1: /* Huawei */
        case 0x054c: /* Sony */
        case 0x1004: /* LG */
        case 0x22b8: /* Motorola */
        case 0x0bb4: /* HTC */
        case 0x17ef: /* Lenovo */
        case 0x0fce: /* Sony Ericsson */
        case 0x19d2: /* ZTE */
        case 0x2ae5: /* Fairphone */
        case 0x2b4c: /* Nothing? */
        case 0x05c6: /* Qualcomm */
        case 0x0e8d: /* MediaTek */
            return 1;
        default:
            return 0;
    }
}

static int looks_android_strings(uint16_t vid, const char *man, const char *prod) {
    if (known_android_vendor(vid)) {
        return 1;
    }
    const char *hints[] = {
        "android", "mtp", "oneplus", "samsung", "pixel", "xiaomi", "oppo",
        "vivo", "huawei", "motorola", "realme", "nothing", "phone", "sm8150",
        NULL
    };
    for (int i = 0; hints[i] != NULL; i++) {
        if (contains_ci(man, hints[i]) || contains_ci(prod, hints[i])) {
            return 1;
        }
    }
    return 0;
}

static int interface_looks_mtp(libusb_device *dev, const struct libusb_interface_descriptor *alt) {
    if (alt->bInterfaceClass == LIBUSB_CLASS_IMAGE &&
        alt->bInterfaceSubClass == 1 &&
        alt->bInterfaceProtocol == 1) {
        return 1;
    }
    if (alt->iInterface == 0) {
        return 0;
    }
    libusb_device_handle *handle = NULL;
    if (libusb_open(dev, &handle) != 0 || handle == NULL) {
        return 0;
    }
    unsigned char buf[128];
    int n = libusb_get_string_descriptor_ascii(handle, alt->iInterface, buf, sizeof(buf));
    libusb_close(handle);
    if (n <= 0) {
        return 0;
    }
    return contains_ci((const char *)buf, "mtp") || contains_ci((const char *)buf, "ptp");
}

static int device_has_mtp(libusb_device *dev) {
    struct libusb_config_descriptor *config = NULL;
    if (libusb_get_active_config_descriptor(dev, &config) != 0 || config == NULL) {
        if (libusb_get_config_descriptor(dev, 0, &config) != 0 || config == NULL) {
            return 0;
        }
    }
    int found = 0;
    for (int i = 0; i < config->bNumInterfaces && !found; i++) {
        const struct libusb_interface *iface = &config->interface[i];
        for (int a = 0; a < iface->num_altsetting; a++) {
            if (interface_looks_mtp(dev, &iface->altsetting[a])) {
                found = 1;
                break;
            }
            const struct libusb_interface_descriptor *alt = &iface->altsetting[a];
            /* Android File Transfer / MTP often uses vendor-specific class 0xff */
            if (alt->bInterfaceClass == 0xff && alt->bNumEndpoints >= 2) {
                found = 1;
                break;
            }
        }
    }
    libusb_free_config_descriptor(config);
    return found;
}

void jshare_mtp_init(void) {
    if (g_inited) {
        return;
    }
    LIBMTP_Init();
    if (g_usb == NULL) {
        libusb_init(&g_usb);
    }
    g_inited = 1;
    set_error(NULL);
}

int jshare_usb_scan(jshare_usb_device **out, int *count) {
    jshare_mtp_init();
    *out = NULL;
    *count = 0;
    if (g_usb == NULL) {
        set_error("Unable to initialize USB.");
        return JSHARE_ERR_GENERAL;
    }

    libusb_device **list = NULL;
    ssize_t n = libusb_get_device_list(g_usb, &list);
    if (n < 0) {
        set_error("Unable to list USB devices.");
        return JSHARE_ERR_GENERAL;
    }

    jshare_usb_device *items = calloc((size_t)n, sizeof(jshare_usb_device));
    if (items == NULL && n > 0) {
        libusb_free_device_list(list, 1);
        set_error("Out of memory.");
        return JSHARE_ERR_GENERAL;
    }

    int kept = 0;
    for (ssize_t i = 0; i < n; i++) {
        libusb_device *dev = list[i];
        struct libusb_device_descriptor desc;
        if (libusb_get_device_descriptor(dev, &desc) != 0) {
            continue;
        }
        if (desc.bDeviceClass == LIBUSB_CLASS_HUB) {
            continue;
        }

        char manufacturer[128] = {0};
        char product[128] = {0};
        libusb_device_handle *handle = NULL;
        if (libusb_open(dev, &handle) == 0 && handle != NULL) {
            if (desc.iManufacturer) {
                libusb_get_string_descriptor_ascii(handle, desc.iManufacturer,
                                                   (unsigned char *)manufacturer,
                                                   sizeof(manufacturer));
            }
            if (desc.iProduct) {
                libusb_get_string_descriptor_ascii(handle, desc.iProduct,
                                                   (unsigned char *)product,
                                                   sizeof(product));
            }
            libusb_close(handle);
        }

        int has_mtp = device_has_mtp(dev);
        int android = looks_android_strings(desc.idVendor, manufacturer, product);
        if (!has_mtp && !android) {
            continue;
        }

        items[kept].vendor_id = desc.idVendor;
        items[kept].product_id = desc.idProduct;
        items[kept].bus = libusb_get_bus_number(dev);
        items[kept].dev = libusb_get_device_address(dev);
        copy_cstr(items[kept].manufacturer, sizeof(items[kept].manufacturer), manufacturer);
        copy_cstr(items[kept].product, sizeof(items[kept].product), product);
        items[kept].has_mtp_interface = has_mtp;
        items[kept].looks_like_android = android || has_mtp;
        kept++;
    }

    libusb_free_device_list(list, 1);
    *out = items;
    *count = kept;
    return JSHARE_OK;
}

int jshare_mtp_detect(jshare_raw_device **out, int *count) {
    jshare_mtp_init();
    *out = NULL;
    *count = 0;

    LIBMTP_raw_device_t *raw = NULL;
    int n = 0;
    LIBMTP_error_number_t err = LIBMTP_Detect_Raw_Devices(&raw, &n);
    if (err == LIBMTP_ERROR_NO_DEVICE_ATTACHED || n == 0) {
        free(raw);
        return JSHARE_ERR_NONE_ATTACHED;
    }
    if (err == LIBMTP_ERROR_CONNECTING) {
        free(raw);
        set_error("Could not connect to the MTP device. Another app may be using it.");
        return JSHARE_ERR_CONNECTING;
    }
    if (err != LIBMTP_ERROR_NONE) {
        free(raw);
        set_error("MTP device detection failed.");
        return JSHARE_ERR_GENERAL;
    }

    jshare_raw_device *items = calloc((size_t)n, sizeof(jshare_raw_device));
    if (items == NULL) {
        free(raw);
        set_error("Out of memory.");
        return JSHARE_ERR_GENERAL;
    }
    for (int i = 0; i < n; i++) {
        items[i].bus = raw[i].bus_location;
        items[i].dev = raw[i].devnum;
        items[i].vendor_id = raw[i].device_entry.vendor_id;
        items[i].product_id = raw[i].device_entry.product_id;
        copy_cstr(items[i].vendor, sizeof(items[i].vendor), raw[i].device_entry.vendor);
        copy_cstr(items[i].product, sizeof(items[i].product), raw[i].device_entry.product);
    }
    free(raw);
    *out = items;
    *count = n;
    return JSHARE_OK;
}

static int probe_busy(uint32_t bus, uint32_t devnum) {
    if (g_usb == NULL) {
        return 0;
    }
    libusb_device **list = NULL;
    ssize_t n = libusb_get_device_list(g_usb, &list);
    if (n < 0) {
        return 0;
    }
    int busy = 0;
    for (ssize_t i = 0; i < n; i++) {
        libusb_device *dev = list[i];
        if (libusb_get_bus_number(dev) != bus || libusb_get_device_address(dev) != (int)devnum) {
            continue;
        }
        libusb_device_handle *handle = NULL;
        int rc = libusb_open(dev, &handle);
        if (rc == LIBUSB_ERROR_ACCESS || rc == LIBUSB_ERROR_BUSY) {
            busy = 1;
            break;
        }
        if (rc != 0 || handle == NULL) {
            break;
        }
        struct libusb_config_descriptor *config = NULL;
        if (libusb_get_active_config_descriptor(dev, &config) == 0 && config != NULL) {
            for (int iface = 0; iface < config->bNumInterfaces; iface++) {
                int claim = libusb_claim_interface(handle, iface);
                if (claim == LIBUSB_ERROR_BUSY || claim == LIBUSB_ERROR_ACCESS) {
                    busy = 1;
                    break;
                }
                if (claim == 0) {
                    libusb_release_interface(handle, iface);
                }
            }
            libusb_free_config_descriptor(config);
        }
        libusb_close(handle);
        break;
    }
    libusb_free_device_list(list, 1);
    return busy;
}

void *jshare_mtp_open(uint32_t bus, uint32_t dev, int *error_code) {
    jshare_mtp_init();
    if (error_code) {
        *error_code = JSHARE_OK;
    }

    LIBMTP_raw_device_t *raw = NULL;
    int n = 0;
    LIBMTP_error_number_t err = LIBMTP_Detect_Raw_Devices(&raw, &n);
    if (err != LIBMTP_ERROR_NONE || raw == NULL || n == 0) {
        free(raw);
        if (error_code) {
            *error_code = (err == LIBMTP_ERROR_CONNECTING) ? JSHARE_ERR_CONNECTING
                                                           : JSHARE_ERR_NONE_ATTACHED;
        }
        set_error("No MTP device is available to open.");
        return NULL;
    }

    LIBMTP_mtpdevice_t *opened = NULL;
    for (int i = 0; i < n; i++) {
        if (raw[i].bus_location == bus && raw[i].devnum == dev) {
            opened = LIBMTP_Open_Raw_Device_Uncached(&raw[i]);
            break;
        }
    }
    if (opened == NULL && n == 1) {
        opened = LIBMTP_Open_Raw_Device_Uncached(&raw[0]);
    }
    free(raw);

    if (opened == NULL) {
        int busy = probe_busy(bus, dev);
        if (error_code) {
            *error_code = busy ? JSHARE_ERR_BUSY : JSHARE_ERR_CONNECTING;
        }
        if (busy) {
            set_error("The phone is already in use by another app such as OpenMTP, MacDroid, or Android File Transfer.");
        } else {
            set_error("Could not open the MTP session. Unlock the phone and choose File transfer.");
        }
        return NULL;
    }

    if (LIBMTP_Get_Storage(opened, 0) != 0) {
        /* Some locked phones open but expose no storage yet. Keep the session. */
        LIBMTP_Clear_Errorstack(opened);
    }
    return opened;
}

void jshare_mtp_close(void *device) {
    if (device != NULL) {
        LIBMTP_Release_Device((LIBMTP_mtpdevice_t *)device);
    }
}

int jshare_mtp_refresh_storage(void *device) {
    if (device == NULL) {
        return JSHARE_ERR_NOT_OPEN;
    }
    if (LIBMTP_Get_Storage((LIBMTP_mtpdevice_t *)device, 0) != 0) {
        set_error_from_device((LIBMTP_mtpdevice_t *)device, "Could not read phone storage.");
        return JSHARE_ERR_GENERAL;
    }
    return JSHARE_OK;
}

int jshare_mtp_storages(void *device, jshare_storage **out, int *count) {
    *out = NULL;
    *count = 0;
    if (device == NULL) {
        return JSHARE_ERR_NOT_OPEN;
    }
    LIBMTP_mtpdevice_t *dev = (LIBMTP_mtpdevice_t *)device;
    int n = 0;
    for (LIBMTP_devicestorage_t *s = dev->storage; s != NULL; s = s->next) {
        n++;
    }
    if (n == 0) {
        return JSHARE_OK;
    }
    jshare_storage *items = calloc((size_t)n, sizeof(jshare_storage));
    if (items == NULL) {
        set_error("Out of memory.");
        return JSHARE_ERR_GENERAL;
    }
    int i = 0;
    for (LIBMTP_devicestorage_t *s = dev->storage; s != NULL; s = s->next) {
        items[i].id = s->id;
        copy_cstr(items[i].description, sizeof(items[i].description), s->StorageDescription);
        copy_cstr(items[i].volume, sizeof(items[i].volume), s->VolumeIdentifier);
        items[i].max_capacity = s->MaxCapacity;
        items[i].free_bytes = s->FreeSpaceInBytes;
        i++;
    }
    *out = items;
    *count = n;
    return JSHARE_OK;
}

int jshare_mtp_list(void *device, uint32_t storage_id, uint32_t parent_id,
                    jshare_object **out, int *count) {
    *out = NULL;
    *count = 0;
    if (device == NULL) {
        return JSHARE_ERR_NOT_OPEN;
    }
    LIBMTP_mtpdevice_t *dev = (LIBMTP_mtpdevice_t *)device;
    LIBMTP_Clear_Errorstack(dev);
    LIBMTP_file_t *files = LIBMTP_Get_Files_And_Folders(dev, storage_id, parent_id);
    if (files == NULL) {
        LIBMTP_error_t *err = LIBMTP_Get_Errorstack(dev);
        if (err != NULL) {
            set_error_from_device(dev, "Could not list folder.");
            return JSHARE_ERR_GENERAL;
        }
        return JSHARE_OK;
    }

    int n = 0;
    for (LIBMTP_file_t *f = files; f != NULL; f = f->next) {
        n++;
    }
    jshare_object *items = calloc((size_t)n, sizeof(jshare_object));
    if (items == NULL) {
        LIBMTP_file_t *f = files;
        while (f != NULL) {
            LIBMTP_file_t *next = f->next;
            LIBMTP_destroy_file_t(f);
            f = next;
        }
        set_error("Out of memory.");
        return JSHARE_ERR_GENERAL;
    }

    int i = 0;
    LIBMTP_file_t *f = files;
    while (f != NULL) {
        LIBMTP_file_t *next = f->next;
        items[i].item_id = f->item_id;
        items[i].parent_id = f->parent_id;
        items[i].storage_id = f->storage_id;
        copy_cstr(items[i].name, sizeof(items[i].name), f->filename);
        items[i].size = f->filesize;
        items[i].mtime = (int64_t)f->modificationdate;
        items[i].is_folder = (f->filetype == LIBMTP_FILETYPE_FOLDER) ? 1 : 0;
        i++;
        LIBMTP_destroy_file_t(f);
        f = next;
    }
    *out = items;
    *count = n;
    return JSHARE_OK;
}

int jshare_mtp_download(void *device, uint32_t object_id, const char *dest_path,
                        jshare_progress_cb cb, void *ctx) {
    if (device == NULL) {
        return JSHARE_ERR_NOT_OPEN;
    }
    int fd = open(dest_path, O_CREAT | O_TRUNC | O_WRONLY, 0644);
    if (fd < 0) {
        set_error("Could not create the destination file on this Mac.");
        return JSHARE_ERR_GENERAL;
    }
    int rc = LIBMTP_Get_File_To_File_Descriptor((LIBMTP_mtpdevice_t *)device,
                                                object_id, fd, cb, ctx);
    close(fd);
    if (rc != 0) {
        unlink(dest_path);
        LIBMTP_error_t *err = LIBMTP_Get_Errorstack((LIBMTP_mtpdevice_t *)device);
        if (err != NULL && err->errornumber == LIBMTP_ERROR_CANCELLED) {
            set_error("Transfer cancelled.");
            LIBMTP_Clear_Errorstack((LIBMTP_mtpdevice_t *)device);
            return JSHARE_ERR_CANCELLED;
        }
        set_error_from_device((LIBMTP_mtpdevice_t *)device, "Download failed.");
        return JSHARE_ERR_GENERAL;
    }
    return JSHARE_OK;
}

static LIBMTP_filetype_t filetype_for_name(const char *name) {
    const char *dot = name != NULL ? strrchr(name, '.') : NULL;
    if (dot == NULL || dot[1] == '\0') {
        return LIBMTP_FILETYPE_UNKNOWN;
    }
    const char *ext = dot + 1;
    if (strcasecmp(ext, "jpg") == 0 || strcasecmp(ext, "jpeg") == 0) return LIBMTP_FILETYPE_JPEG;
    if (strcasecmp(ext, "png") == 0) return LIBMTP_FILETYPE_PNG;
    if (strcasecmp(ext, "gif") == 0) return LIBMTP_FILETYPE_GIF;
    if (strcasecmp(ext, "bmp") == 0) return LIBMTP_FILETYPE_BMP;
    if (strcasecmp(ext, "tif") == 0 || strcasecmp(ext, "tiff") == 0) return LIBMTP_FILETYPE_TIFF;
    if (strcasecmp(ext, "txt") == 0) return LIBMTP_FILETYPE_TEXT;
    if (strcasecmp(ext, "html") == 0 || strcasecmp(ext, "htm") == 0) return LIBMTP_FILETYPE_HTML;
    if (strcasecmp(ext, "mp3") == 0) return LIBMTP_FILETYPE_MP3;
    if (strcasecmp(ext, "wav") == 0) return LIBMTP_FILETYPE_WAV;
    if (strcasecmp(ext, "flac") == 0) return LIBMTP_FILETYPE_FLAC;
    if (strcasecmp(ext, "aac") == 0) return LIBMTP_FILETYPE_AAC;
    if (strcasecmp(ext, "mp4") == 0 || strcasecmp(ext, "m4v") == 0) return LIBMTP_FILETYPE_MP4;
    if (strcasecmp(ext, "mov") == 0) return LIBMTP_FILETYPE_QT;
    if (strcasecmp(ext, "wmv") == 0) return LIBMTP_FILETYPE_WMV;
    if (strcasecmp(ext, "avi") == 0) return LIBMTP_FILETYPE_AVI;
    return LIBMTP_FILETYPE_UNKNOWN;
}

static int parent_matches_storage(LIBMTP_mtpdevice_t *dev, uint32_t parent_id, uint32_t storage_id) {
    if (parent_id == 0) {
        return 1;
    }
    LIBMTP_file_t *parent = LIBMTP_Get_Filemetadata(dev, parent_id);
    if (parent == NULL) {
        LIBMTP_Clear_Errorstack(dev);
        return 1;
    }
    int ok = parent->storage_id == 0 || storage_id == 0 || parent->storage_id == storage_id;
    LIBMTP_destroy_file_t(parent);
    return ok;
}

static int storage_has_room(LIBMTP_mtpdevice_t *dev, uint32_t storage_id, uint64_t size) {
    if (LIBMTP_Get_Storage(dev, LIBMTP_STORAGE_SORTBY_NOTSORTED) != 0) {
        LIBMTP_Clear_Errorstack(dev);
        return 1;
    }
    for (LIBMTP_devicestorage_t *s = dev->storage; s != NULL; s = s->next) {
        if (storage_id != 0 && s->id != storage_id) {
            continue;
        }
        if (s->MaxCapacity == 0 && s->FreeSpaceInBytes == 0) {
            return 1;
        }
        return size <= s->FreeSpaceInBytes;
    }
    return 1;
}

static int preflight_fd(int fd, uint64_t *size_out, time_t *mtime_out) {
    int flags = fcntl(fd, F_GETFL);
    if (flags < 0 || (flags & O_ACCMODE) == O_WRONLY) {
        set_error("The source file was opened without read access.");
        return JSHARE_ERR_GENERAL;
    }
    if (lseek(fd, 0, SEEK_SET) != 0) {
        set_error("Could not read the source file from the beginning.");
        return JSHARE_ERR_GENERAL;
    }
    struct stat st;
    if (fstat(fd, &st) != 0 || !S_ISREG(st.st_mode)) {
        set_error("Could not read the source file on this Mac.");
        return JSHARE_ERR_GENERAL;
    }
    if ((st.st_flags & SF_DATALESS) != 0 || (st.st_size > 0 && st.st_blocks == 0)) {
        set_error("This file isn't downloaded to your Mac");
        return JSHARE_ERR_NOT_DOWNLOADED;
    }
    uint64_t size = (uint64_t)st.st_size;
    if (size > 0) {
        unsigned char byte = 0;
        if (read(fd, &byte, 1) <= 0) {
            set_error("This file isn't downloaded to your Mac");
            return JSHARE_ERR_NOT_DOWNLOADED;
        }
        if (size > 1) {
            if (lseek(fd, (off_t)(size - 1), SEEK_SET) < 0 || read(fd, &byte, 1) <= 0) {
                set_error("This file isn't downloaded to your Mac");
                return JSHARE_ERR_NOT_DOWNLOADED;
            }
        }
        if (lseek(fd, 0, SEEK_SET) != 0) {
            set_error("Could not read the source file from the beginning.");
            return JSHARE_ERR_GENERAL;
        }
    }
    *size_out = size;
    *mtime_out = st.st_mtime;
    return JSHARE_OK;
}

static int stack_looks_locked(LIBMTP_mtpdevice_t *device) {
    for (LIBMTP_error_t *err = LIBMTP_Get_Errorstack(device); err != NULL; err = err->next) {
        if (err->error_text == NULL) {
            continue;
        }
        if (contains_ci(err->error_text, "access denied") ||
            contains_ci(err->error_text, "lock")) {
            return 1;
        }
    }
    return 0;
}

int jshare_mtp_upload(void *device, const char *src_path, const char *name,
                      uint32_t parent_id, uint32_t storage_id,
                      jshare_progress_cb cb, void *ctx) {
    if (device == NULL) {
        return JSHARE_ERR_NOT_OPEN;
    }
    LIBMTP_mtpdevice_t *dev = (LIBMTP_mtpdevice_t *)device;
    uint32_t send_parent = jshare_mtp_parent_for_send(parent_id);
    LIBMTP_Clear_Errorstack(dev);

    int fd = open(src_path, O_RDONLY);
    if (fd < 0) {
        set_error("Could not open the source file on this Mac.");
        log_transfer_failure(dev, "upload", storage_id, send_parent, name, 0);
        return JSHARE_ERR_GENERAL;
    }

    uint64_t size = 0;
    time_t mtime = 0;
    int preflight = preflight_fd(fd, &size, &mtime);
    if (preflight != JSHARE_OK) {
        close(fd);
        log_transfer_failure(dev, "upload", storage_id, send_parent, name, size);
        return preflight;
    }

    if (storage_id == 0) {
        close(fd);
        set_error("No phone storage is selected.");
        log_transfer_failure(dev, "upload", storage_id, send_parent, name, size);
        return JSHARE_ERR_GENERAL;
    }
    if (!parent_matches_storage(dev, send_parent, storage_id)) {
        close(fd);
        set_error("The destination folder is on a different phone storage.");
        log_transfer_failure(dev, "upload", storage_id, send_parent, name, size);
        return JSHARE_ERR_GENERAL;
    }
    if (!storage_has_room(dev, storage_id, size)) {
        close(fd);
        set_error("The phone storage is full.");
        log_transfer_failure(dev, "upload", storage_id, send_parent, name, size);
        return JSHARE_ERR_STORAGE_FULL;
    }

    LIBMTP_file_t *meta = LIBMTP_new_file_t();
    if (meta == NULL) {
        close(fd);
        set_error("Out of memory.");
        return JSHARE_ERR_GENERAL;
    }
    meta->filename = strdup(name);
    meta->filesize = size;
    meta->parent_id = send_parent;
    meta->storage_id = storage_id;
    meta->filetype = filetype_for_name(name);
    meta->modificationdate = mtime;

    /* Confirm the 32-bit ObjectInfo size rule before libmtp sends the file.
       libmtp writes 0xFFFFFFFF when filesize > 4 GB and then streams the uint64 size. */
    (void)jshare_mtp_object_compressed_size(meta->filesize);

    int rc = LIBMTP_Send_File_From_File_Descriptor(dev, fd, meta, cb, ctx);
    close(fd);
    LIBMTP_destroy_file_t(meta);
    if (rc != 0) {
        LIBMTP_error_t *err = LIBMTP_Get_Errorstack(dev);
        if (err != NULL && err->errornumber == LIBMTP_ERROR_CANCELLED) {
            set_error("Transfer cancelled.");
            log_transfer_failure(dev, "upload", storage_id, send_parent, name, size);
            LIBMTP_Clear_Errorstack(dev);
            return JSHARE_ERR_CANCELLED;
        }
        if (err != NULL && err->errornumber == LIBMTP_ERROR_STORAGE_FULL) {
            set_error("The phone storage is full.");
            log_transfer_failure(dev, "upload", storage_id, send_parent, name, size);
            LIBMTP_Clear_Errorstack(dev);
            return JSHARE_ERR_STORAGE_FULL;
        }
        int locked = stack_looks_locked(dev);
        LIBMTP_error_t *first = LIBMTP_Get_Errorstack(dev);
        if (first != NULL && first->error_text != NULL) {
            set_error(first->error_text);
        } else {
            set_error("Upload failed.");
        }
        log_transfer_failure(dev, "upload", storage_id, send_parent, name, size);
        LIBMTP_Clear_Errorstack(dev);
        return locked ? JSHARE_ERR_PHONE_LOCKED : JSHARE_ERR_GENERAL;
    }
    jshare_log("upload ok storage=%u parent=%u name=%s size=%llu compressed=%u",
               storage_id, send_parent, name != NULL ? name : "",
               (unsigned long long)size,
               jshare_mtp_object_compressed_size(size));
    return JSHARE_OK;
}

uint32_t jshare_mtp_mkdir(void *device, const char *name, uint32_t parent_id,
                          uint32_t storage_id) {
    if (device == NULL || name == NULL) {
        set_error("No device is open.");
        return 0;
    }
    char *mutable_name = strdup(name);
    if (mutable_name == NULL) {
        set_error("Out of memory.");
        return 0;
    }
    LIBMTP_mtpdevice_t *dev = (LIBMTP_mtpdevice_t *)device;
    uint32_t send_parent = jshare_mtp_parent_for_send(parent_id);
    LIBMTP_Clear_Errorstack(dev);
    if (storage_id == 0) {
        free(mutable_name);
        set_error("No phone storage is selected.");
        log_transfer_failure(dev, "mkdir", storage_id, send_parent, name, 0);
        return 0;
    }
    if (!parent_matches_storage(dev, send_parent, storage_id)) {
        free(mutable_name);
        set_error("The destination folder is on a different phone storage.");
        log_transfer_failure(dev, "mkdir", storage_id, send_parent, name, 0);
        return 0;
    }
    uint32_t new_id = LIBMTP_Create_Folder(dev, mutable_name, send_parent, storage_id);
    free(mutable_name);
    if (new_id == 0) {
        LIBMTP_error_t *first = LIBMTP_Get_Errorstack(dev);
        if (first != NULL && first->error_text != NULL) {
            set_error(first->error_text);
        } else {
            set_error("Could not create the folder.");
        }
        log_transfer_failure(dev, "mkdir", storage_id, send_parent, name, 0);
        LIBMTP_Clear_Errorstack(dev);
    }
    return new_id;
}

int jshare_mtp_delete(void *device, uint32_t object_id) {
    if (device == NULL) {
        return JSHARE_ERR_NOT_OPEN;
    }
    if (LIBMTP_Delete_Object((LIBMTP_mtpdevice_t *)device, object_id) != 0) {
        set_error_from_device((LIBMTP_mtpdevice_t *)device, "Could not delete the item.");
        return JSHARE_ERR_GENERAL;
    }
    return JSHARE_OK;
}

int jshare_mtp_rename(void *device, uint32_t object_id, const char *newname) {
    if (device == NULL || newname == NULL) {
        return JSHARE_ERR_NOT_OPEN;
    }
    char *mutable_name = strdup(newname);
    if (mutable_name == NULL) {
        set_error("Out of memory.");
        return JSHARE_ERR_GENERAL;
    }
    int rc = LIBMTP_Set_Object_Filename((LIBMTP_mtpdevice_t *)device, object_id, mutable_name);
    free(mutable_name);
    if (rc != 0) {
        set_error_from_device((LIBMTP_mtpdevice_t *)device, "Could not rename the item.");
        return JSHARE_ERR_GENERAL;
    }
    return JSHARE_OK;
}

static int copy_libmtp_string(char *(*fn)(LIBMTP_mtpdevice_t *), void *device,
                              char *buf, size_t buflen) {
    if (device == NULL || buf == NULL || buflen == 0) {
        return JSHARE_ERR_NOT_OPEN;
    }
    char *value = fn((LIBMTP_mtpdevice_t *)device);
    copy_cstr(buf, buflen, value);
    free(value);
    return JSHARE_OK;
}

int jshare_mtp_friendly_name(void *device, char *buf, size_t buflen) {
    return copy_libmtp_string(LIBMTP_Get_Friendlyname, device, buf, buflen);
}

int jshare_mtp_manufacturer(void *device, char *buf, size_t buflen) {
    return copy_libmtp_string(LIBMTP_Get_Manufacturername, device, buf, buflen);
}

int jshare_mtp_model(void *device, char *buf, size_t buflen) {
    return copy_libmtp_string(LIBMTP_Get_Modelname, device, buf, buflen);
}

int jshare_mtp_serial(void *device, char *buf, size_t buflen) {
    return copy_libmtp_string(LIBMTP_Get_Serialnumber, device, buf, buflen);
}

void jshare_mtp_free(void *ptr) {
    free(ptr);
}

const char *jshare_mtp_last_error(void) {
    return g_last_error;
}
