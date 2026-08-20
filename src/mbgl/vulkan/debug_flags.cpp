#include <mbgl/vulkan/debug_flags.hpp>
#include <mbgl/util/logging.hpp>

#include <cstdlib>
#include <cstring>
#include <mutex>
#include <string>

#if defined(__ANDROID__)
#include <sys/system_properties.h>
#endif

namespace mbgl {
namespace vulkan {

namespace {

uint32_t readFlags() {
    uint32_t flags = MLN_VULKAN_DEFAULT_FLAGS;
    std::string source = "default";

#if defined(__ANDROID__)
    char value[PROP_VALUE_MAX] = {};
    if (__system_property_get("debug.maplibre.vk.flags", value) > 0 && value[0] != '\0') {
        source = std::string("debug.maplibre.vk.flags=") + value;
        if (std::strcmp(value, "none") == 0) {
            flags = 0;
        } else if (std::strcmp(value, "-1") == 0) {
            flags = ~0u;
        } else {
            flags |= static_cast<uint32_t>(std::strtoul(value, nullptr, 0));
        }
    }
#else
    if (const char* env = std::getenv("MLN_VULKAN_FLAGS"); env && env[0] != '\0') {
        source = std::string("MLN_VULKAN_FLAGS=") + env;
        flags |= static_cast<uint32_t>(std::strtoul(env, nullptr, 0));
    }
#endif

    if (flags != 0) {
        Log::Info(Event::Render, "Vulkan debug flags 0x" + [&] {
            char buf[16];
            std::snprintf(buf, sizeof(buf), "%x", flags);
            return std::string(buf);
        }() + " (" + source + ")");
    }
    return flags;
}

} // namespace

uint32_t debugFlags() {
    static const uint32_t flags = readFlags();
    return flags;
}

} // namespace vulkan
} // namespace mbgl
