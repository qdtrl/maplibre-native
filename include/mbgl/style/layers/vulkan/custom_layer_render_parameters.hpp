#pragma once

#include <mbgl/style/layers/custom_layer_render_parameters.hpp>
#include <vulkan/vulkan.hpp>

namespace mbgl {

class PaintParameters;

namespace style {
namespace vulkan {

struct CustomLayerRenderParameters : mbgl::style::CustomLayerRenderParameters {
    /// Dynamic dispatcher.
    const vk::detail::DispatchLoaderDynamic& dispatcher;

    /// Vulkan device
    vk::Device device;

    /// Compatible render pass handle — use when creating VkPipeline.
    vk::RenderPass renderPass;

    /// Active command buffer for the current render pass — record all draw calls here.
    vk::CommandBuffer commandBuffer;

    /// @brief Screen pre-rotation related to VkSurfaceTransformFlagBitsKHR.
    /// This field is going to be non 0.0 when renderer decides to do the rotation inside the rendering pipeline instead
    /// of relying on compositor. Custom layers must use this parameter to do the rotation in clip space.
    ///
    /// @code{.cpp}
    /// if(screenPreRotationRadiansClockwise != 0.0)
    /// {
    ///     glm::vec3 rotation_axis = glm::vec3(0.0f, 0.0f, 1.0f);
    ///     glm::mat4 pre_rotate_mat = glm::rotate(screenPreRotationRadiansClockwise, rotation_axis);
    ///     MVP = pre_rotate_mat * MVP;
    /// }
    /// @endcode
    ///
    /// @note For more info see https://developer.android.com/games/optimize/vulkan-prerotation.
    /// @attention dFdx, dFdy in shaders also need adjustments if used.
    float screenPreRotationRadiansClockwise = 0.0f;

    // --- D-ICE fork additions (13.5.0-dice.3). Appended after the upstream
    // fields so the upstream layout is unchanged; a custom layer host that
    // submits its own command buffers or keeps resources alive across frames
    // needs these to synchronise with MapLibre's frame lifecycle.

    /// MapLibre's graphics queue and its family. Every frame command buffer is
    /// submitted here; custom submissions on the same queue are ordered
    /// against it by Vulkan submission order.
    vk::Queue graphicsQueue;
    uint32_t graphicsQueueFamilyIndex = 0;

    /// Index of the frame-in-flight slot being recorded (0..maxFramesInFlight-1)
    /// and the number of slots. MapLibre waits `flightFrameFence` of this slot
    /// before recording into it, i.e. frame `frameCounter - maxFramesInFlight`
    /// has fully executed when a custom layer is called.
    uint32_t frameResourceIndex = 0;
    uint32_t maxFramesInFlight = 1;

    /// Fence signalled by this frame's queue submission. Per the Vulkan
    /// submission-order guarantee it is signalled only after every batch
    /// submitted to `graphicsQueue` before it (including custom pre-passes
    /// recorded during this frame) has completed. Not reset until MapLibre
    /// reuses the slot.
    vk::Fence flightFrameFence;

    /// Monotonic frame number, incremented once per Context::beginFrame().
    /// Lets a host detect frame boundaries when it is rendered several times
    /// (or when several hosts share state) within one frame.
    uint64_t frameCounter = 0;

    // --- D-ICE fork addition (13.5.0-dice.4), appended after the dice.3 fields.

    /// Extent of the framebuffer being rendered into, in physical pixels and
    /// in swapchain orientation (width/height swapped under a 90/270 degree
    /// pre-rotation). This is the render area: a custom layer's viewport and
    /// scissor must stay inside it. `width`/`height` above are logical pixels
    /// from the map's transform state, which can disagree with the swapchain
    /// for a few frames across a resize.
    vk::Extent2D framebufferExtent{};

    explicit CustomLayerRenderParameters(const PaintParameters&);
};

} // namespace vulkan
} // namespace style
} // namespace mbgl
