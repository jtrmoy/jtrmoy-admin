#import <AppKit/AppKit.h>
#import <AVFoundation/AVFoundation.h>
#import <CoreMedia/CoreMedia.h>
#import <ImageIO/ImageIO.h>
#import <UniformTypeIdentifiers/UniformTypeIdentifiers.h>

static NSWindow *jp_player_window(void) {
    NSWindow *best = nil;
    for (NSWindow *window in [NSApp windows]) {
        if (!window.isVisible) continue;
        if ([window.title isEqualToString:@"JPlayer"]) return window;
        if (best == nil) best = window;
    }
    return best ?: NSApp.mainWindow;
}

void *jp_attach_video_view(void) {
    __block NSView *view = nil;
    void (^work)(void) = ^{
        NSWindow *window = jp_player_window();
        if (window == nil || window.contentView == nil) return;
        view = [[NSView alloc] initWithFrame:NSMakeRect(0, 0, 16, 16)];
        view.wantsLayer = YES;
        view.layer.backgroundColor = NSColor.blackColor.CGColor;
        [window.contentView addSubview:view positioned:NSWindowAbove relativeTo:nil];
    };
    if ([NSThread isMainThread]) work();
    else dispatch_sync(dispatch_get_main_queue(), work);
    return (__bridge_retained void *)view;
}

void jp_layout_video_view(void *raw, double x, double y, double w, double h) {
    if (raw == NULL) return;
    NSView *view = (__bridge NSView *)raw;
    void (^work)(void) = ^{
        NSView *content = view.superview;
        if (content == nil) return;
        CGFloat height = content.bounds.size.height;
        // Java passes top-left coordinates in Cocoa points.
        NSRect frame = NSMakeRect(x, height - y - h, MAX(w, 1), MAX(h, 1));
        view.frame = frame;
        view.hidden = (w < 2 || h < 2);
    };
    if ([NSThread isMainThread]) work();
    else dispatch_async(dispatch_get_main_queue(), work);
}

void jp_detach_video_view(void *raw) {
    if (raw == NULL) return;
    void (^work)(void) = ^{
        NSView *view = (__bridge_transfer NSView *)raw;
        [view removeFromSuperview];
    };
    if ([NSThread isMainThread]) work();
    else dispatch_sync(dispatch_get_main_queue(), work);
}

int jp_thumbnail_jpeg(const char *video_path, const char *jpeg_path, int max_edge) {
    if (video_path == NULL || jpeg_path == NULL || max_edge < 16) return -1;
    @autoreleasepool {
        NSString *video = [NSString stringWithUTF8String:video_path];
        NSString *jpeg = [NSString stringWithUTF8String:jpeg_path];
        AVURLAsset *asset = [AVURLAsset URLAssetWithURL:[NSURL fileURLWithPath:video] options:nil];
        AVAssetImageGenerator *generator = [[AVAssetImageGenerator alloc] initWithAsset:asset];
        generator.appliesPreferredTrackTransform = YES;
        generator.maximumSize = CGSizeMake(max_edge, max_edge);
        generator.requestedTimeToleranceBefore = CMTimeMake(1, 2);
        generator.requestedTimeToleranceAfter = CMTimeMake(1, 2);
        NSError *error = nil;
        CGImageRef image = [generator copyCGImageAtTime:CMTimeMake(1, 1) actualTime:NULL error:&error];
        if (image == NULL) return -2;
        NSURL *out = [NSURL fileURLWithPath:jpeg];
        CGImageDestinationRef dest = CGImageDestinationCreateWithURL((__bridge CFURLRef)out, (__bridge CFStringRef)UTTypeJPEG.identifier, 1, NULL);
        if (dest == NULL) {
            CGImageRelease(image);
            return -3;
        }
        NSDictionary *props = @{(__bridge NSString *)kCGImageDestinationLossyCompressionQuality: @0.6};
        CGImageDestinationAddImage(dest, image, (__bridge CFDictionaryRef)props);
        BOOL ok = CGImageDestinationFinalize(dest);
        CFRelease(dest);
        CGImageRelease(image);
        return ok ? 0 : -4;
    }
}
