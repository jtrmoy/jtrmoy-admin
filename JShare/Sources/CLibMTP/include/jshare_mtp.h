#ifndef JSHARE_MTP_H
#define JSHARE_MTP_H

#include <stdint.h>
#include <stddef.h>

#ifdef __cplusplus
extern "C" {
#endif

enum {
    JSHARE_OK = 0,
    JSHARE_ERR_NONE_ATTACHED = 1,
    JSHARE_ERR_CONNECTING = 2,
    JSHARE_ERR_BUSY = 3,
    JSHARE_ERR_GENERAL = 4,
    JSHARE_ERR_CANCELLED = 5,
    JSHARE_ERR_STORAGE_FULL = 6,
    JSHARE_ERR_NOT_OPEN = 7,
    JSHARE_ERR_NOT_DOWNLOADED = 8,
    JSHARE_ERR_PHONE_LOCKED = 9
};

typedef struct {
    uint32_t bus;
    uint32_t dev;
    uint16_t vendor_id;
    uint16_t product_id;
    char vendor[128];
    char product[128];
} jshare_raw_device;

typedef struct {
    uint16_t vendor_id;
    uint16_t product_id;
    uint32_t bus;
    uint32_t dev;
    char manufacturer[128];
    char product[128];
    int has_mtp_interface;
    int looks_like_android;
} jshare_usb_device;

typedef struct {
    uint32_t id;
    char description[256];
    char volume[256];
    uint64_t max_capacity;
    uint64_t free_bytes;
} jshare_storage;

typedef struct {
    uint32_t item_id;
    uint32_t parent_id;
    uint32_t storage_id;
    char name[512];
    uint64_t size;
    int64_t mtime;
    int is_folder;
} jshare_object;

/* Return 0 to continue, non-zero to cancel. */
typedef int (*jshare_progress_cb)(uint64_t const sent, uint64_t const total, void const * const ctx);

void jshare_mtp_init(void);

int jshare_usb_scan(jshare_usb_device **out, int *count);
int jshare_mtp_detect(jshare_raw_device **out, int *count);

void *jshare_mtp_open(uint32_t bus, uint32_t dev, int *error_code);
void jshare_mtp_close(void *device);

int jshare_mtp_refresh_storage(void *device);
int jshare_mtp_storages(void *device, jshare_storage **out, int *count);
int jshare_mtp_list(void *device, uint32_t storage_id, uint32_t parent_id,
                    jshare_object **out, int *count);

int jshare_mtp_download(void *device, uint32_t object_id, const char *dest_path,
                        jshare_progress_cb cb, void *ctx);
int jshare_mtp_upload(void *device, const char *src_path, const char *name,
                      uint32_t parent_id, uint32_t storage_id,
                      jshare_progress_cb cb, void *ctx);

uint32_t jshare_mtp_mkdir(void *device, const char *name, uint32_t parent_id,
                          uint32_t storage_id);
int jshare_mtp_delete(void *device, uint32_t object_id);
int jshare_mtp_rename(void *device, uint32_t object_id, const char *newname);

int jshare_mtp_friendly_name(void *device, char *buf, size_t buflen);
int jshare_mtp_manufacturer(void *device, char *buf, size_t buflen);
int jshare_mtp_model(void *device, char *buf, size_t buflen);
int jshare_mtp_serial(void *device, char *buf, size_t buflen);

void jshare_mtp_free(void *ptr);
const char *jshare_mtp_last_error(void);
void jshare_mtp_clear_errors(void *device);
const char *jshare_mtp_log_path(void);

/* Exposed for tests and for callers that need the same ObjectInfo size rule libmtp uses. */
uint32_t jshare_mtp_object_compressed_size(uint64_t file_size);
uint32_t jshare_mtp_parent_for_send(uint32_t parent_id);

#ifdef __cplusplus
}
#endif

#endif
