#pragma once

#include <cstdint>

namespace mbgl {
namespace vulkan {

// Runtime-selectable swapchain/synchronisation experiments.
//
// Motivation: on some drivers (seen on Imagination PowerVR BXM-8-256 / MediaTek,
// Android 14, TextureView surface) the presented frame shows vertical colour
// banding on the physical panel while `adb screencap` is clean, and enabling
// the Khronos validation layer makes it disappear — a timing-sensitive
// synchronisation hazard. The bits below toggle individual, spec-conservative
// changes so the culprit can be isolated on a device WITHOUT rebuilding:
//
//   adb shell setprop debug.maplibre.vk.flags 0x3   (then restart the app)
//
// The compile-time default (MLN_VULKAN_DEFAULT_FLAGS) is OR-ed with the
// property value; a property value of "0" keeps the defaults, use
// "debug.maplibre.vk.flags=-1" to force everything on and
// "debug.maplibre.vk.flags=none" to force everything off.
enum class DebugFlag : uint32_t {
    None = 0,
    // One depth/stencil attachment per swapchain image instead of a single
    // transient image shared by every frame in flight.
    DepthPerImage = 1u << 0,
    // Prefer VK_COMPOSITE_ALPHA_OPAQUE_BIT_KHR over INHERIT when both are
    // supported (the framebuffer is always fully opaque anyway).
    OpaqueComposite = 1u << 1,
    // Add an explicit subpass -> VK_SUBPASS_EXTERNAL dependency covering the
    // colour/depth writes and the transition to PRESENT_SRC.
    PresentDependency = 1u << 2,
    // Request at least (frames in flight + 1) swapchain images.
    ImageCountFromFrames = 1u << 3,
    // DIAGNOSTIC ONLY: wait for the present queue to go idle after every
    // present. Kills the pipelining, but if this hides the corruption the
    // hazard is between consecutive frames; if it does not, the hazard is
    // downstream (compositor / driver).
    WaitIdleAfterPresent = 1u << 4,
    // Log the negotiated swapchain parameters once per (re)creation.
    LogSwapchain = 1u << 5,
};

constexpr uint32_t operator|(DebugFlag a, DebugFlag b) {
    return static_cast<uint32_t>(a) | static_cast<uint32_t>(b);
}

#ifndef MLN_VULKAN_DEFAULT_FLAGS
#define MLN_VULKAN_DEFAULT_FLAGS 0u
#endif

/// Effective flag mask (compile-time default OR system property), read once.
uint32_t debugFlags();

inline bool hasDebugFlag(DebugFlag flag) {
    return (debugFlags() & static_cast<uint32_t>(flag)) != 0;
}

} // namespace vulkan
} // namespace mbgl
